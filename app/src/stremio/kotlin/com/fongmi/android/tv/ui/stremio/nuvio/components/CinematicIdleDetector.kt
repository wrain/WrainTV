package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay

/**
 * 页面闲置检测器：仅把方向键与 OK（DPAD_CENTER/ENTER）视为“有操作”，
 * 每次操作重置计时；[timeoutMs] 内没有任何这类操作时回调 onIdle。
 *
 * [enabled] 为 false 时（侧栏展开、已进入大海报、弹窗打开等）暂停计时；
 * 从 false 变回 true 会重置计时，避免退出大海报后立刻又进入。
 */
class CinematicIdleDetector(timeoutMs: Long) {
    /** 可由设置页在运行中修改；变化时重新开始倒计时。 */
    @Volatile
    var timeoutMs: Long = timeoutMs

    @Volatile
    var enabled: Boolean = true

    @Volatile
    private var lastAction = System.currentTimeMillis()

    @Volatile
    private var wasEnabled = false

    @Volatile
    private var fired = false

    /** 外部改了等待秒数：同步新阈值并从现在起重新计时。 */
    fun updateTimeout(ms: Long) {
        if (timeoutMs == ms) return
        timeoutMs = ms
        noteAction()
    }

    /** 记录一次“有操作”，重置倒计时。 */
    fun noteAction() {
        lastAction = System.currentTimeMillis()
        fired = false
    }

    suspend fun run(onIdle: () -> Unit) {
        while (true) {
            delay(200L)
            // enabled 上升沿：重新启用时清账，退出海报后从头计时。
            if (enabled && !wasEnabled) {
                lastAction = System.currentTimeMillis()
                fired = false
            }
            wasEnabled = enabled
            if (!enabled || fired) continue
            if (System.currentTimeMillis() - lastAction >= timeoutMs) {
                fired = true
                onIdle()
            }
        }
    }
}

@Composable
fun rememberCinematicIdleDetector(
    enabled: Boolean,
    timeoutMs: Long = 10_000L,
    onIdle: () -> Unit
): CinematicIdleDetector {
    val detector = remember { CinematicIdleDetector(timeoutMs) }
    val currentOnIdle by rememberUpdatedState(onIdle)
    // 每次重组同步 enabled 到检测器字段，运行中的协程能读到最新值。
    detector.enabled = enabled
    LaunchedEffect(timeoutMs) { detector.updateTimeout(timeoutMs) }
    LaunchedEffect(detector) { detector.run { currentOnIdle() } }
    return detector
}

/**
 * 挂到页面根容器：方向键（上下左右）与 OK 视为“有操作”并重建计时，
 * 事件本身返回 false，不影响页面原有的焦点/点击处理。
 */
fun Modifier.detectCinematicActivity(
    detector: CinematicIdleDetector
): Modifier = this.onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && isCinematicActivityKey(event.key)) {
        detector.noteAction()
    }
    false
}

private fun isCinematicActivityKey(key: Key): Boolean =
    key == Key.DirectionUp || key == Key.DirectionDown ||
        key == Key.DirectionLeft || key == Key.DirectionRight ||
        key == Key.DirectionCenter || key == Key.Enter
