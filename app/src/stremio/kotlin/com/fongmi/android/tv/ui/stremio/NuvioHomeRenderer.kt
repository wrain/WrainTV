package com.fongmi.android.tv.ui.stremio

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.fongmi.android.tv.ui.stremio.nuvio.LocalArmSourceChip
import com.fongmi.android.tv.ui.stremio.nuvio.LocalHeroCinematicBridge
import com.fongmi.android.tv.ui.stremio.nuvio.LocalSidebarExpanded
import com.fongmi.android.tv.ui.stremio.nuvio.home.HomeRow
import com.fongmi.android.tv.ui.stremio.nuvio.home.ContinueWatchingItem
import com.fongmi.android.tv.ui.stremio.nuvio.model.WatchProgress
import com.fongmi.android.tv.ui.stremio.nuvio.home.buildModernHomePresentation
import com.fongmi.android.tv.ui.stremio.nuvio.core.image.CustomPosterFallbackInterceptor
import com.fongmi.android.tv.ui.stremio.nuvio.components.SourceChipOverlay
import com.fongmi.android.tv.ui.stremio.nuvio.home.HomeScreenFocusState
import com.fongmi.android.tv.ui.stremio.nuvio.home.HomeUiState
import com.fongmi.android.tv.ui.stremio.nuvio.home.ModernCarouselRowBuildCache
import com.fongmi.android.tv.ui.stremio.nuvio.home.ModernHomeContent
import com.fongmi.android.tv.ui.stremio.nuvio.home.ModernHomePresentationInput
import com.fongmi.android.tv.ui.stremio.nuvio.model.CatalogRow
import com.fongmi.android.tv.ui.stremio.nuvio.model.catalogRowLegacyKey
import com.fongmi.android.tv.ui.stremio.nuvio.model.catalogRowStableKey
import com.fongmi.android.tv.ui.stremio.nuvio.model.ContentType
import com.fongmi.android.tv.ui.stremio.nuvio.util.isGenericTypeLabel
import com.fongmi.android.tv.ui.stremio.nuvio.model.HomeLayout
import com.fongmi.android.tv.ui.stremio.nuvio.model.MetaPreview
import com.fongmi.android.tv.ui.stremio.nuvio.model.PosterShape
import com.fongmi.android.tv.bean.History

/**
 * 首页冷启动会同时涌入 Hero 补齐、继续观看补齐、焦点预取等 TMDB 请求。
 * 每部片通常要 2 次网络往返，十几路并发会把电视的 CPU/网络打满，主线程被回调和
 * 重组淹没，骨架屏流光就会一卡一卡。统一限流到 3 路，首屏交给订阅源数据秒显。
 */
private val HomeEnrichSlots = Semaphore(3)

/**
 * 首页画报跟随焦点分类的可变数据源：由 Renderer 在焦点行变化/分页完成时更新，
 * Screen 把它作为画报的 mediaList / hasMore / onLoadMore 来源，实现「边播边翻页」。
 */
class CinematicRowFeed {
    var items by mutableStateOf<List<UnifiedMedia>>(emptyList())
    var hasMore by mutableStateOf(false)
    /** 当前行所属分类 id（仅分类行有翻页能力；Hero/热门推荐行为 null）。 */
    var categoryId by mutableStateOf<String?>(null)
    var loadMore: suspend () -> Boolean = { false }
}

/**
 * 把 WeRain 统一媒体模型转换成 Nuvio 原版首页数据模型。
 *
 * 类型不再一律写死 Movie：按订阅源分类推断「电影 / 剧集 / 综艺 / 动漫」，
 * 并把订阅源分类放在 genres 首位，Hero 元信息行即可显示正确类别。
 */
