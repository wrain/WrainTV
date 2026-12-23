package com.fongmi.android.tv.ui.activity
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Switch
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fongmi.android.tv.ui.stremio.TmdbPrefs
import com.fongmi.android.tv.ui.stremio.TmdbRepository
import kotlinx.coroutines.launch

/** TMDB 运行时配置页：遥控器输入 Key/域名，测试并保存，无需重新编译。 */
class TmdbSettingsActivity : ComponentActivity() {

    private val repository = TmdbRepository()

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TmdbPrefs.init(this)
        AppearancePrefs.init(this)
        val initial = TmdbPrefs.current()
        val initialAppearance = AppearancePrefs.current()

        setContent {
            TmdbSettingsScreen(
                initial = initial,
                initialAppearance = initialAppearance,
                repository = repository,
                onSave = { config, appearance ->
                    TmdbPrefs.save(config)
                    AppearancePrefs.save(appearance)
                    Toast.makeText(this, NuvioStrings.get(R.string.tmdb_saved), Toast.LENGTH_SHORT).show()
                    finish()
                },
                onBack = { finish() }
            )
        }
    }

    companion object {
        fun start(activity: ComponentActivity) {
            val intent = android.content.Intent(activity, TmdbSettingsActivity::class.java)
            activity.startActivity(intent)
        }
    }
}

@Composable
private fun TmdbSettingsScreen(
    initial: TmdbPrefs.Config,
    initialAppearance: AppearancePrefs.Config,
    repository: TmdbRepository,
    onSave: (TmdbPrefs.Config, AppearancePrefs.Config) -> Unit,
    onBack: () -> Unit
) {
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var apiBase by remember { mutableStateOf(initial.apiBase) }
    var imageBase by remember { mutableStateOf(initial.imageBase) }
    var proxy by remember { mutableStateOf(initial.imageProxy) }
    var heroFullscreen by remember { mutableStateOf(initialAppearance.heroFullscreen) }
    var posterCompact by remember { mutableStateOf(initialAppearance.posterCompact) }
    var focusScale by remember { mutableStateOf(initialAppearance.focusScale) }
    var status by remember { mutableStateOf(NuvioStrings.get(R.string.tmdb_key_hint)) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val firstButtonFocus = remember { FocusRequester() }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color(0xFFE0E0E0),
        focusedBorderColor = Color.White,
        unfocusedBorderColor = Color(0xFF555555),
        focusedLabelColor = Color.White,
        unfocusedLabelColor = Color(0xFF999999),
        cursorColor = Color.White
    )

    // TV 上不自动聚焦输入框，避免弹出软键盘遮挡视觉开关；焦点从按钮开始
    LaunchedEffect(Unit) { firstButtonFocus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0D0D))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 48.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(NuvioStrings.get(R.string.tmdb_appearance), color = Color.White, fontSize = 28.sp)
        Text(
            NuvioStrings.get(R.string.tmdb_note),
            color = Color(0xFF999999), fontSize = 14.sp
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key / Bearer Token") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth(),
            colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
        )

        OutlinedTextField(
            value = apiBase,
            onValueChange = { apiBase = it },
            label = { Text(NuvioStrings.get(R.string.tmdb_api_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
        )

        OutlinedTextField(
            value = imageBase,
            onValueChange = { imageBase = it },
            label = { Text(NuvioStrings.get(R.string.tmdb_image_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
        )

        OutlinedTextField(
            value = proxy,
            onValueChange = { proxy = it },
            label = { Text(NuvioStrings.get(R.string.tmdb_proxy_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )

        Text(status, color = if (status.startsWith(NuvioStrings.get(R.string.tmdb_connected))) Color(0xFF4CAF50) else Color(0xFFBBBBBB), fontSize = 14.sp)

        Spacer(Modifier.height(4.dp))
        Text(NuvioStrings.get(R.string.tmdb_visual), color = Color.White, fontSize = 20.sp)
        AppearanceToggle(NuvioStrings.get(R.string.tmdb_hero_bg), heroFullscreen) { heroFullscreen = it }
        AppearanceToggle(NuvioStrings.get(R.string.tmdb_posters), posterCompact) { posterCompact = it }
        AppearanceToggle(NuvioStrings.get(R.string.tmdb_focus_scale), focusScale) { focusScale = it }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton(
                focusRequester = firstButtonFocus,
                text = if (testing) NuvioStrings.get(R.string.tmdb_testing) else NuvioStrings.get(R.string.tmdb_test),
                icon = Icons.Default.Refresh,
                enabled = !testing,
                onClick = {
                    testing = true
                    status = NuvioStrings.get(R.string.tmdb_test_in_progress)
                    scope.launch {
                        val err = repository.testConnection(apiKey, apiBase, imageBase)
                        status = if (err == null) NuvioStrings.get(R.string.tmdb_test_ok) else err
                        testing = false
                    }
                }
            )
            TvButton(
                text = NuvioStrings.get(R.string.tmdb_save_return),
                icon = Icons.Default.Check,
                enabled = true,
                onClick = {
                    onSave(
                        TmdbPrefs.Config(apiKey, apiBase, imageBase, proxy),
                        // 基于当前配置局部更新，避免把画报模式等新增设置重置为默认值。
                        initialAppearance.copy(
                            heroFullscreen = heroFullscreen,
                            posterCompact = posterCompact,
                            focusScale = focusScale
                        )
                    )
                }
            )
            TvButton(text = NuvioStrings.get(R.string.common_back), icon = null, enabled = true, onClick = onBack)
        }
    }
}

@Composable
private fun AppearanceToggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Color(0xFF2A2A2A) else Color(0xFF161616))
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Color.White else Color(0xFF444444),
                RoundedCornerShape(10.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun TvButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    enabled: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .height(48.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable(),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (focused) Color.White else Color(0xFF2A2A2A),
            contentColor = if (focused) Color.Black else Color.White,
            disabledContainerColor = Color(0xFF1A1A1A),
            disabledContentColor = Color(0xFF666666)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.width(18.dp).height(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontSize = 14.sp)
    }
}
