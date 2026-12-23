package com.fongmi.android.tv.ui.activity
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fongmi.android.tv.Updater
import com.fongmi.android.tv.bean.Result
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.event.ServerEvent
import com.fongmi.android.tv.ui.dialog.LocalConnectDialog
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.FontPrefs
import com.fongmi.android.tv.ui.stremio.StremioHomeScreen
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.ThemePrefs
import com.fongmi.android.tv.ui.stremio.TmdbPrefs
import com.fongmi.android.tv.ui.stremio.UpdatePrefs
import com.fongmi.android.tv.ui.stremio.UnifiedFeed
import com.fongmi.android.tv.ui.stremio.UnifiedMediaRepository
import com.fongmi.android.tv.ui.stremio.nuvio.LocalFocusLocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * NuvioTV 风格主页入口。
 *
 * - 侧栏与原 TV 菜单一致，并新增「首页」「外观」。
 * - 首页数据：只来自订阅源，TMDB 只补元数据；订阅源失败时首页显示友好错误态。
 * - 点播/直播/搜索/收藏/连接/设置复用 FongMi 原页面。
 */
class StremioHomeActivity : FragmentActivity() {

    companion object {
        /** 与原版 HomeActivity.instanceCount 同义：首页常驻期间阻止 releaseResources() 销毁站源配置与 Go/JS 运行时。 */
        @Volatile
        private var instanceCount = 0

        @JvmStatic
        fun isRunning(): Boolean = instanceCount > 0
    }

    private lateinit var unifiedRepository: UnifiedMediaRepository

