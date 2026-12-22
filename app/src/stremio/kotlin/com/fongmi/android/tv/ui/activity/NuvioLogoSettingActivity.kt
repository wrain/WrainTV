@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.activity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveLogoPrefs
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveLogoResolver
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.utils.Notify

/** Nuvio 风格直播台标二级设置页：10 项日常配置 + 2 项缓存维护，其余参数保留在外部配置文件中。 */
class NuvioLogoSettingActivity : FragmentActivity() {

    private var tick by mutableIntStateOf(0)
    private var showSourcesDialog by mutableStateOf(false)
    private var confirmDelete by mutableStateOf(false)

    companion object {
        private val BOTTOM_SIZES = listOf(
            BottomSize("小", 160, 80),
            BottomSize("标准", 180, 90),
            BottomSize("大", 200, 100),
            BottomSize("特大", 220, 110)
        )
        private val PADDINGS = listOf(0, 4, 8, 12, 16, 20)
        private val PRELOAD_LIMITS = listOf(0, 12, 24, 48, 80)
        private val CACHE_LIMITS = listOf(100, 200, 400, 800, 1200)
        private val HIT_TTLS = listOf(7L, 14L, 30L, 60L, 90L, 180L)
        private val MISS_TTLS = listOf(1L, 3L, 7L, 14L, 30L)

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioLogoSettingActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LiveLogoPrefs.init(this)
        setContent {
            val t = tick
            val cfg = LiveLogoPrefs.current()
            val external = LiveLogoPrefs.hasExternalConfig()
            val size = bottomSizeOf(cfg.bottomLogoWidthDp, cfg.bottomLogoHeightDp)
            val items = listOf(
                SubSettingItem(
                    key = "externalConfig",
                    label = "外部配置 live_logo_config.json 生效中",
                    value = "删除 ›",
                    visible = external
                ),
                SubSettingItem("enabled", "启用台标", sectionHeader = "基础", switch = cfg.enabled),
                SubSettingItem("persistLocal", "本地持久化", switch = cfg.persistLocal),
                SubSettingItem("sources", "探测源模板", value = "${cfg.sources.size} 个源 ›"),
                SubSettingItem(
                    "bottomLogoSize", "底部台标大小", sectionHeader = "显示",
                    value = "${size.label} ${cfg.bottomLogoWidthDp}×${cfg.bottomLogoHeightDp} dp"
                ),
                SubSettingItem("bottomLogoPaddingDp", "底部四周留白", value = "${cfg.bottomLogoPaddingDp} dp"),
                SubSettingItem("preloadLimit", "预加载数量", sectionHeader = "缓存与预加载", value = "${cfg.preloadLimit}"),
                SubSettingItem("cacheMaxEntries", "本地缓存上限", value = "${cfg.cacheMaxEntries} 个"),
                SubSettingItem("hitTtlDays", "命中有效期", value = "${cfg.hitTtlDays} 天"),
                SubSettingItem("missTtlDays", "未命中有效期", value = "${cfg.missTtlDays} 天"),
                SubSettingItem(
                    "clearOnlineCache", "清空在线探测缓存",
                    description = "保留本地 PNG", suffix = "›", sectionHeader = "维护"
                ),
                SubSettingItem(
                    "deleteLocalLogos", "删除全部本地台标 PNG",
                    description = "需二次确认", suffix = "›"
                ),
                SubSettingItem("reset", "恢复默认配置")
            )
            NuvioSettingSubScreen(
                title = "直播台标设置",
                items = items,
                onItemClick = { handle(it) },
                onNavigate = { NuvioSettingNav.handle(this@NuvioLogoSettingActivity, it) },
                onBack = { finish() },
                backEnabled = !showSourcesDialog && !confirmDelete
            )
            if (showSourcesDialog) {
                SourcesDialog(
                    current = cfg.sources,
                    onConfirm = { lines ->
                        showSourcesDialog = false
                        update { it.copy(sources = lines) }
                    },
                    onCancel = { showSourcesDialog = false }
                )
            }
            if (confirmDelete) {
                ConfirmDialog(
                    onConfirm = {
                        confirmDelete = false
                        LiveLogoResolver.clearCache()
                        Notify.show("已删除全部本地台标 PNG")
                        tick++
                    },
                    onCancel = { confirmDelete = false }
                )
            }
        }
    }

    private fun handle(key: String) {
        val cfg = LiveLogoPrefs.current()
        when (key) {
            "externalConfig" -> {
                if (LiveLogoPrefs.deleteExternalConfig()) {
                    LiveLogoResolver.reloadConfig()
                    Notify.show("已删除外部配置，页内设置已生效")
                    tick++
                } else Notify.show("删除外部配置失败")
            }
            "enabled" -> update { it.copy(enabled = !it.enabled) }
            "persistLocal" -> update { it.copy(persistLocal = !it.persistLocal) }
            "sources" -> if (LiveLogoPrefs.hasExternalConfig()) Notify.show("请先删除外部配置文件") else showSourcesDialog = true
            "bottomLogoSize" -> {
                val size = bottomSizeOf(cfg.bottomLogoWidthDp, cfg.bottomLogoHeightDp)
                val next = BOTTOM_SIZES[(BOTTOM_SIZES.indexOf(size) + 1) % BOTTOM_SIZES.size]
                update { it.copy(bottomLogoWidthDp = next.width, bottomLogoHeightDp = next.height) }
            }
            "bottomLogoPaddingDp" -> update { it.copy(bottomLogoPaddingDp = nextOf(PADDINGS, cfg.bottomLogoPaddingDp)) }
            "preloadLimit" -> update { it.copy(preloadLimit = nextOf(PRELOAD_LIMITS, cfg.preloadLimit)) }
            "cacheMaxEntries" -> update { it.copy(cacheMaxEntries = nextOf(CACHE_LIMITS, cfg.cacheMaxEntries)) }
            "hitTtlDays" -> update { it.copy(hitTtlDays = nextOf(HIT_TTLS, cfg.hitTtlDays)) }
            "missTtlDays" -> update { it.copy(missTtlDays = nextOf(MISS_TTLS, cfg.missTtlDays)) }
            "clearOnlineCache" -> {
                LiveLogoResolver.clearOnlineCache()
                Notify.show("已清空在线探测缓存，本地台标已保留")
                tick++
            }
            "deleteLocalLogos" -> confirmDelete = true
            "reset" -> {
                val before = LiveLogoPrefs.current()
                LiveLogoPrefs.deleteExternalConfig()
                LiveLogoPrefs.save(LiveLogoPrefs.Config())
                LiveLogoResolver.reloadConfig(before)
                Notify.show("已恢复默认台标设置")
                tick++
            }
        }
    }

