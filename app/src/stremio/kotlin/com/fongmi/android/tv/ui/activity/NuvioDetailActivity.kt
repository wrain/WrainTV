package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.DecoderMode
import androidx.media3.common.MediaMetadata
import androidx.media3.ui.PlayerSeekView
import androidx.media3.ui.PlayerView
import androidx.viewbinding.ViewBinding
import com.fongmi.android.tv.App
import com.fongmi.android.tv.R
import com.fongmi.android.tv.api.DanmakuApi
import com.fongmi.android.tv.api.SiteApi
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Danmaku
import com.fongmi.android.tv.bean.Episode
import com.fongmi.android.tv.bean.Flag
import com.fongmi.android.tv.bean.History
import com.fongmi.android.tv.bean.Keep
import com.fongmi.android.tv.bean.Result
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.databinding.ActivityNuvioPlayerBinding
import com.fongmi.android.tv.db.AppDatabase
import com.fongmi.android.tv.event.RefreshEvent
import com.fongmi.android.tv.impl.SiteListener
import com.fongmi.android.tv.model.VideoViewModel
import com.fongmi.android.tv.playback.PlaybackResult
import com.fongmi.android.tv.playback.vod.VodDetailResult
import com.fongmi.android.tv.playback.vod.VodPlayRequest
import com.fongmi.android.tv.playback.vod.VodPlaybackController
import com.fongmi.android.tv.playback.vod.VodPlaybackHost
import com.fongmi.android.tv.service.PlaybackService
import com.fongmi.android.tv.setting.DanmakuSetting
import com.fongmi.android.tv.setting.PlayerSetting
import com.fongmi.android.tv.ui.stremio.MediaSource
import com.fongmi.android.tv.ui.stremio.NuvioSourceMapping
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.nuvio.detail.DetailEpisode
import com.fongmi.android.tv.ui.stremio.nuvio.detail.DetailFlag
import com.fongmi.android.tv.ui.stremio.nuvio.detail.NuvioDetailData
import com.fongmi.android.tv.ui.stremio.nuvio.detail.NuvioDetailRepository
import com.fongmi.android.tv.utils.Notify
import com.fongmi.android.tv.utils.Util
import com.github.catvod.Runtime
import com.github.catvod.utils.Trans
import com.fongmi.android.tv.ui.stremio.nuvio.detail.NuvioDetailScreen
import com.fongmi.android.tv.ui.stremio.nuvio.detail.SubscriptionDetail
import com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerOverlay
import com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerUiState
import com.fongmi.android.tv.utils.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Nuvio 风格详情页 —— 交互与过程与原版 VideoActivity 一模一样，只是 UI 用 Compose 画。
 *
 * 关键：线路/选集/播放/换源全部交给原版 VodPlaybackController（与本类 implements 的
 * VodPlaybackHost 配合），controller 内部完成 detailContent → renderFlags → 点线路 selectFlag
 * → 点集 selectEpisode → playerContent → startPlayback，行为与原版一致；本类只把 controller
 * 吐出的 Vod/Flag/Episode 转成 Compose 的 DetailFlag/DetailEpisode 显示，并把 Compose 的
 * 点击转发给 controller。TMDB 演员/简介等展示层仍独立异步加载，不掺进播放链路。
 */
class NuvioDetailActivity : PlaybackActivity(), VodPlaybackHost, SiteListener, Clock.Callback {

    private lateinit var playerBinding: ActivityNuvioPlayerBinding
    /**
     * 通知栏控制：对齐原版 VideoActivity.mNavigationCallback（1281-1341）。
     * PlaybackActivity 连上 service 时会把本对象注册为 navigation owner，
     * 因此通知栏的播放/暂停/上下集/收藏/停止/重播会直接回调到这里。
     * 与原版的唯一差异：onStop 用 collapsePlayer() 收起播放器回详情，而非 finish()（我们是同页播放）。
     */
    private val navigationCallback = object : PlaybackService.NavigationCallback {
        override fun isKept(): Boolean? =
            if (currentMedia == null) null else KeepHelper.isKept(currentMedia!!)

        override fun onKeep(): Boolean {
            val media = currentMedia ?: return false
            val kept = KeepHelper.toggle(media)
            libraryFlow.value = kept
            return true
        }

        override fun onSaveProgress() {
            if (!::mVod.isInitialized || !isPlaybackCurrent || collapsing) return
            mVod.saveHistory(true, System.currentTimeMillis(), getActivePlaybackPosition(), getActivePlaybackDuration())
        }

        override fun onPush(url: String): Boolean {
            if (isFinishing || isDestroyed) return false
            if (!::mVod.isInitialized) return false
            mVod.redirectPush(url)
            return true
        }

        override fun isExternalPlaybackActive(): Boolean = isWebPlaybackActive()

        override fun onPlay() {
            if (resumeWebPlayback()) return
            if (!player().isEmpty && isPlaybackCurrent) controller().play()
        }

        override fun onPause() {
            if (pauseWebPlayback()) return
            controller().pause()
        }

        override fun onNext() {
            if (::mVod.isInitialized) mVod.nextEpisode(true)
        }

        override fun onPrev() {
            if (::mVod.isInitialized) mVod.prevEpisode(true)
        }

        override fun onStop() {
            // 原版是 finish()；我们是同页播放，收起播放器回详情、保留页面状态。
            collapsePlayer()
        }

        override fun onReplay() {
            if (::mVod.isInitialized) mVod.replay()
        }

        /** 倍速变化后持久化到 History（对齐官方 VideoActivity 的 navigationCallback.onSpeedChanged）。 */
        override fun onSpeedChanged(speed: Float) {
            if (::mVod.isInitialized) mVod.setSpeed(speed)
        }
    }

    // ---- 播放进度时钟（对齐原版 VideoActivity）：每秒驱动 mVod.onTimeChanged 续存进度/跳片头片尾/播完下一集 ----
    private val mClock = Clock.create()

    /** 收起播放器期间为 true：吞掉 stop() 引发的残留 onError，避免 fallback 改高亮/焦点/滚动。 */
    private var collapsing = false
    /** 中止查找后的短保护期：状态栏显示"已取消"，屏蔽重复返回与两段式回顶，避免用户误以为没生效而连按。 */
    private val abortGuardFlow = MutableStateFlow(false)
    /** 该片是否有未看完的播放进度，驱动详情页播放按钮显示「继续播放」。 */
    private val hasPlaybackProgressFlow = MutableStateFlow(false)
    /** 当前播放集的观看进度（0..1），供选集卡片底部进度条显示；无进度为 0f。 */
    private val playbackProgressFlow = MutableStateFlow(0f)

    // ---- 播放控制器（原版）----
    private lateinit var viewModel: VideoViewModel
    private lateinit var mVod: VodPlaybackController
    /** 当前播放会话的 History（与 controller 内部同一对象），供片头/片尾标记读写与 UI 显示。 */
    private var playbackHistory: History? = null

    // ---- 数据源（当前生效的 media，setVodId/prepareSource 会更新）----
    private var currentMedia: UnifiedMedia? = null
    private var currentVod: Vod? = null
    /** 首次详情的元信息快照（类型/地区/年份/导演/演员/简介）。换源只更新线路，元信息以首次为准。 */
    private var lockedMeta: SubscriptionDetail? = null

    // ---- Compose state ----
    private val dataFlow = MutableStateFlow<NuvioDetailData?>(null)
    private val libraryFlow = MutableStateFlow(false)
    private val currentPlayIdFlow = MutableStateFlow<String?>(null)
    private val currentPlayNameFlow = MutableStateFlow<String?>(null)
    /** 当前真正选中的线路名，由 controller 的 renderFlagSelection 回传，驱动线路 Tab 高亮。 */
    private val selectedFlagFlow = MutableStateFlow<String?>(null)
    /** 本次进入详情页时历史记录中的线路原始值（Flag.flag），用于首帧高亮与历史集跨线路定位。 */
    private var historyFlagRaw: String? = null
    private var historyFlagApplied = false
    /** 播放层选集面板的线路预览名：非空时面板展示该线路的集列表，但 controller 不起播、不切换。
     *  切回 null 时面板恢复展示正在播放的线路（selectedFlagFlow）。 */
    private var previewLineName: String? = null
    private val siteNameFlow = MutableStateFlow("")
    /** 当前状态栏文本：null 表示隐藏。仅用于 onPlaybackRequested 判断是否已有提示，显示走独立 View。 */
    private var playbackStatus: String? = null
    /** 播放器是否已出画面并盖掉详情。播放态禁用 Compose BackHandler，改由 Activity 收起播放器回详情。 */
    private val playerShownFlow = MutableStateFlow(false)
    /** 右上角的原版提示：带序号，保证连续相同原因也能逐条刷新 3 秒。 */
    private val toastFlow = MutableStateFlow<NuvioToastEvent?>(null)
    private var toastSeq = 0L
    private val requestToken = AtomicInteger(0)

    /**
     * 原版 host 语义：playId/mark 只来自外部显式指定（如搜索结果带 playId），
     * 不能把「历史集高亮」当 playId 回灌给 controller，否则详情一加载就自动起播。
     */
    private var explicitPlayId: String? = null
    private var explicitMark: String? = null

    /** 只有用户主动点播放/集/线路/换源后才允许真正起播或弹出播放器。
     *  setter 同步写 flow，供 Compose 的 BackHandler 即时禁用（消除状态栏文本的重组时序差）。 */
    private val playbackActiveFlow = MutableStateFlow(false)
    private var playbackAllowed: Boolean = false
        set(value) {
            field = value
            playbackActiveFlow.value = value
        }

    /** 播放器已真正出画面并盖掉 Compose，避免重复 showPlayer。 */
    private var playerShown = false

    /** 播放控制层的气泡弹出层是否打开：打开时返回键让位给 Compose 逐级收起，Activity 不消费。 */
    private var playerPanelOpen = false

    // ---- Nuvio 播放控制层（阶段1：骨架 + 进度条）----
    /** 控制栏显隐：播放态由方向键/OK/MENU 唤出，超时自动隐藏；详情态恒隐藏。 */
    private val controlsVisibleFlow = MutableStateFlow(false)
    /** 控制层需要的播放进度快照，由 Clock 每秒 + seek 后立即刷新。 */
    private val playerUiFlow = MutableStateFlow(NuvioPlayerUiState())
    /** 媒体信息胶囊缓存：轨道信息在缓冲/切集瞬间可能为空，保留上次结果避免闪烁。切源/切集时清空。 */
    private var cachedMediaTags: List<com.fongmi.android.tv.ui.stremio.nuvio.player.MediaInfoTag> = emptyList()
    /** 网速采样：上次累计接收字节数与时间戳，供 refreshPlayerUi 每秒算差值。 */
    private var lastRxBytes = 0L
    private var lastRxTime = 0L
    private val netSpeedFormat = java.text.DecimalFormat("#.0")
    /** 控制栏自动隐藏计时器：对齐原版 showControl 后 setR1Callback 的超时隐藏。 */
    private val controlHideHandler = Handler(Looper.getMainLooper())
    private val controlHideRunnable = Runnable {
        if (playerShown) {
            Log.i(TAG, "控制栏超时自动隐藏")
            controlsVisibleFlow.value = false
        }
    }
    /**
     * 缓冲期独立网速定时器：STATE_BUFFERING 时 mClock 被停，进度/网速刷新中断，
     * 这里另起每秒循环（对齐原版 mR3 setTraffic），保证卡顿时缓冲层网速持续更新。
     */
    private val netSpeedHandler = Handler(Looper.getMainLooper())
    private val netSpeedRunnable = object : Runnable {
        override fun run() {
            if (playerShown) refreshPlayerUi()
            netSpeedHandler.postDelayed(this, 1000)
        }
    }

    /** 启动缓冲期网速刷新（先去重，避免重复 post）。 */
    private fun startNetSpeedTicker() {
        netSpeedHandler.removeCallbacks(netSpeedRunnable)
        netSpeedHandler.postDelayed(netSpeedRunnable, 1000)
    }

    /** 停止缓冲期网速刷新。 */
    private fun stopNetSpeedTicker() {
        netSpeedHandler.removeCallbacks(netSpeedRunnable)
    }

    /** 区分用户手动换源搜索与后台自动 fallback，避免自动换源时被递归选源。 */
    private var manualSourceSearch = false

    /**
     * 每部新片最多做一次「默认源注入」：无播放记录的代理源节目，取最近 10 条播放记录里
     * 最常用的可搜索站点定向补一次真实 vodId，让详情直接命中、免去全站盲搜。
     * onNewIntent 换片时重置。
     */
    private var defaultSourceInjected = false

