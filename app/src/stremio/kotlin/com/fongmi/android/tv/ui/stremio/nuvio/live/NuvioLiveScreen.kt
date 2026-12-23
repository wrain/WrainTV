package com.fongmi.android.tv.ui.stremio.nuvio.live

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.transition.Transition
import com.fongmi.android.tv.impl.CustomTarget
import com.fongmi.android.tv.utils.ResUtil
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class LiveChannelItem(
    val number: String = "",
    val name: String = "",
    val logo: String = "",
    val selected: Boolean = false
)

data class LiveEpgItem(
    val title: String = "",
    val time: String = "",
    val selected: Boolean = false
)

/** 抽屉专有状态：与时钟/网速/进度等高频状态隔离，避免每秒刷新导致频道列表整体重组。 */
data class LiveDrawerState(
    val revision: Int = 0,
    val groups: List<String> = emptyList(),
    val channels: List<LiveChannelItem> = emptyList(),
    val epgItems: List<LiveEpgItem> = emptyList(),
    val selectedGroup: Int = 0,
    val selectedChannel: Int = 0,
    val selectedEpg: Int = 0,
    val epgTitle: String = "",
    val groupWidthDp: Float = 160f,
    val channelWidthDp: Float = 260f,
    val epgWidthDp: Float = 320f
)

data class NuvioLiveUiState(
    val drawerVisible: Boolean = false,
    val epgMode: Boolean = false,
    val controlsVisible: Boolean = false,
    val infoVisible: Boolean = false,
    val progressVisible: Boolean = false,
    val error: String = "",
    val digital: String = "",
    val quickMessage: String = "",
    val seekText: String = "",
    val title: String = "",
    val subtitle: String = "",
    val channelNumber: String = "",
    val channelName: String = "",
    val channelLogo: String = "",
    val channelLine: String = "",
    val showLine: Boolean = false,
    val clock: String = "",
    val netSpeed: String = "",
    val buffering: Boolean = false,
    val playing: Boolean = true,
    val scaleLabel: String = "",
    val invert: Boolean = false,
    val across: Boolean = false,
    val change: Boolean = false,
    val playerLabel: String = "",
    val decoderLabel: String = ""
)

/** 直播控制层主栏动作，与原版 view_control_live_action 一一对应。 */
enum class LiveControlAction(val label: String) {
    CONFIG(NuvioStrings.get(R.string.live_source)),
    HOME(NuvioStrings.get(R.string.ui_nav_home)),
    PLAY_PAUSE(NuvioStrings.get(R.string.detail_play)),
    LINE(NuvioStrings.get(R.string.live_line_label)),
    PLAYER(NuvioStrings.get(R.string.player_player)),
    DECODER(NuvioStrings.get(R.string.player_decoder)),
    SPEED(NuvioStrings.get(R.string.player_speed)),
    SCALE(NuvioStrings.get(R.string.player_aspect)),
    TRACK_TEXT(NuvioStrings.get(R.string.player_subtitle)),
    TRACK_AUDIO(NuvioStrings.get(R.string.player_audio_track)),
    TRACK_VIDEO(NuvioStrings.get(R.string.live_picture)),
    INVERT(NuvioStrings.get(R.string.live_flip)),
    ACROSS(NuvioStrings.get(R.string.live_cross_group)),
    CHANGE(NuvioStrings.get(R.string.live_auto_line))
}

