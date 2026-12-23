@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.setting

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

/** 设置页显示用的值，由 Activity 从原 Setting/Config 中读取后传入。 */
data class NuvioSettingValues(
    val vodUrl: String = "",
    val liveUrl: String = "",
    val wallUrl: String = "",
    val doh: String = "",
    val incognito: Boolean = false,
    val autoCheckUpdate: Boolean = true,
    val cache: String = "",
    val liveLogoSummary: String = "",
    val languageLabel: String = ""
)

enum class NuvioSettingAction {
    VOD, VOD_HOME, VOD_HISTORY,
    LIVE, LIVE_HOME, LIVE_HISTORY,
    WALL, WALL_DEFAULT, WALL_REFRESH, TMDB, APPEARANCE, LIVE_LOGO,
    PLAYER, DANMAKU, MODULE, INCOGNITO, DOH, AUTO_CHECK_UPDATE,
    BACKUP, RESTORE, CACHE, MENU_ORDER, LANGUAGE, ABOUT
}

@Composable
fun NuvioSettingScreen(
    values: NuvioSettingValues,
    onAction: (NuvioSettingAction) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    NuvioTheme() {
        NuvioSettingContent(values, onAction, onNavigate, onBack)
    }
}

@Composable
private fun NuvioSettingContent(
    values: NuvioSettingValues,
    onAction: (NuvioSettingAction) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth
    val contentFocus = remember { FocusRequester() }

    BackHandler {
        // 设置页返回一律退出到首页；收起菜单用右键/左缘手势，不用返回键。
        onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .onPreviewKeyEvent { event ->
                // 一级设置页返回一律直接回首页：根级抢先消费 BACK，避免第一次返回
                // 只被焦点项用来「松开按下/选中态」（从二级页返回后残留）而不退出。
                // DOWN 触发退出，配对的 UP 也消费，防止漏给 BackHandler 造成重复 finish。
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
                .expandSidebarOnLeftEdge(
                    enabled = !sidebarExpanded,
                    focusManager = focusManager,
                    expander = sidebarLeftEdge
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ===== 数据源 =====
            SettingGroupHeader(NuvioStrings.get(R.string.set_data_sources))
            AddressRow(
                label = stringResource(R.string.setting_vod),
                url = values.vodUrl,
                icons = listOf(
                    // 主页按钮按要求隐藏；历史保留。
                    // Triple(R.drawable.ic_setting_home, "主页", NuvioSettingAction.VOD_HOME),
                    Triple(R.drawable.ic_setting_history, NuvioStrings.get(R.string.nav_history), NuvioSettingAction.VOD_HISTORY)
                ),
                addressAction = NuvioSettingAction.VOD,
                focusRequester = contentFocus,
                onAction = onAction
            )
            AddressRow(
                label = stringResource(R.string.setting_live),
                url = values.liveUrl,
                icons = listOf(
                    // 主页按钮按要求隐藏；历史保留。
                    // Triple(R.drawable.ic_setting_home, "主页", NuvioSettingAction.LIVE_HOME),
                    Triple(R.drawable.ic_setting_history, NuvioStrings.get(R.string.nav_history), NuvioSettingAction.LIVE_HISTORY)
                ),
                addressAction = NuvioSettingAction.LIVE,
                onAction = onAction
            )
            // ===== 界面与展示 =====
            SettingGroupHeader(NuvioStrings.get(R.string.set_interface))
            SettingRow(
                label = NuvioStrings.get(R.string.common_language),
                value = values.languageLabel,
                arrow = true
            ) { onAction(NuvioSettingAction.LANGUAGE) }
            SettingTwoColumns(
                first = { modifier -> SettingRow(modifier = modifier, label = NuvioStrings.get(R.string.set_appearance), arrow = true) { onAction(NuvioSettingAction.APPEARANCE) } },
                second = { modifier -> SettingRow(modifier = modifier, label = NuvioStrings.get(R.string.set_tmdb), arrow = true) { onAction(NuvioSettingAction.TMDB) } }
            )
            SettingRow(label = NuvioStrings.get(R.string.set_menu_order), arrow = true) { onAction(NuvioSettingAction.MENU_ORDER) }
            SettingRow(
                label = NuvioStrings.get(R.string.set_live_logo),
                value = values.liveLogoSummary,
                arrow = true
            ) { onAction(NuvioSettingAction.LIVE_LOGO) }
            SettingSwitchRow(
                label = NuvioStrings.get(R.string.set_auto_update),
                checked = values.autoCheckUpdate
            ) { onAction(NuvioSettingAction.AUTO_CHECK_UPDATE) }

            // ===== 播放体验 =====
            SettingGroupHeader(NuvioStrings.get(R.string.set_playback))
            SettingTwoColumns(
                first = { modifier -> SettingRow(modifier = modifier, label = stringResource(R.string.setting_player), arrow = true) { onAction(NuvioSettingAction.PLAYER) } },
                second = { modifier -> SettingRow(modifier = modifier, label = stringResource(R.string.setting_danmaku), arrow = true) { onAction(NuvioSettingAction.DANMAKU) } }
            )
            SettingRow(label = stringResource(R.string.setting_module), arrow = true) { onAction(NuvioSettingAction.MODULE) }

            // ===== 网络与隐私 =====
            SettingGroupHeader(NuvioStrings.get(R.string.set_network))
            SettingTwoColumns(
                first = { modifier -> SettingRow(modifier = modifier, label = stringResource(R.string.setting_doh), value = values.doh) { onAction(NuvioSettingAction.DOH) } },
                second = { modifier ->
                    SettingSwitchRow(
                        modifier = modifier,
                        label = stringResource(R.string.setting_incognito),
                        checked = values.incognito
                    ) { onAction(NuvioSettingAction.INCOGNITO) }
                }
            )

            // ===== 数据管理 =====
            SettingGroupHeader(NuvioStrings.get(R.string.set_data_management))
            SettingTwoColumns(
                first = { modifier -> SettingRow(modifier = modifier, label = stringResource(R.string.setting_backup)) { onAction(NuvioSettingAction.BACKUP) } },
                second = { modifier -> SettingRow(modifier = modifier, label = stringResource(R.string.setting_restore)) { onAction(NuvioSettingAction.RESTORE) } }
            )
            SettingRow(label = stringResource(R.string.setting_cache), value = values.cache) { onAction(NuvioSettingAction.CACHE) }

            // ===== 关于 =====
            SettingGroupHeader(NuvioStrings.get(R.string.common_about))
            SettingRow(label = NuvioStrings.get(R.string.common_about), arrow = true) { onAction(NuvioSettingAction.ABOUT) }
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

/** 地址行：地址项权重 1 + 右侧一组图标按钮，同一行、顺序焦点。 */
@Composable
private fun AddressRow(
    label: String,
    url: String,
    icons: List<Triple<Int, String, NuvioSettingAction>>,
    addressAction: NuvioSettingAction,
    onAction: (NuvioSettingAction) -> Unit,
    focusRequester: FocusRequester? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingRow(
            label = label,
            value = url,
            modifier = Modifier.weight(1f),
            focusRequester = focusRequester,
            onClick = { onAction(addressAction) }
        )
        icons.forEach { (icon, name, action) ->
            SettingIconButton(icon = icon, label = name) { onAction(action) }
        }
    }
}

/** 功能分组标题：小字、主题次要色，与上一组留出间距。 */
@Composable
private fun SettingGroupHeader(title: String) {
    Text(
        text = title,
        color = NuvioTheme.colors.TextSecondary,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
    )
}

@Composable
private fun SettingTwoColumns(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    }
}

/** 普通设置项：label 左、value 右对齐。 */
@Composable
private fun SettingRow(
    label: String,
    value: String? = null,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    arrow: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = settingItemModifier(focused, modifier)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.hasFocus }
            .focusable()
            .handleDpadCenter(onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextPrimary,
            fontSize = 16.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                color = NuvioTheme.colors.TextSecondary,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.padding(start = 10.dp).widthIn(max = 240.dp)
            )
        }
        if (arrow) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.size(28.dp).padding(start = 6.dp)
            )
        }
    }
}