    // ---- 切线路看门狗 ----
    // 原版 VodPlaybackController.selectFlag()→seamless() 在历史集匹配不上时会静默 return，
    // 不发任何播放请求，状态栏于是永久停在「正在切换线路」。这里在 showSwitchLine 后起
    // 2 秒看门狗：期间没检测到 onPlaybackRequested 就强制起播该线路，失败后由原版 fallback
    // 自动推进到下一条线路；本源线路用尽后由原版 fallbackToNextSource 继续搜索并切下一个站源。
    private val switchHandler = Handler(Looper.getMainLooper())
    private var switchRunnable: Runnable? = null
    /** showSwitchLine 记下的目标线路；null 表示当前不在切线路流程。 */
    private var pendingSwitchFlag: Flag? = null
    /** 本次切线路后是否已发出真实播放请求（原版 seamless 成功或看门狗强制补播）。 */
    private var requestedAfterSwitch = false
    /** 从继续观看「从头播放」入口进入：忽略历史进度，从第一集 0 进度起播。 */
    private var startFromBeginning = false
    /** 是否正在等待本条线路的结果。 */
    private var switchWatchActive = false
    private val switchWatchdogMs = 2000L

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 纯 UI 层接管 spider/云盘的 toast 出口（原版在 App.attachBaseContext 里指向 Notify.show），
        // 原封不动转到播放页右上角浮层；onDestroy 恢复原回调，不影响其他页面。
        Runtime.setToast { text -> showNuvioToast(text) }
        // 详情页自己也调 TMDB（演员 + 视觉补齐），进程被回收后从详情页冷启时首页未初始化过，
        // 这里兜底 init，避免 TmdbPrefs.apiKey 抛「未初始化」导致补齐整段失败。
        com.fongmi.android.tv.ui.stremio.TmdbPrefs.init(this)
        val rawMedia = mediaFromIntent(intent)
        if (rawMedia == null) {
            finish()
            return
        }
        // 方案A：用上次成功播放的真实源覆盖 TMDB 代理 id，
        // 让 controller.detailContent 直接命中并走原版 History 恢复（线路/集/进度）。
        val media = applySavedSource(rawMedia)
        currentMedia = media
        playbackHistory = null
        hasPlaybackProgressFlow.value = false
        playbackProgressFlow.value = 0f
        lockedMeta = null
        explicitPlayId = media.vodPlayId?.takeIf { it.isNotBlank() }
        explicitMark = null
        startFromBeginning = intent.getBooleanExtra(EXTRA_FROM_START, false)
        Log.i(TAG, "onCreate key=${media.siteKey} id=${media.vodId} name=${media.searchTitle} playId=$explicitPlayId fromStart=$startFromBeginning")

        // 立即用元数据渲染 Hero，不等详情接口。
        dataFlow.value = NuvioDetailData(media = media)
        libraryFlow.value = KeepHelper.isKept(media)
        siteNameFlow.value = currentSiteName(media)

        // 历史播放集：episodeUrl 精确高亮，vodRemarks 跨线路 seamless 定位。
        // 「从头播放」入口跳过全部历史定位与进度，从第一集 0 进度开始。
        val history = runCatching { History.find(KeepHelper.historyKey(media)) }.getOrNull()
        // 历史线路立即灌给 UI：详情接口回来前线路 Tab 不会先闪到第一条，
        // 随后 renderFlagSelection 会用 controller 真实选中线路校正。
        history?.vodFlag?.takeIf { it.isNotBlank() }?.let {
            historyFlagRaw = it
            selectedFlagFlow.value = stripParentheses(it)
        }
        if (startFromBeginning) {
            // controller 内部按 historyKey 查库读取 position，必须把库里的进度清零才能从头播。
            // 保留 episodeUrl/vodRemarks：仍定位到上次那一集，只是进度从头（不在本集重新选集）。
            history?.let { h ->
                h.position = 0L
                h.save()
            }
        } else {
            history?.episodeUrl?.takeIf { it.isNotBlank() }?.let { currentPlayIdFlow.value = it }
            history?.vodRemarks?.takeIf { it.isNotBlank() }?.let { currentPlayNameFlow.value = it }
        }
        // 未看完的进度（position/duration 都有效且未到片尾）→ 播放按钮显示「继续播放」。
        hasPlaybackProgressFlow.value = if (startFromBeginning) false else history?.let { h ->
            h.position > 0 && h.duration > 0 && h.position < h.duration * 0.95
        } ?: false
        // 当前集卡片底部进度条：仅未看完时给 0..1 比例，其余 0f（不显示）。
        playbackProgressFlow.value = if (startFromBeginning) 0f else history?.let { h ->
            if (h.duration > 0 && h.position > 0 && h.position < h.duration * 0.95) {
                (h.position.toFloat() / h.duration).coerceIn(0f, 1f)
            } else 0f
        } ?: 0f

        // 创建原版 controller 并接上 LiveData 回调。
        viewModel = ViewModelProvider(this)[VideoViewModel::class.java]
        mVod = viewModel.createPlaybackController(this)
        // 详情/搜索是「页面数据」回调，不属于播放会话：必须用无条件 observeForever 直连。
        // 用 observeWhenServiceReady 会被 ServiceReadyObserver 按 canDispatch()（依赖 binding
        // owner / redirect / lifecycle）gate 住——重进的新 Activity 若此刻判定为 false，
        // detail/search 结果就被存成 pending 且不再派发，表现为「onSearchStarted 有、
        // renderSources/renderFlags 全无」，线路与集数永远加载不出来。
        observeForever(viewModel.detail, Observer<VodDetailResult> {
            Log.i(TAG, "onDetailResult 到达 id=${it.id} hasResult=${it.result != null}")
            mVod.onDetailResult(it)
        })
        observeForever(viewModel.search, Observer<Result> {
            Log.i(TAG, "onSearchResult 到达 list=${it.list?.size ?: -1}")
            mVod.onSearchResult(it)
        })
        // 播放/预加载结果仍走 owner 门控，避免非当前播放会话串台。
        observeWhenServiceReady(viewModel.playback, Observer<PlaybackResult<VodPlayRequest>> { mVod.onPlaybackResult(it) })
        observeWhenServiceReady(viewModel.preload, Observer<PlaybackResult<VodPlayRequest>> { mVod.onPreloadResult(it) })

        // TMDB 演员（慢）：独立异步，只补 credits，不掺进播放链路。
        loadCredits(media)

        // 挂载 Compose UI 到最小布局根容器，盖在默认 GONE 的 PlayerView 之上。
        val composeView = ComposeView(this).apply {
            id = com.fongmi.android.tv.R.id.nuvio_compose
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val data by dataFlow.collectAsStateWithLifecycle()
                val inLibrary by libraryFlow.collectAsStateWithLifecycle()
                val currentPlayId by currentPlayIdFlow.collectAsStateWithLifecycle()
                val currentPlayName by currentPlayNameFlow.collectAsStateWithLifecycle()
                val selectedFlag by selectedFlagFlow.collectAsStateWithLifecycle()
                val siteName by siteNameFlow.collectAsStateWithLifecycle()
                val playerShown by playerShownFlow.collectAsStateWithLifecycle()
                val playbackActive by playbackActiveFlow.collectAsStateWithLifecycle()
                val abortGuard by abortGuardFlow.collectAsStateWithLifecycle()
                val hasPlaybackProgress by hasPlaybackProgressFlow.collectAsStateWithLifecycle()
                val playbackProgress by playbackProgressFlow.collectAsStateWithLifecycle()
                if (data != null) {
                    NuvioDetailScreen(
                        data = data!!,
                        inLibrary = inLibrary,
                        siteName = siteName,
                        playerShown = playerShown,
                        // 用户已点播但还没出画面（查找线路/换源中）：禁用详情的两段式返回，
                        // 让返回键冒泡到 Activity.onBackInvoked() → abortSearch() 中止搜索。
                        // 用 playbackActive（点集数即同步置位）而非状态栏文本，消除第一下
                        // 返回时文本还没重组到位、BackHandler 仍 enabled 吃掉按键的问题。
                        // abortGuard：中止查找后的保护期内也禁用两段式返回，避免第二下误触回顶。
                        searching = (playbackActive && !playerShown) || abortGuard,
                        currentPlayId = currentPlayId,
                        currentPlayName = currentPlayName,
                        selectedFlagName = selectedFlag,
                        hasPlaybackProgress = hasPlaybackProgress,
                        playbackProgress = playbackProgress,
                        onPlay = { playId -> playEpisode(playId) },
                        onToggleLibrary = {
                            val media = currentMedia ?: return@NuvioDetailScreen
                            val kept = KeepHelper.toggle(media)
                            libraryFlow.value = kept
                            android.widget.Toast.makeText(
                                this@NuvioDetailActivity,
                                if (kept) NuvioStrings.get(R.string.detail_added_fav) else NuvioStrings.get(R.string.detail_removed_fav),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        },
                        onBack = { finish() },
                        // 返回键即时分发：Activity 的播放/查找状态都是普通字段，读到即最新，
                        // 不经过 flow→重组那一帧延迟，保证第一下返回就命中中止/收起。
                        onBackDispatch = { dispatchBackFromScreen() },
                        onFlagClick = { flag ->
                            Log.i(TAG, "onFlagClick name=${flag.name} hasSource=${flag.source != null}")
                            // 点线路只切视图（高亮 + 换集列表），不起播。
                            // 原起播逻辑保留备查：controller.selectFlag 末尾 seamless 会按 history
                            // 找到上次集并 selectEpisode -> startPlayback；不置 playbackAllowed=true，
                            // startPlayback 里 !playbackAllowed 会把该请求作废，只留视图切换。
                            // playbackAllowed = true
                            // updateStatusBar("正在切换线路：${flag.name}")
                            flag.source?.let { mVod.selectFlag(it) }
                        },
                        onEpisodeClick = { ep ->
                            Log.i(TAG, "onEpisodeClick name=${ep.name} hasSource=${ep.source != null} playId=${ep.playId}")
                            playbackAllowed = true
                            updateStatusBar(NuvioStrings.get(R.string.detail_preparing))
                            ep.source?.let { mVod.selectEpisode(it) } ?: playEpisode(ep.playId)
                        }
                    )
                }
            }
        }
        playerBinding.nuvioRoot.addView(composeView)

