@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.fongmi.android.tv.App
import com.fongmi.android.tv.Updater
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Nuvio 风格升级弹窗。
 * 独立卡片：版本徽标 + 更新日志 + 稍后/立即更新双按钮，TV 焦点导航完整。
 * 下载状态参数均带默认值，首页演示调用无需改动；关于页接入真实 Updater 时按需传入。
 *
 * 必须包在 NuvioTheme() 内：本弹窗是 StremioHomeScreen 的兄弟节点，
 * 不在其 NuvioTheme 作用域里，若不自行包裹会退化到 CompositionLocal 默认值
 * （White palette + Ocean colors），出现近白底配白字看不清的问题。
 */
@Composable
fun NuvioUpdateDialog(
    version: String,
    notes: List<String>,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onDismiss: () -> Unit,
    downloading: Boolean = false,
    progress: Int = 0,
    paused: Boolean = false,
    ready: Boolean = false,
    onPause: () -> Unit = {}
) {
    NuvioTheme {
        NuvioUpdateDialogContent(
            version, notes, onUpdate, onLater, onDismiss,
            downloading, progress, paused, ready, onPause
        )
    }
}

@Composable
private fun NuvioUpdateDialogContent(
    version: String,
    notes: List<String>,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onDismiss: () -> Unit,
    downloading: Boolean,
    progress: Int,
    paused: Boolean,
    ready: Boolean,
    onPause: () -> Unit
) {
    // 按钮文案与底座 UpdateDialog.setState 对齐：校验中禁用、暂停显示「继续」、就绪显示「安装」。
    val verifying = downloading && (progress < 0 || progress >= 100)
    val confirmLabel = when {
        ready -> NuvioStrings.get(R.string.ui_update_install)
        paused -> NuvioStrings.get(R.string.update_continue)
        verifying -> NuvioStrings.get(R.string.update_verifying)
        downloading -> "$progress%"
        else -> NuvioStrings.get(R.string.update_now)
    }
    val laterLabel = if (downloading) NuvioStrings.get(R.string.update_background) else NuvioStrings.get(R.string.update_later)
    val confirmEnabled = !verifying
    val onConfirmClick = if (downloading) onPause else onUpdate

    BackHandler(onBack = onDismiss)
    val confirmFocus = remember { FocusRequester() }
    val laterFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val accent = NuvioTheme.palette.secondary
    // 焦点只在两个操作按钮间循环：0=立即更新，1=稍后。日志区不获焦。
    var focusedButton by remember { mutableIntStateOf(0) }

    // 全屏遮罩层：黑 0.6 铺满。所有方向键在此统一拦截消费，焦点物理上不可能落到背后首页：
    // 左/右在两按钮间循环，上/下滚动日志，Center/Enter 放行给按钮触发点击。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .focusable()
            .onPreviewKeyEvent { event ->
                // 抢先消费 BACK：避免焦点项先“松开按下态”吃掉第一次返回（同设置页修复）。
                // 根 Box 是弹窗最外层，preview 阶段先于宿主页面拿到 BACK，一次返回即关闭。
                if (event.key == Key.Back) {
                    if (event.type == KeyEventType.KeyDown) onDismiss()
                    return@onPreviewKeyEvent true
                }
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft, Key.DirectionRight -> {
                            val next = if (focusedButton == 0) 1 else 0
                            // 校验中主按钮禁用，不允许把焦点切过去（否则可能落到背后首页）。
                            if (next == 0 && !confirmEnabled) return@onPreviewKeyEvent true
                            focusedButton = next
                            runCatching {
                                (if (next == 0) confirmFocus else laterFocus).requestFocus()
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            scope.launch { scrollState.animateScrollBy(-120f) }
                            true
                        }
                        Key.DirectionDown -> {
                            scope.launch { scrollState.animateScrollBy(120f) }
                            true
                        }
                        else -> false
                    }
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(shape)
                .background(NuvioTheme.colors.NeutralCard)
                .border(1.dp, NuvioTheme.colors.BorderMuted, shape)
                .padding(horizontal = 28.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 头部：图标 + 标题 + 版本徽标
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text("↑", color = NuvioTheme.colors.OnSecondary, fontSize = 22.sp)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(NuvioStrings.get(R.string.update_found), color = NuvioTheme.colors.TextPrimary, fontSize = 20.sp)
                    Text(NuvioStrings.get(R.string.update_banner), color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(version, color = accent, fontSize = 12.sp)
                }
            }

            // 更新日志：内容多时可用遥控器上下键滚动（限高 + verticalScroll + 根层手动滚动）。
            // 日志区不获焦——焦点只在两个按钮间循环，避免方向键落到日志区后漏给系统跑到首页。
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(NuvioStrings.get(R.string.update_notes), color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(scrollState)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notes.forEach { note ->
                        Text(
                            note,
                            color = NuvioTheme.colors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        )
                    }
                }
            }

            // 下载进度条：校验中（progress<0 或 >=100）走不确定态，正常下载按比例填充。
            if (downloading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.1f))
                ) {
                    val fraction = if (progress in 0..100) progress / 100f else 0.15f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .padding(vertical = 3.dp)
                    )
                }
            }

            // 操作按钮：焦点只在这两个按钮间循环，获焦时同步 focusedButton 供根层切换方向判断。
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FlatDialogButton(
                    label = laterLabel,
                    focusRequester = laterFocus,
                    onFocused = { focusedButton = 1 },
                    onClick = onLater,
                    primary = false,
                    modifier = Modifier.weight(1f)
                )
                FlatDialogButton(
                    label = confirmLabel,
                    focusRequester = confirmFocus,
                    onFocused = { focusedButton = 0 },
                    onClick = onConfirmClick,
                    enabled = confirmEnabled,
                    primary = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 焦点被首页内容抢走：首页 feed 异步加载完成后首卡会认领焦点，时序晚于弹窗首次请求。
    // 这里延迟数帧后多次重抢，确保最终焦点稳定落在「立即更新」按钮上。
    // 校验态主按钮禁用时改抢「稍后」，保证焦点始终在弹窗内。
    LaunchedEffect(Unit) {
        delay(180L)
        repeat(4) {
            runCatching { (if (confirmEnabled) confirmFocus else laterFocus).requestFocus() }
            delay(90L)
        }
    }
    // 进入校验态瞬间把焦点从主按钮挪到稍后，避免禁用后焦点悬空落到背后首页。
    LaunchedEffect(confirmEnabled) {
        if (!confirmEnabled) {
            focusedButton = 1
            runCatching { laterFocus.requestFocus() }
        }
    }
}

