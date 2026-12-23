@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.setting

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.ui.stremio.nuvio.theme.ThemeColors

/** 深层设置页的通用条目：值行、Switch 行、带值文本行。 */
data class SubSettingItem(
    val key: String,
    val label: String,
    // 非空时在标题下方显示一行次要说明（如维护动作的后果提示）
    val description: String? = null,
    // 非空时在该行上方显示不可聚焦的分组标题（用于台标设置等多分组页面）
    val sectionHeader: String? = null,
    val value: String? = null,
    val switch: Boolean? = null,
    val visible: Boolean = true,
    val suffix: String? = null,
    val busy: Boolean = false,
    // 模块管理：右侧状态图标资源（对勾/下载/更新/信息），busy 时隐藏。
    val statusIcon: Int? = null,
    // 模块管理：下载中百分比（0..100），非空时显示确定进度圈而非无限转圈。
    val progress: Int? = null,
    // 主题色：非空时在该行下方就地展开一排可聚焦色块供选择（不跳子页）。
    val presetThemes: List<AppTheme>? = null,
    val currentTheme: AppTheme? = null
)

/**
 * 通用深层设置页：标题 + 单列设置项 + 公共侧栏。
 * 复用 Nuvio 主题与侧栏，行为由各页面传入的 onClick 决定。
 */