    private fun update(transform: (LiveLogoPrefs.Config) -> LiveLogoPrefs.Config) {
        if (LiveLogoPrefs.hasExternalConfig()) {
            Notify.show("外部配置文件生效中，请先删除")
            return
        }
        val before = LiveLogoPrefs.current()
        LiveLogoPrefs.save(transform(before))
        LiveLogoResolver.reloadConfig(before)
        tick++
    }

    @Composable
    private fun SourcesDialog(current: List<String>, onConfirm: (List<String>) -> Unit, onCancel: () -> Unit) {
        var text by remember { mutableStateOf(current.joinToString("\n")) }
        val confirmFocus = remember { FocusRequester() }
        val dialogFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // Dialog 窗口首帧尚未 attach，单次 requestFocus 易丢失；连续多帧重试直到焦点落定
            repeat(8) {
                withFrameNanos { }
                if (confirmFocus.requestFocus()) return@LaunchedEffect
            }
            runCatching { dialogFocus.requestFocus() }
        }
        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)
        ) {
            NuvioTheme {
                Column(
                    modifier = Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                                onCancel()
                                true
                            } else false
                        }
                        .widthIn(min = 480.dp, max = 720.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NuvioTheme.colors.BackgroundElevated)
                        .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(16.dp))
                        .focusRequester(dialogFocus)
                        .focusable()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("探测源模板", color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    androidx.compose.material3.OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                    confirmFocus.requestFocus()
                                    true
                                } else false
                            },
                        textStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(
                            color = androidx.compose.ui.graphics.Color.White
                        ),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedTextColor = androidx.compose.ui.graphics.Color.White,
                            unfocusedTextColor = androidx.compose.ui.graphics.Color.White,
                            focusedBorderColor = NuvioTheme.colors.FocusRing,
                            unfocusedBorderColor = NuvioTheme.colors.Border,
                            focusedLabelColor = NuvioTheme.colors.FocusRing,
                            cursorColor = NuvioTheme.colors.FocusRing
                        ),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Default
                        )
                    )
                    Text(
                        "每行一个模板，支持 {name} / {raw} / {pinyin}；默认不配置在线源，可点「常用源」填入",
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton("清空", onClick = { text = "" })
                        DialogButton("常用源", onClick = { text = LiveLogoPrefs.SUGGESTED_SOURCES.joinToString("\n") })
                        DialogButton("取消", onClick = onCancel)
                        DialogButton(
                            label = "确定",
                            focusRequester = confirmFocus,
                            onClick = {
                                val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                                onConfirm(lines)
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun ConfirmDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
        val cancelFocus = remember { FocusRequester() }
        val dialogFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // 默认焦点落在「取消」，避免遥控器误按 OK 直接清空；多帧重试应对 Dialog 首帧未 attach
            repeat(8) {
                withFrameNanos { }
                if (cancelFocus.requestFocus()) return@LaunchedEffect
            }
            runCatching { dialogFocus.requestFocus() }
        }
        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)
        ) {
            NuvioTheme {
                Column(
                    modifier = Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                                onCancel()
                                true
                            } else false
                        }
                        .widthIn(min = 480.dp, max = 720.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NuvioTheme.colors.BackgroundElevated)
                        .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(16.dp))
                        .focusRequester(dialogFocus)
                        .focusable()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("删除全部本地台标 PNG？", color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "将删除所有已落盘的台标图片与在线探测记录，下次进入直播页需重新联网探测并下载。",
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 14.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogButton("取消", focusRequester = cancelFocus, onClick = onCancel)
                        DialogButton("确认删除", onClick = onConfirm)
                    }
                }
            }
        }
    }

    @Composable
    private fun RowScope.DialogButton(label: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
        var focused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else NuvioTheme.colors.Background)
                .then(
                    if (focused) Modifier.border(1.dp, NuvioTheme.colors.FocusRing, RoundedCornerShape(8.dp))
                    else Modifier.border(0.5.dp, NuvioTheme.colors.Border, RoundedCornerShape(8.dp))
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.hasFocus }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        onClick()
                        true
                    } else false
                }
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextPrimary,
                fontSize = 14.sp
            )
        }
    }

    private data class BottomSize(val label: String, val width: Int, val height: Int)

    private fun bottomSizeOf(width: Int, height: Int): BottomSize =
        BOTTOM_SIZES.firstOrNull { it.width == width && it.height == height }
            ?: BottomSize("自定义", width, height)

    private fun nextOf(options: List<Int>, current: Int): Int {
        val index = options.indexOf(current)
        return options[(if (index < 0) 0 else index + 1) % options.size]
    }

    private fun nextOf(options: List<Long>, current: Long): Long {
        val index = options.indexOf(current)
        return options[(if (index < 0) 0 else index + 1) % options.size]
    }
}
