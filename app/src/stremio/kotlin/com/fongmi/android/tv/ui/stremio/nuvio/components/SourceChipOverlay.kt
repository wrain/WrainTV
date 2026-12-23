package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.ui.stremio.UnifiedMediaRepository
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.launch

/**
 * 首页左上角站源入口：直接叠加在 Hero 大图之上。
 *
 * - 显示当前「实际站源」名（feed.siteKey 对应的站点，与 feed 内容一致），非 VodConfig.home 的乐观值。
 * - 焦点上移可达，按 OK 弹出自绘选源弹窗，不调用原版 SiteDialog。
 * - 弹窗打开后焦点锁在列表内循环，选中立即 setHome 并触发 onSiteChanged 重建首页。
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun SourceChipOverlay(
    siteKey: String,
    onSiteChanged: () -> Unit,
    onPickerStateChange: (Boolean) -> Unit = {},
    /** 是否允许 chip 进入焦点树。默认 false：常驻时彻底退出焦点树，系统自动补焦永远轮不到它。 */
    armed: Boolean = false,
    /** 武装后请求焦点（由父级在收到上移信号时调用；传 FocusRequester 让父级掌握时机）。 */
    armFocusRequester: FocusRequester? = null,
    /** chip 失焦后通知父级解除武装，恢复"退出焦点树"状态。 */
    onDisarmed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val chipFocus = armFocusRequester ?: remember { FocusRequester() }
    var chipFocused by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }

    // 弹窗开关统一走这里，同步通知首页：打开期间暂停画报闲置计时。
    fun setPickerOpen(open: Boolean) {
        pickerOpen = open
        onPickerStateChange(open)
    }

    // 弹窗关闭（无论选中还是返回）后，下一帧把焦点还给 chip，避免焦点丢失。
    // 用边沿检测跳过首次组合（pickerOpen 初始为 false），防止抢走首页初始焦点。
    var wasPickerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(pickerOpen) {
        if (wasPickerOpen && !pickerOpen) {
            runCatching { chipFocus.requestFocus() }
        }
        wasPickerOpen = pickerOpen
    }

    val siteName = remember(siteKey) { resolveSiteName(siteKey) }

    Box(modifier = modifier) {
        // 胶囊形态，与详情页/播放器站源胶囊统一（percent=50）。
        val shape = RoundedCornerShape(percent = 50)
        // 失焦时整体调弱：背景更透、边框更淡、文字与图标降到次级色、整体略降 alpha。
        val contentColor = if (chipFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                // 与 HeroCarousel 文字区左边距对齐（spacing.xxxl = 48dp）。
                .padding(start = NuvioTheme.spacing.xxxl, top = 22.dp)
                .focusRequester(chipFocus)
                // 焦点门控（根治首页焦点跳站源）：
                // canFocus 常驻为 false，chip 完全退出焦点树——系统自动补焦（initial focus /
                // focusRestorer 落空后的默认补焦）都发生在组合完成瞬间，不走方向导航的 enter 规则，
                // 过去就是被补到这个左上角第一个可聚焦节点。现在只有 armed=true（内容区在最顶部
                // 且用户按上移）时才允许它进入焦点树；enter 仍只允许从下方进入，避免误命中。
                .focusProperties {
                    canFocus = armed
                    enter = { direction -> if (direction == FocusDirection.Down) FocusRequester.Default else FocusRequester.Cancel }
                }
                .onFocusChanged {
                    chipFocused = it.isFocused || it.hasFocus
                    // 被武装后，焦点一旦离开 chip（如用户按下移回内容）就解除武装，
                    // 让它重新退出焦点树，避免下一次焦点落空又被补到 chip。
                    if (armed && !it.isFocused && !it.hasFocus) onDisarmed()
                }
                .focusable(armed)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && isSelectKey(event.nativeKeyEvent.keyCode)) {
                        setPickerOpen(true)
                        true
                    } else false
                }
                .clip(shape)
                // 固定中性底（不随主题色变），避免显脏；焦点时略提亮。
                .background(
                    if (chipFocused) Color.White.copy(alpha = 0.14f)
                    else Color.Black.copy(alpha = 0.42f)
                )
                .then(
                    if (chipFocused) Modifier.border(2.dp, NuvioTheme.focusRing.brush(), shape)
                    else Modifier.border(1.dp, NuvioTheme.colors.Border.copy(alpha = 0.5f), shape)
                )
                .graphicsLayer {
                    val s = if (chipFocused) 1.04f else 1f
                    scaleX = s
                    scaleY = s
                    alpha = if (chipFocused) 1f else 0.78f
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Public,
                contentDescription = null,
                tint = if (chipFocused) NuvioTheme.colors.FocusRing else contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = siteName.ifBlank { NuvioStrings.get(R.string.source_current) },
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (pickerOpen) {
        SourcePickerDialog(
            currentSiteKey = siteKey,
            onDismiss = { setPickerOpen(false) },
            onSelected = { site ->
                setPickerOpen(false)
                VodConfig.get().setHome(site)
                onSiteChanged()
            }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourcePickerDialog(
    currentSiteKey: String,
    onDismiss: () -> Unit,
    onSelected: (Site) -> Unit
) {
    BackHandler { onDismiss() }

    // sites 必须可刷新：冷启动命中缓存时配置在后台异步加载，弹窗打开那一刻可能还没就绪。
    // 用 refreshTick 触发重算，而不是无 key 的 remember 永久缓存空列表。
    var refreshTick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val sites = remember(refreshTick) {
        VodConfig.get().getSites().filter { it.name.isNotBlank() }
    }
    val initialIndex = remember(sites, currentSiteKey) {
        sites.indexOfFirst { it.key == currentSiteKey }.let { if (it >= 0) it else 0 }
    }
    val focusRequesters = remember(sites.size) { List(sites.size) { FocusRequester() } }
    val reloadFocus = remember { FocusRequester() }
    var focusedIndex by remember { mutableIntStateOf(initialIndex) }

    // 主动加载：与冷启动后台补加载共用 Repository 的 Mutex，并发只拉一次配置。
    // 完成后 refreshTick++ 让 sites 重算；若仍为空则显示错误与重试按钮（方案 C）。
    fun requestReload() {
        if (loading) return
        scope.launch {
            loading = true
            loadError = UnifiedMediaRepository.ensureSitesReady()
            loading = false
            refreshTick++
        }
    }

    // 方案 A：弹窗首次出现时若站点为空，主动等待配置加载完成再显示列表。
    LaunchedEffect(Unit) {
        if (sites.isEmpty()) requestReload()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = NuvioStrings.get(R.string.source_select),
        width = 440.dp,
        suppressFirstKeyUp = true
    ) {
        if (sites.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when {
                        loading -> NuvioStrings.get(R.string.source_loading)
                        loadError != null -> NuvioStrings.get(R.string.source_load_failed)
                        else -> NuvioStrings.get(R.string.source_none)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                if (!loading) {
                    Button(
                        onClick = { requestReload() },
                        modifier = Modifier.focusRequester(reloadFocus)
                    ) {
                        Text(NuvioStrings.get(R.string.common_reload))
                    }
                    LaunchedEffect(Unit) { reloadFocus.requestFocus() }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sites.forEachIndexed { index, site ->
                    val requester = focusRequesters[index]
                    val isFocused = focusedIndex == index
                    val isCurrent = site.key == currentSiteKey
                    val optionShape = RoundedCornerShape(14.dp)
                    val accent = NuvioTheme.palette.secondary
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(requester)
                            .onFocusChanged { if (it.isFocused || it.hasFocus) focusedIndex = index }
                            .focusable()
                            .onPreviewKeyEvent { event ->
                                when (event.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (event.type == KeyEventType.KeyDown && index > 0) {
                                            focusRequesters[index - 1].requestFocus()
                                        }
                                        // 到顶不再循环，吞掉事件停在首项。
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        if (event.type == KeyEventType.KeyDown && index < sites.lastIndex) {
                                            focusRequesters[index + 1].requestFocus()
                                        }
                                        // 到底不再循环，吞掉事件停在末项。
                                        true
                                    }
                                    else -> if (event.type == KeyEventType.KeyUp && isSelectKey(event.nativeKeyEvent.keyCode)) {
                                        onSelected(site)
                                        true
                                    } else false
                                }
                            }
                            // 扁平化：焦点行大圆角中性底 + 左侧主题色竖条作焦点指示；非焦点行无底色。
                            .clip(optionShape)
                            .background(if (isFocused) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                            .drawBehind {
                                if (isFocused) {
                                    drawRect(
                                        color = accent,
                                        topLeft = Offset.Zero,
                                        size = Size(3.dp.toPx(), size.height)
                                    )
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCurrent) {
                            Text(
                                text = "●",
                                style = MaterialTheme.typography.bodyLarge,
                                color = accent,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Text(
                            text = site.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Text(
                                text = NuvioStrings.get(R.string.common_current),
                                style = MaterialTheme.typography.labelMedium,
                                color = accent
                            )
                        }
                    }
                }
            }
        }

        // 站点从空变非空后（主动加载完成）要重新把焦点落到列表，Unit 只会执行一次。
        LaunchedEffect(sites.size) {
            if (sites.isNotEmpty()) focusRequesters.getOrNull(initialIndex)?.requestFocus()
        }
    }
}

private fun resolveSiteName(siteKey: String): String {
    val fromKey = runCatching {
        if (siteKey.isNotBlank()) VodConfig.get().getSite(siteKey).name else ""
    }.getOrDefault("")
    return fromKey.ifBlank {
        runCatching { VodConfig.get().home?.name.orEmpty() }.getOrDefault("")
    }
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}
