package com.fongmi.android.tv.ui.stremio.nuvio.player

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.delay

/** 气泡底色：三个弹出层共用，保证小三角与气泡同色衔接。 */
private val BubbleBg = Color(0xF2101010)
/** 播放控制区选中/强调色：跟随 Nuvio 主题，与详情页线路 Tab、全站选中态一致。 */
@Composable
private fun playbackAccent(): Color = NuvioTheme.palette.secondary
/** 主栏按钮宽度，所有按钮统一尺寸，气泡锚定算偏移时要用。 */
private val ActionButtonWidth = 88.dp
/** 设置气泡宽度：面板外壳与底部箭头容器共用，保证箭头 align CenterEnd 贴到面板右缘。 */
private val SettingsBubbleWidth = 214.dp
/** 设置面板项：面板渲染与焦点定位共用，保证索引一致（比例项用于二级气泡返回）。 */
private val SETTINGS_ITEMS = listOf(
    NuvioMoreAction.REPLAY to NuvioStrings.get(R.string.player_replay),
    NuvioMoreAction.REPEAT to NuvioStrings.get(R.string.player_loop),
    NuvioMoreAction.SCALE to NuvioStrings.get(R.string.player_aspect),
    NuvioMoreAction.TRACK_AUDIO to NuvioStrings.get(R.string.player_audio_track),
    NuvioMoreAction.TRACK_VIDEO to NuvioStrings.get(R.string.player_video_track),
    NuvioMoreAction.SPEED to NuvioStrings.get(R.string.player_speed),
    NuvioMoreAction.DANMAKU to NuvioStrings.get(R.string.player_danmaku_setting),
    NuvioMoreAction.DECODER to NuvioStrings.get(R.string.player_decoder),
    NuvioMoreAction.PLAYER to NuvioStrings.get(R.string.player_player)
)

/** 二级气泡对应的设置行索引，用于把浮层小三角对齐到该行。 */
private val SECONDARY_ROW = mapOf(
    "SCALE" to 2,
    "PLAYER" to 8,
    "DECODER" to 7
)

/** 播放控制层的一帧状态，全部由 Activity 侧刷新，UI 只读。 */
data class NuvioPlayerUiState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val playing: Boolean = false,
    /** 顶部信息条标题：当前正在播放的集名。 */
    val title: String = "",
    /** 控制区左上角 logo 回退时显示的节目名称（详情页主标题），不是当前集名。 */
    val programTitle: String = "",
    val siteName: String = "",
    /** 实时下行网速文本（如 "1.2 MB/s"），空串时不显示。 */
    val netSpeed: String = "",
    /** 是否正在缓冲：为真时顶部信息条显示「缓冲中」提示。 */
    val buffering: Boolean = false,
    val logoUrl: String = "",
    val repeatOne: Boolean = false,
    val speed: Float = 1f,
    val scaleLabel: String = "",
    val scaleIndex: Int = 0,
    /** 播放器选择：当前可用引擎名（本机只有 ExoPlayer 时仅一项）。 */
    val playerOptions: List<String> = listOf("ExoPlayer"),
    val playerIndex: Int = 0,
    /** 解码方式：仅视频，按当前引擎支持的模式动态过滤。 */
    val decoderOptions: List<String> = emptyList(),
    val decoderIndex: Int = 0,
    /** 选集面板当前展示线路的全部集名（可能来自线路预览，不代表正在播放的线路）。 */
    val episodes: List<String> = emptyList(),
    /** 所有线路名（选集面板线路 Tab 数据源）。 */
    val lineNames: List<String> = emptyList(),
    /** 选集面板线路 Tab 当前高亮的线路名（预览线路）。 */
    val currentLine: String = "",
    /** 选集面板线路 Tab 中，真正在播放的那条线路名（用于加"播放中"标记）。 */
    val playingLine: String = "",
    /** 当前正在播放的集名，用于选集面板高亮与初始焦点。 */
    val currentEpisode: String = "",
    /** 片头/片尾按钮文字：未设或自动时显示「片头」「片尾」，已设显示时间点。 */
    val openingLabel: String = NuvioStrings.get(R.string.player_intro),
    val endingLabel: String = NuvioStrings.get(R.string.player_outro),
    /** 控制栏顶部媒体信息胶囊（编码/分辨率/帧率/动态范围/音频/封装/解码）。 */
    val mediaTags: List<MediaInfoTag> = emptyList(),
    /** 主栏弹幕开关：true 显示弹幕、false 隐藏。 */
    val danmakuEnabled: Boolean = true
)

/** 主栏按钮动作。 */
enum class NuvioPlayerAction {
    PLAY_PAUSE, PREV, NEXT, EPISODE, SOURCE, TRACK_TEXT, DANMAKU_TOGGLE, REFRESH, OPENING, ENDING, SETTINGS
}

/** 设置面板内的低频动作。 */
enum class NuvioMoreAction {
    REPLAY, REFRESH, REPEAT, SCALE, PLAYER, DECODER, DANMAKU, TRACK_AUDIO, TRACK_VIDEO, SPEED
}

private fun scaleOptions(): List<String> = listOf(NuvioStrings.get(R.string.player_original), NuvioStrings.get(R.string.player_fill), NuvioStrings.get(R.string.player_fit))

/** 二级选项面板：把 panel 名映射到选项与当前索引，统一给焦点/焦点定位逻辑取值。 */
private fun NuvioPlayerUiState.secondaryOptions(panel: String): Pair<List<String>, Int> = when (panel) {
    "SCALE" -> scaleOptions() to scaleIndex
    "PLAYER" -> playerOptions to playerIndex
    "DECODER" -> decoderOptions to decoderIndex
    else -> emptyList<String>() to 0
}

/**
 * Nuvio 播放控制层：渐变遮罩 + 底部控制区（标题 logo / 进度条 / 按钮行）。
 *
 * 设置、选集、比例各自以气泡形式贴在触发按钮上方，带小三角指向按钮；点选项即收起。
 * 气泡对父布局上报 0 尺寸，弹出时不会撑开/挤压按钮行。
 */
