@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.ui.stremio.NavOrderPrefs
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.components.appNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

/** 侧栏菜单排序页：首页锁定第一，其余左右键调序，即时保存、全站生效。 */
class NuvioMenuOrderActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioMenuOrderActivity::class.java))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NavOrderPrefs.init(this)
        setContent {
            NuvioMenuOrderScreen(
                onNavigate = { NuvioNav.handle(this@NuvioMenuOrderActivity, it) },
                onBack = { finish() }
            )
        }
    }
}

@Composable
private fun NuvioMenuOrderScreen(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    NuvioTheme {
        val focusManager = LocalFocusManager.current
        val scope = rememberCoroutineScope()
        var sidebarExpanded by remember { mutableStateOf(false) }
        val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth
        val contentFocus = remember { FocusRequester() }

        val orderKey = NavOrderPrefs.orderState.value
        val hiddenKey = NavOrderPrefs.hiddenState.value
        val order = orderKey.split(",").filter { it.isNotEmpty() }
        val hidden = hiddenKey.split(",").filter { it.isNotEmpty() }.toSet()
        val byRoute = remember { appNavItems().associateBy { it.route } }
        val itemRequesters = remember { mutableMapOf<String, FocusRequester>() }
        var pendingFocus by remember { mutableStateOf<String?>(null) }

        BackHandler { onBack() }

        fun move(route: String, delta: Int) {
            val index = order.indexOf(route)
            if (index < 0 || NavOrderPrefs.isLocked(route)) return
            NavOrderPrefs.move(index, delta)
            pendingFocus = route
        }

        fun toggleVisible(route: String) {
            NavOrderPrefs.toggleHidden(route)
            pendingFocus = route
        }

        // 调序/重置后列表重组，把焦点还给被移动的项（或首页）。
        LaunchedEffect(pendingFocus, orderKey) {
            val route = pendingFocus ?: return@LaunchedEffect
            repeat(3) { withFrameNanos { } }
            runCatching { itemRequesters[route]?.requestFocus() }
            pendingFocus = null
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Back) {
                        if (event.type == KeyEventType.KeyDown) onBack()
                        true
                    } else false
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentInset)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 40.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(NuvioStrings.get(R.string.menu_manage), color = NuvioTheme.colors.TextPrimary, fontSize = 24.sp)
                Text(
                    NuvioStrings.get(R.string.menu_help),
                    color = NuvioTheme.colors.TextSecondary, fontSize = 14.sp
                )

                order.forEachIndexed { index, route ->
                    val item = byRoute[route] ?: return@forEachIndexed
                    val locked = NavOrderPrefs.isLocked(route)
                    OrderRow(
                        index = index,
                        label = item.label,
                        locked = locked,
                        alwaysVisible = NavOrderPrefs.isAlwaysVisible(route),
                        hidden = route in hidden,
                        focusRequester = itemRequesters.getOrPut(route) { FocusRequester() },
                        onMove = { delta -> move(route, delta) },
                        onToggle = { toggleVisible(route) }
                    )
                }

                Spacer(Modifier.height(4.dp))
                ResetButton(
                    focusRequester = contentFocus,
                    onReset = {
                        NavOrderPrefs.reset()
                        pendingFocus = order.firstOrNull { !NavOrderPrefs.isLocked(it) }
                    }
                )
            }

            ModernSidebar(
                items = rememberAppNavItems(),
                selectedRoute = "设置",
                isExpanded = sidebarExpanded,
                onExpandedChange = { sidebarExpanded = it },
                contentFocusRequester = contentFocus,
                onNavigate = onNavigate,
                enableBackToExpand = false
            )
        }
    }
}

@Composable
private fun OrderRow(
    index: Int,
    label: String,
    locked: Boolean,
    alwaysVisible: Boolean,
    hidden: Boolean,
    focusRequester: FocusRequester,
    onMove: (Int) -> Unit,
    onToggle: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val dimmed = hidden && !focused
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(12.dp)
                ) else Modifier
            )
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (locked) {
                        // 首页锁定：吞掉左右键，避免误触展开侧栏。
                        if (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) return@onPreviewKeyEvent true
                    } else when (event.key) {
                        Key.DirectionLeft -> { onMove(-1); return@onPreviewKeyEvent true }
                        Key.DirectionRight -> { onMove(1); return@onPreviewKeyEvent true }
                    }
                }
                // OK 键：切换显示/隐藏（保底项忽略）。KeyUp 消费，避免重复触发。
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    if (!alwaysVisible) onToggle()
                    return@onPreviewKeyEvent true
                }
                false
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${index + 1}",
            color = if (focused) Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 15.sp,
            modifier = Modifier.width(28.dp)
        )
        Text(
            text = label,
            color = when {
                focused -> Color.White
                dimmed -> NuvioTheme.colors.TextSecondary.copy(alpha = 0.5f)
                else -> NuvioTheme.colors.TextPrimary
            },
            fontSize = 16.sp,
            modifier = Modifier.weight(1f)
        )
        if (locked || alwaysVisible) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = NuvioStrings.get(R.string.menu_pinned),
                tint = if (focused) Color.White else NuvioTheme.colors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(NuvioStrings.get(R.string.common_fixed), color = if (focused) Color.White else NuvioTheme.colors.TextSecondary, fontSize = 12.sp)
        } else {
            Text(
                text = if (hidden) NuvioStrings.get(R.string.menu_hidden) else NuvioStrings.get(R.string.menu_visible),
                color = when {
                    focused -> Color.White
                    hidden -> NuvioTheme.colors.TextSecondary.copy(alpha = 0.5f)
                    else -> NuvioTheme.colors.TextSecondary
                },
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ResetButton(focusRequester: FocusRequester, onReset: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(10.dp)
                ) else Modifier
            )
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onReset()
                    true
                } else false
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            NuvioStrings.get(R.string.menu_reset),
            color = if (focused) Color.White else NuvioTheme.colors.TextPrimary,
            fontSize = 15.sp
        )
    }
}
