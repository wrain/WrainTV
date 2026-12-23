package com.fongmi.android.tv.ui.activity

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.R
import com.fongmi.android.tv.setting.PlayerSetting
import com.fongmi.android.tv.setting.PreloadSetting
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.utils.FileUtil

/** Nuvio 风格预加载设置页，功能与原 SettingPreloadActivity 一致。 */
@OptIn(ExperimentalTvMaterial3Api::class)
class NuvioPreloadSettingActivity : FragmentActivity() {

    companion object {
        private const val THREADS = 0
        private const val SIZE = 1
        private const val TIME = 2

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioPreloadSettingActivity::class.java))
        }
    }

    private var tick by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var dialogType by remember { mutableStateOf<Int?>(null) }
            val t = tick
            val preload = PreloadSetting.isEnabled()
            val exoPreload = preload && PlayerSetting.isExo()
            val items = listOf(
                SubSettingItem("preload", getString(R.string.player_preload), switch = preload),
                SubSettingItem("next", getString(R.string.player_preload_next), switch = PreloadSetting.isNextEpisodeEnabled(), visible = exoPreload),
                SubSettingItem("decoder", getString(R.string.player_preload_decoder), switch = PreloadSetting.isDecoderPrewarmingEnabled(), visible = exoPreload && PreloadSetting.isNextEpisodeEnabled()),
                SubSettingItem("thread", getString(R.string.player_preload_threads), value = getString(R.string.player_preload_threads_value, PreloadSetting.getThreads()), visible = exoPreload),
                SubSettingItem("size", getString(R.string.player_preload_size), value = FileUtil.byteCountToDisplaySize(PreloadSetting.getSizeBytes()), visible = exoPreload),
                SubSettingItem("time", getString(R.string.player_preload_time), value = getString(R.string.player_preload_time_value, PreloadSetting.getTimeSeconds()), visible = preload)
            )
            NuvioTheme() {
                NuvioSettingSubScreen(
                    title = getString(R.string.player_preload_setting),
                    items = items,
                    onItemClick = { key ->
                        when (key) {
                            "preload" -> { PreloadSetting.putEnabled(!PreloadSetting.isEnabled()); tick++ }
                            "next" -> { PreloadSetting.putNextEpisodeEnabled(!PreloadSetting.isNextEpisodeEnabled()); tick++ }
                            "decoder" -> { PreloadSetting.putDecoderPrewarmingEnabled(!PreloadSetting.isDecoderPrewarmingEnabled()); tick++ }
                            "thread" -> dialogType = THREADS
                            "size" -> dialogType = SIZE
                            "time" -> dialogType = TIME
                        }
                    },
                    onNavigate = { NuvioSettingNav.handle(this@NuvioPreloadSettingActivity, it) },
                    onBack = { finish() }
                )
                dialogType?.let { type ->
                    NumberDialog(
                        type = type,
                        onConfirm = { value ->
                            when (type) {
                                THREADS -> PreloadSetting.putThreads(value)
                                SIZE -> PreloadSetting.putSizeMb(value)
                                TIME -> PreloadSetting.putTimeSeconds(value)
                            }
                            tick++
                            dialogType = null
                        },
                        onCancel = { dialogType = null }
                    )
                }
            }
        }
    }

    private fun format(type: Int, value: Int): String = when (type) {
        THREADS -> getString(R.string.player_preload_threads_value, value)
        SIZE -> FileUtil.byteCountToDisplaySize(value * 1024L * 1024L)
        else -> getString(R.string.player_preload_time_value, value)
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun NumberDialog(type: Int, onConfirm: (Int) -> Unit, onCancel: () -> Unit) {
        val min = when (type) { THREADS -> PreloadSetting.MIN_THREADS; SIZE -> PreloadSetting.MIN_SIZE_MB; else -> PreloadSetting.MIN_TIME_SECONDS }
        val max = when (type) { THREADS -> PreloadSetting.MAX_THREADS; SIZE -> PreloadSetting.MAX_SIZE_MB; else -> PreloadSetting.MAX_TIME_SECONDS }
        val step = when (type) { SIZE -> PreloadSetting.STEP_SIZE_MB; TIME -> PreloadSetting.STEP_TIME_SECONDS; else -> 1 }
        val current = when (type) { THREADS -> PreloadSetting.getThreads(); SIZE -> PreloadSetting.getSizeMb(); else -> PreloadSetting.getTimeSeconds() }
        val values = remember(type) {
            val list = mutableListOf<Int>()
            var v = min
            while (v <= max) { list.add(v); v += step }
            list
        }
        var selected by remember(type) { mutableIntStateOf(values.indexOf(current).coerceAtLeast(0)) }
        val title = when (type) { THREADS -> getString(R.string.player_preload_threads); SIZE -> getString(R.string.player_preload_size); else -> getString(R.string.player_preload_time) }
        val cancelFocus = remember { FocusRequester() }

        BackHandler { onCancel() }

        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            NuvioTheme() {
                LaunchedEffect(Unit) { cancelFocus.requestFocus() }
                Column(
                    modifier = Modifier
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionUp -> { selected = (selected + 1).coerceAtMost(values.size - 1); true }
                                    Key.DirectionDown -> { selected = (selected - 1).coerceAtLeast(0); true }
                                    else -> false
                                }
                            } else false
                        }
                        .widthIn(min = 400.dp, max = 560.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NuvioTheme.colors.BackgroundElevated)
                        .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(text = title, color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = format(type, values[selected]),
                        color = NuvioTheme.palette.secondary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    Text(text = NuvioStrings.get(R.string.preload_key_hint), color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogButton(label = NuvioStrings.get(R.string.common_cancel), onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus))
                        DialogButton(label = NuvioStrings.get(R.string.common_ok), onClick = { onConfirm(values[selected]) })
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun RowScope.DialogButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
        var focused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .weight(1f)
                .then(modifier)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
                .then(if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(10.dp)) else Modifier)
                .onFocusChanged { focused = it.hasFocus }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                        onClick(); true
                    } else false
                }
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = label, color = NuvioTheme.colors.TextPrimary, fontSize = 16.sp)
        }
    }
}