internal fun UnifiedMedia.toMetaPreview(): MetaPreview {
    val type = inferContentType(mediaLabel, genreText)
    val sourceGenres = genreText.split("，", ",", "/", "、").map { it.trim() }
        .filter { it.isNotEmpty() && !isGenericTypeLabel(it) }
    // 订阅源分类作为首个标签（「订阅推荐」是占位值，不展示）；TMDB 类型跟在后面并去重。
    // 过滤 Movie/Series/剧集 等大类占位词：它们不是真实类型且常与内容不符，
    // 过滤后首个标签即真实类型（剧情/科幻/动作…），无真实类型则不显示。
    val primaryLabel = mediaLabel.takeIf { it.isNotBlank() && it != "订阅推荐" && !isGenericTypeLabel(it) }
    val displayGenres = (listOfNotNull(primaryLabel) + sourceGenres)
        .distinctBy { it.lowercase() }
    return MetaPreview(
        id = id,
        type = type,
        name = title,
        poster = posterUrl ?: vodPic,
        posterShape = PosterShape.POSTER,
        background = backdropUrl,
        logo = logoUrl,
        description = overview.ifBlank { null },
        releaseInfo = year.ifBlank { null },
        imdbRating = rating.takeIf { it > 0f },
        doubanRating = doubanRating.takeIf { it > 0f },
        ageRating = ageRating,
        genres = displayGenres,
        subscriptionRemark = subscriptionRemark.takeIf { it.isNotBlank() }
    )
}

/** 依据订阅源分类推断内容类型，用于 Hero 与卡片的类别标签。 */
private fun inferContentType(mediaLabel: String, genreText: String): ContentType {
    val value = "$mediaLabel $genreText"
    return when {
        value.contains("综艺") || value.contains("真人秀") || value.contains("脱口秀") -> ContentType.SERIES
        value.contains("剧") || value.contains("动漫") || value.contains("动画") ||
            value.contains("卡通") || value.contains("番剧") -> ContentType.SERIES
        value.contains("电影") || value.contains("影片") -> ContentType.MOVIE
        else -> ContentType.MOVIE
    }
}

/** 继续观看卡片点击后找回 History 用的稳定键：contentId(vodId) + videoId(episodeUrl)。 */
private fun continueWatchingKey(h: History): String = "${h.vodId}||${h.episodeUrl.orEmpty()}"

/** 从历史备注（如「第1集」）粗判是否剧集；判不准按电影处理，不影响续播。 */
private fun isSeriesByRemarks(remarks: String?): Boolean =
    !remarks.isNullOrBlank() && Regex("第.{0,6}集|EP\\s*\\d+|S\\d+E\\d+", RegexOption.IGNORE_CASE).containsMatchIn(remarks)

/** TMDB 标题含中文字符才采用，纯英文片名回退订阅源，避免继续观看出现英文。 */
private fun containsChinese(value: String): Boolean = value.any { it in '\u4E00'..'\u9FFF' }

private const val CATEGORY_ADDON_ID = "wrain"
private const val CATEGORY_ADDON_NAME = "WrainTV"
private const val CATEGORY_BASE_URL = "wrain://local"
private const val CATEGORY_API_TYPE = "movie"