@Composable
fun NuvioSettingSubScreen(
    title: String,
    items: List<SubSettingItem>,
    onItemClick: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onThemeSelected: ((AppTheme) -> Unit)? = null,
    // 页面上有弹窗时置 false，让返回键一次性交给弹窗处理，避免主窗口先消费导致要按两次
    backEnabled: Boolean = true
) {
    NuvioTheme() {
        val focusManager = LocalFocusManager.current
        var sidebarExpanded by remember { mutableStateOf(false) }
        // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
        val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
        val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth
        val contentFocus = remember { FocusRequester() }

        BackHandler(enabled = backEnabled) {
            // 深层设置页返回一律退出到首页；侧栏收起走右键/左缘手势。
            onBack()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
                .onPreviewKeyEvent { event ->
                    // 二级设置页返回一次即回上一级：根级抢先消费 BACK，避免第一次返回
                    // 只被焦点项用来「松开按下/选中态」（按 OK 后残留）。
                    // 弹窗打开时不消费，交给弹窗自己一次关闭。
                    if (event.key == Key.Back && backEnabled) {
                        if (event.type == KeyEventType.KeyDown) onBack()
                        true
                    } else false
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentInset)
                    .expandSidebarOnLeftEdge(
                        enabled = !sidebarExpanded,
                        focusManager = focusManager,
                        expander = sidebarLeftEdge
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    color = NuvioTheme.colors.TextPrimary,
                    fontSize = 20.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                items.filter { it.visible }.forEachIndexed { index, item ->
                    if (!item.sectionHeader.isNullOrBlank()) {
                        Text(
                            text = item.sectionHeader,
                            color = NuvioTheme.colors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
                        )
                    }
                    SubSettingRow(
                        item = item,
                        focusRequester = if (index == 0) contentFocus else null,
                        onClick = { onItemClick(item.key) }
                    )
                    // 主题色：在该行下方就地展开色块，聚焦/点击即切换，不跳子页。
                    val themes = item.presetThemes
                    if (!themes.isNullOrEmpty() && onThemeSelected != null) {
                        ThemeColorStrip(
                            themes = themes,
                            current = item.currentTheme,
                            onSelect = onThemeSelected
                        )
                    }
                }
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
private fun SubSettingRow(
    item: SubSettingItem,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(10.dp)
                ) else Modifier
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.hasFocus }
            .focusable()
            .onPreviewKeyEvent { event ->
                // 用 KeyUp 并消费，避免 clickable 在 KeyUp 再触发一次导致弹窗卡住/切换类项失效。
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextPrimary,
                fontSize = 16.sp,
                maxLines = 1
            )
            if (!item.description.isNullOrBlank()) {
                Text(
                    text = item.description,
                    color = NuvioTheme.colors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        item.switch?.let { checked ->
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                    checkedTrackColor = androidx.compose.ui.graphics.Color(0xFF4CAF50),
                    checkedBorderColor = androidx.compose.ui.graphics.Color(0xFF4CAF50),
                    uncheckedThumbColor = androidx.compose.ui.graphics.Color.LightGray,
                    uncheckedTrackColor = androidx.compose.ui.graphics.Color.DarkGray,
                    uncheckedBorderColor = androidx.compose.ui.graphics.Color.Gray,
                    disabledCheckedThumbColor = androidx.compose.ui.graphics.Color.White,
                    disabledCheckedTrackColor = androidx.compose.ui.graphics.Color(0xFF4CAF50),
                    disabledCheckedBorderColor = androidx.compose.ui.graphics.Color(0xFF4CAF50),
                    disabledUncheckedThumbColor = androidx.compose.ui.graphics.Color.LightGray,
                    disabledUncheckedTrackColor = androidx.compose.ui.graphics.Color.DarkGray,
                    disabledUncheckedBorderColor = androidx.compose.ui.graphics.Color.Gray
                )
            )
        } ?: run {
            if (item.busy) {
                // 与原版 renderProgress 一致：下载中用确定进度圈+百分比，其余阶段用不确定转圈。
                val pct = item.progress
                if (pct != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 3.dp,
                            color = NuvioTheme.colors.FocusRing,
                            trackColor = NuvioTheme.colors.BorderMuted
                        )
                        Text(
                            text = "$pct%",
                            color = if (focused) Color.White else NuvioTheme.colors.TextSecondary,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                } else {
                    // 不确定转圈：不要传 progress，否则 0% 时几乎不可见。
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 3.dp,
                        color = NuvioTheme.colors.FocusRing,
                        trackColor = NuvioTheme.colors.BorderMuted
                    )
                }
            } else {
                // 与原版 getStatusIcon 一致：可更新/可下载/已安装/未安装分别用不同图标。
                item.statusIcon?.let { res ->
                    Image(
                        painter = painterResource(res),
                        contentDescription = null,
                        // padding 在外、size 在内：图标实际尺寸即 28dp，不被 padding 吃掉。
                        modifier = Modifier.padding(start = 8.dp).size(28.dp),
                        colorFilter = ColorFilter.tint(
                            if (focused) Color.White else NuvioTheme.colors.TextSecondary
                        )
                    )
                }
                if (!item.value.isNullOrBlank()) {
                    Text(
                        text = item.value,
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = 10.dp).widthIn(max = 240.dp)
                    )
                }
                if (!item.suffix.isNullOrBlank()) {
                    Text(
                        text = item.suffix,
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * 主题色就地选择条：横向一排色块 + 名称，聚焦白边、当前选中带对勾环。
 * 由外观设置页在「主题色」项下方就地展开，不跳子页。
 */
@Composable
private fun ThemeColorStrip(
    themes: List<AppTheme>,
    current: AppTheme?,
    onSelect: (AppTheme) -> Unit
) {
    val selected = current ?: themes.firstOrNull()
    // 切换主题色会改动 current → 整页重组；用边沿检测在切换完成后把焦点补回当前色块。
    // 首次组合（firstRun）不补焦，避免抢走页面初始焦点。
    val selectedRequester = remember { FocusRequester() }
    var lastSelected by remember { mutableStateOf(selected) }
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(selected) {
        if (firstRun) {
            firstRun = false
            lastSelected = selected
        } else if (selected != lastSelected) {
            lastSelected = selected
            repeat(2) { withFrameNanos { } }
            runCatching { selectedRequester.requestFocus() }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        themes.forEach { theme ->
            // 焦点状态由 interactionSource 持有：切换主题触发整页重组时，局部 remember 会被
            // 重建、onFocusChanged 不补发导致焦点反馈熄灭。collectIsFocusedAsState 不丢焦点。
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            val swatch = ThemeColors.getColorPalette(theme).secondary
            val isSelected = theme == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        // 聚焦：主题色外发光 + 轻微放大，色块本身是主题色，靠光晕和放大给出清晰焦点反馈。
                        .graphicsLayer {
                            val s = if (focused) 1.18f else 1f
                            scaleX = s
                            scaleY = s
                        }
                        .shadow(
                            elevation = if (focused) 16.dp else 0.dp,
                            shape = RoundedCornerShape(10.dp),
                            ambientColor = swatch,
                            spotColor = swatch
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(swatch)
                        .then(
                            if (isSelected) Modifier.border(3.dp, Color.White, RoundedCornerShape(10.dp))
                            else if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(10.dp))
                            else Modifier
                        )
                        .then(if (isSelected) Modifier.focusRequester(selectedRequester) else Modifier)
                        .focusable(interactionSource = interactionSource)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter || event.key == Key.Enter)
                            ) {
                                onSelect(theme)
                                true
                            } else false
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(theme) }
                        )
                ) {
                    if (isSelected) {
                        Text("✓", color = Color.White, fontSize = 18.sp)
                    }
                }
                Text(
                    text = when (theme) {
                        AppTheme.ARCTIC_BLUE -> NuvioStrings.get(R.string.theme_arctic_blue)
                        AppTheme.GOLD -> NuvioStrings.get(R.string.theme_gold)
                        AppTheme.JADE -> NuvioStrings.get(R.string.theme_jade)
                        AppTheme.GRAPHITE -> NuvioStrings.get(R.string.theme_graphite)
                        AppTheme.OCEAN -> NuvioStrings.get(R.string.theme_ocean)
                        AppTheme.WHITE -> NuvioStrings.get(R.string.theme_white)
                        else -> theme.displayName
                    },
                    color = if (focused || isSelected) Color.White else NuvioTheme.colors.TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}
