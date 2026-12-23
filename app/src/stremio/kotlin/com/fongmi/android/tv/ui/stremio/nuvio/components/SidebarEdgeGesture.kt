package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext

/**
 * 内容区最左侧边缘「连续按两次左键展开侧栏」检测器（与退出 APP 双击逻辑一致）：
 * 焦点已到最左、左键无法再移动焦点时调用 [onLeftEdge]，第一次提示 toast，
 * 2 秒内第二次真正展开侧栏。
 */
class SidebarLeftEdgeExpander(private val context: Context, private val onExpand: () -> Unit) {
    private var lastLeftPress = 0L

    fun onLeftEdge() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLeftPress < 2000L) {
            lastLeftPress = 0L
            onExpand()
        } else {
            lastLeftPress = now
            Toast.makeText(context, NuvioStrings.get(R.string.sidebar_expand_tip), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun rememberSidebarLeftEdgeExpander(onExpand: () -> Unit): SidebarLeftEdgeExpander {
    val context = LocalContext.current
    return remember(context) { SidebarLeftEdgeExpander(context, onExpand) }
}

/**
 * 挂到内容区根容器：左键若能继续移动焦点则交还默认系统；若已在最左（无处可去）
 * 则交给双击检测器。侧栏展开时（enabled=false）不拦截。
 */
fun Modifier.expandSidebarOnLeftEdge(
    enabled: Boolean,
    focusManager: FocusManager,
    expander: SidebarLeftEdgeExpander
): Modifier = this.onPreviewKeyEvent { event ->
    if (!enabled || event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) {
        return@onPreviewKeyEvent false
    }
    // 焦点还能向左移动：交给默认焦点系统，不触发展开手势。
    if (focusManager.moveFocus(FocusDirection.Left)) {
        return@onPreviewKeyEvent true
    }
    // 焦点已在内容区最左侧：双击展开
    expander.onLeftEdge()
    true
}