@Composable
fun NuvioPlayerOverlay(
    state: NuvioPlayerUiState,
    controlsVisible: Boolean,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onBack: () -> Unit,
    onAction: (NuvioPlayerAction) -> Unit = {},
    onMoreAction: (NuvioMoreAction) -> Unit = {},
    onSelectEpisode: (String) -> Unit = {},
    /** 选集面板切线路：只切视图不起播，由 Activity 维护预览线路状态。 */
    onSelectFlag: (String) -> Unit = {},
    onSwitchSource: () -> Unit = {},
    onSelectScale: (Int) -> Unit = {},
    onSelectPlayer: (Int) -> Unit = {},
    onSelectDecoder: (Int) -> Unit = {},
    /** 片头/片尾按钮上下键微调，delta 为 ±1000ms。 */
    onAdjustMark: (NuvioPlayerAction, Long) -> Unit = { _, _ -> },
    /** 片头/片尾按钮长按 OK 恢复自动。 */
    onResetMark: (NuvioPlayerAction) -> Unit = {},
    /** 弹出层开合同步给 Activity：打开时返回键交 Compose 逐级收起。 */
    onPanelStateChanged: (Boolean) -> Unit = {}
) {
    val actionFocus = remember { NuvioPlayerAction.entries.associateWith { FocusRequester() } }
    // 是否曾弹出过控制层：首次弹开焦点固定在第一个按钮，之后恢复到 lastFocusedAction。
    var hasShownOnce by remember { mutableStateOf(false) }
    // 记录上一次焦点所在的主栏按钮（含仅方向键移动、未按 OK 的情况）。
    var lastFocusedAction by remember { mutableStateOf<NuvioPlayerAction?>(null) }

    var panel by remember { mutableStateOf<String?>(null) }

    // 主栏高亮稳定性：collectIsFocusedAsState 在 state 变化重组时可能短暂丢失焦点交互，
    // 表现为「焦点还在但高亮边框没了」。用父级状态独立记录当前应高亮的按钮，focused || active 双保险。
    var activeAction by remember { mutableStateOf<NuvioPlayerAction?>(null) }
    // 操作完成后主动把焦点重新落回按钮：避免 OK/上下键触发重组后焦点被系统导航带走。
    var focusRestore by remember { mutableStateOf<Pair<NuvioPlayerAction, Int>?>(null) }
    fun requestFocusRestore(action: NuvioPlayerAction) {
        activeAction = action
        focusRestore = action to (focusRestore?.second ?: 0) + 1
    }

    LaunchedEffect(focusRestore) {
        val (action, _) = focusRestore ?: return@LaunchedEffect
        delay(40)
        if (!controlsVisible || panel != null) return@LaunchedEffect
        runCatching { actionFocus[action]?.requestFocus() }
    }

    // 面板开合：同步给 Activity；控制栏隐藏时清空面板。
    // 仅在面板关闭（panel==null）时把焦点拉回主栏：首次弹开给第一个按钮，否则恢复到上次焦点按钮
    // （即触发按钮本身）。面板打开/切换时由各面板自己管理焦点，这里不抢，避免与面板聚焦打架。
    LaunchedEffect(panel, controlsVisible) {
        onPanelStateChanged(panel != null && controlsVisible)
        if (!controlsVisible) {
            panel = null
            return@LaunchedEffect
        }
        // 面板打开后焦点进面板内部，主栏不再保持高亮，避免同时亮两处。
        if (panel != null) {
            activeAction = null
            return@LaunchedEffect
        }
        delay(60)
        val target = if (!hasShownOnce) {
            hasShownOnce = true
            actionFocus[NuvioPlayerAction.PLAY_PAUSE]
        } else {
            lastFocusedAction?.let { actionFocus[it] } ?: actionFocus[NuvioPlayerAction.PLAY_PAUSE]
        }
        target?.requestFocus()
    }

    // 面板打开时返回键一级一级收起（二级气泡→设置→关闭），Activity 此时不消费返回键。
    BackHandler(enabled = controlsVisible && panel != null) {
        if (panel in setOf("SCALE", "PLAYER", "DECODER")) panel = "SETTINGS" else panel = null
    }

    // 缓冲层独立于控制栏：卡顿时控制栏往往已超时隐藏，所以不能放进 controlsVisible 分支。
    // 对齐原版 VideoActivity 的 showProgress——居中转圈 + 实时网速，READY 时整层消失。
    if (state.buffering) BufferingLayer(state.netSpeed)

    if (!controlsVisible) {
        Box(Modifier.fillMaxSize())
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xB3000000),
                        0.20f to Color(0x00000000),
                        0.70f to Color(0x00000000),
                        0.86f to Color(0xA6000000),
                        1f to Color(0xEC000000)
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部信息条
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp, end = 36.dp, top = 20.dp)
                    .clickable(onClick = onBack)
            ) {
                Canvas(modifier = Modifier.size(24.dp)) {
                    val stroke = 2.5.dp.toPx()
                    drawLine(Color.White, Offset(size.width * 0.62f, size.height * 0.18f), Offset(size.width * 0.30f, size.height * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(size.width * 0.30f, size.height * 0.5f), Offset(size.width * 0.62f, size.height * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                }
                Spacer(Modifier.width(12.dp))
                Text(state.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                if (state.siteName.isNotBlank()) {
                    Spacer(Modifier.width(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public, contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(state.siteName, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                }
                if (state.playingLine.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .widthIn(max = 220.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            state.playingLine, color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // 媒体信息胶囊 + 系统时钟统一放到顶部信息条最右端。
                Spacer(Modifier.weight(1f))
                if (state.mediaTags.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        state.mediaTags.forEachIndexed { index, tag ->
                            if (index > 0) Spacer(Modifier.width(8.dp))
                            MediaInfoChip(tag)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                }
                ClockText()
            }
            Spacer(Modifier.weight(1f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 40.dp, end = 40.dp, bottom = 18.dp)
            ) {
                TitleLogo(state, modifier = Modifier.padding(bottom = 12.dp))
                NuvioSeekBar(
                    state = state,
                    onSeekBy = onSeekBy,
                    onSeekTo = onSeekTo,
                    onFocusChanged = { focused -> if (focused) activeAction = null },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                NuvioPlayActions(
                    state = state,
                    focusMap = actionFocus,
                    panel = panel,
                    activeAction = activeAction,
                    onFocusAction = { lastFocusedAction = it; activeAction = it },
                    onAction = { action ->
                        when (action) {
                            NuvioPlayerAction.SETTINGS -> panel = if (panel == "SETTINGS" || panel in setOf("SCALE", "PLAYER", "DECODER")) null else "SETTINGS"
                            NuvioPlayerAction.EPISODE -> panel = if (panel == "EPISODE") null else "EPISODE"
                            NuvioPlayerAction.SOURCE -> { onSwitchSource(); panel = null }
                            else -> { onAction(action); panel = null; requestFocusRestore(action) }
                        }
                    },
                    onMoreAction = { action -> onMoreAction(action); panel = null },
                    onOpenScale = { panel = "SCALE" },
                    onOpenPlayer = { panel = "PLAYER" },
                    onOpenDecoder = { panel = "DECODER" },
                    onSelectEpisode = { name -> panel = null; onSelectEpisode(name) },
                    onSelectFlag = { name -> onSelectFlag(name) },
                    onSelectScale = { index -> panel = null; onSelectScale(index) },
                    onSelectPlayer = { index -> panel = null; onSelectPlayer(index) },
                    onSelectDecoder = { index -> panel = null; onSelectDecoder(index) },
                    onAdjustMark = { action, delta -> onAdjustMark(action, delta); requestFocusRestore(action) },
                    onResetMark = { action -> onResetMark(action); requestFocusRestore(action) },
                    onDismissPanel = { panel = null },
                    onExitScale = { panel = "SETTINGS" },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * 独立缓冲层：对齐原版 VideoActivity 的 showProgress（view_progress.xml），
 * 但配色走 Nuvio 主题强调色。全屏居中转圈 + 下方实时网速，不依赖控制栏显隐、
 * 不参与焦点（不 focusable），READY 后由 state.buffering=false 整体撤掉。
 */
@Composable
private fun BufferingLayer(netSpeed: String) {
    val accent = playbackAccent()
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                modifier = Modifier.size(56.dp),
                strokeWidth = 4.dp,
                color = accent
            )
            if (netSpeed.isNotBlank()) {
                Spacer(Modifier.height(40.dp))
                Text(netSpeed, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * 气泡锚点：按自身自然尺寸测量绘制，但对父布局上报 0×0，故不会撑开按钮行。
 * 相对触发按钮定位——居中或右对齐；小三角在下方指向按钮。
 */
@Composable
private fun AnchoredBubble(
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val buttonWidthPx = with(density) { ActionButtonWidth.toPx().toInt() }
    val gapPx = with(density) { 6.dp.toPx().toInt() }
    Layout(content = content, modifier = modifier) { measurables, _ ->
        val placeable = measurables.first().measure(Constraints())
        val x = if (alignEnd) buttonWidthPx - placeable.width else (buttonWidthPx - placeable.width) / 2
        val y = -(placeable.height + gapPx)
        layout(0, 0) {
            placeable.place(x, y)
        }
    }
}

/**
 * 相对父容器固定偏移的浮层：按自身自然尺寸测量并绘制在 (offsetX, offsetY)，
 * 但对父布局上报 0×0，故不撑开、不影响兄弟节点的布局。
 * 用于把比例气泡挂到设置气泡左侧，避免被设置面板的测量高度牵连。
 */
@Composable
private fun FloatingBubble(
    x: Dp,
    y: Dp,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val xPx = with(density) { x.toPx().toInt() }
    val yPx = with(density) { y.toPx().toInt() }
    Layout(content = content) { measurables, _ ->
        val placeable = measurables.first().measure(Constraints())
        layout(0, 0) {
            placeable.place(xPx, yPx)
        }
    }
}

/** 指向下方触发按钮的小三角。 */
@Composable
private fun BubbleArrowDown(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = Modifier.size(18.dp, 10.dp).then(modifier)) {
        drawPath(
            path = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            },
            color = color
        )
    }
}

/** 指向右侧（比例行）的小三角。 */
@Composable
private fun BubbleArrowRight(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = Modifier.size(10.dp, 18.dp).then(modifier)) {
        drawPath(
            path = Path().apply {
                moveTo(0f, 0f)
                lineTo(0f, size.height)
                lineTo(size.width, size.height / 2f)
                close()
            },
            color = color
        )
    }
}

/** 气泡面板通用外壳：圆角、描边、内边距。 */
@Composable
private fun BubbleShell(width: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(14.dp))
            .background(BubbleBg)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(8.dp),
        content = content
    )
}

/** 气泡内一行：左图标 + 右文字（设置项、比例项共用）。 */
@Composable
private fun BubbleItemRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    width: Dp,
    /** 有二级选项的项显示右箭头，表示可展开。 */
    arrow: Boolean = false,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val ring = NuvioTheme.focusRing
    val shape = RoundedCornerShape(10.dp)
    // 区分「选中」（主题强调色）和「焦点」（主题色描边/白底）。
    val accent = playbackAccent()
    val tint = when {
        selected -> accent
        focused -> Color.White
        else -> Color.White.copy(alpha = 0.9f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(width)
            .height(46.dp)
            .clip(shape)
            .background(
                when {
                    focused -> accent.copy(alpha = 0.14f)
                    selected -> accent.copy(alpha = 0.18f)
                    else -> Color.Transparent
                }
            )
            .then(
                when {
                    focused -> Modifier.border(2.dp, ring.brush(), shape)
                    selected -> Modifier.border(2.dp, accent, shape)
                    else -> Modifier
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interactionSource)
            .clickable(onClick = onClick)
            .okKeyClick(onClick)
            .directionKeys(onUp, onDown, onLeft, onRight)
            .padding(horizontal = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = tint, fontSize = 15.sp, fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        } else if (arrow) {
            Icon(Icons.Filled.ChevronRight, contentDescription = null,
                tint = tint.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
        }
    }
}

/** 设置气泡：5 项竖向列表，左图标右文字。刷新已移入常驻区。 */
@Composable
private fun SettingsPanel(
    state: NuvioPlayerUiState,
    focusRequesters: List<FocusRequester>,
    onMoreAction: (NuvioMoreAction) -> Unit,
    onOpenScale: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenDecoder: () -> Unit,
    onPanelFocused: (Int) -> Unit
) {
    BubbleShell(width = SettingsBubbleWidth) {
        SETTINGS_ITEMS.forEachIndexed { index, (action, label) ->
            BubbleItemRow(
                icon = moreIcon(action), label = label,
                selected = action == NuvioMoreAction.REPEAT && state.repeatOne,
                width = 198.dp,
                arrow = action in setOf(NuvioMoreAction.SCALE, NuvioMoreAction.PLAYER, NuvioMoreAction.DECODER),
                onClick = {
                    when (action) {
                        NuvioMoreAction.SCALE -> onOpenScale()
                        NuvioMoreAction.PLAYER -> onOpenPlayer()
                        NuvioMoreAction.DECODER -> onOpenDecoder()
                        else -> onMoreAction(action)
                    }
                },
                focusRequester = focusRequesters.getOrNull(index),
                onFocused = { onPanelFocused(index) }
            )
            if (index < SETTINGS_ITEMS.lastIndex) Spacer(Modifier.height(4.dp))
        }
    }
}

/** 二级选项气泡（比例/播放器/解码共用）：竖向列表，左图标右文字，高亮当前项。 */
@Composable
private fun OptionPanel(
    options: List<String>,
    selectedIndex: Int,
    icon: ImageVector,
    focusRequesters: List<FocusRequester>,
    onSelect: (Int) -> Unit,
    onPanelFocused: (Int) -> Unit
) {
    BubbleShell(width = 150.dp) {
        options.forEachIndexed { index, label ->
            BubbleItemRow(
                icon = icon, label = label,
                selected = index == selectedIndex,
                width = 134.dp,
                onClick = { onSelect(index) },
                focusRequester = focusRequesters.getOrNull(index),
                onFocused = { onPanelFocused(index) }
            )
            if (index < options.lastIndex) Spacer(Modifier.height(4.dp))
        }
    }
}

/** 选集气泡：线路 Tab + 网格卡片，高亮当前集；焦点锁在选集区内，打开即落在当前集。
 *  线路 Tab 随焦点切换预览线路（onSelectFlag），只切视图不起播；点集才起播（onSelect）。 */
@Composable
private fun EpisodePanel(
    state: NuvioPlayerUiState,
    focusRequesters: List<FocusRequester>,
    lineFocusRequesters: List<FocusRequester>,
    onSelect: (String) -> Unit,
    onSelectFlag: (String) -> Unit,
    onPanelFocused: (Int) -> Unit,
    onLineFocused: (Int) -> Unit,
    lineFocusIndex: Int,
    lineFocused: Boolean
) {
    // 打开时把焦点送到当前集；找不到当前集时退回第一个。
    val currentIndex = state.episodes.indexOfFirst { it == state.currentEpisode }.let { if (it >= 0) it else 0 }
    // 让当前集落在首屏，否则懒加载的卡片尚未组合、FocusRequester 无法注册。
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = currentIndex)
    LaunchedEffect(state.episodes, state.currentEpisode) {
        // 焦点仍在线路 Tab 时切线路导致集列表更新，不能把焦点抢回集网格。
        if (lineFocused) return@LaunchedEffect
        delay(80)
        runCatching { focusRequesters.getOrNull(currentIndex)?.requestFocus() }
    }
    BubbleShell(width = 600.dp) {
        Text(NuvioStrings.get(R.string.detail_episodes), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp))
        // 线路 Tab：多条线路时才显示；点击/OK 只切视图，不起播。
        if (state.lineNames.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                state.lineNames.forEachIndexed { index, name ->
                    LineTab(
                        name = name,
                        selected = name == state.currentLine,
                        playing = name == state.playingLine,
                        onClick = { onSelectFlag(name) },
                        focusRequester = lineFocusRequesters.getOrNull(index),
                        onFocused = { onLineFocused(index) }
                    )
                }
            }
        }
        if (state.episodes.isEmpty()) {
            Text(NuvioStrings.get(R.string.player_no_episodes), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        } else {
            // 6 列给集名更宽的展示空间，配合 wrap 让长集名完整换行显示不被截断。
            val rows = (state.episodes.size + 5) / 6
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = gridState,
                modifier = Modifier.height((rows * 46).dp.coerceAtMost(276.dp))
            ) {
                itemsIndexed(state.episodes) { index, name ->
                    EpisodeChip(
                        name = name, selected = name == state.currentEpisode,
                        onClick = { onSelect(name) },
                        focusRequester = focusRequesters.getOrNull(index),
                        onFocused = { onPanelFocused(index) }
                    )
                }
            }
        }
    }
}

/** 线路 Tab 卡片：选中态主题色边框+淡底+勾选，"播放中"的线路额外带小圆点。 */
@Composable
private fun LineTab(
    name: String,
    selected: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val ring = NuvioTheme.focusRing
    val accent = playbackAccent()
    val shape = RoundedCornerShape(16.dp)
    val tint = when {
        selected -> accent
        focused -> Color.White
        else -> Color.White.copy(alpha = 0.82f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 30.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f))
            .then(
                when {
                    focused -> Modifier.border(2.dp, ring.brush(), shape)
                    selected -> Modifier.border(2.dp, accent, shape)
                    else -> Modifier
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interactionSource)
            .clickable(onClick = onClick)
            .okKeyClick(onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(name, color = tint, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        if (playing && !selected) Spacer(Modifier.width(4.dp).height(4.dp).clip(CircleShape).background(accent))
    }
}

/** 统一大小的按钮：图标 + 文字常驻，扁平小圆角。 */
@Composable
private fun PlayActionButton(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
    /** 父级维护的「当前应高亮按钮」：与 focused 取或，避免重组时焦点交互短暂丢失导致边框消失。 */
    active: Boolean = false,
    onFocused: () -> Unit = {},
    /** 片头/片尾用：上下键微调（±1000ms）。 */
    onAdjust: ((Long) -> Unit)? = null,
    /** 片头/片尾用：长按 OK 恢复自动。 */
    onLongClick: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    var longPressed by remember { mutableStateOf(false) }
    fun handleClick() {
        if (!longPressed) onClick()
        longPressed = false
    }
    fun handleLongClick() {
        longPressed = true
        onLongClick?.invoke()
    }
    val focused by interactionSource.collectIsFocusedAsState()
    // 焦点落到该按钮时上报，供下次弹出控制层恢复位置。
    LaunchedEffect(focused) { if (focused) onFocused() }
    // 高亮 = 真实焦点 || 父级记录的当前按钮。重组导致 focused 短暂为 false 时边框不闪断。
    val highlight = focused || active
    val ring = NuvioTheme.focusRing
    val shape = RoundedCornerShape(12.dp)
    val accent = playbackAccent()
    val tint = when {
        selected -> accent
        highlight -> Color.White
        else -> Color.White.copy(alpha = 0.78f)
    }
    val bg = when {
        highlight -> Color.White.copy(alpha = 0.16f)
        selected -> accent.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.04f)
    }
    val iconScale = if (highlight) 1.12f else 1f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = Modifier
            .width(ActionButtonWidth)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(shape)
            .background(bg)
            .then(if (highlight) Modifier.border(2.dp, ring.brush(), shape) else Modifier)
            .focusable(interactionSource = interactionSource)
            .clickable(onClick = { handleClick() })
            .okKeyClick(onClick = { handleClick() }, onLongClick = if (onLongClick != null) ({ handleLongClick() }) else null)
            .directionKeys(
                onUp = if (onAdjust != null) ({ onAdjust(1000L); true }) else null,
                onDown = if (onAdjust != null) ({ onAdjust(-1000L); true }) else null
            )
            .padding(vertical = 10.dp)
    ) {
        if (icon != null) {
            Box {
                Icon(icon, contentDescription = null, tint = tint,
                    modifier = Modifier.size(24.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent,
                    modifier = Modifier.size(11.dp).align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp))
            }
            Spacer(Modifier.height(4.dp))
        }
        Text(label, color = tint, fontSize = if (icon == null) 13.sp else 12.sp,
            fontWeight = FontWeight.Medium, maxLines = if (icon == null) 2 else 1,
            textAlign = TextAlign.Center)
    }
}

/** 选集小卡片（气泡内）：比主栏按钮更小，整块可聚焦。 */
@Composable
private fun EpisodeChip(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    isFirstRow: Boolean = false,
    isLastRow: Boolean = false,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onDownBeyond: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val ring = NuvioTheme.focusRing
    val shape = RoundedCornerShape(8.dp)
    val accent = playbackAccent()
    val bg = when {
        focused -> accent.copy(alpha = 0.18f)
        selected -> accent.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.05f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(3.dp)
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(bg)
            .then(
                when {
                    focused -> Modifier.border(2.dp, ring.brush(), shape)
                    selected -> Modifier.border(2.dp, accent, shape)
                    else -> Modifier
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interactionSource)
            .clickable(onClick = onClick)
            .okKeyClick(onClick)
            // 边界方向消费掉事件：上到首行无效（焦点留原地），下到末行关闭弹层；左右由调用方给出横向循环目标。
            .directionKeys(
                onUp = if (isFirstRow) ({ true }) else null,
                onDown = if (isLastRow) ({ onDownBeyond(); true }) else null,
                onLeft = onLeft,
                onRight = onRight
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = if (selected && !focused) accent else Color.White, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
    }
}

/** 控制区左上方的节目标题 logo：优先 logo 图，失败回退节目名称（不是当前集名）。 */
@Composable
private fun TitleLogo(state: NuvioPlayerUiState, modifier: Modifier = Modifier) {
    var logoFailed by remember(state.logoUrl) { mutableStateOf(false) }
    val showLogo = state.logoUrl.isNotBlank() && !logoFailed
    val fallbackTitle = state.programTitle.ifBlank { state.title }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (showLogo) {
            AsyncImage(
                model = state.logoUrl,
                imageLoader = StremioImageLoader.get(LocalContext.current),
                contentDescription = fallbackTitle,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier
                    .height(72.dp)
                    .widthIn(max = 360.dp)
            )
        } else {
            Text(fallbackTitle, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** 主栏常驻按钮：设置永远在最右；刷新在常驻区；气泡锚定在触发按钮上方。 */
@Composable
private fun NuvioPlayActions(
    state: NuvioPlayerUiState,
    focusMap: Map<NuvioPlayerAction, FocusRequester>,
    panel: String?,
    activeAction: NuvioPlayerAction? = null,
    onFocusAction: (NuvioPlayerAction) -> Unit,
    onAction: (NuvioPlayerAction) -> Unit,
    onMoreAction: (NuvioMoreAction) -> Unit,
    onOpenScale: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenDecoder: () -> Unit,
    onSelectEpisode: (String) -> Unit,
    onSelectFlag: (String) -> Unit,
    onSelectScale: (Int) -> Unit,
    onSelectPlayer: (Int) -> Unit,
    onSelectDecoder: (Int) -> Unit,
    onAdjustMark: (NuvioPlayerAction, Long) -> Unit,
    onResetMark: (NuvioPlayerAction) -> Unit,
    onDismissPanel: () -> Unit,
    onExitScale: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scaleFocus = remember { List(scaleOptions().size) { FocusRequester() } }
    val playerFocus = remember(state.playerOptions) { List(state.playerOptions.size) { FocusRequester() } }
    val decoderFocus = remember(state.decoderOptions) { List(state.decoderOptions.size) { FocusRequester() } }
    val settingsFocus = remember { List(SETTINGS_ITEMS.size) { FocusRequester() } }
    // 选集卡片焦点请求器：集数变化时重建（换源/换线路后集列表不同）。
    val episodeFocus = remember(state.episodes) { List(state.episodes.size) { FocusRequester() } }
    // 选集面板线路 Tab 焦点请求器：线路变化时重建。
    val lineFocus = remember(state.lineNames) { List(state.lineNames.size) { FocusRequester() } }
    // 比例右移退出时，把设置面板焦点定位到「比例」行；正常打开设置则落最后一项（播放器）。
    var settingsFocusTarget by remember { mutableStateOf(-1) }
    // 当前面板内焦点所在索引（面板项获得焦点时上报），供 Root 的方向键统一接管计算下一个目标。
    var panelFocusIndex by remember { mutableStateOf(0) }
    // 选集面板线路 Tab 当前焦点索引。
    var lineFocusIndex by remember { mutableStateOf(0) }
    // 选集面板焦点当前位于哪一行：LINE=线路 Tab，EPISODE=集网格。
    var episodeSubFocus by remember { mutableStateOf("EPISODE") }

    fun secondaryFocus(which: String): List<FocusRequester> = when (which) {
        "SCALE" -> scaleFocus
        "PLAYER" -> playerFocus
        "DECODER" -> decoderFocus
        else -> emptyList()
    }

    // 面板打开时把焦点送入面板内部并同步索引。延迟 80ms 晚于 overlay 的 60ms 主栏回拉，确保覆盖。
    LaunchedEffect(panel) {
        when (panel) {
            // 二级气泡上报 0×0，方向键按坐标搜不到里面的项；打开时显式送到当前选中项。
            "SCALE", "PLAYER", "DECODER" -> {
                delay(80)
                val (options, selected) = state.secondaryOptions(panel)
                val target = selected.coerceIn(0, (options.size - 1).coerceAtLeast(0))
                panelFocusIndex = target
                runCatching { secondaryFocus(panel).getOrNull(target)?.requestFocus() }
            }
            "SETTINGS" -> {
                delay(80)
                val target = if (settingsFocusTarget >= 0) settingsFocusTarget else SETTINGS_ITEMS.lastIndex
                settingsFocusTarget = -1
                panelFocusIndex = target
                runCatching { settingsFocus.getOrNull(target)?.requestFocus() }
            }
            "EPISODE" -> {
                val cur = state.episodes.indexOfFirst { it == state.currentEpisode }.let { if (it >= 0) it else 0 }
                panelFocusIndex = cur
                lineFocusIndex = state.lineNames.indexOf(state.currentLine).let { if (it >= 0) it else 0 }
                episodeSubFocus = "EPISODE"
            }
        }
    }

    // 切线路后同步集网格目标索引：优先当前播放集，新线路没有则第一个。
    // 焦点仍在线路 Tab 行时保持行状态并留在 Tab 上，按下载才回集网格。
    // 用 remembered 上次线路值区分「面板刚打开」与「真正切线路」，避免打开时重复抢焦点。
    val lastLineForFocus = remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.currentLine, panel) {
        val prev = lastLineForFocus.value
        lastLineForFocus.value = state.currentLine
        if (panel != "EPISODE" || prev == null || prev == state.currentLine) return@LaunchedEffect
        val target = state.episodes.indexOfFirst { it == state.currentEpisode }.let { if (it >= 0) it else 0 }
        panelFocusIndex = target
        if (episodeSubFocus == "LINE") return@LaunchedEffect
        episodeSubFocus = "EPISODE"
        delay(100)
        runCatching { episodeFocus.getOrNull(target)?.requestFocus() }
    }

    // 把焦点移到面板内指定索引并同步索引；返回 true 表示已消费按键。
    fun movePanelFocus(index: Int): Boolean {
        panelFocusIndex = index
        val req = when (panel) {
            "EPISODE" -> episodeFocus.getOrNull(index)
            "SETTINGS" -> settingsFocus.getOrNull(index)
            "SCALE", "PLAYER", "DECODER" -> secondaryFocus(panel).getOrNull(index)
            else -> null
        }
        runCatching { req?.requestFocus() }
        return true
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
        modifier = modifier.onPreviewKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (native.action != AndroidKeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            // 主栏（无弹出层）：焦点在片头/片尾按钮时，上下键无条件 ±1 秒并消费事件，
            // 焦点与高亮都留在原按钮。用父级 preview 统一接管——项级 onKeyEvent 在控制层
            // 重组时会失效（与选集/设置面板同一套可靠机制），表现为「焦点在但不加减」。
            // 判断依据用 activeAction：高亮在哪个按钮就对哪个按钮生效，
            // 即使真实焦点在重组瞬间短暂丢失也不会漏。
            if (panel == null) {
                val current = activeAction
                if (current == NuvioPlayerAction.OPENING || current == NuvioPlayerAction.ENDING) {
                    when (native.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            onAdjustMark(current, 1000L)
                            return@onPreviewKeyEvent true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            onAdjustMark(current, -1000L)
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                return@onPreviewKeyEvent false
            }
            val idx = panelFocusIndex
            when (panel) {
                "EPISODE" -> {
                    val total = state.episodes.size
                    val lineCount = state.lineNames.size
                    if (total == 0 && lineCount == 0) return@onPreviewKeyEvent true
                    // 焦点在线路 Tab 行：左右循环且焦点到哪条线路就切到哪条线路（只切视图与集列表，不起播），
                    // 下键回集网格当前集，上键无效。
                    if (episodeSubFocus == "LINE") {
                        when (native.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                lineFocusIndex = if (lineFocusIndex <= 0) lineCount - 1 else lineFocusIndex - 1
                                episodeSubFocus = "LINE"
                                runCatching { lineFocus.getOrNull(lineFocusIndex)?.requestFocus() }
                                state.lineNames.getOrNull(lineFocusIndex)?.let { onSelectFlag(it) }
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                lineFocusIndex = if (lineFocusIndex >= lineCount - 1) 0 else lineFocusIndex + 1
                                episodeSubFocus = "LINE"
                                runCatching { lineFocus.getOrNull(lineFocusIndex)?.requestFocus() }
                                state.lineNames.getOrNull(lineFocusIndex)?.let { onSelectFlag(it) }
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                episodeSubFocus = "EPISODE"
                                movePanelFocus(panelFocusIndex.coerceIn(0, (total - 1).coerceAtLeast(0)))
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> true
                            else -> false
                        }
                    } else {
                        // 焦点在集网格：仅多条线路时，首行按上进入线路 Tab 行。
                        when (native.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                val rowStart = idx / 6 * 6
                                val rowEnd = (rowStart + 5).coerceAtMost(total - 1)
                                movePanelFocus(if (idx == rowStart) rowEnd else idx - 1)
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                val rowStart = idx / 6 * 6
                                val rowEnd = (rowStart + 5).coerceAtMost(total - 1)
                                movePanelFocus(if (idx == rowEnd) rowStart else idx + 1)
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                if (idx < 6) {
                                    if (lineCount > 1) {
                                        episodeSubFocus = "LINE"
                                        lineFocusIndex = state.lineNames.indexOf(state.currentLine).let { if (it >= 0) it else 0 }
                                        runCatching { lineFocus.getOrNull(lineFocusIndex)?.requestFocus() }
                                    }
                                    true
                                } else movePanelFocus(idx - 6)
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                val lastRowStart = (total - 1) / 6 * 6
                                if (idx >= lastRowStart) { onDismissPanel(); true } else movePanelFocus((idx + 6).coerceAtMost(total - 1))
                            }
                            else -> false
                        }
                    }
                }
                "SETTINGS" -> when (native.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> if (idx <= 0) true else movePanelFocus(idx - 1)
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> if (idx >= SETTINGS_ITEMS.lastIndex) { onDismissPanel(); true } else movePanelFocus(idx + 1)
                    // 左右无效。
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> true
                    else -> false
                }
                "SCALE", "PLAYER", "DECODER" -> {
                    val (options, _) = state.secondaryOptions(panel)
                    val last = (options.size - 1).coerceAtLeast(0)
                    when (native.keyCode) {
                        // 上下循环。
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> movePanelFocus(if (idx <= 0) last else idx - 1)
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> movePanelFocus(if (idx >= last) 0 else idx + 1)
                        // 左无效；右关闭二级气泡回设置面板，并定位到对应触发项。
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> true
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val action = when (panel) {
                                "SCALE" -> NuvioMoreAction.SCALE
                                "PLAYER" -> NuvioMoreAction.PLAYER
                                else -> NuvioMoreAction.DECODER
                            }
                            settingsFocusTarget = SETTINGS_ITEMS.indexOfFirst { it.first == action }
                            onExitScale()
                            true
                        }
                        else -> false
                    }
                }
                else -> false
            }
        }
    ) {
        PlayActionButton(mainIcon(NuvioPlayerAction.PLAY_PAUSE, state.playing), if (state.playing) NuvioStrings.get(R.string.common_pause) else NuvioStrings.get(R.string.common_play),
            { onAction(NuvioPlayerAction.PLAY_PAUSE) }, focusRequester = focusMap[NuvioPlayerAction.PLAY_PAUSE],
            active = activeAction == NuvioPlayerAction.PLAY_PAUSE,
            onFocused = { onFocusAction(NuvioPlayerAction.PLAY_PAUSE) })
        PlayActionButton(Icons.Filled.SkipPrevious, NuvioStrings.get(R.string.player_prev_ep), { onAction(NuvioPlayerAction.PREV) }, focusRequester = focusMap[NuvioPlayerAction.PREV],
            active = activeAction == NuvioPlayerAction.PREV,
            onFocused = { onFocusAction(NuvioPlayerAction.PREV) })
        PlayActionButton(Icons.Filled.SkipNext, NuvioStrings.get(R.string.player_next_ep), { onAction(NuvioPlayerAction.NEXT) }, focusRequester = focusMap[NuvioPlayerAction.NEXT],
            active = activeAction == NuvioPlayerAction.NEXT,
            onFocused = { onFocusAction(NuvioPlayerAction.NEXT) })

        // 刷新放在选集前面。
        PlayActionButton(Icons.Filled.Refresh, NuvioStrings.get(R.string.player_refresh), { onAction(NuvioPlayerAction.REFRESH) }, focusRequester = focusMap[NuvioPlayerAction.REFRESH],
            active = activeAction == NuvioPlayerAction.REFRESH,
            onFocused = { onFocusAction(NuvioPlayerAction.REFRESH) })

        // 选集按钮 + 上方气泡（居中锚定）
        Box {
            PlayActionButton(Icons.Filled.GridView, NuvioStrings.get(R.string.detail_episodes), { onAction(NuvioPlayerAction.EPISODE) }, focusRequester = focusMap[NuvioPlayerAction.EPISODE],
                active = activeAction == NuvioPlayerAction.EPISODE,
                onFocused = { onFocusAction(NuvioPlayerAction.EPISODE) })
            if (panel == "EPISODE") {
                AnchoredBubble(alignEnd = false) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EpisodePanel(
                            state = state,
                            focusRequesters = episodeFocus,
                            lineFocusRequesters = lineFocus,
                            onSelect = onSelectEpisode,
                            onSelectFlag = onSelectFlag,
                            onPanelFocused = { panelFocusIndex = it; episodeSubFocus = "EPISODE" },
                            onLineFocused = { lineFocusIndex = it; episodeSubFocus = "LINE" },
                            lineFocusIndex = lineFocusIndex,
                            lineFocused = episodeSubFocus == "LINE"
                        )
                        // 三角向上叠 1dp 压在气泡底边上，消除圆角处的可见缝隙。
                        BubbleArrowDown(BubbleBg, Modifier.offset(y = (-1).dp))
                    }
                }
            }
        }

        PlayActionButton(Icons.Filled.Public, NuvioStrings.get(R.string.player_switch_source), { onAction(NuvioPlayerAction.SOURCE) }, focusRequester = focusMap[NuvioPlayerAction.SOURCE],
            active = activeAction == NuvioPlayerAction.SOURCE,
            onFocused = { onFocusAction(NuvioPlayerAction.SOURCE) })
        PlayActionButton(Icons.Filled.ClosedCaption, NuvioStrings.get(R.string.player_subtitle), { onAction(NuvioPlayerAction.TRACK_TEXT) }, focusRequester = focusMap[NuvioPlayerAction.TRACK_TEXT],
            active = activeAction == NuvioPlayerAction.TRACK_TEXT,
            onFocused = { onFocusAction(NuvioPlayerAction.TRACK_TEXT) })
        // 弹幕开关：点击切换弹幕显示/隐藏，仅用图标两态表达开关（开/关字幕框），按钮外观与其它按钮统一。
        PlayActionButton(if (state.danmakuEnabled) DanmakuOnIcon else DanmakuOffIcon, NuvioStrings.get(R.string.player_danmaku), { onAction(NuvioPlayerAction.DANMAKU_TOGGLE) },
            focusRequester = focusMap[NuvioPlayerAction.DANMAKU_TOGGLE],
            active = activeAction == NuvioPlayerAction.DANMAKU_TOGGLE,
            onFocused = { onFocusAction(NuvioPlayerAction.DANMAKU_TOGGLE) })
        // 片头/片尾：进度条端点图标 + 时间点（无文字「片头/片尾」，语义交给图标）。
        PlayActionButton(OpeningMarkIcon, state.openingLabel, { onAction(NuvioPlayerAction.OPENING) },
            focusRequester = focusMap[NuvioPlayerAction.OPENING],
            active = activeAction == NuvioPlayerAction.OPENING,
            onFocused = { onFocusAction(NuvioPlayerAction.OPENING) },
            onAdjust = { delta -> onAdjustMark(NuvioPlayerAction.OPENING, delta) },
            onLongClick = { onResetMark(NuvioPlayerAction.OPENING) })
        PlayActionButton(EndingMarkIcon, state.endingLabel, { onAction(NuvioPlayerAction.ENDING) },
            focusRequester = focusMap[NuvioPlayerAction.ENDING],
            active = activeAction == NuvioPlayerAction.ENDING,
            onFocused = { onFocusAction(NuvioPlayerAction.ENDING) },
            onAdjust = { delta -> onAdjustMark(NuvioPlayerAction.ENDING, delta) },
            onLongClick = { onResetMark(NuvioPlayerAction.ENDING) })

        // 设置按钮永远最右 + 上方气泡（右对齐锚定，小三角偏向按钮中心）
        Box {
            PlayActionButton(Icons.Filled.Settings, NuvioStrings.get(R.string.player_settings), { onAction(NuvioPlayerAction.SETTINGS) }, focusRequester = focusMap[NuvioPlayerAction.SETTINGS],
                active = activeAction == NuvioPlayerAction.SETTINGS,
                onFocused = { onFocusAction(NuvioPlayerAction.SETTINGS) })
            if (panel == "SETTINGS" || panel in setOf("SCALE", "PLAYER", "DECODER")) {
                AnchoredBubble(alignEnd = true) {
                    Box {
                        Column {
                            SettingsPanel(state, settingsFocus, onMoreAction, onOpenScale, onOpenPlayer, onOpenDecoder, onPanelFocused = { panelFocusIndex = it })
                            // 用与面板一致的确定宽度：fillMaxWidth 在 AnchoredBubble 的无约束测量下会塌陷为 0，
                            // 导致 CenterEnd 失效、箭头跑到面板左缘外。
                            Box(Modifier.width(SettingsBubbleWidth)) {
                                BubbleArrowDown(BubbleBg, Modifier.align(Alignment.CenterEnd).offset(x = (-34).dp))
                            }
                        }
                        // 二级气泡（比例/播放器/解码）挂到设置面板左侧对应行高度。用 0×0 浮层实现：
                        // 既不撑高设置面板，也不被其外壳圆角裁剪；小三角指向对应的设置行。
                        // 行高 46dp + 4dp 间距，面板内边距 8dp：第 N 行中心 = 8 + N*50 + 23。
                        val secondary = panel?.takeIf { it in setOf("SCALE", "PLAYER", "DECODER") }
                        if (secondary != null) {
                            val (options, selected) = state.secondaryOptions(secondary)
                            val row = SECONDARY_ROW[secondary] ?: 0
                            val rowCenter = 8 + row * 50 + 23
                            val bubbleHeight = 16 + options.size * 46 + (options.size - 1).coerceAtLeast(0) * 4
                            val y = (rowCenter - bubbleHeight / 2).dp
                            FloatingBubble(x = -(150.dp + 10.dp + 8.dp), y = y) {
                                val (icon, onSelect, requesters) = when (secondary) {
                                    "SCALE" -> Triple(Icons.Filled.AspectRatio, onSelectScale, scaleFocus)
                                    "PLAYER" -> Triple(Icons.Filled.Devices, onSelectPlayer, playerFocus)
                                    else -> Triple(Icons.Filled.Memory, onSelectDecoder, decoderFocus)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OptionPanel(options, selected, icon, requesters, onSelect, onPanelFocused = { panelFocusIndex = it })
                                    // 三角向左叠 1dp 压在气泡边框上，消除两者间可见缝隙。
                                    BubbleArrowRight(BubbleBg, Modifier.offset(x = (-1).dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 系统时钟：与原版 Clock 一致显示 HH:mm:ss，每秒刷新，放在顶部信息条最右端。 */
@Composable
private fun ClockText() {
    val formatter = remember { DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault()) }
    var time by remember { mutableStateOf(LocalDateTime.now().format(formatter)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            time = LocalDateTime.now().format(formatter)
        }
    }
    Text(time, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

/** 媒体信息胶囊：单行紧凑显示（主/副标题用 / 合并），统一高度、小圆角。 */
@Composable
private fun MediaInfoChip(tag: MediaInfoTag) {
    val label = if (tag.secondary.isNotBlank()) "${tag.primary}/${tag.secondary}" else tag.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * 自定义弹幕图标：横线在上的字幕框（弹幕从上方飘过的视觉暗示）。
 * 关闭态叠加一条正常方向的斜杠（左下→右上），不随整体旋转，避免斜杠方向反转。
 */
private fun danmakuIcon(off: Boolean): ImageVector = ImageVector.Builder(
    name = if (off) "DanmakuOff" else "DanmakuOn",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    val stroke = SolidColor(Color.White)
    // 外框圆角矩形
    path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(5.5f, 4.5f)
        lineTo(18.5f, 4.5f)
        quadTo(21.5f, 4.5f, 21.5f, 7.5f)
        lineTo(21.5f, 16.5f)
        quadTo(21.5f, 19.5f, 18.5f, 19.5f)
        lineTo(5.5f, 19.5f)
        quadTo(2.5f, 19.5f, 2.5f, 16.5f)
        lineTo(2.5f, 7.5f)
        quadTo(2.5f, 4.5f, 5.5f, 4.5f)
        close()
    }
    // 横线偏上
    path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
        moveTo(6.5f, 10f); lineTo(17.5f, 10f)
        moveTo(6.5f, 13.5f); lineTo(14f, 13.5f)
    }
    // 关闭态斜杠：正常方向（左下→右上）
    if (off) {
        path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
            moveTo(3.5f, 20.5f); lineTo(20.5f, 3.5f)
        }
    }
}.build()

private val DanmakuOnIcon: ImageVector = danmakuIcon(off = false)
private val DanmakuOffIcon: ImageVector = danmakuIcon(off = true)

/**
 * 片头/片尾自定义图标：一根进度条，端点用竖线+圆点标记。
 * 24x24 视口，渲染尺寸由 Icon 的 24.dp 决定（与其它按钮一致）。
 * 片头=左端高亮，片尾=右端高亮，两端镜像对称。
 */
private fun markIcon(atStart: Boolean): ImageVector = ImageVector.Builder(
    name = if (atStart) "OpeningMark" else "EndingMark",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    val stroke = SolidColor(Color.White)
    // 进度条轨道（淡）
    path(stroke = SolidColor(Color.White.copy(alpha = 0.45f)), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
        moveTo(4f, 12f); lineTo(20f, 12f)
    }
    // 端点竖线
    val ex = if (atStart) 5.5f else 18.5f
    path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
        moveTo(ex, 8.5f); lineTo(ex, 15.5f)
    }
    // 端点圆点（实心圆：用四个二次贝塞尔近似）
    path(stroke = stroke, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
        moveTo(ex - 2.2f, 12f)
        quadTo(ex - 2.2f, 9.8f, ex, 9.8f)
        quadTo(ex + 2.2f, 9.8f, ex + 2.2f, 12f)
        quadTo(ex + 2.2f, 14.2f, ex, 14.2f)
        quadTo(ex - 2.2f, 14.2f, ex - 2.2f, 12f)
    }
}.build()

private val OpeningMarkIcon: ImageVector = markIcon(atStart = true)
private val EndingMarkIcon: ImageVector = markIcon(atStart = false)

private fun mainIcon(action: NuvioPlayerAction, playing: Boolean): ImageVector = when (action) {
    NuvioPlayerAction.PLAY_PAUSE -> if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow
    else -> Icons.Filled.PlayArrow
}

private fun moreIcon(action: NuvioMoreAction): ImageVector = when (action) {
    NuvioMoreAction.REPLAY -> Icons.Filled.Replay
    NuvioMoreAction.REFRESH -> Icons.Filled.Refresh
    NuvioMoreAction.REPEAT -> Icons.Filled.Repeat
    NuvioMoreAction.SCALE -> Icons.Filled.AspectRatio
    NuvioMoreAction.PLAYER -> Icons.Filled.Devices
    NuvioMoreAction.DECODER -> Icons.Filled.Memory
    // 设置面板里是「弹幕设置」（搜索/加载弹幕），与常驻栏的弹幕开/关开关区分：用齿轮图标。
    NuvioMoreAction.DANMAKU -> Icons.Filled.Settings
    NuvioMoreAction.TRACK_AUDIO -> Icons.Filled.Audiotrack
    NuvioMoreAction.TRACK_VIDEO -> Icons.Filled.VideoSettings
    NuvioMoreAction.SPEED -> Icons.Filled.Speed
}

/** 进度条：两端时间 + 缓冲 + 主题色已播 + 圆点滑块。 */
@Composable
private fun NuvioSeekBar(
    state: NuvioPlayerUiState,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocusChanged(focused) }
    val ratio = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
    val bufferedRatio = if (state.durationMs > 0) state.bufferedMs.toFloat() / state.durationMs else 0f
    val trackHeight = if (focused) 6.dp else 4.dp
    val ring = NuvioTheme.focusRing

    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Text(formatTime(state.positionMs), color = Color.White, fontSize = 14.sp)
        Spacer(Modifier.width(16.dp))
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .focusable(interactionSource = interactionSource)
                .onKeyEvent { event ->
                    if (event.nativeKeyEvent.action != AndroidKeyEvent.ACTION_DOWN) {
                        return@onKeyEvent event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                            event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                    }
                    when (event.nativeKeyEvent.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { onSeekBy(-10_000L); true }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { onSeekBy(10_000L); true }
                        else -> false
                    }
                }
                .pointerInput(state.durationMs) {
                    detectTapGestures { offset ->
                        if (state.durationMs > 0 && size.width > 0) {
                            onSeekTo((offset.x / size.width * state.durationMs).toLong())
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(trackHeight / 2)).background(Color.White.copy(alpha = 0.24f)))
            if (bufferedRatio > 0f) {
                Box(Modifier.fillMaxWidth(bufferedRatio.coerceIn(0f, 1f)).height(trackHeight).clip(RoundedCornerShape(trackHeight / 2)).background(Color.White.copy(alpha = 0.42f)))
            }
            Box(Modifier.fillMaxWidth(ratio.coerceIn(0f, 1f)).height(trackHeight).clip(RoundedCornerShape(trackHeight / 2)).background(ring.solidColor))
            val thumbSize = if (focused) 14.dp else 8.dp
            val thumbX = (maxWidth * ratio.coerceIn(0f, 1f) - thumbSize / 2).coerceIn(0.dp, (maxWidth - thumbSize).coerceAtLeast(0.dp))
            Box(
                Modifier.offset(x = thumbX).size(thumbSize).clip(CircleShape)
                    .background(ring.solidColor)
                    .then(if (focused) Modifier.border(2.dp, ring.brush(), CircleShape) else Modifier)
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(formatTime(state.durationMs), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
    }
}

private val SELECT_KEY_CODES = intArrayOf(
    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
    AndroidKeyEvent.KEYCODE_ENTER,
    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
)

private fun Modifier.okKeyClick(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier = this.onKeyEvent { event ->
    val native = event.nativeKeyEvent
    if (native.keyCode !in SELECT_KEY_CODES) false
    else {
        when {
            native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 1 && onLongClick != null -> onLongClick()
            native.action == AndroidKeyEvent.ACTION_UP && native.repeatCount == 0 -> onClick()
        }
        true
    }
}

/**
 * 方向键拦截：每个回调返回 true=消费事件（焦点留在原地或由回调内 requestFocus 指定），
 * false=放行给 Compose 默认焦点移动。用于弹出层内精确控制焦点边界。
 * 注意用「消费事件」而非 FocusRequester.Cancel——后者会把焦点彻底清掉导致「焦点消失」。
 */
private fun Modifier.directionKeys(
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null
): Modifier = this.onKeyEvent { event ->
    val native = event.nativeKeyEvent
    val handled = when (native.keyCode) {
        AndroidKeyEvent.KEYCODE_DPAD_UP -> onUp
        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> onDown
        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> onLeft
        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> onRight
        else -> null
    } ?: return@onKeyEvent false
    // 对齐进度条与原生 CustomUpDownView：本按钮接管的方向键，DOWN 执行回调、
    // DOWN 与 UP 都消费掉；只消费 DOWN 会让放行的 UP 落到系统默认焦点导航，
    // 表现为在片头/片尾按钮按上下键后焦点被移走。
    if (native.action == AndroidKeyEvent.ACTION_DOWN) handled.invoke() else true
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
