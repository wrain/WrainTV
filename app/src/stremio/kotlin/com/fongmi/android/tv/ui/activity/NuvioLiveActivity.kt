package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.ui.PlayerSeekView
import androidx.media3.ui.PlayerView
import androidx.viewbinding.ViewBinding
import com.fongmi.android.tv.App
import com.fongmi.android.tv.Constant
import com.fongmi.android.tv.R
import com.fongmi.android.tv.api.config.LiveConfig
import com.fongmi.android.tv.bean.Channel
import com.fongmi.android.tv.bean.Config
import com.fongmi.android.tv.bean.Epg
import com.fongmi.android.tv.bean.EpgData
import com.fongmi.android.tv.bean.Group
import com.fongmi.android.tv.bean.Keep
import com.fongmi.android.tv.bean.Live
import com.fongmi.android.tv.bean.Result
import com.fongmi.android.tv.databinding.ActivityNuvioLiveBinding
import com.fongmi.android.tv.event.RefreshEvent
import com.fongmi.android.tv.impl.Callback
import com.fongmi.android.tv.impl.ConfigListener
import com.fongmi.android.tv.impl.LiveListener
import com.fongmi.android.tv.impl.PassListener
import com.fongmi.android.tv.model.LiveViewModel
import com.fongmi.android.tv.playback.PlaybackAction
import com.fongmi.android.tv.playback.PlaybackReset
import com.fongmi.android.tv.playback.PlaybackResult
import com.fongmi.android.tv.playback.live.LivePlayRequest
import com.fongmi.android.tv.playback.live.LivePlaybackController
import com.fongmi.android.tv.playback.live.LivePlaybackHost
import com.fongmi.android.tv.service.PlaybackService
import com.fongmi.android.tv.setting.LiveSetting
import com.fongmi.android.tv.setting.PlayerSetting
import com.fongmi.android.tv.ui.custom.LiveInput
import com.fongmi.android.tv.ui.dialog.DecoderSettingDialog
import com.fongmi.android.tv.ui.dialog.HistoryDialog
import com.fongmi.android.tv.ui.dialog.LiveDialog
import com.fongmi.android.tv.ui.dialog.PassDialog
import com.fongmi.android.tv.ui.dialog.PlayerEngineDialog
import com.fongmi.android.tv.ui.dialog.SpeedSettingDialog
import com.fongmi.android.tv.ui.dialog.TrackDialog
import com.fongmi.android.tv.ui.stremio.FontPrefs
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.ThemePrefs
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveChannelItem
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveControlAction
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveDrawerState
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveEpgItem
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveLogoPrefs
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveLogoResolver
import com.fongmi.android.tv.ui.stremio.nuvio.live.NuvioLiveScreen
import com.fongmi.android.tv.ui.stremio.nuvio.live.NuvioLiveUiState
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.utils.Clock
import com.fongmi.android.tv.utils.KeyUtil
import com.fongmi.android.tv.utils.Notify
import com.fongmi.android.tv.utils.ResUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Nuvio 风格直播页（阶段一）。
 *
 * 完整复用原版播放与直播数据链路（PlaybackActivity + LiveViewModel + LivePlaybackController
 * + LiveInput + LiveConfig），仅把 XML/Leanback 界面替换为 Compose：
 * 顶部信息条、三列抽屉（分组/频道/节目单）、底部频道信息条与裁剪版播放控制层。
 * 原版 LiveActivity 保留不动，便于随时回退。
 */
