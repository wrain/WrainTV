@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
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
            BottomSize(NuvioStrings.get(R.string.common_small), 160, 80),
            BottomSize(NuvioStrings.get(R.string.common_preset), 180, 90),
            BottomSize(NuvioStrings.get(R.string.common_large), 200, 100),
            BottomSize(NuvioStrings.get(R.string.common_xlarge), 220, 110)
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

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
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
                    label = NuvioStrings.get(R.string.logo_external_active),
                    value = NuvioStrings.get(R.string.logo_delete_external),
                    visible = external
                ),
                SubSettingItem("enabled", NuvioStrings.get(R.string.logo_enable), sectionHeader = NuvioStrings.get(R.string.logo_basic), switch = cfg.enabled),
                SubSettingItem("persistLocal", NuvioStrings.get(R.string.logo_local_persist), switch = cfg.persistLocal),
                SubSettingItem("sources", NuvioStrings.get(R.string.logo_probe_templates), value = NuvioStrings.get(R.string.logo_source_count, cfg.sources.size)),
                SubSettingItem(
                    "bottomLogoSize", NuvioStrings.get(R.string.logo_bottom_size), sectionHeader = NuvioStrings.get(R.string.common_on),
                    value = "${size.label} ${cfg.bottomLogoWidthDp}×${cfg.bottomLogoHeightDp} dp"
                ),
                SubSettingItem("bottomLogoPaddingDp", NuvioStrings.get(R.string.logo_bottom_padding), value = "${cfg.bottomLogoPaddingDp} dp"),
                SubSettingItem("preloadLimit", NuvioStrings.get(R.string.logo_preload_count), sectionHeader = NuvioStrings.get(R.string.logo_cache_preload), value = "${cfg.preloadLimit}"),
                SubSettingItem("cacheMaxEntries", NuvioStrings.get(R.string.logo_cache_max), value = NuvioStrings.get(R.string.logo_entries, cfg.cacheMaxEntries)),
                SubSettingItem("hitTtlDays", NuvioStrings.get(R.string.logo_hit_ttl), value = NuvioStrings.get(R.string.logo_days, cfg.hitTtlDays)),
                SubSettingItem("missTtlDays", NuvioStrings.get(R.string.logo_miss_ttl), value = NuvioStrings.get(R.string.logo_days, cfg.missTtlDays)),
                SubSettingItem(
                    "clearOnlineCache", NuvioStrings.get(R.string.logo_clear_cache),
                    description = NuvioStrings.get(R.string.logo_keep_png), suffix = "›", sectionHeader = NuvioStrings.get(R.string.logo_maintenance)
                ),
                SubSettingItem(
                    "deleteLocalLogos", NuvioStrings.get(R.string.logo_delete_all_png),
                    description = NuvioStrings.get(R.string.logo_confirm_needed), suffix = "›"
                ),
                SubSettingItem("reset", NuvioStrings.get(R.string.logo_reset_default))
            )
            NuvioSettingSubScreen(
                title = NuvioStrings.get(R.string.set_live_logo),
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
                        Notify.show(NuvioStrings.get(R.string.logo_deleted_png))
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
                    Notify.show(NuvioStrings.get(R.string.logo_deleted_external))
                    tick++
                } else Notify.show(NuvioStrings.get(R.string.logo_delete_external_failed))
            }
            "enabled" -> update { it.copy(enabled = !it.enabled) }
            "persistLocal" -> update { it.copy(persistLocal = !it.persistLocal) }
            "sources" -> if (LiveLogoPrefs.hasExternalConfig()) Notify.show(NuvioStrings.get(R.string.logo_remove_external_first)) else showSourcesDialog = true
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
                Notify.show(NuvioStrings.get(R.string.logo_cache_cleared))
                tick++
            }
            "deleteLocalLogos" -> confirmDelete = true
            "reset" -> {
                val before = LiveLogoPrefs.current()
                LiveLogoPrefs.deleteExternalConfig()
                LiveLogoPrefs.save(LiveLogoPrefs.Config())
                LiveLogoResolver.reloadConfig(before)
                Notify.show(NuvioStrings.get(R.string.logo_reset_done))
                tick++
            }
        }
    }

    private fun update(transform: (LiveLogoPrefs.Config) -> LiveLogoPrefs.Config) {
        if (LiveLogoPrefs.hasExternalConfig()) {
            Notify.show(NuvioStrings.get(R.string.logo_external_edit_blocked))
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
                    Text(NuvioStrings.get(R.string.logo_probe_templates), color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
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
                        NuvioStrings.get(R.string.logo_template_hint),
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton(NuvioStrings.get(R.string.logo_clear), onClick = { text = "" })
                        DialogButton(NuvioStrings.get(R.string.logo_common_sources), onClick = { text = LiveLogoPrefs.SUGGESTED_SOURCES.joinToString("\n") })
                        DialogButton(NuvioStrings.get(R.string.common_cancel), onClick = onCancel)
                        DialogButton(
                            label = NuvioStrings.get(R.string.common_ok),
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
                    Text(NuvioStrings.get(R.string.logo_delete_all_title), color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        NuvioStrings.get(R.string.logo_delete_all_desc),
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 14.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogButton(NuvioStrings.get(R.string.common_cancel), focusRequester = cancelFocus, onClick = onCancel)
                        DialogButton(NuvioStrings.get(R.string.logo_delete_confirm), onClick = onConfirm)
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
