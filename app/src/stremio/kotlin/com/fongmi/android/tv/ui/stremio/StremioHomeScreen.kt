package com.fongmi.android.tv.ui.stremio

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import coil.compose.AsyncImage
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.History
import com.fongmi.android.tv.ui.stremio.nuvio.HeroCinematicBridge
import com.fongmi.android.tv.ui.stremio.nuvio.LocalContentFocusRequester
import com.fongmi.android.tv.ui.stremio.nuvio.LocalHeroCinematicBridge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.CinematicPosterScreen
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.detectCinematicActivity
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberCinematicIdleDetector
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.home.HeroBackdropState
import com.fongmi.android.tv.ui.stremio.nuvio.home.ModernHeroGradientLayer
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

private val ContentStartPadding = 96.dp
// 与 CinematicPosterScreen 的 Hero 放大时长一致，首页内容淡出/淡入与其同步。
private const val HERO_EXPAND_MS = 750

/**
 * WrainTV 首页 —— NuvioTV Modern 首页外观与焦点规则。
 * 数据来自 FongMi 订阅源，TMDB 仅补元数据；播放、搜索等复用 FongMi 原页面。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun StremioHomeScreen(
    feed: UnifiedFeed?,
    loading: Boolean,
    error: String?,
    appearance: AppearancePrefs.Config,
    // 画报模式：是否启用 / 无操作进入秒数 / 切换间隔秒数；homeResumed 用于离开页面暂停计时。
    homeResumed: Boolean = true,
    // 升级弹窗显示期间暂停画报闲置计时（与站源弹窗一致），关闭后恢复。
    updateDialogOpen: Boolean = false,
    cinematicEnabled: Boolean = true,
    cinematicIdleSeconds: Int = 20,
    cinematicSlideSeconds: Int = 10,
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia,
    onEnrichState: (UnifiedMedia) -> MediaEnrichState,
    onEnrichHistory: suspend (String, Boolean) -> HistoryEnrichment? = { _, _ -> null },
    onResolveMedia: (UnifiedMedia) -> UnifiedMedia = { it },
    onLoadCategory: suspend (String, Int) -> CategoryPage,
    onSearchTitle: (String) -> Unit,
    onPlayMedia: (UnifiedMedia) -> Unit,
    onVod: () -> Unit,
    onLive: () -> Unit,
    onSearch: () -> Unit,
    onKeep: () -> Unit,
    onHistory: () -> Unit,
    onPush: () -> Unit,
    onSetting: () -> Unit,
    onPlayHistory: (History) -> Unit,
    onPlayHistoryFromStart: (History) -> Unit = {},
    continueWatchingRefreshKey: Int = 0,
    onRetry: () -> Unit,
    onSiteChanged: () -> Unit,
    siteSwitching: Boolean = false,
    onExitApp: () -> Unit
) {
    NuvioTheme() {
        HomeContent(
            feed = feed, loading = loading, error = error, appearance = appearance,
            siteSwitching = siteSwitching,
            homeResumed = homeResumed,
            updateDialogOpen = updateDialogOpen,
            cinematicEnabled = cinematicEnabled,
            cinematicIdleSeconds = cinematicIdleSeconds,
            cinematicSlideSeconds = cinematicSlideSeconds,
            onEnrich = onEnrich,
            onEnrichState = onEnrichState,
            onEnrichHistory = onEnrichHistory,
            onResolveMedia = onResolveMedia,
            onLoadCategory = onLoadCategory,
            onSearchTitle = onSearchTitle, onPlayMedia = onPlayMedia,
            onVod = onVod, onLive = onLive, onSearch = onSearch,
            onKeep = onKeep, onHistory = onHistory, onPush = onPush, onSetting = onSetting,
            onPlayHistory = onPlayHistory, onPlayHistoryFromStart = onPlayHistoryFromStart,
            continueWatchingRefreshKey = continueWatchingRefreshKey,
            onRetry = onRetry,
            onSiteChanged = onSiteChanged,
            onExitApp = onExitApp
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeContent(
    feed: UnifiedFeed?,
    loading: Boolean,
    error: String?,
    appearance: AppearancePrefs.Config,
    // 画报模式：是否启用 / 无操作进入秒数 / 切换间隔秒数；homeResumed 用于离开页面暂停计时。
    homeResumed: Boolean = true,
    // 升级弹窗显示期间暂停画报闲置计时（与站源弹窗一致），关闭后恢复。
    updateDialogOpen: Boolean = false,
    cinematicEnabled: Boolean = true,
    cinematicIdleSeconds: Int = 20,
    cinematicSlideSeconds: Int = 10,
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia,
    onEnrichState: (UnifiedMedia) -> MediaEnrichState,
    onEnrichHistory: suspend (String, Boolean) -> HistoryEnrichment? = { _, _ -> null },
    onResolveMedia: (UnifiedMedia) -> UnifiedMedia = { it },
    onLoadCategory: suspend (String, Int) -> CategoryPage,
    onSearchTitle: (String) -> Unit,
    onPlayMedia: (UnifiedMedia) -> Unit,
    onVod: () -> Unit,
    onLive: () -> Unit,
    onSearch: () -> Unit,
    onKeep: () -> Unit,
    onHistory: () -> Unit,
    onPush: () -> Unit,
    onSetting: () -> Unit,
    onPlayHistory: (History) -> Unit,
    onPlayHistoryFromStart: (History) -> Unit,
    continueWatchingRefreshKey: Int,
    onRetry: () -> Unit,
    onSiteChanged: () -> Unit,
    siteSwitching: Boolean = false,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 选源弹窗是否打开：打开期间暂停画报闲置计时并阻止画报进入。
    var sourcePickerOpen by remember { mutableStateOf(false) }
    // 侧栏展开（焦点在菜单）时返回键双击退出：第一次提示，2 秒内第二次真正退出。
    var lastBackPress by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = sidebarExpanded) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPress < 2000L) {
            onExitApp()
        } else {
            lastBackPress = now
            Toast.makeText(context, NuvioStrings.get(R.string.home_exit_tip), Toast.LENGTH_SHORT).show()
        }
    }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentFocusRequester = remember { FocusRequester() }
    var heroFocused by remember { mutableStateOf<UnifiedMedia?>(null) }

    // Hero 图片真正加载成功前保留骨架屏，避免闪一下没有背景的标题页；6 秒超时兜底。
    // 关键：当「当前没有可用数据」时点重新加载（错误态重试），必须复位门控，
    // 否则上一次遗留的 ready=true 会让骨架屏失效，露出只有标题/轮播点的纯黑 Hero 页。
    // 而已有 feed 数据时的常规刷新（如从设置返回）不复位，避免骨架屏闪回。
    val heroImageReady = remember { mutableStateOf(false) }
    LaunchedEffect(loading, feed, error, siteSwitching) {
        if (loading || siteSwitching) {
            // 切源必定复位：新站 Hero 图要重新等加载，不能沿用旧站的 ready。
            // 错误态重试（error 非 null）或空 feed 也复位；有数据的常规刷新不复位。
            // 「有分类」也算有数据（配置中心这类纯分类站 list 为空），不能只判 rows。
            if (siteSwitching || error != null || feed == null || (feed.rows.isEmpty() && feed.categories.isEmpty())) heroImageReady.value = false
            return@LaunchedEffect
        }
        if (feed == null) return@LaunchedEffect
        // 空 feed（错误态）不启动超时，避免把门控误置为 ready。
        if (feed.rows.isEmpty() && feed.categories.isEmpty()) return@LaunchedEffect
        // 没有 Hero 图（纯分类站）无需等图片加载，直接放行，避免白等 6 秒超时才撤骨架屏。
        if (feed.heroCandidates.isEmpty()) {
            heroImageReady.value = true
            return@LaunchedEffect
        }
        delay(6000L)
        heroImageReady.value = true
    }

    // 侧栏收缩占位始终参与布局；展开态只叠加更宽的菜单面板，首页框架不移动。
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth

    val heroCandidates = feed?.heroCandidates.orEmpty()

    // 大海报轮播模式：10 秒无方向键/OK 操作自动进入。
    var cinematicActive by remember { mutableStateOf(false) }

    // 焦点根治：站源 chip 已改为常驻 canFocus=false、彻底退出焦点树
    // （见 SourceChipOverlay 的 armed 门控）。这样首次进入 / 从其它页返回首页时，
    // 焦点即便短暂落空，系统自动补焦也只会落到内容区首个可聚焦节点，绝不会再跳到 chip。
    // 因此这里不再做 homeResumed 的容器层对焦——那会与内建认领机制互抢，造成「闪一下」。
    // 只保留切源完成的 Hero 缓存清理与容器对焦（此路径已验证正常）。
    var wasSiteSwitching by remember { mutableStateOf(false) }
    LaunchedEffect(siteSwitching, feed) {
        val hasContent = feed != null && (feed.rows.isNotEmpty() || feed.categories.isNotEmpty())
        val switchedBack = wasSiteSwitching && !siteSwitching && hasContent
        wasSiteSwitching = siteSwitching
        // 升级弹窗打开期间不抢焦点，避免把弹窗默认焦点拉回首页内容。
        if (switchedBack && !updateDialogOpen) {
            // 切源瞬间清掉旧站 Hero 背景 seed，否则新站首帧闪出旧站大图（切源 Hero 缓存）。
            HeroBackdropState.reset()
            delay(80L)
            runCatching { contentFocusRequester.requestFocus() }
        }
    }

    // 仅「返回键退出画报」需要把焦点交还内容区；进详情/离页退出由各自流程接管。
    var restoreFocusAfterCinematic by remember { mutableStateOf(false) }
    // 首页 Hero 当前状态桥：矩形/当前图/当前媒体 id 由 Hero 场景写入。
    val heroCinematicBridge = remember { HeroCinematicBridge() }
    // 画报跟随当前停留的分类：焦点落到哪一行的卡片，就把那一行作为轮播源；
    // 尚未聚焦卡片时沿用首页「热门推荐」整行。与列表共用同一批数据对象，图片缓存命中。
    var cinematicFocusedRow by remember { mutableStateOf<List<UnifiedMedia>?>(null) }
    // 画报跟随当前分类的可变数据源：由 Renderer 在焦点行切换/翻页时更新。
    val cinematicRowFeed = remember { CinematicRowFeed() }
    // 按原版 HomeActivity.onItemClick 的口径做「站点级」实时判断：
    // 原版只要 getHome().isIndex() 为真，整站条目都走 CollectActivity（合集页），
    // 它们不是影视详情资源，绝不能进画报。这里用 feed.siteKey 对应的当前站点实时查询，
    // 不依赖条目级 isIndex 缓存字段——后者在切源/缓存场景可能滞后或缺失。
    val siteIsIndex = remember(feed?.siteKey) {
        runCatching { VodConfig.get().getSite(feed?.siteKey.orEmpty()).isIndex }.getOrDefault(false)
    }
    val cinematicSource = remember(feed, cinematicFocusedRow, cinematicRowFeed.items, siteIsIndex) {
        // 焦点落在分类行时优先用 Renderer 维护的源（翻页后会自动追加）；
        // 否则退回焦点行快照 → 热门推荐整行 → Hero 精选。
        // 非影视资源不能进画报轮播：action（配置动作）、folder（下级分类入口）、
        // isIndex（索引站条目，原版进合集页）三类全部排除，只有真正的影视资源才可轮播。
        // 本机影库/红白机游戏这类索引站：站点级 isIndex=true 时整站屏蔽画报，
        // 与条目级过滤双保险，避免站点字段识别失败时误进画报。
        if (siteIsIndex) emptyList()
        else {
            val source = cinematicRowFeed.items.takeIf { it.isNotEmpty() }
                ?: cinematicFocusedRow?.takeIf { it.isNotEmpty() }
                ?: feed?.rows?.firstOrNull()?.items?.takeIf { it.isNotEmpty() }
                ?: feed?.heroCandidates.orEmpty()
            source.filter { !it.isAction && !it.isFolder && !it.isIndex && !it.isBrowserAction && !it.isLocalFile }
        }
    }
    // 切源完成时清掉旧站残留的画报数据源：cinematicRowFeed.items / cinematicFocusedRow
    // 由卡片焦点回调更新，切源后新 feed 尚未聚焦任何卡片时仍指向旧站内容。
    // 若不清空，画报会拿旧站（普通影视站）的条目轮播，即使新站是索引站也可能误进画报。
    var wasSwitchingForCinematic by remember { mutableStateOf(false) }
    LaunchedEffect(siteSwitching, feed) {
        if (wasSwitchingForCinematic && !siteSwitching) {
            cinematicRowFeed.items = emptyList()
            cinematicRowFeed.hasMore = false
            cinematicRowFeed.categoryId = null
            cinematicFocusedRow = null
        }
        wasSwitchingForCinematic = siteSwitching
    }
    val cinematicInitialIndex = remember(cinematicSource, heroCinematicBridge.heroMediaId, heroFocused) {
        // 优先当前焦点节目（可能位于非首个分类）；不在源里时再退回 Hero 当前项。
        val focusedId = heroFocused?.id?.takeIf { id -> cinematicSource.any { it.id == id } }
        val targetId = focusedId ?: heroCinematicBridge.heroMediaId
        targetId?.let { id -> cinematicSource.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 } ?: 0
    }
    // 关闭开关、离开首页（进设置/点播等）、侧栏展开、加载错误时都暂停闲置计时；
    // 进入海报后也会关闭计时器。返回首页时 enabled 重新置 true，检测器会从头计时。
    val cinematicIdleEnabled = cinematicEnabled && homeResumed && !sidebarExpanded &&
        !cinematicActive && !loading && error == null && feed != null && !sourcePickerOpen && !updateDialogOpen
    val cinematicIdle = rememberCinematicIdleDetector(
        enabled = cinematicIdleEnabled,
        timeoutMs = cinematicIdleSeconds * 1000L
    ) {
        if (cinematicSource.isNotEmpty()) cinematicActive = true
    }
    // 关闭开关、离开前台、切源时立即退出画报，避免返回后或用新站数据继续停留在画报模式。
    LaunchedEffect(homeResumed, cinematicEnabled, siteSwitching) {
        if (!homeResumed || !cinematicEnabled || siteSwitching) cinematicActive = false
    }
    // 返回键退出画报：画报层 fadeOut(400ms) 后其 posterFocus 节点被移除，焦点丢失，
    // 系统会把焦点补到组合里第一个可聚焦节点——左上角站源 chip。等淡出结束后显式
    // 交还内容区锚点，避免焦点跳到 chip。进详情/离页退出不设此标志，交各自流程处理。
    LaunchedEffect(restoreFocusAfterCinematic) {
        if (restoreFocusAfterCinematic) {
            delay(480L)
            // 升级弹窗打开期间不抢焦点，避免把弹窗默认焦点拉回首页内容。
            if (!updateDialogOpen) runCatching { contentFocusRequester.requestFocus() }
            restoreFocusAfterCinematic = false
        }
    }

    // 进入首页的对焦由 ModernHomeContent 的 FocusTargetClaimEffect 内建机制处理（首个节目卡片）。

    // 离页焦点锁由 ModernSidebar 公共组件统一处理（吞噬层锁焦），
    // 首页这里不再 clearFocus——清除焦点只会让内容卡片被自动补焦。
    val onNavigate: (String) -> Unit = { route ->
        when (route) {
            "首页" -> Unit
            "点播" -> onVod()
            "直播" -> onLive()
            "搜索" -> onSearch()
            "收藏" -> onKeep()
            "历史" -> onHistory()
            "连接" -> onPush()
            "设置" -> onSetting()
        }
    }

    // 进入画报时把首页内容/侧栏淡出，画报从 Hero 原位放大接管，退出时再淡入。
    val homeFade by animateFloatAsState(
        targetValue = if (cinematicActive) 0f else 1f,
        animationSpec = tween(HERO_EXPAND_MS, easing = FastOutSlowInEasing),
        label = "homeFade"
    )

    CompositionLocalProvider(LocalHeroCinematicBridge provides heroCinematicBridge) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
                .detectCinematicActivity(cinematicIdle)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentInset)
                    .graphicsLayer { alpha = homeFade }
                    .expandSidebarOnLeftEdge(
                        enabled = !sidebarExpanded && !cinematicActive,
                        focusManager = focusManager,
                        expander = sidebarLeftEdge
                    )
            ) {
                val feedHasContent = feed != null && (feed.rows.isNotEmpty() || feed.categories.isNotEmpty())
                val showLoadError = !loading && !siteSwitching && error != null && !feedHasContent
                when {
                    showLoadError -> SubscriptionLoadError(
                        onRetry = onRetry,
                        onSetting = onSetting,
                        noSource = error == NO_SOURCE
                    )

                    feed != null -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            // 把侧栏收起时用的 contentFocusRequester 提供给内容区：
                            // ModernHomeRowsList 的 LazyColumn 挂在它上面，这样菜单右移 collapse
                            // 后 requestFocus 才真正落到列表容器，而不是落空后被系统丢给左上角 chip。
                            CompositionLocalProvider(
                                LocalContentFocusRequester provides contentFocusRequester
                            ) {
                            NuvioHomeRenderer(
                                feed = feed,
                                sidebarExpanded = sidebarExpanded,
                                onItemClick = { media ->
                                    // 订阅源条目一律进详情页：首页推荐这批数据的 vodId 可能为空
                                    // （如「点我切源」占位站），详情页 NuvioDetailRepository 会自动
                                    // 按片名匹配真实站点补源。若在这里按 isPlayableFromSubscription
                                    // 分流到搜索页，空 vodId 的推荐会错误地跳搜索并预填片名。
                                    if (media.source == com.fongmi.android.tv.ui.stremio.MediaSource.SUBSCRIPTION) {
                                        onPlayMedia(media)
                                    } else onSearchTitle(media.searchTitle)
                                },
                                onItemFocus = { heroFocused = it },
                                onFocusedRowItems = { row -> cinematicFocusedRow = row },
                                cinematicRowFeed = cinematicRowFeed,
                                onEnrich = onEnrich,
                                onEnrichState = onEnrichState,
                                onEnrichHistory = onEnrichHistory,
                                onResolveMedia = onResolveMedia,
                                onLoadCategory = onLoadCategory,
                                onHeroImageReady = { heroImageReady.value = true },
                                onSiteChanged = onSiteChanged,
                                onPickerStateChange = { sourcePickerOpen = it },
                                onPlayHistory = onPlayHistory,
                                onPlayHistoryFromStart = onPlayHistoryFromStart,
                                continueWatchingRefreshKey = continueWatchingRefreshKey,
                                heroFullscreen = appearance.heroFullscreen
                            )
                            }
                            // 真首页已经组合但 Hero 图未到时继续盖住骨架屏，避免闪现纯黑标题页。
                            // 错误态重试期间同步强制盖住（不能只等 LaunchedEffect 异步复位），
                            // 否则点「重新加载」的第一帧就会露出只有标题/轮播点的纯黑 Hero 页。
                            val retryingWithoutData = loading && (error != null || !feedHasContent)
                            if (siteSwitching || !heroImageReady.value || retryingWithoutData) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(NuvioTheme.colors.Background)
                                ) {
                                    HomeSkeleton()
                                }
                            }
                        }
                    }

                    else -> {
                        // 首帧轻量占位：数据未到时不组合重量级 ModernHomeContent，
                        // 让 splash 首帧立即绘制退出，避免启动黑屏。
                        StartupPlaceholder(loading = loading, error = error, onRetry = onRetry)
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = homeFade }) {
                ModernSidebar(
                    items = rememberAppNavItems(),
                    // 首页在前台时当前页恒为首页；不能随点击的菜单项改变，
                    // 否则 singleTop 首页被复用返回后高亮会停在离开前点的那一项。
                    selectedRoute = "首页",
                    isExpanded = sidebarExpanded,
                    onExpandedChange = { sidebarExpanded = it },
                    contentFocusRequester = contentFocusRequester,
                    onNavigate = onNavigate
                )
            }

            // 闲置达到设定时长后全屏覆盖的大海报轮播模式（常驻，由 active 控制淡入淡出）。
            // 首页传 Hero 矩形/当前图，实现从 Hero 原位放大 + 右下角圆形秒数进度。
            CinematicPosterScreen(
                active = cinematicActive,
                mediaList = cinematicSource,
                initialIndex = cinematicInitialIndex,
                resolveMedia = onResolveMedia,
                enrichState = onEnrichState,
                onEnrich = onEnrich,
                onPlay = { media ->
                    cinematicActive = false
                    // 与首页卡片一致：订阅源一律进详情页由其按片名补源，不因空 vodId 跳搜索。
                    if (media.source == com.fongmi.android.tv.ui.stremio.MediaSource.SUBSCRIPTION) {
                        onPlayMedia(media)
                    } else onSearchTitle(media.searchTitle)
                },
                onExit = {
                    cinematicActive = false
                    restoreFocusAfterCinematic = true
                    cinematicIdle.noteAction()
                },
                // 首张仍是 Hero 当前项时做原位放大；若焦点在其它分类，改普通淡入避免图文硬切。
                heroRect = if (heroFocused?.id == null || heroFocused?.id == heroCinematicBridge.heroMediaId)
                    heroCinematicBridge.rect else null,
                circularProgress = true,
                intervalMs = cinematicSlideSeconds * 1000L,
                // 轮播到末尾且当前分类还有下一页时自动加载，续播新数据。
                hasMore = { cinematicRowFeed.hasMore },
                onLoadMore = { cinematicRowFeed.loadMore() }
            )
        }
    }
}

/** 通栏 Hero：背景大图 + 左侧影片 logo + 元信息 + 简介。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroBanner(
    media: UnifiedMedia?,
    loading: Boolean,
    error: String?,
    appearance: AppearancePrefs.Config,
    onRetry: () -> Unit
) {
    val backdrop = media?.backdropUrl ?: media?.posterUrl
    val logo = media?.logoUrl

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (appearance.heroFullscreen) Modifier.fillMaxHeight(0.86f)
                else Modifier.height(452.dp)
            )
            .background(NuvioTheme.colors.BackgroundCard)
    ) {
        if (!backdrop.isNullOrBlank()) {
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopEnd,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Nuvio ModernHeroGradientLayer：左侧淡出到 45% 宽，底部 18% 起渐深
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color(0xFF000000),
                    0.22f to Color(0xDB000000),
                    0.46f to Color(0x8F000000),
                    0.76f to Color(0x29000000),
                    1f to Color(0x00000000)
                )
            )
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x00000000),
                    0.72f to Color(0x40000000),
                    0.90f to Color(0xA6000000),
                    1f to Color(0xFF000000)
                )
            )
        )

        if (media != null) {
            var logoFailed by remember(media.logoUrl) { mutableStateOf(false) }
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = ContentStartPadding, end = 32.dp)
                    .fillMaxWidth(0.58f),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                if (!logo.isNullOrBlank() && !logoFailed) {
                    AsyncImage(
                        model = logo,
                        contentDescription = media.title,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        onError = { logoFailed = true },
                        modifier = Modifier.height(100.dp).widthIn(min = 100.dp, max = 220.dp)
                    )
                } else {
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val metaParts = listOfNotNull(
                    media.mediaLabel.takeIf { it.isNotBlank() },
                    media.genreText.takeIf { it.isNotBlank() },
                    media.runtimeText.takeIf { it.isNotBlank() },
                    media.year.takeIf { it.isNotBlank() },
                    media.ratingText.takeIf { it.isNotBlank() }
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 1
                    )
                }

                if (media.overview.isNotBlank()) {
                    Text(
                        text = media.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.align(Alignment.CenterStart).padding(start = ContentStartPadding),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                Text("WrainTV", style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary)
                when {
                    loading -> Text(NuvioStrings.get(R.string.home_loading_feed), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
                    error != null -> {
                        Text(error, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
                        FocusableAction(text = NuvioStrings.get(R.string.common_retry), onClick = onRetry)
                    }
                    else -> Text(NuvioStrings.get(R.string.home_no_recommend), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FocusableAction(
    text: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(NuvioTheme.radii.sm))
            .background(if (focused) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.Surface)
            .border(
                BorderStroke(
                    if (focused) NuvioTheme.strokes.focus else 0.dp,
                    if (focused) NuvioTheme.colors.FocusRing else Color.Transparent
                ),
                RoundedCornerShape(NuvioTheme.radii.sm)
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            // TV 的 DPAD_CENTER/ENTER 不会触发 clickable，必须显式处理，否则「重新加载/重试」按了没反应。
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
    }
}

/** 订阅源失败时的首页状态：居中、留白、单一主入口，保持 Nuvio 的深色简约观感。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubscriptionLoadError(onRetry: () -> Unit, onSetting: () -> Unit, noSource: Boolean) {
    val primaryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(noSource) {
        // 等视图完成首次布局再要焦点，避免请求过早落空导致按钮没聚焦、OK 无反应。
        delay(80)
        runCatching { primaryFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(NuvioTheme.colors.BackgroundCard)
                    .border(BorderStroke(1.dp, NuvioTheme.colors.Border), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = if (noSource) NuvioStrings.get(R.string.home_no_source) else NuvioStrings.get(R.string.home_load_failed),
                style = MaterialTheme.typography.titleLarge,
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                text = if (noSource) NuvioStrings.get(R.string.home_no_source_hint) else NuvioStrings.get(R.string.home_load_failed_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (noSource) {
                FocusableAction(
                    text = NuvioStrings.get(R.string.home_go_source),
                    onClick = onSetting,
                    focusRequester = primaryFocusRequester
                )
            } else {
                FocusableAction(
                    text = NuvioStrings.get(R.string.common_reload),
                    onClick = onRetry,
                    focusRequester = primaryFocusRequester
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = NuvioTheme.colors.TextPrimary,
        modifier = Modifier.padding(start = ContentStartPadding, top = 24.dp, bottom = 12.dp)
    )
}

@Composable
private fun PosterRow(
    title: String,
    items: List<UnifiedMedia>,
    onFocus: (UnifiedMedia) -> Unit,
    onClick: (UnifiedMedia) -> Unit,
    appearance: AppearancePrefs.Config,
    firstItemFocusRequester: FocusRequester? = null
) {
    if (items.isEmpty()) return
    Column {
        SectionTitle(title)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(start = ContentStartPadding, end = 32.dp, top = 6.dp, bottom = 6.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, media ->
                PosterCard(
                    media = media,
                    onFocus = { onFocus(media) },
                    onClick = { onClick(media) },
                    appearance = appearance,
                    focusRequester = if (index == 0) firstItemFocusRequester else null
                )
            }
        }
    }
}

@Composable
private fun PosterCard(
    media: UnifiedMedia,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    appearance: AppearancePrefs.Config,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused && appearance.focusScale) 1.05f else 1f,
        animationSpec = tween(150),
        label = "posterScale"
    )

    Box(
        modifier = Modifier
            .width(
                if (appearance.posterCompact) NuvioTheme.sizes.cards.posterCompactWidth
                else NuvioTheme.sizes.cards.posterWidth
            )
            .height(
                if (appearance.posterCompact) NuvioTheme.sizes.cards.posterCompactHeight
                else NuvioTheme.sizes.cards.posterHeight
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(NuvioTheme.colors.BackgroundCard)
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(NuvioTheme.radii.md)
                ) else Modifier
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .focusable()
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = media.posterUrl,
            contentDescription = media.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ContinueWatchingRow(onPlayHistory: (History) -> Unit) {
    val histories = remember { History.get().orEmpty().take(12) }
    if (histories.isEmpty()) return

    Column {
        SectionTitle(NuvioStrings.get(R.string.home_continue_watching))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(start = ContentStartPadding, end = 32.dp, top = 6.dp, bottom = 6.dp)
        ) {
            itemsIndexed(histories) { _, history ->
                ContinueCard(history = history, onClick = { onPlayHistory(history) })
            }
        }
    }
}

@Composable
private fun ContinueCard(history: History, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = tween(150),
        label = "continueScale"
    )
    val progress = if (history.duration > 0) {
        (history.position.toFloat() / history.duration).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .width(240.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(NuvioTheme.colors.BackgroundCard)
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(NuvioTheme.radii.md)
                ) else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = history.vodPic,
            contentDescription = history.vodName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .background(NuvioTheme.colors.BackgroundCard)
        )
        @OptIn(ExperimentalTvMaterial3Api::class)
        Text(
            text = history.vodName.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF333333))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(NuvioTheme.colors.FocusRing)
            )
        }
    }
}

/** 数据未就绪时展示骨架屏：先给首页结构，数据到了再换成真正的 Nuvio 首页。 */
@Composable
private fun StartupPlaceholder(loading: Boolean, error: String?, onRetry: () -> Unit) {
    if (loading) {
        HomeSkeleton()
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = ContentStartPadding),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        when {
            error != null -> {
                Text(text = error, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
                FocusableAction(text = NuvioStrings.get(R.string.common_retry), onClick = onRetry)
            }
            else -> Text(
                text = NuvioStrings.get(R.string.home_no_recommend),
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary
            )
        }
    }
}