/** 开关设置项：label 左、真实 Switch 右，OK 切换。 */
@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = settingItemModifier(focused, modifier)
            .onFocusChanged { focused = it.hasFocus }
            .focusable()
            .handleDpadCenter(onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextPrimary,
            fontSize = 16.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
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
    }
}

@Composable
private fun SettingIconButton(
    icon: Int,
    label: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = settingItemModifier(focused)
            .onFocusChanged { focused = it.hasFocus }
            .focusable()
            .handleDpadCenter(onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = label,
            modifier = Modifier.size(18.dp),
            colorFilter = ColorFilter.tint(if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextSecondary)
        )
        Text(
            text = label,
            color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 16.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun settingItemModifier(focused: Boolean, base: Modifier = Modifier): Modifier = base
    .clip(RoundedCornerShape(10.dp))
    .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
    .then(
        if (focused) Modifier.border(
            NuvioTheme.strokes.focus,
            NuvioTheme.colors.FocusRing,
            RoundedCornerShape(10.dp)
        ) else Modifier
    )

private fun Modifier.handleDpadCenter(onClick: () -> Unit): Modifier = this.onPreviewKeyEvent { event ->
    // 用 KeyUp 并消费，避免 clickable 在 KeyUp 再触发一次（双重 onClick 会导致弹窗卡住/闪退）。
    if (event.type == KeyEventType.KeyUp &&
        (event.key == Key.DirectionCenter || event.key == Key.Enter)
    ) {
        onClick()
        true
    } else false
}