class NuvioLiveActivity : PlaybackActivity(), LivePlaybackHost, ConfigListener, PassListener,
    LiveListener, LiveInput.Listener, Clock.Callback {

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    companion object {
        private const val TAG = "NuvioLive"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioLiveActivity::class.java).putExtra("empty", LiveConfig.isEmpty()))
        }
    }

    private lateinit var binding: ActivityNuvioLiveBinding
    private lateinit var viewModel: LiveViewModel
    private lateinit var mLive: LivePlaybackController
    private lateinit var mInput: LiveInput
    private lateinit var mClock: Clock

    private val groupItems = mutableListOf<Group>()
    private val hiddenGroups = mutableListOf<Group>()
    private var channelItems: List<Channel> = emptyList()
    private var epgItems: List<EpgData> = emptyList()
    private var mGroup: Group? = null
    private var mChannel: Channel? = null
    private var mPlaybackKey: String? = null
    private var passCount = 0

    private val uiFlow = MutableStateFlow(NuvioLiveUiState())
    private val drawerFlow = MutableStateFlow(LiveDrawerState())
    private var lastRxBytes = -1L
    private var lastRxTime = 0L

    // 与原版 LiveActivity.mR0 一致：切台后只刷新频道列表的选中标记，不重建列表、不重算列宽、不抢焦点
    private val r0 = Runnable { setSelected() }
    private val r1 = Runnable { hideControl() }
    private val r2 = Runnable { sampleTraffic() }
    private val r3 = Runnable { hideInfo() }
    private val r4 = Runnable { hideUI() }
    private val r5 = Runnable { hideDigital() }

    private val navigationCallback = object : PlaybackService.NavigationCallback {
        override fun isKept(): Boolean? =
            if (mChannel == null || mGroup == null || mGroup!!.isHidden) null else Keep.exist(mChannel!!.name)

        override fun onKeep(): Boolean {
            val channel = mChannel ?: return false
            return onLongClickChannel(channel)
        }

        override fun onPush(url: String): Boolean {
            if (isFinishing || isDestroyed) return false
            mLive.redirectPush(url)
            return true
        }

        override fun isExternalPlaybackActive(): Boolean = isWebPlaybackActive()

        override fun onPlay() {
            this@NuvioLiveActivity.onPlay()
        }

        override fun onPause() {
            this@NuvioLiveActivity.onPaused()
        }

        override fun onNext() = mLive.nextChannel()

        override fun onPrev() = mLive.prevChannel()

        override fun onStop() {
            mLive.reset()
            finish()
        }
    }

    // ---------------- PlaybackActivity 骨架 ----------------

    override fun openPush(target: String) {
        super<PlaybackActivity>.openPush(target)
    }

    override fun customWall(): Boolean = false

    override fun getBinding(): ViewBinding {
        binding = ActivityNuvioLiveBinding.inflate(layoutInflater)
        return binding
    }

    override fun getPlayerView(): PlayerView = binding.player

    override fun getSeekView(): PlayerSeekView = binding.seek

    override fun getPlaybackKey(): String = mPlaybackKey.orEmpty()

    override fun getNavigationCallback(): PlaybackService.NavigationCallback = navigationCallback

    override fun onServiceConnected() {
        super.onServiceConnected()
        mLive.onPlaybackServiceReady()
        // 列表解析可能早于服务绑定，绑定完成后补刷一次播放模式与标签
        setPlaybackMode()
    }

    override fun initView(savedInstanceState: Bundle?) {
        super.initView(savedInstanceState)
        StremioImageLoader.install()
        ThemePrefs.init(this)
        LiveLogoPrefs.init(this)
        LiveLogoResolver.init(this)
        mClock = Clock.create()
        mClock.setCallback(this)
        mInput = LiveInput.create(this, this)
        setViewModel()
        mountCompose()
        checkLive()
    }

    override fun initEvent() {
        binding.liveBridgeEngine.text = ""
        binding.liveBridgeHint.text = ""
    }

    private fun mountCompose() {
        val composeView = androidx.compose.ui.platform.ComposeView(this).apply {
            id = R.id.nuvio_compose
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnTouchListener { _, event -> mInput.onTouchEvent(event) }
            setContent {
                val state by uiFlow.collectAsStateWithLifecycle()
                val drawerState by drawerFlow.collectAsStateWithLifecycle()
                NuvioTheme {
                    NuvioLiveScreen(
                        state = state,
                        drawerState = drawerState,
                        onSelectGroup = ::onGroupClick,
                        onSelectChannel = ::onChannelClick,
                        onLongClickChannel = ::onLongClickChannelAt,
                        onSelectEpg = ::onEpgClick,
                        onControlAction = ::onControlAction,
                        onControlLongClick = ::onControlLongClick
                    )
                }
            }
        }
        binding.nuvioRoot.addView(composeView)
    }

    private fun setViewModel() {
        viewModel = ViewModelProvider(this)[LiveViewModel::class.java]
        mLive = viewModel.createPlaybackController(this)
        observeWhenServiceReady(viewModel.playback()) { result: PlaybackResult<LivePlayRequest>? ->
            if (result != null) mLive.onPlaybackResult(result)
        }
        // LiveViewModel.parse() 会主动 error.setValue(null) 清空旧错误，Java 观察者可容忍 null，Kotlin 必须用可空参数
        observeWhenServiceReady(viewModel.error()) { msg: String? ->
            if (!msg.isNullOrEmpty()) resetPlaybackForError(msg)
        }
        observeForever(viewModel.epg()) { epg: Epg? -> if (epg != null) onEpgLoaded(epg) }
        viewModel.live().observe(this) { live: Live? -> if (live != null) onLiveParsed(live) }
        viewModel.xml().observe(this) { success: Boolean? ->
            if (success == true && mChannel != null) viewModel.getEpg(mChannel)
        }
    }

    // ---------------- 直播配置与列表 ----------------

    private fun isEmpty(): Boolean = intent.getBooleanExtra("empty", true)

    private fun getHome(): Live = LiveConfig.get().home

    private fun checkLive() {
        if (isEmpty()) LiveConfig.get().init().load(getCallback())
        else getLive()
    }

    private fun getCallback(): Callback = object : Callback() {
        override fun success() = getLive()
        override fun error(msg: String) = Notify.show(msg)
    }

    private fun getLive() {
        mLive.reset()
        resetAdapter()
        viewModel.parse(getHome())
        showProgress()
    }

    private fun onLiveParsed(live: Live) {
        viewModel.parseXml(live)
        groupItems.clear()
        hiddenGroups.clear()
        for (group in live.groups) {
            if (group.isHidden) hiddenGroups.add(group) else groupItems.add(group)
        }
        setPosition(LiveConfig.get().findKeepPosition(groupItems))
        syncLists(forceRevision = true)
        preloadLogos(live)
    }

    /** 只预热当前频道与当前分组的少量台标，避免进页面时批量请求影响起播；其余按需解析。 */
    private fun preloadLogos(live: Live) {
        val names = LinkedHashSet<String>()
        val explicitLogos = LinkedHashSet<String>()
        mChannel?.let { if (it.logo.isBlank() && it.name.isNotBlank()) names.add(it.name) }
        (mGroup?.channel ?: live.groups.firstOrNull()?.channel).orEmpty().forEach { channel ->
            if (channel.logo.isBlank()) {
                if (channel.name.isNotBlank()) names.add(channel.name)
            } else if (explicitLogos.size < 12) {
                explicitLogos.add(channel.logo)
            }
        }
        LiveLogoResolver.preload(names)
        explicitLogos.forEach { LiveLogoResolver.warmUrl(it) }
    }

    private fun resetAdapter() {
        groupItems.clear()
        hiddenGroups.clear()
        channelItems = emptyList()
        epgItems = emptyList()
        mChannel = null
        mGroup = null
        passCount = 0
        updateUi { it.copy(error = "", channelLine = "", showLine = false) }
        syncLists(forceRevision = true)
    }

    private fun setPosition(position: IntArray) {
        if (position[0] < 0 || groupItems.size <= 1 || position[0] >= groupItems.size) return
        mGroup = groupItems[position[0]]
        mGroup!!.position = position[1]
        mLive.selectGroup(mGroup)
        mLive.selectChannel(mGroup!!.current())
        syncLists(forceRevision = true)
    }

    private fun setPosition() {
        val channel = mChannel ?: return
        mGroup = channel.group
        val index = groupItems.indexOf(mGroup)
        if (index < 0) return
        val changed = drawerFlow.value.selectedGroup != index
        if (changed) {
            channelItems = mGroup!!.channel.toList()
            syncLists(forceRevision = true)
        }
        updateDrawer { it.copy(selectedChannel = mGroup!!.position.coerceIn(0, channelItems.size - 1).coerceAtLeast(0)) }
    }

    private fun currentGroupItems(): List<Group> = hiddenGroups + groupItems

    private fun onGroupClick(index: Int) {
        val group = groupItems.getOrNull(index) ?: return
        mLive.selectGroup(group)
        if (++passCount >= 5 && hiddenGroups.isNotEmpty()) {
            PassDialog.create().show(this)
            passCount = 0
            App.removeCallbacks(r4)
        }
    }

    private fun onChannelClick(index: Int) {
        val item = channelItems.getOrNull(index) ?: return
        val zone = viewModel.zoneId
        val hasEpg = !item.getData(zone).list.isEmpty()
        if (hasEpg && item.isSelected && mChannel != null && mChannel == item && mChannel!!.group == mGroup) {
            showEpg(item)
        } else if (mGroup != null) {
            mGroup!!.position = index
            mLive.selectChannel(item.group(mGroup))
            hideUI()
        }
    }

    private fun onLongClickChannelAt(index: Int) {
        channelItems.getOrNull(index)?.let { onLongClickChannel(it) }
    }

    private fun onLongClickChannel(item: Channel): Boolean {
        if (mGroup == null || mGroup!!.isHidden) return false
        val exist = Keep.exist(item.name)
        Notify.show(if (exist) R.string.keep_del else R.string.keep_add)
        if (exist) delKeep(item) else addKeep(item)
        RefreshEvent.keep()
        return true
    }

    private fun addKeep(item: Channel) {
        groupItems.firstOrNull { it.isKeep }?.add(item)
        val keep = Keep()
        keep.key = item.name
        keep.type = 1
        keep.save()
    }

    private fun delKeep(item: Channel) {
        val keepGroup = groupItems.firstOrNull { it.isKeep } ?: return
        if (keepGroup == mGroup) channelItems = channelItems.filterNot { it === item }
        keepGroup.channel.remove(item)
        Keep.delete(item.name)
        syncLists()
    }

    private fun onEpgClick(index: Int) {
        val item = epgItems.getOrNull(index) ?: return
        mLive.selectEpg(item, player().position)
        hideUI()
    }

    private fun showEpg(item: Channel) {
        if (mChannel == null || item.getData(viewModel.zoneId).list.isEmpty() || epgItems.isEmpty() ||
            mChannel != item || mChannel!!.group != mGroup
        ) return
        syncLists()
        updateDrawer { it.copy(selectedEpg = epgItems.indexOfFirst { e -> e.isSelected }.coerceAtLeast(0)) }
        updateUi { it.copy(drawerVisible = true, epgMode = true) }
        setUITimer()
    }

    private fun hideEpg() {
        updateUi { it.copy(epgMode = false) }
    }

    private fun onEpgLoaded(epg: Epg) {
        if (mChannel == null || mChannel!!.tvgId != epg.key) return
        epgItems = epg.list.toList()
        mLive.onEpgChanged(epg.epgData)
        syncLists()
    }

    private fun refreshKeeps() {
        val keepGroup = groupItems.firstOrNull { it.isKeep } ?: return
        keepGroup.channel.clear()
        LiveConfig.get().applyKeepsToGroups(groupItems)
        if (mGroup == keepGroup) channelItems = keepGroup.channel.toList()
        syncLists()
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onRefreshEvent(event: RefreshEvent) {
        when (event.type) {
            RefreshEvent.Type.LIVE -> setLive(getHome())
            RefreshEvent.Type.KEEP -> refreshKeeps()
            RefreshEvent.Type.PLAYER -> mLive.refresh()
            else -> Unit
        }
    }

    override fun setLive(item: Live) {
        if (item.isSelected) item.groups.clear()
        LiveConfig.get().setHome(item)
        player().reset()
        player().clear()
        player().stop()
        resetAdapter()
        hideControl()
        mLive.reset()
        getLive()
    }

    override fun setConfig(config: Config) {
        val current = LiveConfig.get().config
        LiveConfig.load(config, object : Callback() {
            override fun start() = showProgress()
            override fun success() = setLive(getHome())
            override fun error(msg: String) {
                LiveConfig.load(current, Callback())
                Notify.show(msg)
                hideProgress()
            }
        })
    }

    override fun setPass(pass: String) {
        val iterator = hiddenGroups.iterator()
        var first = true
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (pass != item.pass) continue
            groupItems.add(groupItems.size, item)
            if (first) {
                mLive.selectGroup(item)
                mLive.selectChannel(item.current())
            }
            iterator.remove()
            first = false
        }
        syncLists(forceRevision = true)
    }

    // ---------------- LivePlaybackHost ----------------

    override fun getGroupCount(): Int = groupItems.size

    override fun getGroupPosition(): Int = groupItems.indexOf(mGroup).coerceAtLeast(0)

    override fun getGroup(position: Int): Group = groupItems[position]

    override fun isPlayerLive(): Boolean = player().isLive

    override fun hasPlaybackSession(): Boolean = mPlaybackKey != null && hasActivePlaybackSession()

    override fun isPlaybackServiceReady(): Boolean = service() != null

    override fun restorePlaybackKey(key: String?) {
        if (key == null || !player().hasPlaySpec() || key != player().key) return
        mPlaybackKey?.let { updateNavigationKey(it) }
    }

    override fun getPlayerPosition(): Long = getActivePlaybackPosition()

    override fun getZoneId(): ZoneId = viewModel.zoneId

    override fun onCatchupRequested() = hideUI()

    override fun preparePlaybackForRefresh() {
        mInput.cancelSeek()
        player().prepareForReplacement()
    }

    override fun stopPlaybackForRefresh() {
        mInput.cancelSeek()
        stopWebPlayback()
        player().clear()
        player().stop()
    }

    override fun startPlayback(result: Result, position: Long, metadata: MediaMetadata) {
        mInput.cancelSeek()
        mPlaybackKey = result.realUrl
        if (startWebPlayback(binding.nuvioRoot, result, mInput::onTouchEvent)) {
            mPlaybackKey?.let { updateNavigationKey(it) }
            return
        }
        startPlayer(mPlaybackKey, result, false, getHome().timeout, position, metadata)
    }

    override fun resetPlaybackForError(msg: String) {
        PlaybackReset.afterError(player())
        showError(msg)
    }

    override fun renderGroupSelection(group: Group) {
        mGroup = group
        syncLists()
    }

    override fun renderGroupChannels(group: Group) {
        channelItems = group.channel.toList()
        syncLists(forceRevision = true)
    }

    override fun renderChannelSelection(channel: Channel) {
        App.post(r0, 100)
        mChannel = channel
        setArtwork()
        showInfo()
        setInfo()
    }

    override fun renderLineSelection(channel: Channel, show: Boolean) {
        if (show) showInfo()
        setInfo()
    }

    override fun renderEpgSelection(data: EpgData) {
        syncLists()
    }

    override fun renderPlaybackMetadata(metadata: MediaMetadata) {
        if (service() != null && isOwner) player().setMetadata(metadata)
        updateUi {
            it.copy(
                title = metadata.displayTitle?.toString().orEmpty(),
                subtitle = metadata.subtitle?.toString().orEmpty()
            )
        }
    }

    override fun showProgress() {
        hideCenter()
        updateUi { it.copy(progressVisible = true, error = "") }
        App.post(r2, 0)
        hideError()
    }

    private fun hideProgress() {
        updateUi { it.copy(progressVisible = false, netSpeed = "") }
        App.removeCallbacks(r2)
        lastRxBytes = -1L
        lastRxTime = 0L
    }

    private fun showError(text: String) {
        updateUi { it.copy(error = text, progressVisible = false, digital = "", seekText = "") }
        App.removeCallbacks(r2)
    }

    private fun hideError() {
        updateUi { it.copy(error = "") }
    }

    private fun hideCenter() {
        updateUi { it.copy(seekText = "") }
    }

    // ---------------- UI 显隐与定时器 ----------------

    private fun showUI() {
        if (uiFlow.value.drawerVisible || groupItems.isEmpty()) return
        mInput.cancelSeek()
        hideEpg()
        // 与原版 LiveActivity.showUI 一致：显示前先同步当前分组与频道位置，避免抽屉先落到收藏行再跳
        setPosition()
        updateUi { it.copy(drawerVisible = true, epgMode = false, controlsVisible = false, infoVisible = false) }
        setUITimer()
    }

    private fun hideUI() {
        App.removeCallbacks(r4)
        if (!uiFlow.value.drawerVisible) return
        hideEpg()
        updateUi { it.copy(drawerVisible = false, epgMode = false) }
        setPosition()
    }

    private fun showControl(view: View?) {
        mInput.cancelSeek()
        updateUi { it.copy(controlsVisible = true, drawerVisible = false, infoVisible = false) }
        App.post({ view?.requestFocus() }, 25)
        setR1Callback()
        hideInfo()
    }

    private fun hideControl() {
        App.removeCallbacks(r1)
        updateUi { it.copy(controlsVisible = false) }
    }

    private fun showInfo() {
        updateUi { it.copy(infoVisible = true) }
        setR3Callback()
    }

    private fun hideInfo() {
        App.removeCallbacks(r3)
        updateUi { it.copy(infoVisible = false) }
    }

    private fun setInfo() {
        val channel = mChannel ?: return
        viewModel.getEpg(channel)
        val line = channel.line
        updateUi {
            it.copy(
                channelNumber = channel.number,
                channelName = channel.show,
                channelLogo = channel.logo,
                channelLine = line,
                showLine = channel.lineVisible == View.VISIBLE
            )
        }
        binding.liveBridgeEngine.text = line
        setPlaybackMode()
    }

    private fun setArtwork() {
        val channel = mChannel ?: return
        val logo = channel.logo
        if (logo.isNotBlank()) {
            loadArtwork(logo)
            return
        }
        val name = channel.show
        lifecycleScope.launch {
            val resolved = LiveLogoResolver.resolve(name) ?: return@launch
            if (mChannel?.show == name && mChannel?.logo.isNullOrBlank()) loadArtwork(resolved)
        }
    }

    private fun loadArtwork(logo: String) {
        val target = object : com.fongmi.android.tv.impl.CustomTarget<android.graphics.drawable.Drawable>() {
            override fun onResourceReady(resource: android.graphics.drawable.Drawable, transition: com.bumptech.glide.request.transition.Transition<in android.graphics.drawable.Drawable>?) {
                binding.player.setDefaultArtwork(resource)
            }

            override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                binding.player.setDefaultArtwork(null)
            }
        }
        val model = LiveLogoResolver.glideModel(logo)
        if (model is java.io.File) {
            com.bumptech.glide.Glide.with(this).load(model)
                .override(com.fongmi.android.tv.utils.ResUtil.getScreenWidth(), com.fongmi.android.tv.utils.ResUtil.getScreenHeight())
                .into(target)
            return
        }
        com.fongmi.android.tv.utils.ImgUtil.load(this, logo, target)
    }

    private fun setR1Callback() = App.post(r1, Constant.INTERVAL_HIDE)

    private fun setR3Callback() = App.post(r3, Constant.INTERVAL_HIDE)

    private fun setUITimer() = App.post(r4, Constant.INTERVAL_HIDE)

    private fun sampleTraffic() {
        updateUi { it.copy(netSpeed = sampleNetSpeed()) }
        App.post(r2, 1000)
    }

    private fun sampleNetSpeed(): String {
        val uid = applicationInfo.uid
        val rx = TrafficStats.getUidRxBytes(uid)
        if (rx == TrafficStats.UNSUPPORTED.toLong()) return ""
        val now = System.currentTimeMillis()
        val prevBytes = lastRxBytes
        val prevTime = lastRxTime
        lastRxBytes = rx
        lastRxTime = now
        if (prevBytes < 0 || prevTime <= 0 || now <= prevTime) return ""
        val delta = rx - prevBytes
        if (delta <= 0) return "0 KB/s"
        val speed = delta * 1000f / (now - prevTime)
        return when {
            speed >= 1024f * 1024f -> String.format(Locale.getDefault(), "%.1f MB/s", speed / (1024f * 1024f))
            else -> String.format(Locale.getDefault(), "%.0f KB/s", speed / 1024f)
        }
    }

    // ---------------- 播放状态回调 ----------------

    override fun onPrepare() = setPlaybackMode()

    override fun onDecodeChanged() = setPlaybackMode()

    override fun onTracksChanged() = Unit

    override fun onError(msg: String) = mLive.playbackError(msg)

    override fun onRefresh(): Boolean {
        mLive.refresh()
        return true
    }

    override fun onReclaim() = mLive.refresh()

    override fun onStateChanged(state: Int) {
        when (state) {
            Player.STATE_BUFFERING -> {
                showProgress()
                updateUi { it.copy(buffering = true) }
            }
            Player.STATE_READY -> {
                hideProgress()
                updateUi { it.copy(buffering = false) }
                player().reset()
            }
            Player.STATE_ENDED -> {
                if (isWebPlaybackActive()) onPlaybackEnded()
                updateUi { it.copy(playing = false) }
            }
        }
    }

    override fun onPlaybackEnded() = mLive.playbackEnded()

    override fun onPlayingChanged(isPlaying: Boolean) {
        if (isPlaying || isPaused() || isWebPlaybackActive()) updateUi { it.copy(playing = isPlaying) }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && isOwner) mInput.cancelSeek()
    }

    override fun onWebProgressChanged(visible: Boolean) {
        if (visible) showProgress() else hideProgress()
    }

    override fun onWebPlaybackChanged(active: Boolean) {
        PlaybackAction.setWebPlaybackMode(active, binding.liveBridgeEngine)
        if (!active) setPlaybackMode()
    }

    private fun setPlaybackMode() {
        if (isWebPlaybackActive() || service() == null) return
        PlaybackAction.setPlaybackMode(player(), binding.liveBridgeEngine)
        val label = binding.liveBridgeEngine.text?.toString().orEmpty()
        updateUi { it.copy(playerLabel = label) }
    }

    // ---------------- 控制层动作 ----------------

    private fun onControlAction(action: LiveControlAction) {
        when (action) {
            LiveControlAction.CONFIG -> {
                HistoryDialog.create().live().readOnly().show(this)
                hideControl()
            }
            LiveControlAction.HOME -> onHome()
            LiveControlAction.PLAY_PAUSE -> checkPlay()
            LiveControlAction.LINE -> mLive.nextLine(false)
            LiveControlAction.PLAYER -> {
                PlayerEngineDialog.show(this)
                hideControl()
            }
            LiveControlAction.DECODER -> {
                DecoderSettingDialog.create().show(this)
                hideControl()
            }
            LiveControlAction.SPEED -> {
                SpeedSettingDialog.create().show(this)
                hideControl()
            }
            LiveControlAction.SCALE -> setScale((LiveSetting.getScale() + 1) % resources.getStringArray(R.array.select_scale).size)
            LiveControlAction.TRACK_TEXT, LiveControlAction.TRACK_AUDIO, LiveControlAction.TRACK_VIDEO -> {
                val type = when (action) {
                    LiveControlAction.TRACK_TEXT -> 3
                    LiveControlAction.TRACK_AUDIO -> 1
                    else -> 2
                }
                TrackDialog.create().type(type).show(this)
                hideControl()
            }
            LiveControlAction.INVERT -> {
                LiveSetting.putInvert(!LiveSetting.isInvert())
                updateUi { it.copy(invert = LiveSetting.isInvert()) }
            }
            LiveControlAction.ACROSS -> {
                LiveSetting.putAcross(!LiveSetting.isAcross())
                updateUi { it.copy(across = LiveSetting.isAcross()) }
            }
            LiveControlAction.CHANGE -> {
                LiveSetting.putChange(!LiveSetting.isChange())
                updateUi { it.copy(change = LiveSetting.isChange()) }
            }
        }
    }

    private fun onControlLongClick(action: LiveControlAction) {
        if (action == LiveControlAction.SPEED) {
            PlaybackAction.toggleSpeed(player(), binding.liveBridgeHint)
            val hint = binding.liveBridgeHint.text?.toString().orEmpty()
            if (hint.isNotBlank()) {
                updateUi { it.copy(quickMessage = hint) }
                App.post(r5, 1200)
            }
        }
    }

    private fun onHome() {
        if (LiveConfig.isOnly()) setLive(getHome())
        else LiveDialog.create().show(this)
        hideControl()
    }

    private fun setScale(scale: Int) {
        LiveSetting.putScale(scale)
        binding.player.setResizeMode(PlayerSetting.getScaleMode(scale))
        val label = resources.getStringArray(R.array.select_scale)[scale]
        updateUi { it.copy(scaleLabel = label) }
    }

    private fun checkPlay() {
        if (isWebPlaybackPlaying() || player().isPlaying) onPaused() else onPlay()
    }

    private fun onPaused() {
        mInput.cancelSeek()
        if (pauseWebPlayback()) return
        controller().pause()
    }

    private fun onPlay() {
        mInput.cancelSeek()
        if (resumeWebPlayback()) return
        controller().play()
    }

    // ---------------- LiveInput.Listener ----------------

    override fun canHandleKeyEvent(): Boolean = !uiFlow.value.drawerVisible && !uiFlow.value.controlsVisible

    override fun canSeek(): Boolean = player().canSeek()

    override fun onShow(number: String) {
        App.removeCallbacks(r5)
        updateUi { it.copy(digital = number) }
    }

    override fun onFind(number: String) {
        hideDigital()
        setPosition(LiveConfig.get().findByChannelNumber(number, currentGroupItems()))
    }

    private fun hideDigital() {
        App.removeCallbacks(r5)
        updateUi { it.copy(digital = "") }
    }

    override fun onSeeking(time: Long) {
        if (!player().canSeek()) return
        hideProgress()
        val text = if (time > 0) NuvioStrings.get(R.string.live_fast_forward, formatTime(abs(time))) else NuvioStrings.get(R.string.live_rewind, formatTime(abs(time)))
        updateUi { it.copy(seekText = text) }
    }

    override fun onSeekEnd(time: Long) {
        hideCenter()
        seekTo(time)
    }

    override fun onSeekCancel() = hideCenter()

    override fun onKeyUp() {
        if (LiveSetting.isInvert()) mLive.nextChannel() else mLive.prevChannel()
    }

    override fun onKeyDown() {
        if (LiveSetting.isInvert()) mLive.prevChannel() else mLive.nextChannel()
    }

    override fun onKeyLeft() = mLive.prevLine()

    override fun onKeyRight() = mLive.nextLine(true)

    override fun onKeyCenter() {
        hideInfo()
        showUI()
    }

    override fun onMenu() = showControl(null)

    override fun onSingleTap() = onToggle()

    override fun onDoubleTap() {
        if (uiFlow.value.drawerVisible) hideUI()
        else if (uiFlow.value.controlsVisible) hideControl()
        else onMenu()
    }

    private fun onToggle() {
        if (uiFlow.value.controlsVisible) hideControl()
        else if (uiFlow.value.drawerVisible) hideUI()
        else showUI()
        hideInfo()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU && KeyUtil.isActionDown(event)) mInput.cancelSeek()
        // 左右键两段式：第一次只呼出信息条，信息条已显示时再按才切线路（直播不可 seek 时）；
        // 抽屉（频道栏）显示时左右键交给抽屉做列间切换，不切线路；
        // 控制层显示时先收起控制层再显示信息条（二者互斥）
        if ((event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) &&
            KeyUtil.isActionDown(event) && service() != null && !player().canSeek() &&
            !uiFlow.value.drawerVisible
        ) {
            mInput.cancelSeek()
            val infoShown = uiFlow.value.infoVisible
            if (uiFlow.value.controlsVisible) hideControl()
            showInfo()
            if (infoShown) {
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) mLive.prevLine() else mLive.nextLine(true)
            }
            return true
        }
        // 抽屉/控制层操作期间每次按键都重置收起倒计时，停止操作 5 秒后才自动隐藏
        if (uiFlow.value.drawerVisible) setUITimer()
        if (uiFlow.value.controlsVisible) setR1Callback()
        if (service() != null && mInput.onKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onBackInvoked() {
        when {
            uiFlow.value.controlsVisible -> hideControl()
            uiFlow.value.infoVisible -> hideInfo()
            uiFlow.value.drawerVisible -> hideUI()
            handleWebViewNavigation() -> Unit
            else -> {
                if (isTaskRoot) startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                super.onBackInvoked()
            }
        }
    }

    // ---------------- Clock.Callback & 生命周期 ----------------

    override fun onTimeChanged(time: Long) {
        val clock = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault()).format(LocalDateTime.now())
        updateUi { it.copy(clock = clock) }
    }

    override fun onStart() {
        super.onStart()
        // 从设置页返回时热重载台标配置并按新开关/尺寸重算抽屉列宽
        LiveLogoResolver.init(this)
        syncLists(forceRevision = true)
        mClock.stop().start()
    }

    override fun onStop() {
        mInput.cancelSeek()
        super.onStop()
        if (PlayerSetting.isBackgroundOff()) mClock.stop()
    }

    override fun onDestroy() {
        mInput.cancelSeek()
        mClock.release()
        App.removeCallbacks(r0, r1, r2, r3, r4, r5)
        super.onDestroy()
    }

    // ---------------- Compose 状态同步 ----------------

    private fun updateUi(block: (NuvioLiveUiState) -> NuvioLiveUiState) {
        val next = block(uiFlow.value)
        if (next != uiFlow.value) uiFlow.value = next
    }

    private fun updateDrawer(block: (LiveDrawerState) -> LiveDrawerState) {
        val next = block(drawerFlow.value)
        if (next != drawerFlow.value) drawerFlow.value = next
    }

    /** 对齐原版 LiveActivity.setSelected：只更新频道列表选中标记，不重建列表、不测量列宽、不抢焦点。 */
    private fun setSelected() {
        val target = mChannel?.let { channelItems.indexOf(it) } ?: return
        if (target < 0) return
        updateDrawer { current ->
            val rows = current.channels
            if (rows.getOrNull(target)?.selected == true && rows.indexOfFirst { it.selected } == target) {
                return@updateDrawer current
            }
            current.copy(channels = rows.mapIndexed { index, item ->
                val selected = index == target
                if (item.selected == selected) item else item.copy(selected = selected)
            })
        }
    }

    private fun syncLists(forceRevision: Boolean = false) {
        val current = drawerFlow.value
        val groupNames = groupItems.map { it.name }
        val channelRows = channelItems.map { LiveChannelItem(it.number, it.name, it.logo, it.isSelected) }
        val epgRows = epgItems.map { LiveEpgItem(it.title, it.time, it.isSelected) }
        val contentChanged = current.groups != groupNames ||
            current.channels != channelRows || current.epgItems != epgRows
        // 列宽只在内容/字号变化时重测，避免 EPG/选中态刷新时遍历全量频道
        val (groupWidthDp, channelWidthDp, epgWidthDp) = if (contentChanged || forceRevision) {
            measureDrawerWidths()
        } else {
            Triple(current.groupWidthDp, current.channelWidthDp, current.epgWidthDp)
        }
        val activeGroup = mGroup?.let { groupItems.indexOf(it) } ?: -1
        val activeChannel = (mChannel?.let { channelItems.indexOf(it) } ?: -1)
            .takeIf { it >= 0 } ?: channelItems.indexOfFirst { it.isSelected }
        val activeEpg = epgItems.indexOfFirst { it.isSelected }
        val epgNow = mChannel?.getData(viewModel.zoneId)?.epgData?.title.orEmpty()
        val next = current.copy(
            revision = if (forceRevision || contentChanged) current.revision + 1 else current.revision,
            groups = groupNames,
            channels = channelRows,
            epgItems = epgRows,
            selectedGroup = activeGroup.coerceAtLeast(0),
            selectedChannel = activeChannel.coerceAtLeast(0),
            selectedEpg = activeEpg.coerceAtLeast(0),
            epgTitle = epgNow,
            groupWidthDp = groupWidthDp,
            channelWidthDp = channelWidthDp,
            epgWidthDp = epgWidthDp
        )
        if (next == current) return
        drawerFlow.value = next
        syncSettings()
    }

    private fun syncSettings() {
        val scale = resources.getStringArray(R.array.select_scale)[LiveSetting.getScale()]
        val invert = LiveSetting.isInvert()
        val across = LiveSetting.isAcross()
        val change = LiveSetting.isChange()
        updateUi {
            if (it.scaleLabel == scale && it.invert == invert && it.across == across && it.change == change) it
            else it.copy(scaleLabel = scale, invert = invert, across = across, change = change)
        }
    }

    /** 复刻原版 LiveActivity.setWidth：用轻量 Paint 测量一次，避免在 Compose 重组中全量测量造成卡顿。 */
    private fun measureDrawerWidths(): Triple<Float, Float, Float> {
        val density = resources.displayMetrics.density.coerceAtLeast(0.01f)
        val screenPx = ResUtil.getScreenWidth().toFloat()
        val fontScale = FontPrefs.currentScale()
        val groupPx = groupItems.maxOfOrNull { ResUtil.getTextWidth(it.name, 16) * fontScale } ?: 0f
        val groupW = minOf(groupPx + ResUtil.dp2px(52), screenPx / 4).coerceAtLeast(ResUtil.dp2px(140).toFloat())
        // 编号 38dp + 台标固定占位（跟随配置宽度）+ 间距 10dp 每行都计入；关闭台标时不占位
        val logoCfg = LiveLogoPrefs.current()
        val logoFixedPx = if (logoCfg.enabled) ResUtil.dp2px(48 + logoCfg.drawerLogoWidthDp) else 0
        val channelPx = channelItems.maxOfOrNull {
            logoFixedPx + maxOf(ResUtil.getTextWidth(it.name, 16), ResUtil.getTextWidth(it.number, 14)) * fontScale
        } ?: 0f
        val channelW = minOf(channelPx + ResUtil.dp2px(48), screenPx / 2)
            .coerceAtLeast(ResUtil.dp2px(if (logoCfg.enabled) 300 else 220).toFloat())
        val epgPx = epgItems.maxOfOrNull { ResUtil.getTextWidth(it.title, 16) * fontScale } ?: 0f
        val epgW = minOf(epgPx + ResUtil.dp2px(52), screenPx / 2).coerceAtLeast(ResUtil.dp2px(260).toFloat())
        return Triple(groupW / density, channelW / density, epgW / density)
    }

    private fun formatTime(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
        else String.format(Locale.getDefault(), "%02d:%02d", m, s)
    }
}