    /** 先把首张 Hero 图片放进 Coil 缓存，再显示首页，避免骨架屏消失后闪一下纯黑标题页。 */
    private suspend fun prefetchHeroImage(feed: UnifiedFeed) {
        val url = feed.heroCandidates.firstNotNullOfOrNull {
            it.backdropUrl ?: it.posterUrl ?: it.vodPic
        } ?: return
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(3500L) {
                runCatching {
                    val request = ImageRequest.Builder(this@StremioHomeActivity).data(url).build()
                    SingletonImageLoader.get(this@StremioHomeActivity).execute(request)
                }
            }
        }
    }

    /** 网页服务推送的搜索：直接打开搜索结果页并立即执行搜索。 */
    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onServerEvent(event: ServerEvent) {
        if (event.type() == ServerEvent.Type.SEARCH && event.text().isNotBlank()) {
            NuvioCollectActivity.start(this, event.text())
        }
    }

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 系统级启动闪屏：与 Nuvio 一致，点击图标立即显示 logo，不再黑屏等待首帧。
        installSplashScreen()
        super.onCreate(savedInstanceState)
        instanceCount++
        // 主页常驻栈底，onCreate/onDestroy 注册：即使切到点播/设置页，网页服务搜索也能收到并拉起搜索页。
        EventBus.getDefault().register(this)
        StremioImageLoader.install()
        unifiedRepository = UnifiedMediaRepository(this)
        TmdbPrefs.init(this)
        AppearancePrefs.init(this)
        UpdatePrefs.init(this)
        // 主题偏好在组合发生前初始化：避免 NuvioTheme() 组合期间 ThemePrefs.init()
        // 写 themeState（磁盘值≠默认）触发首页重组，打断卡片焦点认领导致焦点落到站源 chip。
        ThemePrefs.init(this)
        FontPrefs.init(this)

        setContent {
            var feed by remember { mutableStateOf<UnifiedFeed?>(null) }
            var loading by remember { mutableStateOf(true) }
            var error by remember { mutableStateOf<String?>(null) }
            // 切源专用加载态：点击站点后同步置 true，立刻显示加载中，直到新 feed 就绪。
            var switchingSite by remember { mutableStateOf(false) }
            var appearance by remember { mutableStateOf(AppearancePrefs.current()) }
            var resumeTick by remember { mutableIntStateOf(0) }
            // 首页是否在前台：离开首页去设置/点播等页面时暂停画报闲置计时，
            // 避免在此期间计时器超时，返回后直接看到画报模式。
            var homeResumed by remember { mutableStateOf(true) }
            // 升级弹窗：与关于页共用桥接，由真实 Updater 检查结果驱动。
            val updateBridge = rememberUpdateUiBridge()
            val updateVisible = updateBridge.state.visible
            val scope = rememberCoroutineScope()

            fun refresh(force: Boolean = true, siteSwitch: Boolean = false) {
                scope.launch {
                    loading = true
                    val currentFeed = feed
                    val result = unifiedRepository.load(force = force)
                    if (siteSwitch) {
                        // 切源是用户明确操作：无论新站是否返回内容，都必须切过去并反映真实结果，
                        // 否则某些站返回空/异常时会静默保留旧站内容，表现为「切换没效果」。
                        prefetchHeroImage(result.feed)
                        feed = result.feed
                        error = result.error
                    } else if (result.feed.rows.isNotEmpty() || result.feed.categories.isNotEmpty()) {
                        // 常规刷新成功：更新数据并清掉旧错误。「有分类」也算有数据（纯分类站）。
                        prefetchHeroImage(result.feed)
                        feed = result.feed
                        error = null
                    } else if (currentFeed == null || (currentFeed.rows.isEmpty() && currentFeed.categories.isEmpty())) {
                        // 常规刷新失败且当前没有任何数据：才进入错误态。
                        // 已有数据时保留旧内容，避免一次网络抖动就把缓存好的首页清成「数据加载失败」。
                        feed = result.feed
                        error = result.error
                    }
                    loading = false
                    switchingSite = false
                }
            }

            LaunchedEffect(Unit) {
                // 只加载一次：load() 内部已是「有缓存用缓存、无缓存才联网」。
                // 不再做 fromCache 二次静默刷新——它会替换 feed 对象，导致骨架屏重置、
                // 首页内容刚上屏又闪回骨架，也多一次网络往返。
                val result = unifiedRepository.load()
                if (result.feed.rows.isNotEmpty()) prefetchHeroImage(result.feed)
                feed = result.feed
                error = result.error
                loading = false
            }

            LaunchedEffect(Unit) {
                // 开机自动检查更新（测试期）：mock 源有 v6.0.0 时经桥接弹出新版弹窗。
                if (UpdatePrefs.isAutoCheck()) Updater.get().startSilent(this@StremioHomeActivity)
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                homeResumed = true
                appearance = AppearancePrefs.current()
                // 从关于页返回时重新接管升级桥接（关于页 onDispose 会注销），保证下载回调不丢。
                Updater.get().setUi(updateBridge.ui)
                // 同源返回首页不再每次强制联网（force=false 走缓存，仓库内部会识别切源并自动失效），
                // 避免每次回首页都换 feed 对象、重建全部分类/TMDB 状态、重复请求。
                // 切源场景由 Repository.load 的 siteChanged 分支强制走网络。
                if (resumeTick > 0) refresh(force = false)
                resumeTick++
            }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
                homeResumed = false
            }

            CompositionLocalProvider(LocalFocusLocked provides updateVisible) {
            StremioHomeScreen(
                feed = feed,
                loading = loading,
                error = error,
                appearance = appearance,
                homeResumed = homeResumed,
                updateDialogOpen = updateVisible,
                cinematicEnabled = appearance.cinematicEnabled,
                cinematicIdleSeconds = appearance.cinematicIdleSeconds,
                cinematicSlideSeconds = appearance.cinematicSlideSeconds,
                onEnrich = { media -> unifiedRepository.enrich(media) },
                onEnrichState = { media -> unifiedRepository.enrichState(media) },
                onEnrichHistory = { name, isSeries -> unifiedRepository.enrichHistory(name, isSeries) },
                onResolveMedia = { media -> unifiedRepository.resolved(media) },
                onLoadCategory = { categoryId, page -> unifiedRepository.loadCategory(categoryId, page) },
                onSearchTitle = { keyword -> NuvioSearchActivity.start(this@StremioHomeActivity, keyword) },
                onPlayMedia = { media ->
                    // 配置中心这类站的条目带 action（如「设置夸克 Cookie」）：
                    // 按原版走 SiteApi.action() 执行动作（打开配置页/提示），不进详情页。
                    if (media.isAction) {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    com.fongmi.android.tv.api.SiteApi.action(
                                        media.siteKey.orEmpty(),
                                        media.action.orEmpty()
                                    )
                                }.getOrNull()
                            }
                            com.fongmi.android.tv.ui.activity.WebActivity.handleAction(
                                this@StremioHomeActivity, result
                            )
                        }
                    } else if (media.isFolder) {
                        // 原版 Vod.isFolder()：文件夹/下一级分类入口，按原版用 VodActivity 打开下级分类，
                        // 绝不进详情页，也不进画报。用最小 Vod 承载 id/name，交给 Result.folder 构造单分类 Result。
                        val folderVod = Vod().apply {
                            id = media.vodId.orEmpty()
                            name = media.title
                        }
                        VodActivity.start(
                            this@StremioHomeActivity,
                            media.siteKey.orEmpty(),
                            Result.folder(folderVod)
                        )
                    } else if (media.isIndex) {
                        // 原版 Site.isIndex()=1 的索引站：条目点击进 CollectActivity（按片名搜全网资源合集），
                        // 与原版 HomeActivity.onItemClick 的 isIndex 分支一致，不进详情页。
                        NuvioCollectActivity.start(this@StremioHomeActivity, media.title)
                    } else if (media.isBrowserAction || media.isLocalFile) {
                        // 游戏/本机影库这类非影视条目：
                        // - browser action：vod_id 是动作 JSON，spider 解析后打开网页；
                        // - 本地文件：vod_id 是本机绝对路径，spider 直接播放本地文件。
                        // 按原版 HomeActivity.onItemClick 的 else 分支走 VideoActivity，
                        // 不进 Nuvio 详情页、不查 TMDB。
                        VideoActivity.start(
                            this@StremioHomeActivity,
                            media.siteKey.orEmpty(),
                            media.vodId.orEmpty(),
                            media.title,
                            media.vodPic
                        )
                    } else if (media.isPlayableFromSubscription) {
                        // 先进入 Nuvio 风格详情页（Hero/分集/演员/评分），播放由详情页再转 VideoActivity。
                        // 用 TMDB 补齐后的版本，Hero 的 logo/背景/评分与首页保持一致。
                        NuvioDetailActivity.start(
                            this@StremioHomeActivity,
                            unifiedRepository.resolved(media)
                        )
                    } else {
                        NuvioSearchActivity.start(this@StremioHomeActivity, media.searchTitle)
                    }
                },
                onVod = { NuvioVodActivity.start(this@StremioHomeActivity) },
                onLive = { NuvioLiveActivity.start(this@StremioHomeActivity) },
                onSearch = { NuvioSearchActivity.start(this@StremioHomeActivity) },
                onKeep = { NuvioKeepActivity.start(this@StremioHomeActivity) },
                onHistory = { NuvioHistoryActivity.start(this@StremioHomeActivity) },
                onPush = { LocalConnectDialog.show(this@StremioHomeActivity, "push") },
                onSetting = { NuvioSettingActivity.start(this@StremioHomeActivity) },
                onPlayHistory = { history ->
                    NuvioDetailActivity.start(
                        this@StremioHomeActivity,
                        history.siteKey,
                        history.vodId,
                        history.vodName,
                        history.vodPic
                    )
                },
                onPlayHistoryFromStart = { history ->
                    NuvioDetailActivity.start(
                        this@StremioHomeActivity,
                        history.siteKey,
                        history.vodId,
                        history.vodName,
                        history.vodPic,
                        fromStart = true
                    )
                },
                continueWatchingRefreshKey = resumeTick,
                onRetry = { refresh() },
                onSiteChanged = {
                    switchingSite = true
                    refresh(force = true, siteSwitch = true)
                },
                siteSwitching = switchingSite,
                onExitApp = { finish() }
            )
            } // CompositionLocalProvider(LocalFocusLocked)

            UpdateDialogHost(state = updateBridge.state)
        }
    }

    override fun onDestroy() {
        EventBus.getDefault().unregister(this)
        // 与原版 HomeActivity.onDestroy 对齐：首页真正退出时（配置变更除外）才释放全局资源。
        if (--instanceCount == 0 && !isChangingConfigurations) {
            HomeActivity.releaseResources()
        }
        super.onDestroy()
    }
}