@Composable
fun NuvioLiveScreen(
    state: NuvioLiveUiState,
    drawerState: LiveDrawerState,
    onSelectGroup: (Int) -> Unit,
    onSelectChannel: (Int) -> Unit,
    onLongClickChannel: (Int) -> Unit,
    onSelectEpg: (Int) -> Unit,
    onControlAction: (LiveControlAction) -> Unit,
    onControlLongClick: (LiveControlAction) -> Unit = {}
) {
    val accent = NuvioTheme.palette.secondary
    val ring = NuvioTheme.focusRing

    Box(modifier = Modifier.fillMaxSize()) {
        // 抽屉隐藏时完全不组合，呼出时以当前选中项一次性建好列表，避免残留滚动状态
        LiveDrawer(
            visible = state.drawerVisible,
            state = drawerState,
            epgMode = state.epgMode,
            onSelectGroup = onSelectGroup,
            onSelectChannel = onSelectChannel,
            onLongClickChannel = onLongClickChannel,
            onSelectEpg = onSelectEpg
        )

        if (state.infoVisible && !state.drawerVisible && !state.controlsVisible) {
            LiveTopBar(state)
            LiveBottomInfo(state, drawerState.epgTitle)
        }

        if (state.controlsVisible) {
            LiveControlBar(
                state = state,
                onControlAction = onControlAction,
                onControlLongClick = onControlLongClick
            )
        }

        LiveStatusOverlay(state, accent, ring)
    }
}

/**
 * 顶部左上角显示大号频道编号，右上角保留状态信息（时钟、网速、缓冲）。
 * 底部只显示台标/频道名/EPG/线路，避免频道号上下重复。
 */