/** 首页渲染桥：以 Nuvio 原版 ModernHomeContent 渲染 WeRain 的订阅源+TMDB 数据。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun NuvioHomeRenderer(
    feed: UnifiedFeed?,
    sidebarExpanded: Boolean,
    onItemClick: (UnifiedMedia) -> Unit,
    onItemFocus: (UnifiedMedia) -> Unit = {},
    /** 焦点落到某张卡片时，把它所在的分类行抛给首页，画报据此跟随当前停留的分类。 */
    onFocusedRowItems: (List<UnifiedMedia>) -> Unit = {},
    /** 画报跟随当前分类并按需翻页的可变数据源（Renderer 负责在焦点/翻页时更新）。 */
    cinematicRowFeed: CinematicRowFeed = CinematicRowFeed(),
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia = { it },
    onEnrichState: (UnifiedMedia) -> MediaEnrichState = { MediaEnrichState.READY },
    /** 继续观看按片名补 TMDB 元数据（中文名/横版大图/logo/简介/评分等）。 */
    onEnrichHistory: suspend (String, Boolean) -> HistoryEnrichment? = { _, _ -> null },
    onResolveMedia: (UnifiedMedia) -> UnifiedMedia = { it },
    onLoadCategory: suspend (String, Int) -> CategoryPage = { _, _ -> CategoryPage(emptyList()) },
    onHeroImageReady: () -> Unit = {},
    onSiteChanged: () -> Unit = {},
    onPickerStateChange: (Boolean) -> Unit = {},
    /** 继续观看卡片点击：把该条 History 交回首页续播。 */
    onPlayHistory: (History) -> Unit = {},
    /** 每次回到首页自增，用于强制重读 History 刷新「继续观看」。 */
    continueWatchingRefreshKey: Int = 0,
    /** 从本地 History 续播（从头），入口为继续观看长按菜单。 */
    onPlayHistoryFromStart: (History) -> Unit = {},
    /** 外观开关：Hero 背景图全屏沉浸显示（铺满屏幕高度）。 */
    heroFullscreen: Boolean = false
) {
    val context = LocalContext.current
    val safeFeed = feed ?: UnifiedFeed.EMPTY

    // 站源 chip 焦点门控：常驻 armed=false，chip 完全退出焦点树，系统自动补焦永远轮不到它。
    // 只有内容区在最顶部按上移时（LocalArmSourceChip）才临时武装并把焦点交给 chip；
    // chip 失焦（onDisarmed）或切源后自动复位，恢复"退出焦点树"。
    val chipFocus = remember { FocusRequester() }
    var chipArmed by remember { mutableStateOf(false) }
    // 武装只置位；真正的 requestFocus 放到 armed 变 true 之后的 LaunchedEffect 里，
    // 等 canFocus/focusable 随重组生效后再请求，否则同一帧内 focusable(false) 尚未撤掉会被拒绝。
    val armSourceChip = { chipArmed = true }
    LaunchedEffect(chipArmed) {
        if (chipArmed) runCatching { chipFocus.requestFocus() }
    }

    // 分类懒加载缓存的稳定标识：只跟「当前源」有关，绝不能把 categories 列表纳入 key。
    // 同源 refresh（每次回到首页 ON_RESUME）都会 new 一个 feed 对象，且订阅源返回的
    // 分类顺序/数量常有波动；一旦 categories 参与 key，categoryItems 等缓存就被整体
    // 清空、退回骨架，表现为「分类数据突然消失」。切源后 siteKey 变化 → 缓存重建，符合预期。
    val feedCacheKey = remember(safeFeed.siteKey) { safeFeed.siteKey }

    val heroItems = remember(safeFeed) { safeFeed.heroCandidates.map { it.toMetaPreview() } }

    // 分类行懒加载状态（key = 分类 tid）。null 表示尚未加载，用 Nuvio 原生占位骨架行展示。
    val categoryItems = remember(feedCacheKey) { mutableStateMapOf<String, List<UnifiedMedia>>() }
    val categoryPage = remember(feedCacheKey) { mutableStateMapOf<String, Int>() }
    val categoryHasMore = remember(feedCacheKey) { mutableStateMapOf<String, Boolean>() }
    val loadingCategories = remember(feedCacheKey) { mutableStateMapOf<String, Boolean>() }

    // 订阅源首页主片单行，标题固定「热门推荐」。
    val baseCatalogRows = remember(safeFeed) {
        safeFeed.rows.mapIndexed { index, row ->
            CatalogRow(
                addonId = CATEGORY_ADDON_ID,
                addonName = CATEGORY_ADDON_NAME,
                addonBaseUrl = CATEGORY_BASE_URL,
                catalogId = "home_$index",
                catalogName = row.title,
                type = ContentType.MOVIE,
                items = row.items.map { it.toMetaPreview() },
                hasMore = false
            )
        }
    }

    // 已加载分类 -> 真实 CatalogRow；未加载分类 -> PlaceholderCatalog（Nuvio 骨架行）。
    val categoryRows = safeFeed.categories.map { category ->
        val items = categoryItems[category.id]
        if (items == null) {
            HomeRow.PlaceholderCatalog(
                catalogKey = "wrain_${category.id}",
                stableCatalogKey = catalogRowStableKey(
                    CATEGORY_ADDON_ID, CATEGORY_BASE_URL, CATEGORY_API_TYPE, category.id
                ),
                addonId = CATEGORY_ADDON_ID,
                addonName = CATEGORY_ADDON_NAME,
                addonBaseUrl = CATEGORY_BASE_URL,
                catalogId = category.id,
                catalogName = category.name,
                apiType = CATEGORY_API_TYPE,
                displayTitle = category.name
            )
        } else {
            HomeRow.Catalog(
                CatalogRow(
                    addonId = CATEGORY_ADDON_ID,
                    addonName = CATEGORY_ADDON_NAME,
                    addonBaseUrl = CATEGORY_BASE_URL,
                    catalogId = category.id,
                    catalogName = category.name,
                    type = ContentType.MOVIE,
                    items = items.map { it.toMetaPreview() },
                    hasMore = categoryHasMore[category.id] == true
                )
            )
        }
    }

    val homeRows = baseCatalogRows.map { HomeRow.Catalog(it) } + categoryRows
    val allCatalogRows = baseCatalogRows + categoryRows.mapNotNull { (it as? HomeRow.Catalog)?.row }

    val uiState = remember(heroItems, homeRows, heroFullscreen) {
        HomeUiState(
            isLoading = false,
            layoutPreferencesReady = true,
            homeLayout = HomeLayout.MODERN,
            heroItems = heroItems,
            heroSectionEnabled = heroItems.isNotEmpty(),
            catalogRows = allCatalogRows,
            homeRows = homeRows,
            // 外观开关：Hero 背景图全屏沉浸显示（铺满屏幕高度）。
            modernHeroFullScreenBackdropEnabled = heroFullscreen,
            // 打开 Nuvio 原生「补齐中隐藏」机制：未补/补齐中先隐藏 Hero 文字，
            // 避免先显示订阅源信息、TMDB 返回后再跳成另一套。补不齐时由 failedEnrichmentIds 放行源信息。
            heroEnrichmentEnabled = true,
            // 订阅源行标题本来就是中文，去掉 Nuvio 的「 - Movie」后缀。
            catalogTypeSuffixEnabled = false
        )
    }

    val focusState = remember { HomeScreenFocusState() }
    val enrichingItemId = remember { mutableStateOf<String?>(null) }
    // 补齐三态按源稳定：同源 refresh 不重建，避免已补信息丢失后重新请求导致跳变；
    // 切源时 feedCacheKey 变化 → 自动清空，符合预期。
    val enrichedPreviews = remember(feedCacheKey) { mutableStateOf(emptyMap<String, MetaPreview>()) }
    val failedEnrichmentIds = remember(feedCacheKey) { mutableStateOf(emptySet<String>()) }
    val pendingEnrichIds = remember(feedCacheKey) { mutableSetOf<String>() }

    // 所有可点击媒体（含懒加载分类片单）建立索引，供点击/焦点/TMDB 补全使用。
    val allItems = safeFeed.allItems() + categoryItems.values.flatten()
    val mediaById = remember(allItems) { allItems.associateBy { it.id } }
    val rowItemsById = remember(allItems) {
        buildMap<String, List<UnifiedMedia>> {
            safeFeed.heroCandidates.let { putAll(it.associateBy({ media -> media.id }, { _ -> it })) }
            safeFeed.rows.forEach { row -> row.items.forEach { put(it.id, row.items) } }
            categoryItems.values.forEach { row -> row.forEach { put(it.id, row) } }
        }
    }
    val scope = rememberCoroutineScope()
    val currentOnEnrich by rememberUpdatedState(onEnrich)
    val currentOnEnrichState by rememberUpdatedState(onEnrichState)
    val currentOnResolveMedia by rememberUpdatedState(onResolveMedia)
    val currentOnLoadCategory by rememberUpdatedState(onLoadCategory)
    val categoryByLegacyKey = remember(safeFeed) {
        safeFeed.categories.associateBy {
            catalogRowLegacyKey(CATEGORY_ADDON_ID, CATEGORY_API_TYPE, it.id)
        }
    }

    // Nuvio 占位行滚到附近时回调：按需拉取该分类第一屏（仓库内已合并多页直到填满）。
    fun requestCategoryFirstPage(categoryId: String) {
        if (categoryItems.containsKey(categoryId) || loadingCategories[categoryId] == true) return
        loadingCategories[categoryId] = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { currentOnLoadCategory(categoryId, 1) }.getOrDefault(CategoryPage(emptyList()))
            }
            categoryItems[categoryId] = loaded.items
            // 仓库首屏可能已合并多页，用 nextPage 作为下一段起点。
            categoryPage[categoryId] = loaded.nextPage
            categoryHasMore[categoryId] = loaded.hasMore
            loadingCategories[categoryId] = false
        }
    }

    // 首屏预加载前两个分类：默认不能只有 Hero/热门推荐，至少让前两个分类有真实数据，
    // 避免首页顶部除热门推荐外全是骨架。其余分类仍保持滚动到附近再按需加载。
    LaunchedEffect(feedCacheKey) {
        // 首个分类立即加载，第二个错峰 250ms：骨架动画先跑顺，也避免两个分类各自连拉多页同时抢网。
        safeFeed.categories.take(2).forEachIndexed { index, category ->
            if (index > 0) delay(250)
            requestCategoryFirstPage(category.id)
        }
    }

    // 加载某分类下一页（滚动到底部与画报轮播共用）：只追加、不重建，返回是否真的追加了新条目。
    // loadingCategories 兼作防重入，避免滚动与画报同时触发重复请求。
    suspend fun loadCategoryPage(categoryId: String): Boolean {
        if (loadingCategories[categoryId] == true || categoryHasMore[categoryId] != true) return false
        val targetPage = categoryPage[categoryId] ?: 2
        loadingCategories[categoryId] = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching { currentOnLoadCategory(categoryId, targetPage) }.getOrDefault(CategoryPage(emptyList()))
        }
        var appended = false
        if (loaded.items.isNotEmpty()) {
            val existing = categoryItems[categoryId].orEmpty()
            val merged = (existing + loaded.items).distinctBy { it.id }
            appended = merged.size > existing.size
            categoryItems[categoryId] = merged
            categoryPage[categoryId] = loaded.nextPage
            categoryHasMore[categoryId] = loaded.hasMore
            // 画报正跟随该分类时同步数据源，让轮播续播新增条目。
            if (cinematicRowFeed.categoryId == categoryId) {
                cinematicRowFeed.items = merged
                cinematicRowFeed.hasMore = loaded.hasMore
            }
        } else {
            categoryHasMore[categoryId] = false
            if (cinematicRowFeed.categoryId == categoryId) cinematicRowFeed.hasMore = false
        }
        loadingCategories[categoryId] = false
        return appended
    }

    // 行内滑到末尾时加载下一页（滚动触发，fire-and-forget）。
    fun requestCategoryNextPage(categoryId: String) {
        scope.launch { loadCategoryPage(categoryId) }
    }

    // 焦点到达（或滚动进入）卡片时按需补 TMDB 元数据，并顺带预取后面两张，避免翻页时空白。
    fun requestLazyEnrich(target: UnifiedMedia, includeNext: Boolean = false) {
        val targets = ArrayList<UnifiedMedia>()
        targets.add(target)
        if (includeNext) {
            rowItemsById[target.id]?.let { row ->
                val index = row.indexOfFirst { it.id == target.id }
                // Pre-enrich the next 3 items so auto-carousel / focus moves find TMDB metadata
                // already resolved — avoids showing the addon vertical poster first and then
                // jumping to the real backdrop. pendingEnrichIds de-dupes repeated calls.
                if (index >= 0) targets.addAll(row.drop(index + 1).take(3))
            }
        }
        targets.distinctBy { it.id }.forEach { media ->
            if (media.id in pendingEnrichIds || enrichedPreviews.value.containsKey(media.id) || media.id in failedEnrichmentIds.value) {
                return@forEach
            }
            // 已由仓库补齐（READY）的直接同步到本页预览；补不齐（FALLBACK）/补齐中（PENDING）不写 enrichedPreviews。
            if (currentOnEnrichState(media) == MediaEnrichState.READY) {
                val resolved = currentOnResolveMedia(media)
                if (resolved !== media) {
                    enrichedPreviews.value = enrichedPreviews.value + (media.id to resolved.toMetaPreview())
                }
                return@forEach
            }
            pendingEnrichIds.add(media.id)
            scope.launch(Dispatchers.Main) {
                val result = withContext(Dispatchers.IO) {
                    HomeEnrichSlots.withPermit { runCatching { currentOnEnrich(media) } }
                }
                result.onSuccess { enriched ->
                    if (enriched !== media) {
                        // 补齐成功：写 TMDB 预览，Hero 显示 TMDB 信息。
                        enrichedPreviews.value = enrichedPreviews.value + (media.id to enriched.toMetaPreview())
                    } else {
                        // 补不齐：显式记失败，Hero 放行显示订阅源信息，不再一直 pending。
                        failedEnrichmentIds.value = failedEnrichmentIds.value + media.id
                    }
                }.onFailure {
                    failedEnrichmentIds.value = failedEnrichmentIds.value + media.id
                }
            }
        }
    }

    // 后台增量 enrich：TMDB 是逐部请求（N+1），首屏不再批量补 24 部——
    // 只补 Hero 当前显示的第一部（画报首张复用它，零额外请求）；其余随卡片焦点/轮播
    // 由 requestLazyEnrich 按需补，避免冷启动几十次网络请求。
    LaunchedEffect(feedCacheKey) {
        // Pre-enrich the first 3 Hero candidates up front: the 1st is displayed immediately,
        // the next 2 are the likely auto-carousel targets. Resolving their TMDB backdrop early
        // means by the time the user reaches them the real big image is already in enrichedPreviews.
        val targets = safeFeed.heroCandidates.take(3)
        targets.forEach { pendingEnrichIds.add(it.id) }
        withContext(Dispatchers.IO) {
            targets.map { media ->
                async {
                    HomeEnrichSlots.withPermit { media to runCatching { currentOnEnrich(media) }.getOrNull() }
                }
            }.awaitAll()
        }.forEach { (original, enriched) ->
            if (enriched != null && enriched !== original) {
                // 补齐成功：Hero 从「隐藏」切到 TMDB 信息。
                enrichedPreviews.value = enrichedPreviews.value + (original.id to enriched.toMetaPreview())
            } else {
                // 补不齐：放行源信息，避免 Hero 文字永久隐藏。
                failedEnrichmentIds.value = failedEnrichmentIds.value + original.id
            }
        }
    }

    // Hero 自动轮播到某一项时也要补齐：卡片焦点回调不会覆盖 Hero 轮播切换，
    // 若不主动补，未补项会一直停在 pending 而隐藏文字。这里跟随桥接的当前 id 按需补齐（含后两张预取）。
    val heroBridge = LocalHeroCinematicBridge.current
    LaunchedEffect(Unit) {
        snapshotFlow { heroBridge.heroMediaId }
            .distinctUntilChanged()
            .collect { id ->
                if (id == null) return@collect
                mediaById[id]?.let { requestLazyEnrich(it, includeNext = true) }
            }
    }

    // 继续观看：从本地 History 构建 Nuvio 原生 ContinueWatchingItem。
    // 每次回到首页 ON_RESUME 会 new 一个 feed，feedCacheKey 不变但这里用 homeRows 之外的
    // 独立刷新计数触发重建——playback 后返回首页要读到最新进度。
    // 用 remember（非 produceState）是因为 History.get() 是轻量同步查询；筛选未看完
    // （position>0 且 <duration*0.95，与详情页「继续播放」同判据），最多 12 条按时间倒序。
    //
    // 展示信息（中文名/横版大图/logo/简介/评分）走 TMDB 异步补齐：先同步出卡片秒显订阅源
    // 信息，后台按片名补齐后写 historyEnriched 触发重组——只覆盖展示字段，播放键不动。
    val currentOnEnrichHistory by rememberUpdatedState(onEnrichHistory)
    // 用不可变 map state：每次补齐生成新 map 实例，作为 remember key 才能触发继续观看重建。
    var historyEnriched by remember(feedCacheKey) { mutableStateOf(emptyMap<String, HistoryEnrichment>()) }
    // 删除继续观看条目后自增，触发 History.get() 重读；与进首页刷新计数独立。
    var cwDeleteTick by remember { mutableStateOf(0) }
    val continueWatchingBase = remember(feed, homeRows, continueWatchingRefreshKey, cwDeleteTick) {
        val histories = runCatching { History.get().orEmpty() }.getOrDefault(emptyList())
            .filter { it.position > 0 && it.duration > 0 && it.position < it.duration * 0.95 }
            .sortedByDescending { it.createTime }
            .take(12)
        // contentId 可能重复（同一影片多条历史），用 videoId+contentId 组合键兜底。
        histories to histories.associateBy { continueWatchingKey(it) }
    }
    // 后台按片名补 TMDB：History 的 vodName 常带年份/季集后缀，交给 Repository 的 resolve 清洗。
    LaunchedEffect(continueWatchingBase, feedCacheKey) {
        val (histories, _) = continueWatchingBase
        // 继续观看只影响展示字段，晚一点补齐不影响使用；让首屏骨架动画先跑顺。
        delay(400)
        val results = withContext(Dispatchers.IO) {
            histories.map { h ->
                async {
                    HomeEnrichSlots.withPermit {
                        val isSeries = isSeriesByRemarks(h.vodRemarks)
                        continueWatchingKey(h) to runCatching {
                            currentOnEnrichHistory(h.vodName.orEmpty(), isSeries)
                        }.getOrNull()
                    }
                }
            }.awaitAll()
        }
        val enriched = results.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
        if (enriched.isNotEmpty()) historyEnriched = historyEnriched + enriched
    }
    val continueWatching = remember(continueWatchingBase, historyEnriched) {
        val (histories, byKey) = continueWatchingBase
        val items = histories.map { h ->
            val key = continueWatchingKey(h)
            val e = historyEnriched[key]
            // 中文标题：TMDB 返回含中文才用，否则回退订阅源片名，避免继续观看出现英文。
            val tmdbTitle = e?.title?.takeIf { containsChinese(it) }
            val isSeries = isSeriesByRemarks(h.vodRemarks)
            // 封面：优先 TMDB 横版大图（w1280 大海报），无大图回退订阅源 pic；竖图仅作 poster 兜底。
            val bigBackdrop = e?.backdrop?.takeIf { it.isNotBlank() } ?: h.vodPic
            val progress = WatchProgress(
                contentId = h.vodId,
                contentType = if (isSeries) "series" else "movie",
                name = tmdbTitle ?: h.vodName.orEmpty(),
                poster = e?.poster?.takeIf { it.isNotBlank() } ?: h.vodPic,
                backdrop = bigBackdrop,
                logo = e?.logo,
                videoId = h.episodeUrl.orEmpty(),
                season = null,
                episode = null,
                episodeTitle = h.vodRemarks,
                position = h.position,
                duration = h.duration,
                lastWatched = h.createTime,
                source = WatchProgress.SOURCE_LOCAL,
                siteName = h.getSiteName()
            )
            ContinueWatchingItem.InProgress(
                progress = progress,
                episodeDescription = e?.overview,
                genres = e?.genres.orEmpty(),
                releaseInfo = e?.year,
                episodeImdbRating = e?.rating
            )
        }
        Pair(items, byKey)
    }

    val presentation = produceState(
        initialValue = com.fongmi.android.tv.ui.stremio.nuvio.home.ModernHomePresentationState(),
        heroItems, homeRows, continueWatching
    ) {
        //  presentations 构建放到 IO，避免主线程阻塞导致首帧/splash 迟迟不退出。
        value = withContext(Dispatchers.IO) {
            val cache = ModernCarouselRowBuildCache()
            buildModernHomePresentation(
                input = ModernHomePresentationInput(
                    homeRows = uiState.homeRows,
                    catalogRows = uiState.catalogRows,
                    continueWatchingItems = continueWatching.first,
                    upcomingItems = emptyList(),
                    useLandscapePosters = uiState.modernLandscapePostersEnabled,
                    showCatalogTypeSuffix = uiState.catalogTypeSuffixEnabled,
                    showFullReleaseDate = uiState.showFullReleaseDate,
                    showImdbRatings = uiState.homeImdbRatingsVisibility.showRatings,
                    localeTag = ""
                ),
                cache = cache,
                context = context
            )
        }
    }

    CompositionLocalProvider(
        LocalSidebarExpanded provides sidebarExpanded,
        LocalArmSourceChip provides armSourceChip
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 切源时以 siteKey 为 key 强制重建整棵 Hero/列表子树：
            // ModernHomeContent 内部 stableHeroRef / slotController / backdropBlend / 焦点状态
            // 都是 remember 状态，同源 refresh 不重组（正确），但换站后若沿用旧 remember 会
            // 残留上一个站的大图/海报（切源 Hero 缓存）。key 变化确保新站从干净状态起。
            key(feedCacheKey) {
            ModernHomeContent(
                uiState = uiState,
                modernPresentation = presentation.value,
                focusState = focusState,
                enrichingItemId = enrichingItemId,
                enrichedPreviews = enrichedPreviews,
                failedEnrichmentIds = failedEnrichmentIds,
                onNavigateToDetail = { id, _, _ ->
                    mediaById[id]?.let(onItemClick)
                },
                onContinueWatchingClick = { item ->
                    // item 由本地 History 构建：contentId=vodId、videoId=episodeUrl，据此找回原 History 续播。
                    if (item is ContinueWatchingItem.InProgress) {
                        val key = "${item.progress.contentId}||${item.progress.videoId}"
                        continueWatching.second[key]?.let(onPlayHistory)
                    }
                },
                onContinueWatchingStartFromBeginning = { item ->
                    if (item is ContinueWatchingItem.InProgress) {
                        val key = "${item.progress.contentId}||${item.progress.videoId}"
                        continueWatching.second[key]?.let(onPlayHistoryFromStart)
                    }
                },
                onContinueWatchingPlayManually = { item ->
                    if (item is ContinueWatchingItem.InProgress) {
                        val key = "${item.progress.contentId}||${item.progress.videoId}"
                        continueWatching.second[key]?.let(onPlayHistory)
                    }
                },
                showContinueWatchingManualPlayOption = true,
                onRequestTrailerPreview = { _, _, _, _ -> },
                onLoadMoreCatalog = { catalogId, _, _ -> requestCategoryNextPage(catalogId) },
                onRemoveContinueWatching = { contentId, _, _, _ ->
                    // 按 vodId（contentId）找到对应 History 删除；同一影片多条历史时删最近一条。
                    val target = continueWatching.second.values
                        .filter { it.vodId == contentId }
                        .maxByOrNull { it.createTime }
                    if (target != null) {
                        runCatching { target.delete() }
                        cwDeleteTick++
                    }
                },
                onSaveFocusState = { _, _, _, _, _, _, _, _ -> },
                onRequestLazyCatalogLoad = { legacyKey ->
                    categoryByLegacyKey[legacyKey]?.let { requestCategoryFirstPage(it.id) }
                },
                onHeroImageReady = onHeroImageReady,
                onItemFocus = { meta ->
                    mediaById[meta.id]?.let { media ->
                        requestLazyEnrich(media, includeNext = true)
                        // 画报源跟随焦点所在分类：Hero 项对应 heroCandidates，卡片对应其所在行。
                        rowItemsById[media.id]?.let { row ->
                            onFocusedRowItems(row)
                            // 只有懒加载分类行有下一页能力；Hero / 热门推荐行没有翻页。
                            val categoryId = safeFeed.categories.firstOrNull { cat ->
                                categoryItems[cat.id]?.any { it.id == media.id } == true
                            }?.id
                            cinematicRowFeed.items = row
                            cinematicRowFeed.categoryId = categoryId
                            cinematicRowFeed.hasMore = categoryId != null && categoryHasMore[categoryId] == true
                            cinematicRowFeed.loadMore = if (categoryId != null) {
                                { loadCategoryPage(categoryId) }
                            } else {
                                { false }
                            }
                        }
                        onItemFocus(media)
                    }
                }
            )
            } // key(feedCacheKey) —— 切源重建 Hero/列表子树
            // 左上角站源入口：常驻退出焦点树，只有内容区顶部按上移才武装聚焦，OK 弹自绘选源弹窗。
            SourceChipOverlay(
                siteKey = safeFeed.siteKey,
                onSiteChanged = onSiteChanged,
                onPickerStateChange = onPickerStateChange,
                armed = chipArmed,
                armFocusRequester = chipFocus,
                onDisarmed = { chipArmed = false }
            )
        }
    }
}

private fun UnifiedFeed.allItems(): List<UnifiedMedia> =
    heroCandidates + rows.flatMap { it.items }