@Composable
private fun FlatDialogButton(
    label: String,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val accent = NuvioTheme.palette.secondary
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    primary && enabled -> accent
                    focused -> Color.White.copy(alpha = 0.14f)
                    else -> Color.White.copy(alpha = 0.06f)
                }
            )
            .then(
                if (focused) Modifier.border(2.dp, NuvioTheme.colors.FocusRing, shape) else Modifier
            )
            .onFocusChanged {
                focused = it.hasFocus
                if (it.hasFocus) onFocused()
            }
            .focusRequester(focusRequester)
            .focusable(enabled)
            .onPreviewKeyEvent { event ->
                // 方向键全部由弹窗根层统一消费；这里只处理确认键。
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    if (enabled) onClick()
                    true
                } else false
            }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (primary && enabled) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** 升级弹窗的 UI 状态快照，由 Updater.Ui 桥接在检查/下载各阶段更新。 */
data class UpdateUiState(
    val visible: Boolean = false,
    val version: String = "",
    val notes: List<String> = emptyList(),
    val downloading: Boolean = false,
    val progress: Int = 0,
    val paused: Boolean = false,
    val ready: Boolean = false
)

/**
 * 升级弹窗桥接：实现 Updater.Ui，把检查/下载各阶段的状态映射成 Compose state。
 * 首页与关于页共用同一套实现，保证弹窗文案与按钮行为完全一致。
 */
class UpdateUiBridge {
    var state by mutableStateOf(UpdateUiState())
        private set

    val ui = object : Updater.Ui {
        override fun show(title: String, desc: String) {
            App.post {
                state = UpdateUiState(
                    visible = true,
                    version = title,
                    notes = desc.lineSequence()
                        .map { it.trim().removePrefix("• ").trim() }
                        .filter { it.isNotBlank() }
                        .toList()
                )
            }
        }

        override fun setState(downloading: Boolean, progress: Int, ready: Boolean, paused: Boolean) {
            App.post {
                state = state.copy(
                    downloading = downloading, progress = progress, ready = ready, paused = paused
                )
            }
        }

        override fun dismiss() {
            App.post { state = state.copy(visible = false) }
        }
    }
}

/** 记住桥接并在组合期间注册/注销，避免内存泄漏与跨页状态串扰。 */
@Composable
fun rememberUpdateUiBridge(): UpdateUiBridge {
    val bridge = remember { UpdateUiBridge() }
    DisposableEffect(bridge) {
        Updater.get().setUi(bridge.ui)
        onDispose { Updater.get().clearUi(bridge.ui) }
    }
    return bridge
}

/** 升级弹窗宿主：检查中/下载中/校验中/已就绪各态共用，按钮走 Updater 真实链路。 */
@Composable
fun UpdateDialogHost(state: UpdateUiState) {
    if (state.visible) {
        NuvioUpdateDialog(
            version = state.version,
            notes = state.notes,
            downloading = state.downloading,
            progress = state.progress,
            paused = state.paused,
            ready = state.ready,
            onUpdate = { Updater.get().confirm() },
            onLater = { Updater.get().cancel() },
            onPause = { Updater.get().pause() },
            onDismiss = { Updater.get().cancel() }
        )
    }
}
