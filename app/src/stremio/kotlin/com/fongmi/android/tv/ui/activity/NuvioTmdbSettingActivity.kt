package com.fongmi.android.tv.ui.activity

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.TmdbPrefs
import com.fongmi.android.tv.ui.stremio.TmdbRepository
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.launch

/** Nuvio 风格 TMDB 二级设置页：文本项点击弹输入框编辑，即时保存；测试连接。 */
class NuvioTmdbSettingActivity : FragmentActivity() {

    private val repository = TmdbRepository()
    private var tick by mutableIntStateOf(0)

    companion object {
        private const val API_KEY = 0
        private const val API_BASE = 1
        private const val IMAGE_BASE = 2
        private const val PROXY = 3

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioTmdbSettingActivity::class.java))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TmdbPrefs.init(this)
        setContent {
            var editType by remember { mutableStateOf<Int?>(null) }
            var testing by remember { mutableStateOf(false) }
            var testStatus by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            val t = tick
            val cfg = TmdbPrefs.current()
            val items = listOf(
                SubSettingItem("apiKey", "API Key / Bearer Token", value = if (cfg.apiKey.isBlank()) NuvioStrings.get(R.string.tmdb_not_configured) else NuvioStrings.get(R.string.tmdb_configured)),
                SubSettingItem("apiBase", NuvioStrings.get(R.string.tmdb_api_domain), value = cfg.apiBase),
                SubSettingItem("imageBase", NuvioStrings.get(R.string.tmdb_image_domain), value = cfg.imageBase),
                SubSettingItem("proxy", NuvioStrings.get(R.string.tmdb_image_proxy), value = cfg.imageProxy.ifBlank { NuvioStrings.get(R.string.tmdb_direct) }),
                SubSettingItem("test", NuvioStrings.get(R.string.tmdb_test), value = testStatus, busy = testing)
            )
            NuvioTheme() {
                NuvioSettingSubScreen(
                    title = NuvioStrings.get(R.string.set_tmdb),
                    items = items,
                    onItemClick = { key ->
                        when (key) {
                            "apiKey" -> editType = API_KEY
                            "apiBase" -> editType = API_BASE
                            "imageBase" -> editType = IMAGE_BASE
                            "proxy" -> editType = PROXY
                            "test" -> {
                                if (!testing) {
                                    testing = true
                                    testStatus = ""
                                    scope.launch {
                                        val err = repository.testConnection(cfg.apiKey, cfg.apiBase, cfg.imageBase)
                                        testStatus = if (err == null) NuvioStrings.get(R.string.tmdb_connected) else err
                                        testing = false
                                    }
                                }
                            }
                        }
                    },
                    onNavigate = { NuvioSettingNav.handle(this@NuvioTmdbSettingActivity, it) },
                    onBack = { finish() }
                )
                editType?.let { type ->
                    TextInputDialog(
                        type = type,
                        current = valueOf(type, cfg),
                        onConfirm = { text ->
                            saveValue(type, text)
                            tick++
                            editType = null
                        },
                        onCancel = { editType = null }
                    )
                }
            }
        }
    }

    private fun valueOf(type: Int, cfg: TmdbPrefs.Config) = when (type) {
        API_KEY -> cfg.apiKey
        API_BASE -> cfg.apiBase
        IMAGE_BASE -> cfg.imageBase
        else -> cfg.imageProxy
    }

    private fun saveValue(type: Int, text: String) {
        val cfg = TmdbPrefs.current()
        TmdbPrefs.save(
            when (type) {
                API_KEY -> cfg.copy(apiKey = text)
                API_BASE -> cfg.copy(apiBase = text)
                IMAGE_BASE -> cfg.copy(imageBase = text)
                else -> cfg.copy(imageProxy = text)
            }
        )
    }

    private fun titleOf(type: Int) = when (type) {
        API_KEY -> "API Key / Bearer Token"
        API_BASE -> NuvioStrings.get(R.string.tmdb_api_hint)
        IMAGE_BASE -> NuvioStrings.get(R.string.tmdb_image_hint)
        else -> NuvioStrings.get(R.string.tmdb_proxy_hint)
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun TextInputDialog(type: Int, current: String, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
        var text by remember(type) { mutableStateOf(current) }
        // TV 上不自动聚焦输入框：否则软键盘弹出并吞掉方向键，导致「取消/确定」按钮拿不到焦点。
        // 焦点默认落在「确定」按钮，用户需要输入时再按方向键上移到输入框。
        val confirmFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { confirmFocus.requestFocus() } }
        androidx.activity.compose.BackHandler { onCancel() }

        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            NuvioTheme() {
                Column(
                    modifier = Modifier
                        .widthIn(min = 480.dp, max = 720.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NuvioTheme.colors.BackgroundElevated)
                        .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(text = titleOf(type), color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp)
                    androidx.compose.material3.OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                // 输入框拿到焦点后，方向键下被输入框自身吞掉，无法到下面的按钮。
                                // 主动把焦点交给「确定」（再左右切到「取消」），并消费该事件。
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                    confirmFocus.requestFocus()
                                    true
                                } else false
                            },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = NuvioTheme.colors.FocusRing,
                            unfocusedBorderColor = NuvioTheme.colors.Border,
                            focusedLabelColor = NuvioTheme.colors.FocusRing,
                            cursorColor = NuvioTheme.colors.FocusRing
                        ),
                        visualTransformation = if (type == API_KEY) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onConfirm(text) })
                    )
                    Text(text = NuvioStrings.get(R.string.tmdb_input_hint), color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogButton(label = NuvioStrings.get(R.string.common_cancel), onClick = onCancel)
                        DialogButton(label = NuvioStrings.get(R.string.common_ok), focusRequester = confirmFocus, onClick = { onConfirm(text) })
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun RowScope.DialogButton(
        label: String,
        onClick: () -> Unit,
        focusRequester: FocusRequester? = null
    ) {
        var focused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.03f))
                .then(if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(10.dp)) else Modifier)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.hasFocus }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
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