@Composable
private fun LiveTopBar(state: NuvioLiveUiState) {
    val topGrad = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0f))
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(topGrad)
            .padding(start = 40.dp, end = 40.dp, top = 16.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.channelNumber.isNotBlank()) {
            Text(
                state.channelNumber,
                color = NuvioTheme.palette.secondary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        } else {
            Spacer(Modifier.width(1.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.netSpeed.isNotBlank()) {
                LiveStatusPill(state.netSpeed)
                Spacer(Modifier.width(10.dp))
            }
            if (state.buffering) {
                LiveStatusPill(NuvioStrings.get(R.string.live_buffering))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                state.clock,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun LiveBottomInfo(state: NuvioLiveUiState, epgTitle: String) {
    // 与顶部对称的黑色透明渐变托底
    val bottomGrad = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.78f))
    )
    val logoCfg = LiveLogoPrefs.current()
    val plateShape = RoundedCornerShape(16.dp)
    // 左块主题色透明渐变；右块单独降低透明度并压暗，保证白字在播放画面上清晰可读
    val plateFill = NuvioTheme.focusRing.brush(alpha = 0.28f)
    val textPlateFill = NuvioTheme.focusRing.brush(alpha = 0.42f)
    val plateBorder = NuvioTheme.focusRing.border(1.5.dp, alpha = 0.85f)
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(bottomGrad)
                .padding(start = 40.dp, end = 40.dp, bottom = 24.dp, top = 112.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 左：固定尺寸台标底板，logo 留四周内边距后居中显示；关闭台标时整块隐藏
                if (logoCfg.enabled) {
                    val pad = logoCfg.bottomLogoPaddingDp
                    val innerW = (logoCfg.bottomLogoWidthDp - pad * 2).coerceAtLeast(32)
                    val innerH = (logoCfg.bottomLogoHeightDp - pad * 2).coerceAtLeast(16)
                    Box(
                        modifier = Modifier
                            .requiredSize(width = logoCfg.bottomLogoWidthDp.dp, height = logoCfg.bottomLogoHeightDp.dp)
                            .clip(plateShape)
                            .background(plateFill)
                            .border(plateBorder, plateShape),
                        contentAlignment = Alignment.Center
                    ) {
                        ChannelLogo(
                            state.channelLogo,
                            state.channelName,
                            modifier = Modifier.width(innerW.dp).height(innerH.dp),
                            targetHeightDp = innerH,
                            maxWidthDp = innerW,
                            centerBadge = true
                        )
                    }
                }
                // 右：频道名 / 当前 EPG 两行底板，底边与台标底板齐平
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 68.dp)
                        .clip(plateShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .background(textPlateFill)
                        .border(plateBorder, plateShape)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            state.channelName,
                            color = Color.White,
                            fontSize = 21.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.showLine && state.channelLine.isNotBlank()) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                state.channelLine,
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            epgTitle.ifBlank { NuvioStrings.get(R.string.live_no_epg) },
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            NuvioStrings.get(R.string.live_switch_line_hint),
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * 台标显示与原版 LiveActivity 对齐并补上多源 fallback 与统一视觉尺寸：
 * - 非空 logo 直接用原地址；空 logo 经 LiveLogoResolver 异步匹配在线台标；
 * - 统一经 LiveLogoTransformation 裁掉透明边并等比缩放到相同可见高度，避免大小不一；
 * - 全部未命中或加载失败才显示频道名首字徽标（抽屉列表关闭徽标，固定占位保持对齐）。
 * 用 key(resolved, fallback, targetHeightDp) 保证仅在地址变化时加载一次。
 */
@Composable
private fun ChannelLogo(
    url: String,
    fallback: String,
    modifier: Modifier = Modifier,
    showBadge: Boolean = true,
    targetHeightDp: Int = LiveLogoPrefs.current().bottomLogoHeightDp,
    maxWidthDp: Int = LiveLogoPrefs.current().bottomLogoWidthDp,
    alignStart: Boolean = false,
    centerBadge: Boolean = false,
    badgeFontSizeSp: Float = 44f
) {
    val resolved by produceState(
        initialValue = url.ifBlank { LiveLogoResolver.cached(fallback) },
        url,
        fallback
    ) {
        value = if (url.isNotBlank()) url else LiveLogoResolver.resolve(fallback)
    }
    var failed by remember(resolved) { mutableStateOf(false) }
    if (resolved.isNullOrBlank() || failed) {
        if (!showBadge) return
        if (centerBadge) {
            // 无台标时在透明衬底内显示放大的频道名首字，上下左右居中
            Box(contentAlignment = Alignment.Center, modifier = modifier) {
                Text(
                    fallback.take(1),
                    color = NuvioTheme.palette.secondary.copy(alpha = 0.85f),
                    fontSize = badgeFontSizeSp.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        } else {
            Box(
                contentAlignment = if (alignStart) Alignment.BottomStart else Alignment.Center,
                modifier = modifier
                    .widthIn(max = 72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(NuvioTheme.palette.secondary.copy(alpha = 0.18f))
            ) {
                Text(fallback.take(1), color = NuvioTheme.palette.secondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        return
    }
    key(resolved, fallback, targetHeightDp, maxWidthDp, alignStart) {
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    scaleType = if (alignStart) ImageView.ScaleType.FIT_START else ImageView.ScaleType.FIT_CENTER
                    // 已落本地的台标同步解码并命中内存位图缓存，首帧直接出图，无网络/异步加载过程
                    val local = if (url.isBlank()) {
                        LiveLogoResolver.localBitmap(fallback, targetHeightDp, maxWidthDp)
                    } else null
                    if (local != null) {
                        setImageBitmap(local)
                    } else {
                        val glideModel = LiveLogoResolver.glideModel(resolved.orEmpty())
                        if (glideModel == null) {
                            failed = true
                        } else {
                            Glide.with(this).asBitmap().load(glideModel)
                                .transform(
                                    LiveLogoTransformation(
                                        ResUtil.dp2px(targetHeightDp),
                                        ResUtil.dp2px(maxWidthDp)
                                    )
                                )
                                .into(object : CustomTarget<Bitmap>() {
                                    override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                                        setImageBitmap(resource)
                                    }

                                    override fun onLoadCleared(placeholder: Drawable?) {
                                        setImageBitmap(null)
                                    }

                                    override fun onLoadFailed(errorDrawable: Drawable?) {
                                        failed = true
                                    }
                                })
                        }
                    }
                }
            },
            modifier = modifier
        )
    }
}

@Composable
private fun LiveStatusPill(text: String) {
    Text(
        text,
        color = Color.White.copy(alpha = 0.9f),
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
private fun LiveDrawer(
    visible: Boolean,
    state: LiveDrawerState,
    epgMode: Boolean,
    onSelectGroup: (Int) -> Unit,
    onSelectChannel: (Int) -> Unit,
    onLongClickChannel: (Int) -> Unit,
    onSelectEpg: (Int) -> Unit
) {
    // 隐藏时完全不组合抽屉内容：与原版 View.GONE 等价，避免残留滚动状态与动画
    if (!visible) return

    // 右侧直边、无圆角，与原版抽屉右侧贴合屏幕边缘一致
    val shape = RectangleShape
    val backdrop = NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.94f)
    val border = NuvioTheme.colors.Border.copy(alpha = 0.6f)
    val accent = NuvioTheme.palette.secondary
    // 列宽由 Activity 按原版 LiveActivity.setWidth 在 syncLists 时一次算好，避免抽屉重组时全量测量造成卡顿抖动
    val groupWidth = state.groupWidthDp.dp
    val channelWidth = state.channelWidthDp.dp
    val drawerWidth = if (epgMode) state.epgWidthDp.dp else groupWidth + 12.dp + channelWidth

    // 焦点挂在列容器（LazyColumn 之外），方向键与 OK 全部由列容器统一处理。
    // 子条目不再 focusable，因此 Compose 的 BringIntoViewResponder 完全不会触发 LazyColumn 的异步滚动动画。
    // 抽屉显示时左右键用于分组列/频道列之间切换，不切线路；
    // 抽屉隐藏时左右键由 Activity 处理为切线路 + 呼出信息条；
    // 呼出抽屉默认落在当前频道列，左键可回到分组列，OK 选中分组后进入频道列
    var focusedColumn by remember(epgMode) { mutableStateOf(if (epgMode) 2 else 1) }
    val groupFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    val epgFocus = remember { FocusRequester() }
    LaunchedEffect(focusedColumn, epgMode) {
        val requester = if (epgMode) epgFocus else if (focusedColumn == 0) groupFocus else channelFocus
        runCatching { requester.requestFocus() }
    }

    Box(Modifier.fillMaxHeight()) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidth)
                .clip(shape)
                .background(backdrop)
                .border(1.dp, border, shape)
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp)
        ) {
            if (!epgMode) {
                LiveDrawerColumn(
                    count = state.groups.size,
                    initialFocus = state.selectedGroup,
                    focusRequester = groupFocus,
                    columnFocused = focusedColumn == 0,
                    onFocusChange = { index -> if (index != state.selectedGroup) onSelectGroup(index) },
                    onActivate = { index -> focusedColumn = 1; onSelectGroup(index) },
                    onMoveLeft = {},
                    onMoveRight = { focusedColumn = 1 },
                    modifier = Modifier.width(groupWidth)
                ) { index, focused ->
                    LiveDrawerItem(
                        text = state.groups.getOrNull(index).orEmpty(),
                        focused = focused,
                        selected = index == state.selectedGroup,
                        accent = accent
                    )
                }
                Spacer(Modifier.width(12.dp))
                LiveDrawerColumn(
                    count = state.channels.size,
                    initialFocus = state.selectedChannel,
                    focusRequester = channelFocus,
                    columnFocused = focusedColumn == 1,
                    onActivate = onSelectChannel,
                    onLongActivate = onLongClickChannel,
                    onMoveLeft = { focusedColumn = 0 },
                    onMoveRight = {},
                    modifier = Modifier.width(channelWidth)
                ) { index, focused ->
                    val item = state.channels.getOrNull(index) ?: LiveChannelItem()
                    LiveDrawerChannelItem(item = item, focused = focused, accent = accent)
                }
            } else {
                LiveDrawerColumn(
                    count = state.epgItems.size,
                    initialFocus = state.selectedEpg,
                    focusRequester = epgFocus,
                    columnFocused = true,
                    onActivate = onSelectEpg,
                    modifier = Modifier.fillMaxWidth()
                ) { index, focused ->
                    val item = state.epgItems.getOrNull(index) ?: LiveEpgItem()
                    LiveDrawerEpgItem(item = item, focused = focused, accent = accent)
                }
            }
        }
    }
}

@Composable
private fun LiveDrawerColumn(
    count: Int,
    initialFocus: Int,
    focusRequester: FocusRequester,
    columnFocused: Boolean,
    onFocusChange: (Int) -> Unit = {},
    onActivate: (Int) -> Unit,
    onLongActivate: (Int) -> Unit = {},
    onMoveLeft: (() -> Unit)? = null,
    onMoveRight: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    item: @Composable (index: Int, focused: Boolean) -> Unit
) {
    val target = initialFocus.coerceIn(0, (count - 1).coerceAtLeast(0))
    var focusedIndex by remember { mutableStateOf(target) }
    // 呼出时把当前选中项放在距顶 3 行的位置，避免焦点贴第一行
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (target - 3).coerceAtLeast(0))
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    var longHandled by remember { mutableStateOf(false) }

    // 只在焦点移出上下缓冲带时才滚动，并把焦点停在距边缘 2 行的舒适位置，
    // 不再每次按键都把目标项顶到列表第一行
    fun ensureFocusVisible(index: Int) {
        val first = listState.firstVisibleItemIndex
        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: first
        val span = (last - first + 1).coerceAtLeast(1)
        val edge = 2
        val nextFirst = when {
            index < first + edge -> (index - edge).coerceAtLeast(0)
            index > last - edge -> (index - span + edge + 1).coerceAtLeast(0)
            else -> return
        }
        if (nextFirst != first) scope.launch { listState.scrollToItem(nextFirst) }
    }

    LaunchedEffect(initialFocus, count) {
        focusedIndex = target
        ensureFocusVisible(target)
    }

    // 焦点停留 180ms 后才通知外部切换分组频道；
    // LaunchedEffect 会取消上一次未完成的延迟，快速连按上下键不会反复重载频道列表
    LaunchedEffect(focusedIndex) {
        delay(180)
        onFocusChange(focusedIndex)
    }

    val handleKey: (KeyEvent) -> Boolean = key@{ event ->
        val native = event.nativeKeyEvent
        when (native.keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                if (native.action == AndroidKeyEvent.ACTION_DOWN && count > 0) {
                    val next = when (native.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> if (focusedIndex <= 0) count - 1 else focusedIndex - 1
                        else -> if (focusedIndex >= count - 1) 0 else focusedIndex + 1
                    }
                    focusedIndex = next
                    ensureFocusVisible(next)
                }
                true
            }
            AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT) onMoveLeft?.invoke()
                    else onMoveRight?.invoke()
                }
                onMoveLeft != null || onMoveRight != null
            }
            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when {
                    native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 1 -> {
                        longHandled = true
                        onLongActivate(focusedIndex)
                        true
                    }
                    native.action == AndroidKeyEvent.ACTION_UP && longHandled -> {
                        longHandled = false
                        true
                    }
                    native.action == AndroidKeyEvent.ACTION_UP -> {
                        onActivate(focusedIndex)
                        true
                    }
                    else -> true
                }
            }
            else -> false
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .focusRequester(focusRequester)
            .focusable(interactionSource = interaction)
            .onKeyEvent(handleKey)
    ) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxHeight()
        ) {
            items(count = count) { index ->
                item(index, columnFocused && index == focusedIndex)
            }
        }
    }
}

