package com.fongmi.android.tv.ui.stremio.nuvio.detail

import android.content.Context
import android.util.Log
import com.fongmi.android.tv.api.SiteApi
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Episode
import com.fongmi.android.tv.bean.Flag
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.impl.Callback
import com.fongmi.android.tv.ui.stremio.TmdbRepository
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.NO_SOURCE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Nuvio 详情页的数据仓库：只负责「订阅源详情」这一段。
 *
 * 视觉元数据（海报/logo/背景/TMDB 评分等）由调用方传入的 [UnifiedMedia] 提供，
 * 与首页同源，切源/补齐状态不会被这里破坏。分集与简介来自订阅源 detailContent，
 * 与播放器 VideoActivity 用的是同一个 SiteApi 接口，行为保持一致。
 */
class NuvioDetailRepository(private val context: Context) {

    companion object {
        private const val TAG = "NuvioDetail"
        /** 自动匹配的最大并发站数：太高会打满 OkHttp 连接池，反而拖慢首个返回。 */
        private const val MAX_CONCURRENT = 4
        /** 自动匹配整体硬超时：主流程最多等这么久，命中即提前返回。 */
        private const val MATCH_TIMEOUT_MS = 8_000L
        /** 自带站详情超时（首页同源，通常秒回；给足但不无限）。 */
        private const val DETAIL_PRIMARY_TIMEOUT_MS = 8_000L
        /** 自动匹配时单站搜索/候选详情超时：借鉴 CatTV fallback 6s，快速试错换下一个。 */
        private const val SEARCH_TIMEOUT_MS = 5_000L
        private const val DETAIL_FALLBACK_TIMEOUT_MS = 5_000L
    /** 空线路重试一次的间隔（借鉴 CatTV retryDetailOnce 700ms）。 */
    private const val RETRY_DELAY_MS = 700L
    /** Cached-pool 语义（SynchronousQueue）但设硬上限，避免快速切源时无限造线程。 */
    private const val MAX_BULK_IO_THREADS = 16
}

private val tmdbRepository = TmdbRepository()
private val configReady = AtomicBoolean(false)

    /**
     * [借鉴 CatTV BoundedCall] 同步阻塞 HTTP 的「真超时」。
     * SiteApi.searchContent/detailContent 底层是 OkHttp 同步 execute()，协程的 withTimeout
     * 只能取消协程、中断不了阻塞线程；这里把请求丢到独立线程，future.get 到点后
     * future.cancel(true) 真正中断底层线程，超时立刻释放并发槽，慢站再也不会长期占坑。
     */
    private val boundedExecutor: ExecutorService = ThreadPoolExecutor(
        0, MAX_BULK_IO_THREADS, 60L, TimeUnit.SECONDS,
        SynchronousQueue(),
        { r -> Thread(r, "nuvio-bounded-io").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )

    private fun <T> boundedCall(tag: String, timeoutMs: Long, block: () -> T): T? {
        // SynchronousQueue + AbortPolicy: if a burst exceeds the cap, fail fast and let the caller
        // fall back instead of unbounded thread creation or silently blocking the IO dispatcher.
        val future: Future<T> = try {
            boundedExecutor.submit(Callable { block() })
        } catch (e: RejectedExecutionException) {
            Log.d(TAG, "$tag rejected (io pool saturated)")
            return null
        }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            Log.d(TAG, "$tag timeout(${timeoutMs}ms)")
            null
        } catch (e: Exception) {
            future.cancel(true)
            Log.d(TAG, "$tag err=${e.message}")
            null
        }
    }

    /**
     * 会话级坏源记录（对齐 FongMi/TV 的 failedIds / mBroken）：
     * - [brokenSites]：搜索能命中片名、但 detail 返回空线路的站——典型空壳站，本次会话不再尝试；
     * - [brokenVodIds]：以 site::vodId 为单位的坏条目，切源/再搜索时跳过。
     * 页面生命周期内复用同一个 Repository 实例，故黑名单在详情页会话内持续生效，
     * 反复命中空壳站的问题只发生一次，这是「命中快但详情全空、耗到超时」的直接解药。
     */
    private val brokenSites = ConcurrentHashMap.newKeySet<String>()
    private val brokenVodIds = ConcurrentHashMap.newKeySet<String>()