@Composable
private fun HomeSkeleton() {
    // 与 ModernHomeContent 对齐：外层已让出侧栏宽度，这里只再缩进 52dp（rowHorizontalPadding）。
    val horizontalPadding = 52.dp
    // 单个共享进度驱动所有占位块的流光位置；在 draw phase 读取，避免每帧重组每个块。
    val shimmerProgress = rememberInfiniteTransition(label = "skeletonShimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "skeletonShimmerProgress"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        // Hero 背景：整行铺开，无圆角，并套用真实首页同一套左侧黑色渐变。
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(300.dp)
        ) {
            SkeletonBlock(modifier = Modifier.fillMaxSize(), corner = 0.dp)
            ModernHeroGradientLayer(
                bgColor = NuvioTheme.colors.Background,
                isFullScreen = { false },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Hero 文案叠在背景上，位置对应 HeroTitleBlock。
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = horizontalPadding, top = 82.dp)
        ) {
            SkeletonBlock(modifier = Modifier.width(180.dp).height(58.dp), corner = 8.dp, shimmerProgress)
            Spacer(modifier = Modifier.height(40.dp))
            SkeletonBlock(modifier = Modifier.width(150.dp).height(12.dp), shimmerProgress = shimmerProgress)
            Spacer(modifier = Modifier.height(14.dp))
            repeat(2) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(12.dp),
                    shimmerProgress = shimmerProgress
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // 第一行标题 + 海报卡片，对应 ModernHomeRowsList 的 52dp 起始和 114x172 卡片。
        // 列表骨架保持静态占位，不参与流光闪烁（只 Hero 文案区闪烁）。
        SkeletonBlock(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = horizontalPadding, top = 310.dp)
                .width(160.dp)
                .height(20.dp)
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = horizontalPadding, top = 342.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(8) {
                Column {
                    SkeletonBlock(
                        modifier = Modifier.width(114.dp).height(172.dp),
                        corner = 8.dp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SkeletonBlock(modifier = Modifier.width(86.dp).height(11.dp))
                }
            }
        }
    }
}

@Composable
private fun SkeletonBlock(
    modifier: Modifier,
    corner: androidx.compose.ui.unit.Dp = 10.dp,
    shimmerProgress: State<Float>? = null
) {
    // 底色固定；高光带在 draw phase 按共享进度移动，不触发重组。
    // 不传 shimmerProgress 时保持静态，用于 Hero 大背景这类不应该闪烁的区域。
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(NuvioTheme.colors.TextSecondary.copy(alpha = 0.13f))
            .drawBehind {
                val progress = shimmerProgress?.value ?: return@drawBehind
                val bandWidth = maxOf(120.dp.toPx(), size.width * 0.75f)
                val centerX = -bandWidth / 2 + progress * (size.width + bandWidth)
                val highlight = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.2f),
                        Color.Transparent
                    ),
                    start = Offset(centerX - bandWidth / 2, 0f),
                    end = Offset(centerX + bandWidth / 2, 0f)
                )
                drawRect(brush = highlight)
            }
    )
}