@Composable
private fun LiveDrawerItem(
    text: String,
    focused: Boolean,
    selected: Boolean,
    accent: Color
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                when {
                    focused -> accent.copy(alpha = 0.20f)
                    selected -> accent.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .then(if (focused) Modifier.border(2.dp, NuvioTheme.focusRing.brush(), shape) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text,
            color = if (focused || selected) Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveDrawerChannelItem(
    item: LiveChannelItem,
    focused: Boolean,
    accent: Color
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) accent.copy(alpha = 0.20f) else if (item.selected) accent.copy(alpha = 0.12f) else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, NuvioTheme.focusRing.brush(), shape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // 编号与台标均固定占位，无论是否命中都保证频道名起点一致
        Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                item.number,
                color = if (focused || item.selected) accent else NuvioTheme.colors.TextSecondary,
                fontSize = 14.sp,
                maxLines = 1
            )
        }
        val drawerLogoCfg = LiveLogoPrefs.current()
        val drawerPlateShape = RoundedCornerShape(8.dp)
        val drawerPlateFill = NuvioTheme.focusRing.brush(alpha = 0.08f)
        val drawerPlateBorder = NuvioTheme.focusRing.border(1.dp, alpha = 0.20f)
        // 统一浅色底板占位，无台标时显示居中放大的频道名首字；关闭台标时整块隐藏
        if (drawerLogoCfg.enabled) {
            Box(
                modifier = Modifier
                    .width(drawerLogoCfg.drawerLogoWidthDp.dp)
                    .height(44.dp)
                    .clip(drawerPlateShape)
                    .background(drawerPlateFill)
                    .border(drawerPlateBorder, drawerPlateShape)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                ChannelLogo(
                    item.logo,
                    item.name,
                    modifier = Modifier.width((drawerLogoCfg.drawerLogoWidthDp - 8).coerceAtLeast(32).dp)
                        .height((drawerLogoCfg.drawerLogoHeightDp - 4).coerceAtLeast(16).dp),
                    showBadge = true,
                    targetHeightDp = (drawerLogoCfg.drawerLogoHeightDp - 4).coerceAtLeast(16),
                    maxWidthDp = (drawerLogoCfg.drawerLogoWidthDp - 8).coerceAtLeast(32),
                    centerBadge = true,
                    badgeFontSizeSp = 20f
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            item.name,
            color = if (focused || item.selected) Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 16.sp,
            fontWeight = if (item.selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LiveDrawerEpgItem(
    item: LiveEpgItem,
    focused: Boolean,
    accent: Color
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) accent.copy(alpha = 0.20f) else if (item.selected) accent.copy(alpha = 0.12f) else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, NuvioTheme.focusRing.brush(), shape) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            item.title,
            color = if (focused || item.selected) Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(item.time, color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun LiveControlBar(
    state: NuvioLiveUiState,
    onControlAction: (LiveControlAction) -> Unit,
    onControlLongClick: (LiveControlAction) -> Unit
) {
    val bottomGrad = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.88f))
    )
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    val actions = remember(state.playing, state.scaleLabel, state.invert, state.across, state.change, state.playerLabel, state.decoderLabel, state.channelLine) {
        buildList {
            add(LiveControlAction.PLAY_PAUSE to (if (state.playing) NuvioStrings.get(R.string.common_pause) else NuvioStrings.get(R.string.common_play)))
            add(LiveControlAction.HOME to state.title.ifBlank { NuvioStrings.get(R.string.ui_nav_home) })
            add(LiveControlAction.CONFIG to NuvioStrings.get(R.string.live_source))
            if (state.channelLine.isNotBlank()) add(LiveControlAction.LINE to state.channelLine)
            add(LiveControlAction.PLAYER to state.playerLabel.ifBlank { NuvioStrings.get(R.string.player_player) })
            if (state.decoderLabel.isNotBlank()) add(LiveControlAction.DECODER to state.decoderLabel)
            add(LiveControlAction.SPEED to NuvioStrings.get(R.string.player_speed))
            add(LiveControlAction.SCALE to state.scaleLabel.ifBlank { NuvioStrings.get(R.string.player_aspect) })
            add(LiveControlAction.TRACK_TEXT to NuvioStrings.get(R.string.player_subtitle))
            add(LiveControlAction.TRACK_AUDIO to NuvioStrings.get(R.string.player_audio_track))
            add(LiveControlAction.TRACK_VIDEO to NuvioStrings.get(R.string.live_picture))
            add(LiveControlAction.INVERT to (if (state.invert) NuvioStrings.get(R.string.live_flip_on) else NuvioStrings.get(R.string.live_flip)))
            add(LiveControlAction.ACROSS to (if (state.across) NuvioStrings.get(R.string.live_cross_group_on) else NuvioStrings.get(R.string.live_cross_group)))
            add(LiveControlAction.CHANGE to (if (state.change) NuvioStrings.get(R.string.live_auto_line_on) else NuvioStrings.get(R.string.live_auto_line)))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(bottomGrad)
                .padding(start = 40.dp, end = 40.dp, bottom = 28.dp, top = 80.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(actions) { index, (action, label) ->
                    LiveFocusChip(
                        text = label,
                        focusedAccent = if (action == LiveControlAction.INVERT && state.invert ||
                            action == LiveControlAction.ACROSS && state.across ||
                            action == LiveControlAction.CHANGE && state.change
                        ) NuvioTheme.palette.secondary else null,
                        focusRequester = if (index == 0) firstFocus else null,
                        onLongClick = if (action == LiveControlAction.SPEED) ({ onControlLongClick(action) }) else null,
                        onClick = { onControlAction(action) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveFocusChip(
    text: String,
    focusedAccent: Color? = null,
    focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val accent = focusedAccent ?: NuvioTheme.palette.secondary
    val okModifier = liveOkClickModifier(onClick = onClick, onLongClick = onLongClick)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    focused -> accent.copy(alpha = 0.22f)
                    focusedAccent != null -> accent.copy(alpha = 0.12f)
                    else -> Color.White.copy(alpha = 0.08f)
                }
            )
            .then(
                when {
                    focused -> Modifier.border(2.dp, NuvioTheme.focusRing.brush(), shape)
                    focusedAccent != null -> Modifier.border(1.dp, accent.copy(alpha = 0.6f), shape)
                    else -> Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interaction)
            .then(okModifier)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        if (text.contains("·")) {
            Icon(
                Icons.Filled.Public,
                contentDescription = null,
                tint = if (focused) accent else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.86f),
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun LiveStatusOverlay(state: NuvioLiveUiState, accent: Color, ring: com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioFocusRingStyle) {
    if (state.digital.isNotBlank()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                state.digital,
                color = Color.White,
                fontSize = 72.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 40.dp, vertical = 20.dp)
            )
        }
    }
    if (state.quickMessage.isNotBlank()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Text(
                state.quickMessage,
                color = Color.White,
                fontSize = 16.sp,
                modifier = Modifier
                    .padding(top = 60.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
    }
    if (state.seekText.isNotBlank()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                state.seekText,
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 28.dp, vertical = 14.dp)
            )
        }
    }
    if (state.error.isNotBlank()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .border(1.dp, ring.brush(), RoundedCornerShape(20.dp))
                    .padding(horizontal = 40.dp, vertical = 28.dp)
            ) {
                Text(NuvioStrings.get(R.string.live_play_failed), color = accent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Text(state.error, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }
    }
    if (state.progressVisible && state.error.isBlank()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = accent, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
        }
    }
}

/** 同时支持 OK 短按与长按的焦点修饰符：长按消费整次按下-抬起，避免松手误触发短按。 */
@Composable
private fun liveOkClickModifier(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
): Modifier {
    var longHandled by remember { mutableStateOf(false) }
    return Modifier.onKeyEvent { event ->
        val native = event.nativeKeyEvent
        if (native.keyCode != AndroidKeyEvent.KEYCODE_DPAD_CENTER &&
            native.keyCode != AndroidKeyEvent.KEYCODE_ENTER &&
            native.keyCode != AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
        ) return@onKeyEvent false
        when {
            native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 1 && onLongClick != null -> {
                longHandled = true
                onLongClick()
                true
            }
            native.action == AndroidKeyEvent.ACTION_UP && longHandled -> {
                longHandled = false
                true
            }
            native.action == AndroidKeyEvent.ACTION_UP && native.repeatCount == 0 -> {
                onClick()
                true
            }
            native.action == AndroidKeyEvent.ACTION_DOWN -> true
            else -> false
        }
    }
}
