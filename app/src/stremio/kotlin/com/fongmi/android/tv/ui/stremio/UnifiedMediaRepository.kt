package com.fongmi.android.tv.ui.stremio

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.content.Context
import com.fongmi.android.tv.api.SiteApi
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.impl.Callback
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import java.io.File

private const val FEED_CACHE_VERSION = 2

/** TMDB 类型 id → 中文名，供首页「继续观看」的类型标签本地化。 */
private val GENRE_NAMES_CN = mapOf(
    28 to "动作", 12 to "冒险", 16 to "动画", 35 to "喜剧", 18 to "剧情",
    14 to "奇幻", 27 to "恐怖", 10749 to "爱情", 878 to "科幻", 53 to "惊悚",
    36 to "历史", 37 to "西部", 804 to "犯罪", 99 to "纪录片", 10402 to "音乐",
    9648 to "悬疑", 10751 to "家庭", 10752 to "战争", 10759 to "动作冒险",
    10762 to "儿童", 10763 to "新闻", 10764 to "真人秀", 10765 to "科幻奇幻",
    10766 to "肥皂剧", 10767 to "脱口秀", 10768 to "政治"
)

private data class CachedFeed(val savedAt: Long, val feed: UnifiedFeed, val version: Int = FEED_CACHE_VERSION)

/**
 * 分类片单分页结果。
 * items 为本次返回的条目；hasMore 来自订阅源 pagecount；
 * nextPage 是下一段应请求的页码 —— 首屏会在仓库内合并多页，不能固定从 2 开始。
 */
data class CategoryPage(
    val items: List<UnifiedMedia>,
    val hasMore: Boolean = false,
    val nextPage: Int = 2
)

/**
 * 首页「继续观看」从本地 History 构建，需按片名单独补 TMDB 元数据。
 * 与订阅源 feed 的 UnifiedMedia 补齐分开：这里只取展示字段，播放字段完全不碰。
 */
data class HistoryEnrichment(
    /** TMDB 检索到的片名（zh-CN，可能是英文原名，调用方按是否含中文决定是否采用）。 */
    val title: String,
    /** 横版大图（w1280）——继续观看卡片封面用的「大海报」。 */
    val backdrop: String?,
    /** 竖版海报（w500），作为大图缺失时的兜底。 */
    val poster: String?,
    val logo: String?,
    val overview: String?,
    val year: String?,
    val rating: Float?,
    val genres: List<String>
)

/**
 * 首页/菜单公共数据层。
 *
 * 主数据：VodConfig 当前首页站点的 SiteApi.homeContent()（即 TV 项目本身配置的订阅源）。
 * 补充数据：TMDB 只负责补海报、logo、背景、简介、评分、年份、时长等元数据；
 * 订阅源不可用时直接返回失败，由首页显示友好提示，不再用 TMDB 片单兜底。
 */