        // Nuvio 播放控制层：独立 ComposeView，盖在 PlayerView 和详情层之上。
        // 只在真正播放（playerShown=true）时才可见，其余时刻整层 GONE，不抢焦点、不遮画面。
        val playerUiView = ComposeView(this).apply {
            id = com.fongmi.android.tv.R.id.nuvio_player_ui
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val ui by playerUiFlow.collectAsStateWithLifecycle()
                val controlsVisible by controlsVisibleFlow.collectAsStateWithLifecycle()
                NuvioPlayerOverlay(
                    state = ui,
                    controlsVisible = controlsVisible,
                    onSeekBy = { delta -> seekUi(delta) },
                    onSeekTo = { position -> seekUiTo(position) },
                    onBack = { dispatchBackFromScreen() },
                    onAction = { action -> onPlayerAction(action) },
                    onMoreAction = { action -> onPlayerMoreAction(action) },
                    onSelectEpisode = { name -> onSelectPlayerEpisode(name) },
                    onSelectFlag = { name -> onSelectPlayerFlag(name) },
                    onSwitchSource = { onSwitchSource() },
                    onSelectScale = { index -> onSelectScale(index) },
                    onSelectPlayer = { index -> onSelectPlayer(index) },
                    onSelectDecoder = { index -> onSelectDecoder(index) },
                    onAdjustMark = { action, delta -> onAdjustMark(action, delta) },
                    onResetMark = { action -> onResetMark(action) },
                    onPanelStateChanged = { open -> playerPanelOpen = open }
                )
            }
        }
        playerBinding.nuvioRoot.addView(playerUiView)

        // 右上角原版提示层：独立于控制栏显隐，无内容时不绘制、不抢焦点。
        val toastView = ComposeView(this).apply {
            id = com.fongmi.android.tv.R.id.nuvio_toast
            isFocusable = false
            isClickable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val toastEvent by toastFlow.collectAsStateWithLifecycle()
                NuvioToastOverlay(toastEvent) { toastFlow.value = null }
            }
        }
        playerBinding.nuvioRoot.addView(toastView)
    }

    /**
     * 与原版 VideoActivity 一样处理复用：Activity 没被销毁时再次点同一条目，
     * 必须换掉 media 并重新 checkId，否则会停在上一部片的「加载线路」状态。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isFinishing) return
        val rawMedia = mediaFromIntent(intent) ?: return
        setIntent(intent)
        val media = applySavedSource(rawMedia)
        currentMedia = media
        playbackHistory = null
        hasPlaybackProgressFlow.value = false
        playbackProgressFlow.value = 0f
        lockedMeta = null
        defaultSourceInjected = false
        explicitPlayId = media.vodPlayId?.takeIf { it.isNotBlank() }
        explicitMark = null
        playbackAllowed = false
        updateStatusBar(null)
        requestToken.incrementAndGet()
        dataFlow.value = NuvioDetailData(media = media)
        libraryFlow.value = KeepHelper.isKept(media)
        siteNameFlow.value = currentSiteName(media)
        currentPlayIdFlow.value = null
        currentPlayNameFlow.value = null
        selectedFlagFlow.value = null
        previewLineName = null
        // 换片后重新补齐 TMDB 演员 + 视觉信息（token 已在上面自增，旧请求作废）。
        loadCredits(media)
        if (::mVod.isInitialized) {
            mVod.reset()
            mVod.onPlaybackServiceReady()
            checkIdWithConfig()
        }
        Log.i(TAG, "onNewIntent key=${media.siteKey} id=${media.vodId} name=${media.searchTitle}")
    }

    // ---------------- PlaybackActivity 骨架方法 ----------------
    override fun getBinding(): ViewBinding {
        playerBinding = ActivityNuvioPlayerBinding.inflate(layoutInflater)
        return playerBinding
    }
    override fun getPlayerView(): PlayerView = playerBinding.player
    override fun getSeekView(): PlayerSeekView = playerBinding.seek
    override fun getPlaybackKey(): String = KeepHelper.historyKey(currentMedia)
    override fun getNavigationCallback(): PlaybackService.NavigationCallback = navigationCallback

    /** 起播/切集时恢复上次倍速（对齐官方 VideoActivity.initialPlaybackSpeed）。 */
    override fun initialPlaybackSpeed(): Float? =
        currentMedia?.let { History.find(KeepHelper.historyKey(it)) }?.speed

    /** Service 连上后触发 controller 取详情（对齐 VideoActivity.onServiceConnected）。 */
    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "onServiceConnected checkId key=${getVodKey()} id=${getVodId()} detailLoaded=${dataFlow.value?.detailLoaded}")
        mVod.onPlaybackServiceReady()
        checkIdWithConfig()
    }

    /**
     * 兜底：仅当 VodConfig.sites 异常为空时（如首次冷启动或外部清空），
     * 在 IO 线程重载配置后再 checkId，避免线路加载不出来。
     * 常规场景下 StremioHomeActivity 常驻会阻止 releaseResources() 销毁配置，不会走到这里。
     */
    private fun checkIdWithConfig() {
        lifecycleScope.launch {
            // 配置为空时先在 IO 兜底重载（对齐原方案），再决定默认源。
            if (VodConfig.get().sites.isEmpty()) {
                Log.i(TAG, "sites 为空，IO 线程兜底重载配置后 checkId")
                withContext(Dispatchers.IO) { VodConfig.get().init().ensureLoaded() }
                Log.i(TAG, "配置兜底重载完成 sites=${VodConfig.get().sites.size}")
            }
            // 无播放记录的代理源节目：用最近 10 条里最常用的可搜索站点定向补一次真实 vodId。
            // 只做一次且只在这部片未起播时做，失败保持原样走原版全站兜底。
            val token = requestToken.get()
            if (!defaultSourceInjected && !playbackAllowed && !isFinishing) {
                defaultSourceInjected = true
                injectDefaultSource()?.let { resolved ->
                    if (token == requestToken.get() && !isFinishing) {
                        currentMedia = resolved
                        dataFlow.value = dataFlow.value?.copy(media = resolved) ?: NuvioDetailData(media = resolved)
                        siteNameFlow.value = currentSiteName(resolved)
                        Log.i(TAG, "默认源注入 ${resolved.siteKey}/${resolved.vodId}")
                    }
                }
            }
            if (!isFinishing && ::mVod.isInitialized) mVod.checkId()
        }
    }

    /**
     * 无播放记录节目默认源：统计最近 10 条 History 的 siteKey，取出现最多、且当前配置里
     * 仍「可换源+可搜索」的站点，用片名定向 searchContent 一次，命中名称最匹配的 Vod 就
     * 用它的真实 id 覆盖代理 vodId。返回 null 表示不适用/未命中，调用方保持原样。
     * 需在 IO 线程调用（searchContent 是同步阻塞 HTTP）。
     */
    private fun injectDefaultSource(): UnifiedMedia? {
        val media = currentMedia ?: return null
        // 只对「无有效 vodId 的代理源」生效；有本地成功映射或真实 id 的片子不动。
        if (NuvioSourceMapping.load(media.id) != null) return null
        val id = media.vodId.orEmpty()
        if (id.isNotBlank() && !id.startsWith("msearch:")) return null
        val keyword = media.searchTitle.ifBlank { media.title }
        if (keyword.isBlank()) return null

        // 该片自己的播放记录存在 → 由原版 History 恢复链路负责，不介入。
        if (History.find(KeepHelper.historyKey(media)) != null) return null

        val sites = VodConfig.get().sites
        val byKey = sites.associateBy { it.key }
        // 最近 10 条里出现次数最多的可用站点（可换源 + 可搜索）。
        val topKey = History.get()
            .take(10)
            .mapNotNull { it.siteKey.takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
            .filterKeys { byKey[it]?.isChangeable == true && byKey[it]?.isSearchable == true }
            .maxByOrNull { it.value }
            ?.key ?: run {
                Log.i(TAG, "默认源注入：最近 10 条无可用站点，跳过")
                return null
            }
        val site = byKey[topKey] ?: return null
        Log.i(TAG, "默认源注入：最常用站点=$topKey 片名=$keyword 定向搜索")

        return runCatching {
            val result = SiteApi.searchContent(site, keyword, true, "1")
            val list = result.list
            // 优先完全同名，其次包含片名；兜底取第一条非空 id。
            val match = list.firstOrNull { it.name == keyword }
                ?: list.firstOrNull { it.name.contains(keyword) }
                ?: list.firstOrNull { it.id.isNotBlank() }
                ?: return@runCatching null
            if (match.id.isBlank()) return@runCatching null
            media.copy(siteKey = site.key, vodId = match.id)
        }.onFailure { Log.w(TAG, "默认源注入 定向搜索失败：${it.message}") }.getOrNull()
    }

    /**
     * PlaybackActivity 在 onResume/onPrepare 里会把 PlayerView 设成 VISIBLE，
     * 这里在用户点播放前强制收回去，保持 CatTV 那种「播放器默认不可见」。
     */
    override fun onResume() {
        super.onResume()
        if (!playbackAllowed) {
            playerShown = false
            playerShownFlow.value = false
            playerBinding.player.visibility = View.GONE
            playerBinding.seek.visibility = View.GONE
            playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_compose)?.visibility = View.VISIBLE
        }
    }

    // ---------------- 展示层：TMDB 演员 + 视觉元数据 ----------------
    /** TMDB 演员与视觉信息独立异步补齐：慢也不阻塞线路渲染，换片后旧请求作废。 */
    private fun loadCredits(media: UnifiedMedia) {
        val token = requestToken.incrementAndGet()
        lifecycleScope.launch {
            val repository = NuvioDetailRepository(this@NuvioDetailActivity)
            val (enriched, credits) = withContext(Dispatchers.IO) {
                repository.enrichVisual(media) to repository.loadCredits(media)
            }
            if (token != requestToken.get()) return@launch
            // 视觉补齐：只回灌展示字段，不动 siteKey/vodId/playId（播放链路以 currentMedia 为准）。
            if (enriched !== media) {
                val base = currentMedia ?: media
                val merged = base.copy(
                    posterUrl = enriched.posterUrl ?: base.posterUrl,
                    backdropUrl = enriched.backdropUrl ?: base.backdropUrl,
                    logoUrl = enriched.logoUrl ?: base.logoUrl,
                    overview = enriched.overview.ifBlank { base.overview },
                    year = enriched.year.ifBlank { base.year },
                    rating = if (enriched.rating > 0f) enriched.rating else base.rating,
                    ageRating = enriched.ageRating ?: base.ageRating,
                    mediaLabel = base.mediaLabel.ifBlank { enriched.mediaLabel },
                    genreText = enriched.genreText.ifBlank { base.genreText },
                    runtimeText = enriched.runtimeText.ifBlank { base.runtimeText }
                )
                currentMedia = merged
                dataFlow.value = dataFlow.value?.copy(media = merged) ?: NuvioDetailData(media = merged)
            }
            if (credits != null) dataFlow.value = dataFlow.value?.copy(credits = credits)
        }
    }

    /** Compose 点「播放 / 继续播放」（Hero 大按钮）：优先从上次线路对应集起播。 */
    private fun playEpisode(playId: String?) {
        playbackAllowed = true
        updateStatusBar(NuvioStrings.get(R.string.detail_preparing))
        val flags = currentVod?.flags?.takeIf { it.isNotEmpty() } ?: return
        // 优先 controller 当前线路（历史恢复后即上次线路），其次历史 vodFlag、UI 高亮线路。
        val preferred = flags.firstOrNull { it.isSelected() }
            ?: flags.firstOrNull { it.matchesHistoryFlag(historyFlagRaw) }
            ?: flags.firstOrNull {
                stripParentheses(if (it.show.orEmpty().isNotBlank()) it.show else it.flag.orEmpty()) == selectedFlagFlow.value
            }
            ?: flags.firstOrNull()
            ?: return
        fun findEpisode(flag: Flag): Episode? = if (playId.isNullOrBlank()) flag.episodes.firstOrNull()
            else flag.episodes.firstOrNull { it.url == playId || it.name == playId }
        // 首选线路找不到该集时跨线路精确匹配，避免历史线路失效后静默回退到第一条线路第一集。
        val (targetFlag, targetEp) = findEpisode(preferred)?.let { preferred to it }
            ?: flags.asSequence().mapNotNull { flag -> findEpisode(flag)?.let { flag to it } }.firstOrNull()
            ?: run {
                val fallback = flags.firstOrNull { it.isSelected() } ?: preferred
                val first = fallback.episodes.firstOrNull() ?: return
                fallback to first
            }
        // controller.selectEpisode 基于 state 当前线路构造请求，跨线路点集需先切线路。
        if (!targetFlag.isSelected()) {
            showSwitchLine(targetFlag)
            mVod.selectFlag(targetFlag)
        }
        mVod.selectEpisode(targetEp)
    }

    // ---------------- VodPlaybackHost：数据 getter ----------------
    override fun getVodKey(): String = currentMedia?.siteKey.orEmpty()
    override fun getVodId(): String = currentMedia?.vodId.orEmpty()
    override fun setVodId(id: String) {
        currentMedia = currentMedia?.copy(vodId = id)
        updateNavigationKeyCompat()
    }
    override fun getVodName(): String = currentMedia?.searchTitle?.ifBlank { currentMedia?.title }.orEmpty()
    override fun getVodPic(): String = currentMedia?.posterUrl ?: currentMedia?.vodPic.orEmpty()
    override fun getVodMark(): String = explicitMark.orEmpty()
    override fun getVodPlayId(): String = explicitPlayId.orEmpty()
    override fun clearVodPlayId() { explicitPlayId = null }
    override fun getHistoryKey(): String = KeepHelper.historyKey(currentMedia)

    // ---------------- VodPlaybackHost：页面/播放器状态 ----------------
    // 订阅的 changeable 禁止的是「跨站换源」；同一站源内依次试下一条线路不算跨站。
    // isSiteChangeable() 全项目仅被 VodFallbackPolicy.fallbackToNextLineOrSource() 首行调用：
    // 返回 true 时底座先走 fallbackToNextLine() 并立即返回，不会跨站；线路用尽才会 fallbackToNextSource()。
    // 因此纯 UI 层即可先试完本源所有线路，试完后完全尊重订阅声明，禁止跨站时收尾停转圈并友好提醒。
    override fun isSiteChangeable(): Boolean {
        val flags = dataFlow.value?.flags.orEmpty().mapNotNull { it.source }
        val currentIndex = flags.indexOfFirst { it.isSelected() }
            .let { if (it >= 0) it else flags.indexOfFirst { flag ->
                stripParentheses(if (flag.show.isNotBlank()) flag.show else flag.flag) == selectedFlagFlow.value
            } }
            .let { if (it >= 0) it else 0 } // 对齐 VodPlaybackState.getFlagPosition() 无选中时返回 0
        if (flags.isNotEmpty() && currentIndex + 1 < flags.size) return true
        val siteChangeable = runCatching {
            VodConfig.get().getSite(currentMedia?.siteKey.orEmpty()).isChangeable
        }.getOrDefault(false)
        if (!siteChangeable) {
            // 本源线路已全部尝试且订阅禁止跨站换源：关掉加载状态栏，避免一直转圈。
            updateStatusBar(null)
            if (playbackAllowed) {
                val site = siteNameFlow.value.ifBlank { currentMedia?.siteKey.orEmpty() }
                Log.i(TAG, "本源线路已试完且订阅禁止换源 site=$site，停止状态栏转圈")
                val tip = if (site.isNotBlank()) NuvioStrings.get(R.string.detail_lines_exhausted, site) else NuvioStrings.get(R.string.detail_lines_exhausted_generic)
                showNuvioToast(tip, 6000L)
            }
        }
        return siteChangeable
    }
    override fun isFromCollect(): Boolean = false
    override fun isHostFinishing(): Boolean = isFinishing || isDestroyed
    override fun isPlayerEmpty(): Boolean = player().isEmpty()
    override fun hasPlaybackSession(): Boolean = hasActivePlaybackSession()
    override fun isLivePlayback(): Boolean = false
    override fun canTrackPlaybackProgress(): Boolean = isPlaybackCurrent && player().isVod
    override fun isIsoNavigationPlayback(): Boolean = super<PlaybackActivity>.isIsoNavigationPlayback()
    override fun openPush(target: String) = super<VodPlaybackHost>.openPush(target)
    override fun canPreloadNext(): Boolean = false
    override fun isPlayerPlaying(): Boolean = isPlaybackCurrent && player().isPlaying()
    override fun getPlayerPosition(): Long = getActivePlaybackPosition()
    override fun getPlayerDuration(): Long = getActivePlaybackDuration()
    override fun usePushId(id: String) {
        currentMedia = currentMedia?.copy(siteKey = SiteApi.PUSH, vodId = id)
    }

    // ---------------- VodPlaybackHost：播放控制 ----------------
    override fun onPlaybackRequested() {
        // 原版 requestPlayer() 真正发起播放地址请求时回调：这是「seamless 未静默早退」的可靠信号。
        // 记录后看门狗不会再强制补播，避免重复请求。
        if (switchWatchActive) {
            Log.i(TAG, "onPlaybackRequested 切线路已真正起播，撤销看门狗")
            requestedAfterSwitch = true
            cancelSwitchWatchdog()
        }
        // 只在用户已点播后显示，避免详情页加载/历史恢复阶段误弹状态条。
        if (playbackAllowed && playbackStatus == null) updateStatusBar(NuvioStrings.get(R.string.detail_preparing))
    }
    override fun prepareSource(item: Vod) {
        currentVod = item
        currentMedia = currentMedia?.copy(
            siteKey = item.siteKey.ifBlank { currentMedia?.siteKey },
            vodId = item.id.ifBlank { currentMedia?.vodId }
        )
        siteNameFlow.value = currentSiteName(currentMedia)
        player().reset()
        player().stop()
    }
    override fun stopPlaybackForRefresh() {
        // 对齐原版：换线/重建播放器期间暂停进度回调，READY 时再由 onStateChanged 挂回。
        mClock.setCallback(null)
    }
    override fun resetPlaybackForError(msg: String) {}
    override fun replay(position: Long) { replayWebPlayback(position); player().replay(position) }
    override fun seekPlayback(position: Long) {
        val current = getActivePlaybackPosition()
        if (current >= 0) seekTo(position - current)
    }
    override fun startPlayback(result: Result, useParse: Boolean, startPositionMs: Long, metadata: MediaMetadata) {
        Log.i(TAG, "startPlayback allowed=$playbackAllowed url=${result.getRealUrl()} msg=${result.getMsg()}")
        if (!playbackAllowed) {
            // 详情页加载阶段 controller 会按历史集自动选集并请求播放地址。
            // 用户没点播时这次请求整体作废：不弹播放器，也绝不能调 playbackError——
            // 否则会触发「坏地址 → fallback 换源 → 又坏地址 → 又换源」的无限循环，
            // 既让状态栏全程被 playbackAllowed=false 屏蔽，又让 controller 一直 busy
            // 导致点击被淹没、退出重进卡在「正在加载播放线路」。
            Log.i(TAG, "startPlayback 自动恢复请求作废（用户未点播），不触发 fallback")
            return
        }
        // 不再在这里 showPlayer：失败结果也会先走到这里，切 UI 会造成「空播放器」闪现。
        // 只有 onPrepare() 确认播放器真正准备好后才把 Compose 换成 PlayerView。
        val timeout = runCatching { VodConfig.get().getSite(currentMedia?.siteKey.orEmpty()).timeout }.getOrDefault(30000L)
        startPlayer(getHistoryKey(), result, useParse, timeout, startPositionMs, metadata)
    }

    /** 原版 VideoActivity 的错误出口：交给 controller 切下一条线路/换源。 */
    override fun onError(msg: String) {
        // 收起播放器期间 stop()/cancelContent() 会抛残留错误，吞掉，绝不能触发 fallback——
        // 否则换线会改 renderEpisodeSelection 高亮、重置焦点/滚动，表现为「返回后页面跳了」。
        if (collapsing) {
            Log.i(TAG, "onError 收起中忽略 msg=$msg")
            return
        }
        Log.w(TAG, "onError msg=$msg  pending=${pendingSwitchFlag?.show} active=$switchWatchActive")
        if (!::mVod.isInitialized) return
        // 关键：错误必须交回原版 fallback。原版 fallbackToNextLineOrSource() 会先切本源下一条线路，
        // 线路用尽后自动搜索并切下一个站源。之前在这里按「本源最后一条线路」提前 return，
        // 把「本源线路用尽」误当成「所有站源用尽」，导致只切一个源就卡住。
        if (playbackAllowed) {
            // 原版解码/播放错误原文弹右上角，3 秒自动消失；状态栏只保留推进提示。
            if (msg.isNotBlank()) showNuvioToast(msg)
            updateStatusBar(NuvioStrings.get(R.string.detail_play_failed_try))
        }
        mVod.playbackError(msg)
    }

    /** 仅撤销定时器，不改变 pending 状态（onPlaybackRequested 用：线路已起播，但保留 pending 供后续失败判定）。 */
    private fun cancelSwitchWatchdog() {
        switchRunnable?.let { switchHandler.removeCallbacks(it) }
        switchRunnable = null
    }

    /** 撤销看门狗并复位切线路状态；出画面/中止/收起/换源时调用。 */
    private fun clearSwitchWatch() {
        cancelSwitchWatchdog()
        pendingSwitchFlag = null
        requestedAfterSwitch = false
        switchWatchActive = false
    }

    /**
     * onPrepare 只代表播放器 prepare 成功，坏地址（如返回非 m3u8）也会假 prepare，
     * 所以这里不 showPlayer，也不清状态——交给 onVideoSizeChanged 确认真正有画面再切。
     */
    override fun onPrepare() {
        super.onPrepare()
    }

    /**
     * 真正出画面（视频宽高有效）时才把 Compose 换成 PlayerView 并清掉状态条。
     * 坏地址/解码失败不会走到这里，状态条得以持续显示 fallback 全过程。
     */
    override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
        super.onVideoSizeChanged(size)
        if (!playbackAllowed || size.width <= 0 || size.height <= 0) return
        // 新画面（首次起播/切集/换源）：清掉上一集的媒体信息缓存，立即按新轨道重取。
        cachedMediaTags = emptyList()
        refreshPlayerUi()
        // 真正出画面：本次切线路成功，撤销看门狗，避免后续失败被误判成「最后一条线路」。
        clearSwitchWatch()
        // 出画面即代表准备完成：无论首次起播还是通知栏切集（playerShown 已 true），
        // 都要清掉 onPlaybackRequested 设的NuvioStrings.get(R.string.detail_preparing)，否则切集时状态栏卡住不消失。
        updateStatusBar(null)
        if (playerShown) return
        Log.i(TAG, "onVideoSizeChanged 真正出画面 ${size.width}x${size.height} → showPlayer")
        // 起播成功：记下本次真实命中的源，供下次进同一部片直接命中，跳过全站搜索。
        currentMedia?.let {
            NuvioSourceMapping.save(it.id, it.siteKey.orEmpty(), it.vodId.orEmpty())
            Log.i(TAG, "saveSourceMapping id=${it.id} site=${it.siteKey} vod=${it.vodId}")
        }
        showPlayer()
    }

    // ---------------- Clock：对齐原版 VideoActivity 的每秒进度回调 ----------------
    /** 播放器缓冲/播完时暂停进度回调，READY 时恢复——与原版 onStateChanged 一致。 */
    override fun onStateChanged(state: Int) {
        super.onStateChanged(state)
        when (state) {
            androidx.media3.common.Player.STATE_BUFFERING -> {
                mClock.setCallback(null)
                // 立即刷一帧把 buffering=true 推出去，并起独立定时器持续刷新网速；
                // 否则 Clock 已停、控制栏又隐藏，缓冲层既出现不了也不更新。
                refreshPlayerUi()
                startNetSpeedTicker()
            }
            androidx.media3.common.Player.STATE_ENDED -> {
                mClock.setCallback(null)
                stopNetSpeedTicker()
                // 对齐原版 VideoActivity：web 播放结束时在这里触发下一集；
                // 原生播放由基类 PlaybackActivity.onEvents 检测 STATE_ENDED 调 onPlaybackEnded。
                if (isWebPlaybackActive()) onPlaybackEnded()
            }
            androidx.media3.common.Player.STATE_READY -> {
                stopNetSpeedTicker()
                refreshPlayerUi() // 撤掉缓冲层
                if (playbackAllowed && !collapsing) mClock.setCallback(this)
            }
        }
    }

    /**
     * 原生播放结束（基类 onEvents 检测 STATE_ENDED）与 web 播放结束（onStateChanged 分支）都汇聚到这里。
     * 对齐原版 VideoActivity.onPlaybackEnded → controller.playbackEnded → nextEpisode(true)。
     * Nuvio 是同页播放，无 ExternalPlayback.returnsResult 回传场景，故直接切下一集。
     */
    override fun onPlaybackEnded() {
        if (::mVod.isInitialized) mVod.playbackEnded()
    }

    /** 每秒由 Clock 触发：续存进度、片头片尾跳过、播完下一集，全部交给原版 controller。 */
    override fun onTimeChanged(time: Long) {
        // 控制层进度条每秒刷新（放在 gate 之前，缓冲态也能拿到已缓冲进度）。
        refreshPlayerUi()
        if (!canTrackPlaybackProgress()) return
        val position = getPlayerPosition()
        val duration = getPlayerDuration()
        if (position < 0) return
        if (::mVod.isInitialized) mVod.onTimeChanged(time, position, duration)
    }

    override fun onStart() {
        super.onStart()
        mClock.stop().start()
    }

    override fun onStop() {
        // 退到后台同样保存一次进度（对齐原版 onStop）。
        if (::mVod.isInitialized && isPlaybackCurrent && !collapsing) {
            mVod.saveHistory(false, System.currentTimeMillis(), getActivePlaybackPosition(), getActivePlaybackDuration())
        }
        super.onStop()
    }

    override fun onDestroy() {
        // 恢复原版全局 toast 出口，避免后续页面继续走播放页右上角浮层。
        Runtime.setToast { text -> App.post { Notify.show(text) } }
        toastFlow.value = null
        hideControls()
        stopNetSpeedTicker()
        mClock.release()
        super.onDestroy()
    }

    override fun preloadPlayback(result: Result, startPositionMs: Long, metadata: MediaMetadata, request: VodPlayRequest): Boolean = false
    override fun clearPreload() {}

    /** 起播时把当前片尾时长交给原生播放器裁剪，对齐原版 VideoActivity。 */
    override fun endingDurationMs(): Long = playbackHistory?.ending ?: 0L

    override fun setPlaybackEnding(endingMs: Long) {
        if (isNativePlaybackCurrent && playerShown) player().setEnding(endingMs)
    }

    override fun isPlaybackEndingManaged(): Boolean = isNativePlaybackCurrent && player().isEndingManaged()

    /**
     * 起播阶段的自动提示静默门控：播放器还没真正出画面（playerShown=false）时，
     * 上面正在转圈查找线路，此时下方再 constantly 弹 toast（弹幕加载成功/失败等）很干扰。
     * 只有出画面后才弹。用户主动操作的反馈（开关弹幕、设片头片尾、切引擎等）不走这里，照常提示。
     */
    private fun notifyIfShown(text: String) {
        if (playerShown) Notify.show(text)
    }

    /**
     * 起播时自动挂载弹幕：站点解析自带弹幕优先；站点没有时才查外部接口，
     * 且必须从候选中选出与当前片名/集数一致的一条，避免接口首条串到别的节目。
     */
    override fun loadDanmaku(result: Result, history: History, episode: Episode) {
        // 只在当前原生播放、且仍属于该 result 时才接弹幕与提示，避免切集/换源后旧请求串味。
        fun isCurrent() = isNativePlaybackCurrent && ::mVod.isInitialized && mVod.isCurrentResult(result)

        // ① 站点解析已带弹幕：PlaySpec 起播时已默认选中第一条，自动加载不再用接口覆盖/叠加。
        if (result.danmaku.isNotEmpty()) {
            if (isCurrent()) notifyIfShown(NuvioStrings.get(R.string.detail_danmaku_loaded))
            return
        }

        // ② 站点没有弹幕才查外部接口。
        if (!DanmakuApi.canSearch()) return
        DanmakuApi.search(history.vodName, episode.name,
            { items ->
                if (!isCurrent()) return@search
                if (items.isNullOrEmpty()) {
                    notifyIfShown(NuvioStrings.get(R.string.detail_danmaku_no_match))
                    return@search
                }
                val ranked = items.map { it to danmakuMatchScore(it, history.vodName, episode.name) }
                    .sortedByDescending { it.second }
                Log.i(
                    TAG,
                    "弹幕候选 title=${history.vodName} episode=${episode.name} " +
                        "top=${ranked.take(3).map { "${it.first.name}:${it.second}" }}"
                )
                val best = ranked.firstOrNull { it.second >= 100 }
                if (best == null) {
                    Log.i(
                        TAG,
                        "弹幕候选均不匹配 title=${history.vodName} episode=${episode.name} " +
                            "candidates=${items.map { it.name }} scores=${ranked.map { it.second }}"
                    )
                    notifyIfShown(NuvioStrings.get(R.string.detail_danmaku_no_match))
                    return@search
                }
                player().setDanmaku(best.first)
                Log.i(TAG, "弹幕匹配成功 name=${best.first.name} score=${best.second}")
                notifyIfShown(NuvioStrings.get(R.string.detail_danmaku_loaded))
            },
            { _ -> if (isCurrent()) notifyIfShown(NuvioStrings.get(R.string.detail_danmaku_load_failed)) }
        )
    }

    /** 弹幕候选打分：片名/集数都一致才算高置信；分数低于 100 不自动挂载。 */
    private fun danmakuMatchScore(item: Danmaku, title: String, episode: String): Int {
        val name = item.name.ifBlank { item.url }
        if (name.isBlank()) return Int.MIN_VALUE / 4
        val normalizedName = danmakuNormalize(name)
        val normalizedTitle = danmakuNormalize(title)
        val normalizedEpisode = danmakuNormalize(episode)
        if (normalizedName.isEmpty() || normalizedTitle.isEmpty()) return Int.MIN_VALUE / 4

        var score = when {
            normalizedName == normalizedTitle -> 90
            normalizedName.startsWith(normalizedTitle) -> 75
            normalizedName.contains(normalizedTitle) -> 60
            normalizedTitle.contains(normalizedName) -> 40
            else -> -40
        }

        val expectedNumbers = danmakuNumbers(episode)
        val actualNumbers = danmakuNumbers(name)
        if (expectedNumbers.isNotEmpty()) {
            score += when {
                actualNumbers == expectedNumbers -> 100
                expectedNumbers.all { it in actualNumbers } -> 60
                else -> -200
            }
        } else if (normalizedEpisode.isNotEmpty()) {
            score += if (normalizedName.contains(normalizedEpisode)) 60 else -100
        }

        // 集号一致也可能是花絮/预告；这类不是正片弹幕，直接判为不匹配。
        if (danmakuIsExtra(name)) score -= 120
        return score
    }

    /** 片名/集号之外的非正片标记，命中后不自动挂载。 */
    private fun danmakuIsExtra(name: String): Boolean {
        val normalized = danmakuNormalize(name)
        return listOf("花絮", "预告", "幕后", "采访", "彩蛋", "片花", "特辑", "看点", "片段", "解说", "reaction")
            .any { normalized.contains(danmakuNormalize(it)) }
    }

    /** 繁简统一、全角转半角、去标点，用于弹幕候选的片名/集名比对。 */
    private fun danmakuNormalize(text: String): String {
        val converted = danmakuConvertWidth(Trans.t2s(text))
        return buildString(converted.length) {
            converted.forEach { ch -> if (ch.isLetterOrDigit()) append(ch.lowercaseChar()) }
        }
    }

    /** 提取集号数字并去掉前导零，"第01集" 与 "第1集" 视为同一集。 */
    private fun danmakuNumbers(text: String): Set<String> {
        val converted = danmakuConvertWidth(Trans.t2s(text))
        return Regex("\\d+").findAll(converted)
            .map { it.value.toIntOrNull()?.toString() ?: it.value }
            .toSet()
    }

    private fun danmakuConvertWidth(text: String): String = buildString(text.length) {
        text.forEach { ch ->
            append(if (ch.code in 0xFF01..0xFF5E) (ch.code - 0xFEE0).toChar() else ch)
        }
    }

    /** 真正出画面后才显示播放器：详情 Compose 隐藏、PlayerView 显示、控制层接管、状态条清除。 */
    private fun showPlayer() {
        Log.i(TAG, "showPlayer")
        playerShown = true
        playerShownFlow.value = true
        updateStatusBar(null)
        playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_compose)?.visibility = View.GONE
        playerBinding.player.visibility = View.VISIBLE
        // 默认进度条先隐藏，由 Nuvio 自定义控制层接管（布局里初始也是 gone）。
        playerBinding.seek.visibility = View.GONE
        // 控制层显示并立刻刷一帧进度，再唤出控制栏启动超时隐藏。
        playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_player_ui)?.visibility = View.VISIBLE
        refreshPlayerUi()
        showControls()
    }

    // ---------------- Nuvio 播放控制层：显隐 / 进度 / seek ----------------
    /** 唤出控制栏并重启超时隐藏；非播放态忽略。 */
    private fun showControls() {
        if (!playerShown) return
        controlsVisibleFlow.value = true
        controlHideHandler.removeCallbacks(controlHideRunnable)
        controlHideHandler.postDelayed(controlHideRunnable, 5000)
    }

    /** 收起控制栏（切回详情/中止时调用），并清掉待执行的隐藏任务。 */
    private fun hideControls() {
        controlsVisibleFlow.value = false
        controlHideHandler.removeCallbacks(controlHideRunnable)
    }

    /** 隐藏整个控制层 ComposeView（播放态结束）：GONE 后不遮画面、不抢焦点。 */
    private fun hidePlayerUi() {
        hideControls()
        stopNetSpeedTicker()
        if (::playerBinding.isInitialized) {
            playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_player_ui)?.visibility = View.GONE
        }
    }

    /**
     * 采样本应用进程的实时下行网速（对齐原版 Traffic.getSpeed 的算法，纯胶水层实现）。
     * 由 Clock 每秒调用一次；首次或不支持时返回空串。
     */
    private fun sampleNetSpeed(): String {
        if (android.net.TrafficStats.getUidRxBytes(applicationInfo.uid) == android.net.TrafficStats.UNSUPPORTED.toLong()) return ""
        val now = System.currentTimeMillis()
        val bytes = android.net.TrafficStats.getUidRxBytes(applicationInfo.uid) / 1024
        val speed = if (lastRxTime > 0) (bytes - lastRxBytes).coerceAtLeast(0) * 1000 / Math.max(now - lastRxTime, 1) else 0L
        lastRxBytes = bytes
        lastRxTime = now
        return if (speed < 1000) "$speed KB/s" else "${netSpeedFormat.format(speed / 1024f)} MB/s"
    }

    /**
     * 刷一帧控制层进度快照：位置/时长/缓冲/播放态/片名/站名/网速。
     * Channel 与 network 播放统一走 getActivePlaybackXxx，web 播放同样有映射，不必特判。
     */
    private fun refreshPlayerUi() {
        if (!::mVod.isInitialized || !playerShown) return
        val position = getActivePlaybackPosition().coerceAtLeast(0)
        val duration = getActivePlaybackDuration().coerceAtLeast(0)
        val buffered = runCatching { player().getPlayer().bufferedPosition }.getOrDefault(0).coerceAtLeast(0)
        val scaleLabels = resources.getStringArray(com.fongmi.android.tv.R.array.select_scale)
        val scaleIndex = com.fongmi.android.tv.setting.PlayerSetting.getScale()
        // 媒体信息胶囊：仅在原生播放有轨道时提取；空结果保留上次缓存，避免缓冲/切集瞬间闪没。
        val extracted = runCatching {
            if (isNativePlaybackCurrent) {
                com.fongmi.android.tv.ui.stremio.nuvio.player.MediaInfoTags.extract(player(), player().getUrl())
            } else emptyList()
        }.getOrDefault(emptyList())
        if (extracted.isNotEmpty()) cachedMediaTags = extracted
        playerUiFlow.value = playerUiFlow.value.copy(
            positionMs = position,
            durationMs = duration,
            bufferedMs = buffered,
            playing = isPlaybackCurrent && player().isPlaying(),
            title = currentPlayNameFlow.value ?: currentMedia?.title.orEmpty(),
            // logo 缺失时回退显示详情页节目名称（不是当前集名）。
            programTitle = currentMedia?.title.orEmpty(),
            logoUrl = currentMedia?.logoUrl.orEmpty(),
            siteName = siteNameFlow.value,
            netSpeed = sampleNetSpeed(),
            buffering = runCatching {
                player().getPlayer().playbackState == androidx.media3.common.Player.STATE_BUFFERING
            }.getOrDefault(false),
            repeatOne = player().isRepeatOne(),
            speed = runCatching { player().getSpeed() }.getOrDefault(1f),
            scaleLabel = scaleLabels.getOrNull(scaleIndex).orEmpty(),
            scaleIndex = scaleIndex,
            // 播放器：只列当前可用引擎（MPV 未安装则只有 ExoPlayer）。
            playerOptions = (0 until PlayerSetting.getEngineCount()).map { engineName(it) },
            playerIndex = runCatching { player().getEngine() }.getOrDefault(PlayerSetting.ENGINE_EXO),
            // 解码：仅视频，按当前引擎支持的模式动态过滤。
            decoderOptions = runCatching { player().getSupportedDecoderModes(C.TRACK_TYPE_VIDEO) }
                .getOrDefault(emptyList()).map { decoderLabel(it) },
            decoderIndex = runCatching { player().getDecoderMode(C.TRACK_TYPE_VIDEO) }
                .getOrNull()?.let { runCatching { player().getSupportedDecoderModes(C.TRACK_TYPE_VIDEO) }.getOrDefault(emptyList()).indexOf(it) }
                ?.coerceAtLeast(0) ?: 0,
            episodes = runCatching {
                val flags = dataFlow.value?.flags.orEmpty()
                // 预览线路优先：选集面板切线路只切视图，controller/播放器保持当前线路不变。
                val flagName = previewLineName ?: selectedFlagFlow.value
                val flag = flags.firstOrNull { it.name == flagName } ?: flags.firstOrNull()
                (flag?.episodes ?: dataFlow.value?.episodes.orEmpty()).map { it.name }
            }.getOrDefault(emptyList()),
            lineNames = dataFlow.value?.flags.orEmpty().map { it.name },
            currentLine = previewLineName ?: selectedFlagFlow.value.orEmpty(),
            playingLine = selectedFlagFlow.value.orEmpty(),
            currentEpisode = currentPlayNameFlow.value.orEmpty(),
            openingLabel = markLabel(playbackHistory?.opening ?: History.AUTO_SKIP, "片头"),
            endingLabel = markLabel(playbackHistory?.ending ?: History.AUTO_SKIP, "片尾"),
            mediaTags = cachedMediaTags,
            danmakuEnabled = DanmakuSetting.isShow()
        )
    }

    /** 控制栏按钮动作分发：全部对齐原版 VideoActivity 的行为，只动 stremio 胶水层。 */
    private fun onPlayerAction(action: com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction) {
        if (!playerShown) return
        when (action) {
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.PLAY_PAUSE -> {
                if (player().isPlaying()) controller().pause() else controller().play()
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.PREV ->
                if (::mVod.isInitialized) mVod.prevEpisode(true)
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.NEXT ->
                if (::mVod.isInitialized) mVod.nextEpisode(true)
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.TRACK_TEXT -> {
                com.fongmi.android.tv.ui.dialog.TrackDialog.create().type(3).show(this)
                hideControls()
                return
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.DANMAKU_TOGGLE -> {
                // 弹幕开关：持久化显示状态并立即作用于当前播放器，保持控制层与边框不丢。
                val enabled = !DanmakuSetting.isShow()
                DanmakuSetting.putShow(enabled)
                player().setDanmakuEnabled(enabled)
                Notify.show(if (enabled) NuvioStrings.get(R.string.detail_danmaku_on) else NuvioStrings.get(R.string.detail_danmaku_off))
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.REFRESH ->
                if (::mVod.isInitialized) mVod.refresh()
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.OPENING -> onOpening()
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.ENDING -> onEnding()
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.EPISODE,
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.SOURCE,
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.SETTINGS -> return
        }
        refreshPlayerUi()
        showControls()
    }

    // ---------------- 片头 / 片尾标记（对齐原版 VideoActivity） ----------------
    /** 短按片头：把当前位置记为片头结束点；只在原版允许的开场区间内生效。 */
    private fun onOpening() {
        if (!playerShown) return
        val position = player().getPosition()
        val duration = player().getDuration()
        if (!player().canSetOpening(position, duration)) {
            Notify.show(NuvioStrings.get(R.string.detail_intro_invalid))
            return
        }
        // 播放器在切集/边界时 position 可能短暂为负，写库与 Toast 前统一钳到非负，
        // 避免 Util.timeMs 把负数渲染成「-00:01」闪一帧。
        val safePosition = position.coerceAtLeast(0)
        setOpening(safePosition)
        Notify.show(NuvioStrings.get(R.string.detail_intro_set, Util.timeMs(safePosition)))
    }

    /** 短按片尾：把「时长 - 当前位置」记为片尾时长；只在原版允许的结尾区间内生效。 */
    private fun onEnding() {
        if (!playerShown) return
        val position = player().getPosition()
        val duration = player().getDuration()
        if (!player().canSetEnding(position, duration)) {
            Notify.show(NuvioStrings.get(R.string.detail_outro_invalid))
            return
        }
        // position 在结尾可能略超 duration，差值会是负数；先钳到 0 再写库和提示。
        val ending = (duration - position).coerceAtLeast(0)
        setEnding(ending)
        Notify.show(NuvioStrings.get(R.string.detail_outro_set, Util.timeMs(ending)))
    }

    /** 上下键微调：与原版一致，上 +1 秒、下 -1 秒，最小 0。 */
    private fun onAdjustMark(action: com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction, deltaMs: Long) {
        if (!playerShown) return
        when (action) {
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.OPENING -> {
                val base = (playbackHistory?.opening ?: History.AUTO_SKIP).coerceAtLeast(0)
                setOpening((base + deltaMs).coerceAtLeast(0))
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.ENDING -> {
                val base = (playbackHistory?.ending ?: History.AUTO_SKIP).coerceAtLeast(0)
                setEnding((base + deltaMs).coerceAtLeast(0))
            }
            else -> return
        }
    }

    /** 长按 OK 恢复自动跳过（AUTO_SKIP）：有站点 skipSegments 时按站点数据跳。 */
    private fun onResetMark(action: com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction) {
        if (!playerShown) return
        when (action) {
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.OPENING -> {
                setOpening(History.AUTO_SKIP)
                Notify.show(NuvioStrings.get(R.string.detail_intro_auto))
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioPlayerAction.ENDING -> {
                setEnding(History.AUTO_SKIP)
                Notify.show(NuvioStrings.get(R.string.detail_outro_auto))
            }
            else -> return
        }
    }

    private fun setOpening(opening: Long) {
        playbackHistory?.opening = opening
        if (::mVod.isInitialized) mVod.setOpening(opening)
        refreshPlayerUi()
        showControls()
    }

    private fun setEnding(ending: Long) {
        playbackHistory?.ending = ending
        if (::mVod.isInitialized) mVod.setEnding(ending)
        refreshPlayerUi()
        showControls()
    }

    /** 片头/片尾按钮：未设（自动）时显示「片头/片尾」文字与其它按钮一致，手动设置后显示纯时间点。 */
    private fun markLabel(value: Long, fallback: String): String = if (value <= 0) fallback else Util.timeMs(value)

    /** 设置面板里的低频动作：复用原版行为。 */
    private fun onPlayerMoreAction(action: com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction) {
        if (!playerShown) return
        when (action) {
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.REPLAY ->
                if (::mVod.isInitialized) mVod.replay()
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.REFRESH ->
                if (::mVod.isInitialized) mVod.refresh()
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.REPEAT ->
                player().setRepeatOne(!player().isRepeatOne())
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.SCALE -> {
                val max = com.fongmi.android.tv.setting.PlayerSetting.MAX_SCALE
                val next = (com.fongmi.android.tv.setting.PlayerSetting.getScale() + 1) % (max + 1)
                applyScale(next)
            }
            // 二级气泡入口，在 UI 层拦截，不会走到这里。
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.PLAYER,
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.DECODER -> return
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.DANMAKU -> {
                com.fongmi.android.tv.ui.dialog.DanmakuDialog.create().show(this)
                hideControls()
                return
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.TRACK_AUDIO -> {
                com.fongmi.android.tv.ui.dialog.TrackDialog.create().type(1).show(this)
                hideControls()
                return
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.TRACK_VIDEO -> {
                com.fongmi.android.tv.ui.dialog.TrackDialog.create().type(2).show(this)
                hideControls()
                return
            }
            com.fongmi.android.tv.ui.stremio.nuvio.player.NuvioMoreAction.SPEED -> {
                com.fongmi.android.tv.ui.dialog.SpeedSettingDialog.create().show(this)
                hideControls()
                return
            }
        }
        refreshPlayerUi()
        showControls()
    }

    /** 比例三选一：直接设置档位。 */
    private fun onSelectScale(index: Int) {
        if (!playerShown) return
        applyScale(index.coerceIn(0, com.fongmi.android.tv.setting.PlayerSetting.MAX_SCALE))
        refreshPlayerUi()
        showControls()
    }

    private fun applyScale(index: Int) {
        com.fongmi.android.tv.setting.PlayerSetting.putScale(index)
        if (::mVod.isInitialized) mVod.setScale(index)
        playerBinding.player.setResizeMode(com.fongmi.android.tv.setting.PlayerSetting.getScaleMode(index))
    }

    // ---------------- 播放器 / 解码（对齐原版 PlayerEngineDialog、DecoderSettingPanel） ----------------
    /** 切换播放引擎：走原版 setEngine，内部会重播当前片；仅列已安装引擎，索引即引擎常量。 */
    private fun onSelectPlayer(index: Int) {
        if (!playerShown) return
        val target = index.coerceIn(0, (PlayerSetting.getEngineCount() - 1).coerceAtLeast(0))
        if (target == runCatching { player().getEngine() }.getOrDefault(PlayerSetting.ENGINE_EXO)) return
        player().setEngine(target)
        Notify.show(NuvioStrings.get(R.string.detail_player_switched, engineName(target)))
        refreshPlayerUi()
        showControls()
    }

    /** 切换视频解码：走原版 setDecoderMode(VIDEO, mode)，清预加载并重建渲染器。 */
    private fun onSelectDecoder(index: Int) {
        if (!playerShown) return
        val modes = runCatching { player().getSupportedDecoderModes(C.TRACK_TYPE_VIDEO) }.getOrDefault(emptyList())
        val mode = modes.getOrNull(index) ?: return
        if (mode == runCatching { player().getDecoderMode(C.TRACK_TYPE_VIDEO) }.getOrNull()) return
        player().setDecoderMode(C.TRACK_TYPE_VIDEO, mode)
        Notify.show(NuvioStrings.get(R.string.detail_decoder_switched, decoderLabel(mode)))
        refreshPlayerUi()
        showControls()
    }

    private fun engineName(engine: Int): String =
        if (engine == PlayerSetting.ENGINE_MPV) "MPV" else "ExoPlayer"

    private fun decoderLabel(mode: DecoderMode): String = when (mode) {
        DecoderMode.AUTO -> NuvioStrings.get(R.string.decoder_auto)
        DecoderMode.HARDWARE -> NuvioStrings.get(R.string.decoder_hardware)
        DecoderMode.SOFTWARE -> NuvioStrings.get(R.string.decoder_software)
        DecoderMode.FFMPEG -> NuvioStrings.get(R.string.decoder_sw)
    }

    /** 播放态换源：先试本源下一条线路，本源线路用尽后再切下一个站源，与自动容错顺序一致。 */
    private fun onSwitchSource() {
        if (!playerShown) return
        clearSwitchWatch()
        previewLineName = null
        val flags = dataFlow.value?.flags.orEmpty()
        val currentIndex = flags.indexOfFirst { it.name == selectedFlagFlow.value }
            .let { if (it >= 0) it else flags.indexOfFirst { it.source?.isSelected() == true } }
        val next = if (currentIndex >= 0) flags.getOrNull(currentIndex + 1)?.source else null
        if (::mVod.isInitialized) {
            if (next != null) {
                // 与原版 VodFallbackPolicy.fallbackToNextLine 同构：状态栏 + 看门狗 + seamless 续播全部复用原版链路。
                showSwitchLine(next)
                mVod.selectFlag(next)
            } else {
                mVod.manualSwitchSource()
                updateStatusBar(NuvioStrings.get(R.string.detail_switching_source))
            }
        } else {
            updateStatusBar(NuvioStrings.get(R.string.detail_switching_source))
        }
        showControls()
    }

    /** 播放层选集面板切线路：只切视图（高亮 + 换集列表），不起播、不打断当前播放。
     *  点某一集才经 onSelectPlayerEpisode 真正起播。 */
    private fun onSelectPlayerFlag(name: String) {
        if (!playerShown) return
        if (name == previewLineName) return
        previewLineName = name
        refreshPlayerUi()
        showControls()
    }

    /** 播放层选集：按集名在「面板当前展示线路」找到原版 Episode 交给 controller，行为对齐详情页 onEpisodeClick。 */
    private fun onSelectPlayerEpisode(name: String) {
        if (!playerShown) return
        // 用面板当前展示的线路找集（可能是预览线路），保证切了线路 Tab 后点集落到对应线路。
        val flagName = previewLineName ?: selectedFlagFlow.value
        val flag = dataFlow.value?.flags?.firstOrNull { it.name == flagName }
        val episode = (flag?.episodes ?: dataFlow.value?.episodes.orEmpty()).firstOrNull { it.name == name }
        val sourceFlag = flag?.source
        if (episode == null || sourceFlag == null) return
        playbackAllowed = true
        updateStatusBar(NuvioStrings.get(R.string.detail_preparing))
        previewLineName = null
        // controller.selectEpisode 始终基于 state 当前线路构造播放请求；面板预览线路与真实播放线路不同时，
        // 必须先切 controller 线路再选集，否则 playEpisode 会在当前线路找 playId，找不到就回退到第一集。
        if (flag.name != selectedFlagFlow.value) {
            showSwitchLine(sourceFlag)
            mVod.selectFlag(sourceFlag)
        }
        episode.source?.let { mVod.selectEpisode(it) } ?: playEpisode(episode.playId)
        showControls()
    }

    /** 相对 seek（左右键 ±10s）：复用基类 seekTo，完成后立刻刷进度。 */
    private fun seekUi(deltaMs: Long) {
        if (!playerShown) return
        seekTo(deltaMs)
        controlHideHandler.postDelayed({ refreshPlayerUi() }, 200)
        showControls()
    }

    /** 绝对 seek（点击/拖动进度条）：转成相对位移交给基类，避免重复实现 web/原生分支。 */
    private fun seekUiTo(positionMs: Long) {
        if (!playerShown) return
        val current = getActivePlaybackPosition()
        if (current < 0) return
        seekTo(positionMs - current)
        controlHideHandler.postDelayed({ refreshPlayerUi() }, 200)
        showControls()
    }

    /**
     * 播放态返回：收起播放器、回到本片详情，一步完成，不 finish。
     *
     * 详情页与播放器合并在同一个 Activity，播放态又不能走 Compose 的两段式 BackHandler
     * （ComposeView 只是 GONE、BackHandler 仍注册，第一下会被它吃掉、第二下才 finish 回首页）。
     * 因此在 setContent 里播放态把 BackHandler enabled=false，让返回键冒泡到这里处理。
     */
    /**
     * 返回键三态即时分发：读的是 Activity 普通字段（playerShown/playbackAllowed/abortGuard），
     * 读到即最新，不经过 flow→Compose 重组那一帧延迟。Compose 的 BackHandler 现在始终 enabled，
     * 第一下返回先走这里；只有返回 false（详情稳定态）才由 Compose 自己做两段式返回。
     * @return true 表示本次返回已被消费（中止/收起/保护期内吞掉），Compose 不要再处理。
     */
    private fun dispatchBackFromScreen(): Boolean {
        Log.i(TAG, "返回分发 playerShown=$playerShown playbackAllowed=$playbackAllowed abortGuard=${abortGuardFlow.value} collapsing=$collapsing")
        // 刚中止查找的短保护期内吞掉重复返回：第一下已中止并给出"已取消"提示，
        // 用户若习惯性连按第二下，不应触发两段式回顶，也不应退出详情页。
        if (abortGuardFlow.value) {
            Log.i(TAG, "返回分发 中止保护期内忽略重复返回")
            return true
        }
        // 播放控制层的气泡弹出层打开时让位给 Compose BackHandler：一级一级收起
        // （比例→设置→关闭），本类不消费返回键，否则第一下就把整个控制栏收了。
        if (playerShown && playerPanelOpen) {
            Log.i(TAG, "返回分发 弹出层打开 → 交 Compose 逐级收起")
            return false
        }
        if (playerShown) {
            // 控制栏可见时第一下返回只收起控制栏；再按一次才收起播放器回详情（对齐原版行为）。
            if (controlsVisibleFlow.value) {
                Log.i(TAG, "返回分发 播放态控制栏可见 → 仅收起控制栏")
                hideControls()
                return true
            }
            Log.i(TAG, "返回分发 播放态 → 收起播放器回详情")
            collapsePlayer()
            return true
        }
        if (playbackAllowed) {
            // 查找线路/换源中按返回：中止搜索、留在详情页，不退出。
            Log.i(TAG, "返回分发 查找线路中 → 中止搜索回详情")
            abortSearch()
            return true
        }
        return false
    }

    /** 返回键 DOWN 是否已被本类消费：配对吞掉同一次返回的 UP，避免再触发 onBackPressed 二次分发。 */
    private var backConsumedDown = false

    /**
     * 第一下返回在 Activity 层就地分发（早于焦点系统的"先清按钮焦点"抢占），不再依赖
     * Compose 全屏吞噬层抢焦。命中播放收起 / 查找中止 / 保护期吞掉时消费本次 DOWN+UP；
     * 详情稳定态不消费，继续下发给 Compose BackHandler 走原两段式返回。
     * 不改原版源码：PlaybackActivity/BaseActivity 均无 dispatchKeyEvent 覆写，此处是 Nuvio 胶水层。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) {
            // 播放态下方向键/OK/MENU 唤出控制栏并重启超时隐藏；不吞按键，继续下发给焦点系统做导航。
            // 对齐原版：控制栏显示期间 setR1Callback 持续续期，隐藏期由 VodInput 接管（阶段4）。
            if (playerShown && event.action == KeyEvent.ACTION_DOWN && isControlKey(event.keyCode)) {
                showControls()
            }
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            backConsumedDown = dispatchBackFromScreen()
            if (backConsumedDown) {
                Log.i(TAG, "dispatchKeyEvent BACK DOWN 已消费")
                return true
            }
        } else if (event.action == KeyEvent.ACTION_UP && backConsumedDown) {
            backConsumedDown = false
            Log.i(TAG, "dispatchKeyEvent BACK UP 配对吞掉")
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** 哪些键会唤出控制栏：方向键 / OK / 菜单 / 媒体键（阶段2 按钮导航会用到）。 */
    private fun isControlKey(code: Int): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> true
        else -> false
    }

    /** 兜底：预测式返回手势（走 onBackPressedDispatcher 而非按键分发）时落到这里。 */
    override fun onBackInvoked() {
        Log.i(TAG, "onBackInvoked 兜底 playerShown=$playerShown playbackAllowed=$playbackAllowed")
        if (dispatchBackFromScreen()) return
        super.onBackInvoked()
    }

    /** 查找线路阶段按返回：停掉 fallback 搜索并回到详情态，不 finish。 */
    private fun abortSearch() {
        Log.i(TAG, "abortFallback 中止换线/换源")
        collapsing = true
        mClock.setCallback(null)
        playbackAllowed = false
        previewLineName = null
        manualSourceSearch = false
        clearSwitchWatch()
        // 关键：stop 掉在途播放器。仅 cancelContent 只断了搜索，
        // 已经发出的播放请求失败后 error 回调仍会触发换源，把"查找线路"重新拉起，
        // 表现为中止后播放器又弹出来、像没取消成功。stop 引发的 error 由 collapsing 吞掉。
        runCatching { player().stop() }
        runCatching { viewModel.cancelContent() }
        // 明确反馈：状态栏显示NuvioStrings.get(R.string.detail_play_cancelled)一小段时间，让第一下返回有可见结果，
        // 用户不必因看不到反馈而再按第二下。保护期内两段式返回与重复返回都被屏蔽。
        updateStatusBar("已取消播放")
        abortGuardFlow.value = true
        playerShownFlow.value = false
        playerShown = false
        playerBinding.player.visibility = View.GONE
        playerBinding.seek.visibility = View.GONE
        hidePlayerUi()
        playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_compose)?.visibility = View.VISIBLE
        // abortGuard 只管重复返回，1.2 秒够；但迟到的 error（实测约 2 秒）要靠 collapsing 吞，
        // 所以 error 拦截窗口单独延长到 3 秒，避免中止后播放器又被 error 拉起。
        playerBinding.nuvioRoot.postDelayed({
            updateStatusBar(null)
            abortGuardFlow.value = false
        }, 1200)
        playerBinding.nuvioRoot.postDelayed({ collapsing = false }, 3000)
    }

    /** 收起播放器显示详情：不销毁 Activity、不重新请求详情，线路/选集状态原样保留。 */
    private fun collapsePlayer() {
        Log.i(TAG, "collapsePlayer 保存进度并收起")
        // 先标记收起中：这段期间 stop() 引发的 onError 全部吞掉，不触发 fallback。
        collapsing = true
        clearSwitchWatch()
        // 停掉进度时钟回调，避免收起瞬间还在写历史。
        mClock.setCallback(null)
        // A：按原版 VideoActivity.saveHistory(true) 存当前进度，否则重新点集会从头播。
        if (::mVod.isInitialized && isPlaybackCurrent) {
            val position = getActivePlaybackPosition()
            val duration = getActivePlaybackDuration()
            Log.i(TAG, "collapsePlayer saveHistory pos=$position dur=$duration")
            mVod.saveHistory(true, System.currentTimeMillis(), position, duration)
        }
        playerShown = false
        playerShownFlow.value = false
        playbackAllowed = false
        previewLineName = null
        updateStatusBar(null)
        playerBinding.player.visibility = View.GONE
        playerBinding.seek.visibility = View.GONE
        hidePlayerUi()
        playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_compose)?.visibility = View.VISIBLE
        // 只停播放和搜索，不调 mVod.reset()：reset 会清掉 state.flags/history，
        // 那样收起后再点集就 selectEpisode 失效（hasFlags=false），线路也丢。
        runCatching { player().stop() }
        // 停掉正在进行的换源搜索，避免收起后后台仍在 fallback 或触发自动选源。
        runCatching { viewModel.cancelContent() }
        // 给 stop()/cancel 引发的错误回调留出派发窗口，再解除拦截。
        playerBinding.nuvioRoot.postDelayed({ collapsing = false }, 800)
    }

    /**
     * 播放状态栏统一入口：更新当前文本状态，并写到独立 View（播放/换源全过程可见）。
     * msg 为 null/空时隐藏，否则显示文字。
     */
    private fun updateStatusBar(msg: String?) {
        playbackStatus = msg?.takeIf { it.isNotBlank() }
        if (!::playerBinding.isInitialized) return
        val bar = playerBinding.nuvioStatusBar
        val text = playerBinding.nuvioStatusText
        if (msg.isNullOrBlank()) {
            bar.visibility = View.GONE
        } else {
            text.text = msg
            bar.visibility = View.VISIBLE
            bar.bringToFront()
        }
    }

    // ---------------- VodPlaybackHost：render 回调 → Compose state ----------------
    private fun renderFlags(items: List<Flag>, vod: Vod?) {
        val current = currentMedia ?: return
        if (vod != null) currentVod = vod
        Log.i(TAG, "renderFlags count=${items.size} vod=${vod?.id}")
        // 元信息（类型/地区/年份/导演/演员/简介）只取首次详情的快照，换源/换线路不随之变化。
        // 只有 flags（线路与集数）每次都用最新 controller 数据刷新。
        if (lockedMeta == null && vod != null) lockedMeta = toSubscription(vod)
        val meta = lockedMeta ?: dataFlow.value?.detail ?: SubscriptionDetail()
        // 首次拿到线路列表时把 history.vodFlag（原始 Flag.flag）匹配成 UI 线路名，
        // 避免 show 与 flag 不一致时首帧高亮落错；此后交由 renderFlagSelection 跟随真实播放线路。
        if (!historyFlagApplied) {
            historyFlagApplied = true
            historyFlagRaw?.let { raw ->
                val matched = items.firstOrNull { it.matchesHistoryFlag(raw) }
                selectedFlagFlow.value = matched?.toDetailFlag()?.name ?: stripParentheses(raw)
            }
        }
        val flags = items.filter { it.episodes.isNotEmpty() }.map { it.toDetailFlag() }
        dataFlow.value = NuvioDetailData(
            media = current,
            detail = meta.copy(flags = flags),
            credits = dataFlow.value?.credits,
            detailLoaded = true
        )
        siteNameFlow.value = currentSiteName(current)
    }

    private fun stripParentheses(text: String): String =
        text.replace(Regex("[（(][^）)]*[）)]"), "").trim()

    /** 原版线路是否匹配历史 vodFlag（兼容 show / flag 及括号后缀差异）。 */
    private fun Flag.matchesHistoryFlag(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val f = flag.orEmpty()
        val s = show.orEmpty()
        val target = stripParentheses(raw)
        return f == raw || s == raw || stripParentheses(f) == target || stripParentheses(s) == target
    }

    private fun Flag.toDetailFlag(): DetailFlag = DetailFlag(
        name = stripParentheses(if (show.isNotBlank()) show else flag),
        rawFlag = flag,
        episodes = episodes.mapIndexed { index, ep -> ep.toDetailEpisode(index) },
        source = this
    )

    private fun Episode.toDetailEpisode(index: Int): DetailEpisode = DetailEpisode(
        name = name.ifBlank { desc }, playId = url, index = index, source = this
    )

    private fun toSubscription(vod: Vod): SubscriptionDetail = SubscriptionDetail(
        content = vod.content, director = vod.director, actor = vod.actor,
        area = vod.area, year = vod.year, typeName = vod.typeName, remark = vod.remarks,
        flags = vod.flags.filter { it.episodes.isNotEmpty() }.map { it.toDetailFlag() }
    )

    override fun renderDetail(item: Vod, history: History) {
        playbackHistory = history
        // 历史集只用于 UI 高亮，不能回灌成 controller 的 playId/mark。
        if (currentPlayIdFlow.value.isNullOrBlank() && history.episodeUrl.isNotBlank()) currentPlayIdFlow.value = history.episodeUrl
        if (currentPlayNameFlow.value.isNullOrBlank() && history.vodRemarks.isNotBlank()) currentPlayNameFlow.value = history.vodRemarks
        renderFlags(item.flags, item)
    }
    override fun renderVodUpdate(item: Vod) { renderFlags(item.flags, item) }
    override fun renderEmptyDetail() {
        val current = currentMedia ?: return
        Log.w(TAG, "renderEmptyDetail key=${getVodKey()} id=${getVodId()} name=${getVodName()}")
        dataFlow.value = NuvioDetailData(media = current, detailLoaded = true)
    }
    override fun renderFallbackName(name: String) {
        Log.i(TAG, "renderFallbackName name=$name → 按片名搜索线路")
    }
    override fun renderFlags(items: MutableList<Flag>) { renderFlags(items as List<Flag>, null) }
    override fun renderEpisodes(items: MutableList<Episode>) {
        // 当前线路的集列表由 renderFlagSelection/renderFlags 一起给；这里只更新选中集高亮所需的最小信息。
    }
    override fun renderFlagSelection(item: Flag) {
        // 回传 controller 真正选中的线路，驱动 Compose 线路 Tab 高亮（不再停在第一个）。
        val name = stripParentheses(if (item.show.isNotBlank()) item.show else item.flag)
        if (name.isNotBlank()) selectedFlagFlow.value = name
    }
    override fun renderEpisodeSelection(item: Episode) {
        Log.i(TAG, "renderEpisodeSelection name=${item.name} url=${item.url}")
        if (item.url.isNotBlank()) currentPlayIdFlow.value = item.url
        if (item.name.isNotBlank()) currentPlayNameFlow.value = item.name
    }
    override fun renderReverseEpisodes(items: MutableList<Episode>, scroll: Boolean) {}
    override fun renderQuality(result: Result, visible: Boolean) {}
    override fun renderQualityVisible(visible: Boolean) {}
    override fun renderSources(items: MutableList<Vod>) {
        Log.i(TAG, "renderSources count=${items.size}")
        if (!manualSourceSearch) return
        manualSourceSearch = false
        if (items.isEmpty()) {
            Log.w(TAG, "renderSources 手动换源无候选，放弃本次换源")
            return
        }
        // 手动换源命中候选后交回原版切源：manualSwitchSource → nextSource → fallbackSource
        // 会保持 autoFallback=true，本源线路全部失败后原版才能继续自动切下一个站源。
        // 不能调用 selectSource——它内部走 switchSource(item, false)，会把 autoFallback 设为 false，
        // 那样 fallbackToNextSource() 在「已有候选源 + autoFallback=false」时什么都不做，跨源链路被堵死。
        Log.i(TAG, "renderSources 手动换源命中 ${items.size} 个候选 → 交回原版切源")
        mVod.manualSwitchSource()
    }
    override fun renderHistory(history: History) { playbackHistory = history }
    override fun renderUseParse(useParse: Boolean) {}
    override fun renderArtwork(url: String) {}
    override fun renderDescription(desc: String) {}
    override fun renderPlaybackMetadata(metadata: MediaMetadata) {}

    // ---------------- VodPlaybackHost：fallback / 搜索 / 提示 ----------------
    override fun onDetailFallbackScheduled() {
        if (playbackAllowed) updateStatusBar(NuvioStrings.get(R.string.detail_line_unavailable))
    }
    override fun onDetailFallbackCancelled() {}
    override fun onSearchStarted(keyword: String) {
        Log.i(TAG, "onSearchStarted keyword=$keyword")
        if (playbackAllowed) updateStatusBar(NuvioStrings.get(R.string.detail_searching_sources))
    }
    override fun onSearchResult() {}
    override fun showDetailMessage(msg: String) {
        // 原版 detail msg 原封不动弹右上角，不再覆盖状态栏的「正在尝试其他线路或来源…」推进提示。
        showNuvioToast(msg)
    }
    override fun showSwitchLine(flag: Flag) {
        val name = flag.show.ifBlank { flag.flag }
        if (playbackAllowed) updateStatusBar(if (name.isBlank()) NuvioStrings.get(R.string.detail_switching_line) else NuvioStrings.get(R.string.detail_switching_line_named, name))
        // 记下目标线路并启动看门狗：原版紧接着 selectFlag→seamless 可能因历史集匹配不上静默 return，
        // 那样既不会回调 onPlaybackRequested 也不会出画面，状态栏就永久停在「正在切换线路」。
        clearSwitchWatch()
        pendingSwitchFlag = flag
        requestedAfterSwitch = false
        switchWatchActive = true
        switchRunnable = Runnable {
            if (!switchWatchActive || requestedAfterSwitch) return@Runnable
            Log.w(TAG, "切线路看门狗触发：$name 未发起播放请求 → 强制起播")
            forcePlayFlag(flag)
        }.also { switchHandler.postDelayed(it, switchWatchdogMs) }
    }

    /**
     * 看门狗兜底：绕过原版 seamless 的历史集匹配，直接把这条线路的第一集交给 controller 起播。
     * 走 mVod.selectEpisode 而非自己发请求，保持与原版「点集」完全一致的链路（进度/历史/切集）。
     */
    private fun forcePlayFlag(flag: Flag) {
        if (!::mVod.isInitialized) return
        val ep = flag.episodes.firstOrNull()
        if (ep == null) {
            Log.w(TAG, "forcePlayFlag 线路 ${flag.show} 无集数，跳过")
            onError("")
            return
        }
        Log.i(TAG, "forcePlayFlag 强制起播线路=${flag.show} 集=${ep.name}")
        // selectEpisode 内部会走 playEpisode→requestPlayer→onPlaybackRequested，
        // 此时 requestedAfterSwitch 会被置true，看门狗不再重复。
        requestedAfterSwitch = true
        mVod.selectEpisode(ep)
    }
    override fun showSwitchSource(item: Vod) {
        // 与原版 VideoActivity 一致：显示目标源站名称，而不是候选片名。
        val site = item.siteName.ifBlank { item.siteKey.ifBlank { NuvioStrings.get(R.string.detail_other_sources) } }
        if (playbackAllowed) updateStatusBar(NuvioStrings.get(R.string.detail_switching_source_named, site))
    }
    // 边界提示：原版 controller 在无相邻集时回调这两个方法，照搬 VideoActivity 的 Notify 提示。
    // reversed（倒序播放）时 next/prev 方向相反，与原版一致做互换。
    override fun showNoNext(reversed: Boolean) {
        Notify.show(if (reversed) R.string.error_play_prev else R.string.error_play_next)
    }

    override fun showNoPrev(reversed: Boolean) {
        Notify.show(if (reversed) R.string.error_play_next else R.string.error_play_prev)
    }
    override fun finishVod() { finish() }

    // ---------------- 换源（原版 SiteDialog 回调） ----------------
    override fun setSite(site: Site) {
        // 原版换源：把新站 id 设为当前站 id，让 controller 走 search → 选源 → detail 的同一条链路。
        // mVod.manualSwitchSource() 会按片名搜候选；这里用新站 key 触发一次定向搜索。
        val keyword = getVodName()
        if (keyword.isBlank()) return
        siteNameFlow.value = site.name.ifBlank { site.key }
        playbackAllowed = true
        updateStatusBar(NuvioStrings.get(R.string.detail_switching_to, site.name.ifBlank { site.key }))
        manualSourceSearch = true
        mVod.search(keyword)
    }

    private fun currentSiteName(media: UnifiedMedia?): String {
        val key = media?.siteKey
        val name = runCatching {
            if (!key.isNullOrBlank()) VodConfig.get().getSite(key).name else ""
        }.getOrDefault("")
        return name.ifBlank {
            runCatching { VodConfig.get().home?.name.orEmpty() }.getOrDefault("")
        }
    }

    private fun updateNavigationKeyCompat() {
        // setVodId 后 history key 变化，播放器的会话 key 需同步；无播放器会话时可安全忽略。
    }

    /**
     * 方案A：若本地映射里有这部片上次成功播放的真实源，用它覆盖 TMDB 代理 siteKey/vodId。
     * 只在 media 本身没有有效 siteKey/vodId 时覆盖——从收藏/历史进入时 media 已带真实源，
     * 不覆盖（尊重用户从真实源进入的选择）。
     */
    private fun applySavedSource(media: UnifiedMedia): UnifiedMedia {
        // 搜索/收藏/历史带真实订阅站源进来时，media 已带真实 vodId（非 msearch: 代理值），
        // 尊重用户指定的站源，不用上次成功播放的映射覆盖——否则搜索里选的「热映」等站源
        // 会被映射表里的旧站源（如「华谊」）顶掉，导致详情页 detailContent 命中错误的源。
        // 首页 TMDB 代理源是 msearch:xxx，仍走下面的映射覆盖，保持原行为。
        val id = media.vodId.orEmpty()
        if (id.isNotBlank() && !id.startsWith("msearch:")) {
            Log.i(TAG, "applySavedSource 跳过：media 已带真实站源 ${media.siteKey}/$id")
            return media
        }
        // 首页进入时 media 也带 siteKey=豆瓣/vodId=msearch:xxx（代理值，非空），
        // 不能用「非空就跳过」判断。只要本地有上次成功播放的映射就覆盖代理源；
        // 从收藏/历史带真实源进入时 media.id 不同，load 自然 miss，不受影响。
        val saved = NuvioSourceMapping.load(media.id)
        if (saved == null) {
            Log.i(TAG, "applySavedSource 无映射 id=${media.id} site=${media.siteKey} vod=${media.vodId}")
            return media
        }
        Log.i(TAG, "applySavedSource id=${media.id} → ${saved.first}/${saved.second}")
        return media.copy(siteKey = saved.first, vodId = saved.second)
    }

    private fun mediaFromIntent(intent: Intent): UnifiedMedia? {
        val id = intent.getStringExtra(EXTRA_ID) ?: return null
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return null
        return UnifiedMedia(
            id = id,
            title = title,
            searchTitle = intent.getStringExtra(EXTRA_SEARCH_TITLE) ?: title,
            source = runCatching {
                MediaSource.valueOf(intent.getStringExtra(EXTRA_SOURCE) ?: "SUBSCRIPTION")
            }.getOrDefault(MediaSource.SUBSCRIPTION),
            posterUrl = intent.getStringExtra(EXTRA_POSTER),
            backdropUrl = intent.getStringExtra(EXTRA_BACKDROP),
            logoUrl = intent.getStringExtra(EXTRA_LOGO),
            overview = intent.getStringExtra(EXTRA_OVERVIEW) ?: "",
            year = intent.getStringExtra(EXTRA_YEAR) ?: "",
            rating = intent.getFloatExtra(EXTRA_RATING, 0f),
            doubanRating = intent.getFloatExtra(EXTRA_DOUBAN_RATING, 0f),
            ageRating = intent.getStringExtra(EXTRA_AGE_RATING),
            mediaLabel = intent.getStringExtra(EXTRA_MEDIA_LABEL) ?: "",
            genreText = intent.getStringExtra(EXTRA_GENRE) ?: "",
            runtimeText = intent.getStringExtra(EXTRA_RUNTIME) ?: "",
            siteKey = intent.getStringExtra(EXTRA_SITE_KEY),
            vodId = intent.getStringExtra(EXTRA_VOD_ID),
            vodPic = intent.getStringExtra(EXTRA_VOD_PIC),
            vodPlayId = intent.getStringExtra(EXTRA_VOD_PLAY_ID)
        )
    }

    /** 收藏辅助：沿用原版 historyKey 规则与 Keep 表。 */
    private object KeepHelper {
        fun historyKey(media: UnifiedMedia?): String {
            val key = media?.siteKey.orEmpty()
            val id = media?.vodId.orEmpty()
            return key + AppDatabase.SYMBOL + id + AppDatabase.SYMBOL + VodConfig.getCid()
        }
        fun isKept(media: UnifiedMedia): Boolean = Keep.find(historyKey(media)) != null
        fun toggle(media: UnifiedMedia): Boolean {
            val existing = Keep.find(historyKey(media))
            if (existing != null) {
                existing.delete()
                RefreshEvent.keep()
                return false
            }
            Keep().apply {
                setKey(historyKey(media))
                setCid(VodConfig.getCid())
                setVodName(media.title)
                setVodPic(media.posterUrl ?: media.vodPic ?: "")
                setSiteName(media.siteKey ?: "")
                setCreateTime(System.currentTimeMillis())
            }.save()
            RefreshEvent.keep()
            return true
        }
    }

    /** 原封不动把 spider/云盘、解码错误、detail 提示送到右上角，3 秒后自动消失。
     *  不做同文本去重：连续线路报同一原因时也要逐条刷新，避免漏掉失败提示。 */
    private fun showNuvioToast(text: String?, durationMs: Long = 3000L) {
        if (text.isNullOrBlank()) return
        App.post {
            toastFlow.value = NuvioToastEvent(text, ++toastSeq, durationMs)
            // updateStatusBar 会 bringToFront 状态栏，这里把提示层顶回最上层，避免被遮挡。
            if (::playerBinding.isInitialized) {
                playerBinding.nuvioRoot.findViewById<View>(com.fongmi.android.tv.R.id.nuvio_toast)?.bringToFront()
            }
        }
    }

    companion object {
        private const val TAG = "NuvioDetail"
        private const val EXTRA_ID = "id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SEARCH_TITLE = "searchTitle"
        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_POSTER = "poster"
        private const val EXTRA_BACKDROP = "backdrop"
        private const val EXTRA_LOGO = "logo"
        private const val EXTRA_OVERVIEW = "overview"
        private const val EXTRA_YEAR = "year"
        private const val EXTRA_RATING = "rating"
        private const val EXTRA_DOUBAN_RATING = "doubanRating"
        private const val EXTRA_AGE_RATING = "ageRating"
        private const val EXTRA_MEDIA_LABEL = "mediaLabel"
        private const val EXTRA_GENRE = "genre"
        private const val EXTRA_RUNTIME = "runtime"
        private const val EXTRA_SITE_KEY = "siteKey"
        private const val EXTRA_VOD_ID = "vodId"
        private const val EXTRA_VOD_PIC = "vodPic"
        private const val EXTRA_VOD_PLAY_ID = "vodPlayId"
        private const val EXTRA_FROM_START = "fromStart"

        @JvmStatic
        fun start(context: Context, media: UnifiedMedia, fromStart: Boolean = false) {
            val intent = Intent(context, NuvioDetailActivity::class.java).apply {
                putExtra(EXTRA_ID, media.id)
                putExtra(EXTRA_TITLE, media.title)
                putExtra(EXTRA_SEARCH_TITLE, media.searchTitle)
                putExtra(EXTRA_SOURCE, media.source.name)
                putExtra(EXTRA_POSTER, media.posterUrl)
                putExtra(EXTRA_BACKDROP, media.backdropUrl)
                putExtra(EXTRA_LOGO, media.logoUrl)
                putExtra(EXTRA_OVERVIEW, media.overview)
                putExtra(EXTRA_YEAR, media.year)
                putExtra(EXTRA_RATING, media.rating)
                putExtra(EXTRA_DOUBAN_RATING, media.doubanRating)
                putExtra(EXTRA_AGE_RATING, media.ageRating)
                putExtra(EXTRA_MEDIA_LABEL, media.mediaLabel)
                putExtra(EXTRA_GENRE, media.genreText)
                putExtra(EXTRA_RUNTIME, media.runtimeText)
                putExtra(EXTRA_SITE_KEY, media.siteKey)
                putExtra(EXTRA_VOD_ID, media.vodId)
                putExtra(EXTRA_VOD_PIC, media.vodPic)
                putExtra(EXTRA_VOD_PLAY_ID, media.vodPlayId)
                putExtra(EXTRA_FROM_START, fromStart)
            }
            context.startActivity(intent)
        }

        /**
         * 从收藏 / 历史 / 点播等只有站点+id 的列表入口进入新版详情页。
         * 构造一个订阅源型 [UnifiedMedia]，播放链路字段（siteKey/vodId/playId）原样带入，
         * 视觉元数据留空由详情页 loadCredits 自行补齐（磨砂背景用 vodPic）。
         */
        @JvmStatic
        fun start(context: Context, siteKey: String, vodId: String, title: String, pic: String?, playId: String? = null, fromStart: Boolean = false) {
            val media = UnifiedMedia(
                id = "sub-$siteKey-$vodId",
                title = title,
                searchTitle = title,
                source = MediaSource.SUBSCRIPTION,
                posterUrl = pic,
                vodPic = pic,
                siteKey = siteKey,
                vodId = vodId,
                vodPlayId = playId
            )
            start(context, media, fromStart)
        }
    }
}

/** 提示事件：seq 保证连续相同文本也能触发重组与重新计时；durationMs 控制停留时长。 */
private data class NuvioToastEvent(val text: String, val seq: Long, val durationMs: Long = 3000L)

/** 右上角不透明扁平提示条：三角形感叹号 + 原版提示原文，宽度自适应且不超过 360dp，顶部与状态栏齐平。 */
@Composable
private fun NuvioToastOverlay(toast: NuvioToastEvent?, onTimeout: () -> Unit) {
    val shownText = remember { mutableStateOf("") }
    if (toast != null) shownText.value = toast.text
    LaunchedEffect(toast) {
        if (toast == null) return@LaunchedEffect
        delay(toast.durationMs)
        onTimeout()
    }
    if (toast == null) return
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 76.dp, end = 36.dp)
                .widthIn(max = 360.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF242424))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = Color(0xFFFFC107),
                modifier = Modifier.size(18.dp).padding(top = 1.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = shownText.value,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                softWrap = true,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