    /** 确保订阅源配置已加载；首页进入时通常已 ready，这里兜底。 */
    private suspend fun ensureVodConfig(): String? {
        if (configReady.get() || VodConfig.get().sites.isNotEmpty()) {
            configReady.set(true)
            return null
        }
        // 默认不内置源：只加载用户在「设置 → 数据源」里配置的地址（数据库 type=0）。
        val config = VodConfig.get().getConfig()
        if (config.url.isNullOrBlank()) return NO_SOURCE

        return suspendCancellableCoroutine { cont ->
            try {
                VodConfig.load(config, object : Callback() {
                    override fun success() {
                        configReady.set(true)
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun error(msg: String) {
                        if (cont.isActive) cont.resume(msg)
                    }
                })
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(e.message ?: "配置加载失败")
            }
        }
    }

    /**
     * 加载详情页数据：线路与集数来自订阅源 detailContent，与原详情页（FongMi DetailActivity）一致。
     *
     * 流程：
     * 1. 先用条目自带的 siteKey/vodId 取详情（首页同源、切源后都走这条，最快）；
     * 2. 自带站拿不到真实线路（如豆瓣片单站 detailContent 返回空）时，按片名在所有
     *    searchable 影视站自动匹配首个能返回线路+集的站，作为默认播放数据源；
     * 3. 匹配成功后把命中的 siteKey/vodId 回写进 media —— 播放、站名、收藏都以真实站为准。
     *
     * 失败时仍带 media 渲染 Hero（Nuvio「能显示多少显示多少」），线路区由 UI 显示空态。
     */
    /**
     * 只加载「线路与集」这一段，不碰 TMDB。
     *
     * 关键（性能根因）：演员走 TMDB 两次同步 HTTP，远慢于订阅源详情。旧实现把两者绑在一个
     * load() 里、最后 await credits 才返回，导致线路明明秒级拿到、页面却要干等 TMDB 才刷新，
     * 表现为「卡住」。现在拆成 load()（线路，快）+ loadCredits()（演员，慢）两个独立入口，
     * 由调用方分别刷新，线路一到就立即可见。
     */
    suspend fun load(media: UnifiedMedia): NuvioDetailData = withContext(Dispatchers.IO) {
        val configError = ensureVodConfig()
        if (configError != null) {
            return@withContext NuvioDetailData(media = media, error = configError)
        }

        var effectiveMedia = media
        // [借鉴 CatTV isUnloadableTarget] msearch: 片单站 / 空 id 本身没有播放线路，
        // 直接跳过 detailContent（省一次必然空返回的 HTTP），交给下面的按片名换源。
        val unloadable = media.vodId.isNullOrBlank() || media.vodId.startsWith("msearch:")
        var detail: SubscriptionDetail? = null
        if (!unloadable) {
            detail = fetchDetail(media.siteKey, media.vodId, DETAIL_PRIMARY_TIMEOUT_MS)
            // [借鉴 CatTV retryDetailOnce] 自带站拿到空线路/空详情时，延迟重试一次，
            // 兼容 spider 偶发返回空；仍无线路再走自动匹配。
            if (detail == null || detail.flags.none { it.episodes.isNotEmpty() }) {
                Log.d(TAG, "primary empty ${media.siteKey} retry once")
                delay(RETRY_DELAY_MS)
                detail = fetchDetail(media.siteKey, media.vodId, DETAIL_PRIMARY_TIMEOUT_MS)
            }
        }

        // 自带站仍无真实线路 → 按片名自动匹配可用影视站（先到先得）。
        if (detail == null || detail.flags.none { it.episodes.isNotEmpty() }) {
            val matched = matchSiteByTitle(media)
            if (matched != null) {
                effectiveMedia = matched.first
                detail = matched.second
            }
        }

        // detailLoaded 必须置 true：无论匹配成功还是失败，线路这一段的加载都已结束，
        // 否则「加载完但没有线路」会被 isLoading 误判为仍在加载，永久停在转圈态。
        NuvioDetailData(media = effectiveMedia, detail = detail, detailLoaded = true)
    }

    /** 单独加载 TMDB 演职员：与线路解耦，慢也不阻塞线路渲染。失败返回 null。 */
    suspend fun loadCredits(media: UnifiedMedia) = withContext(Dispatchers.IO) {
        runCatching {
            tmdbRepository.credits(
                title = media.searchTitle.ifBlank { media.title },
                typeHint = media.mediaLabel,
                targetYear = media.year.take(4).toIntOrNull()
            )
        }.getOrNull()
    }

    /**
     * 详情页自补 TMDB 视觉元数据：大海报(backdrop)/logo/评分/年份/简介/类型/时长。
     *
     * 详情页原本 100% 依赖首页 resolved(media) 传来的补齐结果，而首页 enrich 是后台懒加载
     * （只有 Hero 首图 + 焦点扫到的条目才补）。用户在补齐完成前点进去，media 就是未补齐的
     * 订阅源原始数据 → 没有 backdrop/TMDB 信息，表现「有时候加载不出」。这里让详情页自己也
     * 异步补一次（复用 TmdbRepository 自带缓存，命中缓存时几乎零成本），成功即返回带视觉
     * 字段的新对象，失败原样返回，绝不影响播放字段。
     */
    suspend fun enrichVisual(media: UnifiedMedia): UnifiedMedia = withContext(Dispatchers.IO) {
        if (media.source == com.fongmi.android.tv.ui.stremio.MediaSource.TMDB) return@withContext media
        // 首页已补齐时会把 backdropUrl 带过来；订阅源原始条目没有 backdrop，据此跳过重复网络请求。
        if (!media.backdropUrl.isNullOrBlank()) return@withContext media
        val tmdb = runCatching {
            tmdbRepository.resolve(media.searchTitle.ifBlank { media.title }, media.mediaLabel, media.year)
        }.getOrNull() ?: return@withContext media
        // TMDB 只补到竖版海报（无横版 backdrop）时，海报保留订阅源原图，不用 TMDB 小图覆盖。
        // 与首页 enrich 保持一致：详情页无大图降级时统一用源图。
        val hasTmdbBackdrop = !tmdb.backdropPath.isNullOrBlank()
        val sourceArt = media.posterUrl?.takeIf { it.isNotBlank() }
            ?: media.vodPic?.takeIf { it.isNotBlank() }
        val tmdbPoster = TmdbRepository.imageUrl(tmdb.posterPath, "w500")
        media.copy(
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
    }

    /** 用 siteKey + vodId 取详情并映射；缺字段或接口失败/超时返回 null。真超时由 boundedCall 保证。 */
    private fun fetchDetail(key: String?, id: String?, timeoutMs: Long = DETAIL_FALLBACK_TIMEOUT_MS): SubscriptionDetail? {
        if (key.isNullOrBlank() || id.isNullOrBlank()) return null
        return boundedCall("detail $key", timeoutMs) {
            SiteApi.detailContent(key, id).list.firstOrNull()?.toSubscriptionDetail()
        }
    }

    /**
     * 按片名在可搜索的影视站里自动匹配，取首个能返回真实线路+集的站。
     * 返回 (回写站点信息后的 media, 详情)；都不行返回 null。
     *
     * 真机踩坑与对策（logcat 实测）：
     * - SiteApi.searchContent/detailContent 都是同步阻塞 HTTP，OkHttp 全局连接池共享。
     *   一次性 async 几十个站会打满连接池；对策：只开 MAX_CONCURRENT 个滚动并发槽。
     * - [借鉴 CatTV BoundedCall] withTimeout 中断不了同步 HTTP，慢站会长期占坑；
     *   对策：搜索和详情都走 boundedCall 真超时（超时 cancel(true) 中断底层线程）。
     * - won 标志（AtomicInteger）保证先到先得：赢家写入后其余槽立即停手，不再发第二次 detail。
     * - 整体 MATCH_TIMEOUT_MS 硬超时兜底，绝不让慢站卡住页面。
     * - mBroken 黑名单：空壳站（搜索命中但 detail 空线路）本次会话永久跳过。
     */
    private suspend fun matchSiteByTitle(media: UnifiedMedia): Pair<UnifiedMedia, SubscriptionDetail>? =
        withContext(Dispatchers.IO) {
            val keyword = media.searchTitle.ifBlank { media.title }
            if (keyword.isBlank()) return@withContext null

            // 对齐原详情页 isPass()：只搜「可换源 + 可搜索 + 非当前站」，并排除本会话坏站。
            val currentKey = media.siteKey
            val sites = runCatching {
                VodConfig.get().sites.filter { site ->
                    site.isSearchable && site.isChangeable && site.key != currentKey && site.key !in brokenSites
                }
            }.getOrDefault(emptyList())
            if (sites.isEmpty()) return@withContext null

            val t0 = System.currentTimeMillis()
            Log.d(TAG, "match start keyword=$keyword sites=${sites.size}")
            val result = Channel<Pair<UnifiedMedia, SubscriptionDetail>>(Channel.CONFLATED)
            val next = AtomicInteger(0)
            val won = AtomicInteger(0)
            val jobs = (0 until MAX_CONCURRENT).map { slot ->
                async {
                    while (won.get() == 0) {
                        val index = next.getAndIncrement()
                        if (index >= sites.size) break
                        val site = sites[index]
                        val st = System.currentTimeMillis()
                        runCatching {
                            // 真超时搜索（中断底层线程），跳过本会话坏条目。
                            val vod = boundedCall("search ${site.key}", SEARCH_TIMEOUT_MS) {
                                SiteApi.searchContent(site, keyword, true, "1").list
                                    .firstOrNull { v -> titleMatches(v.name, keyword) && badKey(site.key, v.id) !in brokenVodIds }
                            }
                            Log.d(TAG, "match slot=$slot ${site.name} search=${System.currentTimeMillis() - st}ms hit=${vod != null}")
                            if (vod == null || won.get() != 0) return@runCatching
                            // 真超时详情验证；空线路站记入坏源黑名单并跳过（mBroken 核心）。
                            val detail = fetchDetail(site.key, vod.id, DETAIL_FALLBACK_TIMEOUT_MS)
                            if (detail == null || detail.flags.none { it.episodes.isNotEmpty() }) {
                                brokenSites.add(site.key)
                                brokenVodIds.add(badKey(site.key, vod.id))
                                Log.d(TAG, "match BROKEN ${site.name} id=${vod.id} cost=${System.currentTimeMillis() - t0}ms")
                                return@runCatching
                            }
                            // 只有第一个成功写入的站生效，其余并发槽立即停手。
                            if (won.compareAndSet(0, 1)) {
                                Log.d(TAG, "match WIN ${site.name} cost=${System.currentTimeMillis() - t0}ms")
                                val switched = media.copy(
                                    siteKey = site.key,
                                    vodId = vod.id,
                                    vodPic = vod.pic.ifBlank { media.vodPic },
                                    vodPlayId = media.vodPlayId
                                )
                                result.trySend(switched to detail)
                            }
                        }.onFailure { Log.d(TAG, "match slot=$slot ${site.name} err=${it.message}") }
                    }
                }
            }

            // 先到先得：MATCH_TIMEOUT_MS 内任一站成功即返回；超时/全失败置 won 让全部槽停手。
            val winner = runCatching {
                withTimeoutOrNull(MATCH_TIMEOUT_MS) { result.receive() }
            }.getOrNull()
            won.set(1)
            Log.d(TAG, "match end win=${winner != null} cost=${System.currentTimeMillis() - t0}ms")
            jobs.forEach { it.cancel() }
            result.close()
            winner
        }

    /** 坏条目的稳定键：站点 key + vodId，避免依赖 Site.toString()。 */
    private fun badKey(siteKey: String?, vodId: String?): String = "${siteKey.orEmpty()}::${vodId.orEmpty()}"

    /**
     * 片名匹配：原详情页自动模式用「完全相等」，手动模式用「包含」。这里放宽为
     * 去空白后相等或互相包含，兼容片名带「第X季/（2024）」等后缀的情况。
     */
    private fun titleMatches(candidate: String, keyword: String): Boolean {
        val a = candidate.trim()
        val b = keyword.trim()
        if (a.isEmpty() || b.isEmpty()) return false
        return a.equals(b, ignoreCase = true) || a.contains(b, ignoreCase = true) || b.contains(a, ignoreCase = true)
    }

    /**
     * 切换站源：在 [site] 上按当前影片标题搜索，取首个结果重建 media 并重新加载详情。
     * 搜索无结果或失败时返回 null，调用方保持当前详情不变。
     */
    suspend fun switchSite(media: UnifiedMedia, site: Site): NuvioDetailData? = withContext(Dispatchers.IO) {
        val configError = ensureVodConfig()
        if (configError != null) return@withContext null
        if (site.key.isBlank()) return@withContext null

        val keyword = media.searchTitle.ifBlank { media.title }
        val hit = runCatching {
            SiteApi.searchContent(site, keyword, true, "1").list.firstOrNull()
        }.getOrNull() ?: return@withContext null

        val switched = media.copy(
            siteKey = site.key,
            vodId = hit.id,
            vodPic = hit.pic.ifBlank { media.vodPic },
            vodPlayId = hit.playId.ifBlank { media.vodPlayId }
        )
        load(switched)
    }

    private fun Vod.toSubscriptionDetail(): SubscriptionDetail {
        val flags = flags.map { it.toDetailFlag() }
        return SubscriptionDetail(
            content = content,
            director = director,
            actor = actor,
            area = area,
            year = year,
            typeName = typeName,
            remark = remarks,
            flags = flags
        )
    }

    private fun Flag.toDetailFlag(): DetailFlag = DetailFlag(
        // 线路名取源站 show（无则用 flag），去掉其自带的括号后缀（如「线路1(超清)」→「线路1」）。
        // 只影响展示名，播放用的 flag 原值不变。
        name = stripParentheses(if (show.isNotBlank()) show else flag),
        // 保留源站原始 flag 值，阶段1 起播时 playerContent(key, flag, url) 需要原值而非展示名。
        rawFlag = flag,
        episodes = episodes.mapIndexed { index: Int, ep: Episode ->
            DetailEpisode(
                name = ep.name.ifBlank { ep.desc.ifBlank { (index + 1).toString() } },
                playId = ep.url,
                index = index
            )
        }
    )

    /** 去掉中英文括号及其内容，并压掉尾部空白。 */
    private fun stripParentheses(text: String): String =
        text.replace(Regex("[（(][^）)]*[）)]"), "").trim()
}