class UnifiedMediaRepository(
    context: Context,
    private val tmdbRepository: TmdbRepository = TmdbRepository()
) {

    private val cacheFile = File(context.applicationContext.filesDir, "unified_feed_cache.json")
    private val gson = Gson()
    private val enrichedCache = mutableMapOf<String, UnifiedMedia>()
    /** TMDB 确实补不齐的 id（检索失败/无 key/网络异常）。与 enrichedCache 互斥。 */
    private val failedEnrichIds = mutableSetOf<String>()
    /** 继续观看按片名补齐的缓存；null 值代表确认补不齐，避免每张卡片重复检索。 */
    private val historyEnrichmentCache = mutableMapOf<String, HistoryEnrichment?>()
    private var configReady = false
    /** 后台补加载配置的作用域：冷启动命中缓存时也要把 VodConfig.sites 填起来，供选源弹窗使用。 */
    private val configScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** 上一次成功生成 feed 的源 siteKey，用于识别切源。 */
    private var loadedSiteKey: String? = null
    /** 上一次成功拿到的分类列表：订阅源偶尔返回空 types 时兜底，避免首页分类行整片消失。 */
    private var lastCategories: List<UnifiedCategory> = emptyList()

    suspend fun load(force: Boolean = false): UnifiedLoadResult = withContext(Dispatchers.IO) {
        // 记录上一次 feed 所属源：切源后即使 force 刷新，也要清掉旧源的 TMDB 补齐结果，
        // 避免把旧源条目补到的海报/背景错配到新源同名条目上。
        val previousSiteKey = loadedSiteKey
        val currentSiteKey = runCatching { VodConfig.get().getHome().key.orEmpty() }.getOrDefault("")
        val siteChanged = previousSiteKey != null && previousSiteKey != currentSiteKey
        if (force || siteChanged) {
            enrichedCache.clear()
            failedEnrichIds.clear()
            // 切源后旧分类属于另一站点，必须丢弃；同源 force 刷新则保留兜底分类。
            if (siteChanged) lastCategories = emptyList()
        }

        // 冷启动先给缓存里的片单，省掉订阅源网络往返；调用方展示后再静默刷新。
        // 缓存里记录的 siteKey 与当前源不一致时视为失效，绝不拿旧源数据冒充新源。
        if (!force) {
            readCache(currentSiteKey)?.let { cached ->
                loadedSiteKey = currentSiteKey
                // 冷启动命中缓存时直接用缓存 feed 秒开，但此时 VodConfig 的内存 sites 还是空的
                // （进程重启后未加载）。左上角选源弹窗读 getSites()，会显示「暂无可用站源」。
                // 后台补加载配置（不阻塞首屏），完成后弹窗即可列出真实站源。
                if (VodConfig.get().getSites().isEmpty()) {
                    configScope.launch { ensureVodConfig() }
                }
                return@withContext UnifiedLoadResult(feed = cached, fromCache = true)
            }
        }

        val configError = ensureVodConfig()
        if (configError != null) {
            // 未配置数据源时用专门的标记，让首页显示「去配置数据源」引导而非通用失败态。
            return@withContext UnifiedLoadResult(
                feed = UnifiedFeed.EMPTY,
                error = if (configError == NO_SOURCE) NuvioStrings.get(R.string.home_no_source) else NuvioStrings.get(R.string.feed_config_failed)
            )
        }

        val home = try {
            SiteApi.homeContent(VodConfig.get().getHome())
        } catch (_: Exception) {
            return@withContext UnifiedLoadResult(
                feed = UnifiedFeed.EMPTY,
                error = NuvioStrings.get(R.string.feed_unavailable)
            )
        }
        if (home.code != 0) {
            return@withContext UnifiedLoadResult(
                feed = UnifiedFeed.EMPTY,
                error = NuvioStrings.get(R.string.feed_abnormal)
            )
        }
        val vods = home.list

        // 点播页顶部的分类 tab，作为首页「热门推荐」下方的懒加载分类行。
        // 订阅源偶发返回空 types：同源时沿用上次成功分类，避免首页分类整片消失只剩推荐行。
        val freshCategories = home.types
            .filter { it.typeId.isNotBlank() && it.typeName.isNotBlank() }
            .map { UnifiedCategory(it.typeId, it.typeName) }
            .distinctBy { it.id }
        val categories = freshCategories.ifEmpty { lastCategories }
        if (freshCategories.isNotEmpty()) lastCategories = freshCategories

        // 原版只要 code==0 就算成功，list 为空也正常显示分类（如「配置中心」站：
        // list=[] 但 class 有 11 个分类）。只有 list 和分类都为空才是真正的空源。
        // 不能只凭 vods.isEmpty() 判失败，否则这类站会被错误地当成「加载失败」。
        if (vods.isEmpty() && categories.isEmpty()) {
            return@withContext UnifiedLoadResult(
                feed = UnifiedFeed.EMPTY,
                error = NuvioStrings.get(R.string.feed_empty)
            )
        }

        // 首屏零网络等待：直接用订阅源自带的海报/简介/年份构建，enrich 交给后台增量。
        val feed = buildSubscriptionFeed(vods, categories, enrich = false)
        loadedSiteKey = feed.siteKey
        writeCache(feed)
        UnifiedLoadResult(feed = feed)
    }

    /**
     * 读取缓存。currentSiteKey 与缓存里的 siteKey 不一致时返回 null（切源后缓存失效），
     * 老缓存没有 siteKey 字段时也视为失效，强制走网络拿新源数据。
     */
    private fun readCache(currentSiteKey: String): UnifiedFeed? = runCatching {
        if (!cacheFile.exists()) return@runCatching null
        val cached = gson.fromJson(cacheFile.readText(), CachedFeed::class.java) ?: return@runCatching null
        // 旧版缓存里空 vodId 的推荐条目 id 全是 sub-<siteKey>-（无唯一后缀），
        // 会因 Compose 列表 key 重复导致焦点无法左右移动、hero 卡第一项；版本号不符则丢弃重建。
        if (cached.version != FEED_CACHE_VERSION) return@runCatching null
        val feed = cached.feed?.takeIf { it.rows.isNotEmpty() || it.categories.isNotEmpty() } ?: return@runCatching null
        if (feed.siteKey.isBlank() || feed.siteKey != currentSiteKey) return@runCatching null
        // 兼容老缓存：没有 categories 字段时补空，避免 Gson 反序列化出 null 导致崩溃。
        feed.copy(categories = runCatching { feed.categories }.getOrNull().orEmpty())
    }.getOrNull()

    private fun writeCache(feed: UnifiedFeed) {
        runCatching {
            cacheFile.writeText(gson.toJson(CachedFeed(System.currentTimeMillis(), feed)))
        }
    }

    /**
     * 取已补全的同一份对象（画报/Hero/列表共用）：命中 enrich 缓存就返回缓存实例，
     * 否则返回原对象。同步调用，不触发网络——画报进入时后台 enrich 早已完成。
     * 这样画报与 Hero/列表卡片引用同一个 UnifiedMedia，图片 URL 一致可命中 Coil 缓存。
     */
    fun resolved(media: UnifiedMedia): UnifiedMedia = enrichedCache[media.id] ?: media

    /**
     * 同步查询某条的 TMDB 补齐状态，供 Hero / 画报决定显示哪套信息。
     * 只读内存、不触发网络：调用方据此在 PENDING 时先不显示，避免跳变。
     */
    fun enrichState(media: UnifiedMedia): MediaEnrichState = when {
        media.source == MediaSource.TMDB -> MediaEnrichState.READY
        // browser action / 本地文件条目已明确跳过 TMDB，直接标记为补不齐，界面回退显示订阅源信息，
        // 避免 Hero 一直停在 PENDING 等一个永远不会发生的补齐。
        media.isBrowserAction || media.isLocalFile -> MediaEnrichState.FALLBACK
        enrichedCache.containsKey(media.id) -> MediaEnrichState.READY
        media.id in failedEnrichIds -> MediaEnrichState.FALLBACK
        else -> MediaEnrichState.PENDING
    }

    /** 给单个订阅源条目补 TMDB 元数据，失败时原样返回，绝不影响播放字段。 */
    suspend fun enrich(media: UnifiedMedia): UnifiedMedia = withContext(Dispatchers.IO) {
        if (media.source == MediaSource.TMDB) return@withContext media
        // 游戏/browser action、本地文件站条目都不是影视资源，查 TMDB 只会得到无关结果
        // （如把 Alarms 文件夹查成 1992 年电影），白白消耗网络与配额。
        // 直接原样返回，Hero/画报用订阅源自带信息展示。
        if (media.isBrowserAction || media.isLocalFile) return@withContext media
        enrichedCache[media.id]?.let { return@withContext it }

        // TMDB 检索失败（未配置 key / 网络异常 / 未初始化）时原样返回，绝不让详情加载把页面带崩。
        val tmdb = runCatching { tmdbRepository.resolve(media.searchTitle, media.mediaLabel, media.year) }
            .getOrNull()
        if (tmdb == null) {
            // 补不齐：明确记下来，界面据此回退显示订阅源信息，而不是一直当作「补齐中」。
            failedEnrichIds.add(media.id)
            return@withContext media
        }
        // TMDB 只补到竖版海报（无横版 backdrop）时，海报保留订阅源原图，不用 TMDB 小图覆盖。
        // 首页 Hero / 画报 / 详情页在无大图降级时统一走这份源图，避免 TMDB w500 竖图当大图。
        val hasTmdbBackdrop = !tmdb.backdropPath.isNullOrBlank()
        val sourceArt = media.posterUrl?.takeIf { it.isNotBlank() }
            ?: media.vodPic?.takeIf { it.isNotBlank() }
        val tmdbPoster = TmdbRepository.imageUrl(tmdb.posterPath, "w500")
        val enriched = media.copy(
            posterUrl = if (hasTmdbBackdrop) (tmdbPoster ?: sourceArt) else (sourceArt ?: tmdbPoster),
            backdropUrl = TmdbRepository.backdropUrl(tmdb.backdropPath) ?: media.backdropUrl,
            logoUrl = TmdbRepository.logoUrl(tmdb.logoPath) ?: media.logoUrl,
            overview = tmdb.overview.takeIf { it.isNotBlank() } ?: media.overview,
            year = tmdb.year.takeIf { it.isNotBlank() } ?: media.year,
            rating = tmdb.voteAverage.takeIf { it > 0f } ?: media.rating,
            ageRating = tmdb.ageRating ?: media.ageRating,
            mediaLabel = media.mediaLabel.ifBlank { tmdb.mediaLabel },
            genreText = tmdb.genreText.takeIf { it.isNotBlank() } ?: media.genreText,
            runtimeText = tmdb.runtimeText.takeIf { it.isNotBlank() } ?: media.runtimeText
        )
        enrichedCache[media.id] = enriched
        enriched
    }

    /**
     * 给首页「继续观看」按片名补 TMDB 元数据（仅展示字段，不碰播放字段）。
     * 补不齐返回 null，调用方回退订阅源自带信息；缓存含 null 结果，避免重复检索。
     */
    suspend fun enrichHistory(name: String, isSeries: Boolean): HistoryEnrichment? =
        withContext(Dispatchers.IO) {
            val title = name.trim()
            if (title.isEmpty()) return@withContext null
            val cacheKey = "$title\u0000$isSeries"
            if (historyEnrichmentCache.containsKey(cacheKey)) {
                return@withContext historyEnrichmentCache[cacheKey]
            }
            val typeHint = if (isSeries) "剧集" else "电影"
            val tmdb = runCatching { tmdbRepository.resolve(title, typeHint, null) }.getOrNull()
            val result = tmdb?.let {
                HistoryEnrichment(
                    title = it.title,
                    backdrop = TmdbRepository.backdropUrl(it.backdropPath),
                    poster = TmdbRepository.imageUrl(it.posterPath, "w500"),
                    logo = TmdbRepository.logoUrl(it.logoPath),
                    overview = it.overview.takeIf { v -> v.isNotBlank() },
                    year = it.year.takeIf { v -> v.isNotBlank() },
                    rating = it.voteAverage.takeIf { v -> v > 0f },
                    genres = it.genreIds.mapNotNull { id -> GENRE_NAMES_CN[id] }
                )
            }
            historyEnrichmentCache[cacheKey] = result
            result
        }

    private suspend fun buildSubscriptionFeed(
        vods: List<Vod>,
        categories: List<UnifiedCategory>,
        enrich: Boolean
    ): UnifiedFeed {
        val siteKey = runCatching { VodConfig.get().getHome().key.orEmpty() }.getOrDefault("")
        val grouped = LinkedHashMap<String, MutableList<UnifiedMedia>>()
        val mapped = vods.map { vod ->
            val media = vod.toUnified(siteKey)
            // 订阅源首页列表作为唯一主行，标题固定为「热门推荐」。
            grouped.getOrPut(HOME_ROW_TITLE) { mutableListOf() }.add(media)
            media
        }

        // enrich=false 时首屏零网络等待；需要时为 hero 补 TMDB 元数据（后台调用）。
        val rows = grouped.map { (title, items) ->
            UnifiedRow(
                title = if (title == HOME_ROW_TITLE) NuvioStrings.get(R.string.feed_hot) else title,
                items = items
            )
        }
        val heroCandidates = if (enrich) mapped.take(8).map { enrich(it) } else mapped.take(8)
        return UnifiedFeed(
            heroCandidates = heroCandidates,
            rows = rows,
            categories = categories,
            siteKey = siteKey
        )
    }

    /**
     * 加载点播页目录元数据：分类 tab，以及每个分类自带的筛选维度。
     * 复用订阅源首页接口返回的 class 与 filters，不额外增加请求。
     */
    suspend fun loadCatalogMeta(): VodCatalogMeta = withContext(Dispatchers.IO) {
        val ready = ensureVodConfig()
        if (ready != null) return@withContext VodCatalogMeta()
        val result = runCatching { SiteApi.homeContent(VodConfig.get().getHome()) }.getOrNull()
            ?: return@withContext VodCatalogMeta()
        val categories = result.types
            .filter { it.typeId.orEmpty().isNotBlank() && it.typeName.orEmpty().isNotBlank() }
            .map { UnifiedCategory(it.typeId, it.typeName) }
            .distinctBy { it.id }
        val filtersByCategory = result.types.associate { type ->
            val groups = type.filters.map { filter ->
                val rawOptions = filter.value
                    .map { value -> VodFilterOption(value.n.orEmpty(), value.v.orEmpty()) }
                    .filter { it.label.isNotBlank() }
                // 「全部」必须是第一项且 value 为空，订阅源的首项未必是它。
                val options = if (rawOptions.firstOrNull()?.value.isNullOrEmpty()) {
                    rawOptions
                } else {
                    listOf(VodFilterOption(NuvioStrings.get(R.string.search_all), "")) + rawOptions
                }
                VodFilterGroup(
                    key = filter.key.orEmpty(),
                    name = filter.name.orEmpty().ifBlank { filter.key.orEmpty() },
                    options = options
                )
            }.filter { it.key.isNotBlank() && it.options.isNotEmpty() }
            type.typeId.orEmpty() to groups
        }
        VodCatalogMeta(categories, filtersByCategory)
    }

    /**
     * 按分类 tid 加载片单（对应点播页某个分类）。
     * - page=1 时尽量把第一屏填满：单页条目过少就连续拉取后续页合并，直到够一屏或无更多页。
     * - hasMore 来自订阅源的 pagecount，而不是用条目数猜测，避免「只显示几个」却不能再加载。
     * - extend 为筛选维度 key -> value，空值表示不限；透传给订阅源 categoryContent。
     */
    suspend fun loadCategory(
        categoryId: String,
        page: Int = 1,
        extend: Map<String, String> = emptyMap()
    ): CategoryPage = withContext(Dispatchers.IO) {
        val key = VodConfig.get().getHome().key
        fun fetch(p: Int): Pair<List<UnifiedMedia>, Boolean> = runCatching {
            val params = HashMap<String, String>()
            extend.forEach { (k, v) -> if (v.isNotBlank()) params[k] = v }
            // 无筛选时必须传 false：部分订阅源在 filter=true 且 extend 为空时返回空列表。
            // 只有在用户真正选了筛选值时才走 FongMi 原版的 filter=true 分支。
            val result = SiteApi.categoryContent(key, categoryId, p.toString(), params.isNotEmpty(), params)
            val items = result.list.map { it.toUnified(key) }
            val hasMore = runCatching { result.getPageCount() }.getOrDefault(0) > p
            items to hasMore
        }.getOrDefault(emptyList<UnifiedMedia>() to false)

        if (page > 1) {
            val (items, hasMore) = fetch(page)
            return@withContext CategoryPage(items, hasMore, if (hasMore) page + 1 else page)
        }

        // 首屏：连续拉页直到填满或到底，最多 FIRST_PAGE_MAX_PAGES 页，避免无限请求。
        val all = LinkedHashSet<UnifiedMedia>()
        var currentPage = 1
        var lastFetchedPage = 1
        var more = true
        var fetched = 0
        while (more && fetched < FIRST_PAGE_MAX_PAGES) {
            val (items, hasMore) = fetch(currentPage)
            if (items.isEmpty()) { more = false; break }
            val before = all.size
            items.forEach { all.add(it) }
            lastFetchedPage = currentPage
            fetched++
            if (all.size >= FIRST_PAGE_MIN_ITEMS) { more = hasMore; break }
            if (!hasMore) { more = false; break }
            // 订阅源返回重复内容时停止，避免死循环。
            if (all.size == before) { more = false; break }
            currentPage++
        }
        CategoryPage(all.toList(), more, lastFetchedPage + 1)
    }

    companion object {
        const val HOME_ROW_TITLE = "热门推荐"
        private const val FIRST_PAGE_MIN_ITEMS = 20
        private const val FIRST_PAGE_MAX_PAGES = 4

        /**
         * 确保 VodConfig 内存站点已加载，可等待。
         * 冷启动后台补加载与选源弹窗主动加载共用这把锁：并发调用只真正拉一次配置，
         * 后到者进锁后若 sites 已就绪直接复用，避免重复网络请求与回调竞态。
         * 返回 null 表示站点已就绪（非空），否则返回错误文案。
         */
        private val siteLoadMutex = Mutex()

        suspend fun ensureSitesReady(): String? {
            if (VodConfig.get().getSites().isNotEmpty()) return null
            return siteLoadMutex.withLock {
                // 双检：等待锁期间可能已被另一个调用方加载完成。
                if (VodConfig.get().getSites().isNotEmpty()) return@withLock null
                // 默认不内置任何源：只加载用户在「设置 → 数据源」里配置并存入数据库的地址。
                // VodConfig.get().getConfig() 取的就是 Config.vod()（数据库 type=0 最近一条），
                // 冷启动时 config 字段为 null 会自动 fallback 到 defaultConfig()，无需再手动 init。
                val config = VodConfig.get().getConfig()
                if (config.url.isNullOrBlank()) return@withLock NO_SOURCE
                suspendCancellableCoroutine { cont ->
                    try {
                        VodConfig.load(config, object : Callback() {
                            override fun success() {
                                if (cont.isActive) cont.resume(null as String?)
                            }

                            override fun error(msg: String) {
                                if (cont.isActive) cont.resume(msg)
                            }
                        })
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resume(e.message ?: NuvioStrings.get(R.string.feed_config_load_failed))
                    }
                }
            }
        }
    }

    private suspend fun ensureVodConfig(): String? {
        if (configReady || VodConfig.get().getSites().isNotEmpty()) {
            configReady = true
            return null
        }
        val error = ensureSitesReady()
        if (error == null) configReady = true
        return error
    }

    private fun Vod.toUnified(siteKey: String): UnifiedMedia {
        val id = getId()
        val title = getName()
        val pic = getPic()
        // 订阅源首页推荐（如「点我切源」占位站）常不带 vod_id，若直接用空 id 拼接，
        // 整批条目的 id 会完全相同 → Compose 列表 key 重复、焦点无法左右移动、hero 卡第一项。
        // 空 id 时用「标题+海报」哈希生成稳定唯一后缀：同源多次构建保持一致，不同片子彼此不同。
        val idPart = id.ifBlank { "n${(title + pic).hashCode().toUInt().toString(36)}" }
        // 订阅源备注常把豆瓣评分写成「评分：8.7」，解析成独立字段，不再当时长显示。
        val remarks = UnifiedMedia.parseRemarks(getRemarks())
        return UnifiedMedia(
            id = "sub-$siteKey-$idPart",
            title = title,
            searchTitle = title,
            source = MediaSource.SUBSCRIPTION,
            posterUrl = pic,
            overview = getContent(),
            year = getYear(),
            mediaLabel = getTypeName().ifBlank { "订阅推荐" },
            genreText = getTypeName(),
            runtimeText = remarks.clean,
            subscriptionRemark = remarks.clean,
            doubanRating = remarks.score,
            siteKey = siteKey,
            vodId = id,
            vodPic = pic,
            vodPlayId = getPlayId(),
            action = getAction().ifBlank { null },
            // 原版 Vod.isFolder()：vod_tag=="folder" 或带 cate，是下一级分类入口，不是影片。
            isFolder = isFolder,
            // 注：browser 动作条目（本机影库/红白机游戏，vod_id 是 action JSON）由
            // UnifiedMedia.isBrowserAction 计算属性基于 vodId 实时识别，无需在此存字段，
            // 这样冷启动读旧缓存也能正确排除画报。
            // 原版 Site.isIndex()：indexs==1 的索引站，条目点击进合集页而非详情。
            isIndex = VodConfig.get().getSite(siteKey)?.isIndex ?: false
        )
    }

}
