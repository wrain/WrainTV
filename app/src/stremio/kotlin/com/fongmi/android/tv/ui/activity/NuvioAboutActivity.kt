@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.BuildConfig
import com.fongmi.android.tv.R
import com.fongmi.android.tv.Updater
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.launch

/** Nuvio 风格「关于」页：logo / 简介 / 版本与包名 / 上游致谢 / 开源版权。 */
class NuvioAboutActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioAboutActivity::class.java))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NuvioAboutScreen(
                onNavigate = { NuvioNav.handle(this@NuvioAboutActivity, it) },
                onCheckUpdate = { Updater.get().start(this@NuvioAboutActivity, true) },
                onBack = { finish() }
            )
        }
    }
}

@Composable
private fun NuvioAboutScreen(
    onNavigate: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onBack: () -> Unit
) {
    NuvioTheme {
        // 升级 UI 桥接：检查/下载各阶段由 Updater 驱动状态刷新弹窗。
        val updateBridge = rememberUpdateUiBridge()
        val updateState = updateBridge.state
        val focusManager = LocalFocusManager.current
        val packageName = LocalContext.current.packageName
        var sidebarExpanded by remember { mutableStateOf(false) }
        val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
        val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth
        val contentFocus = remember { FocusRequester() }
        val updateFocus = remember { FocusRequester() }
        // 内容区上下键手动滚动：内容全是 Text，不会靠焦点自动滚；用独立 scrollState 驱动。
        val scrollState = rememberScrollState()
        val scrollScope = rememberCoroutineScope()

        // 升级弹窗打开时禁用页面级返回，交给弹窗的 BackHandler/onPreviewKeyEvent 一次关闭。
        BackHandler(enabled = !updateState.visible) { onBack() }
        LaunchedEffect(Unit) { runCatching { updateFocus.requestFocus() } }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
                .onPreviewKeyEvent { event ->
                    // 升级弹窗打开时，方向键与 BACK 全部交给弹窗处理（弹窗自身有焦点闭环）。
                    if (updateState.visible) return@onPreviewKeyEvent false
                    // 一次返回即回设置页：根级抢先消费 BACK，避免焦点项先「松开按下态」。
                    if (event.key == Key.Back) {
                        if (event.type == KeyEventType.KeyDown) onBack()
                        true
                    } else if (!sidebarExpanded && event.type == KeyEventType.KeyDown) {
                        // 侧栏收起时内容区只有「检查更新」一个可聚焦项，焦点锁在它上面、
                        // 上下键改为手动滚动内容（纯 Text 不会随焦点自动滚）。滚到底时按钮会滚出屏幕，
                        // 但焦点仍在它上面，OK 随时可触发检查更新。左键不拦，留给左缘展开侧栏手势。
                        when (event.key) {
                            Key.DirectionUp -> {
                                scrollScope.launch { scrollState.animateScrollBy(-160f) }
                                true
                            }
                            Key.DirectionDown -> {
                                scrollScope.launch { scrollState.animateScrollBy(160f) }
                                true
                            }
                            Key.DirectionRight -> {
                                runCatching { updateFocus.requestFocus() }
                                true
                            }
                            else -> false
                        }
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
                    .verticalScroll(scrollState)
                    .padding(horizontal = 40.dp, vertical = 28.dp)
                    .focusRequester(contentFocus)
                    .focusable(),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo_wordmark_wrain),
                    contentDescription = null,
                    modifier = Modifier.size(width = 260.dp, height = 96.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(NuvioStrings.get(R.string.ui_about_title), color = NuvioTheme.colors.TextPrimary, fontSize = 24.sp)
                    Text(
                        NuvioStrings.get(R.string.about_desc),
                        color = NuvioTheme.colors.TextSecondary, fontSize = 15.sp
                    )
                    Text(
                        NuvioStrings.get(R.string.about_project),
                        color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    VersionCard(
                        version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        onCheckUpdate = onCheckUpdate,
                        focusRequester = updateFocus,
                        modifier = Modifier.weight(1f)
                    )
                    AboutCard(NuvioStrings.get(R.string.about_package), packageName, Modifier.weight(1f))
                }
                AboutBlock(NuvioStrings.get(R.string.about_credits)) {
                    Text(
                        NuvioStrings.get(R.string.about_credit_text),
                        color = NuvioTheme.colors.TextSecondary, fontSize = 14.sp
                    )
                    Text(
                        "github.com/FongMi/TV\ngithub.com/FongMi/CatVodSpider",
                        color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp, lineHeight = 22.sp
                    )
                }
                AboutBlock(NuvioStrings.get(R.string.about_license)) {
                    Text(
                        NuvioStrings.get(R.string.about_license_text),
                        color = NuvioTheme.colors.TextSecondary, fontSize = 14.sp
                    )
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

            UpdateDialogHost(state = updateState)
        }
    }
}

/** 版本卡片：左侧版本信息，右侧「检查更新」按钮（可聚焦，OK 触发）。 */
@Composable
private fun RowScope.VersionCard(
    version: String,
    onCheckUpdate: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(NuvioStrings.get(R.string.ui_about_version), color = NuvioTheme.colors.TextSecondary, fontSize = 12.sp)
            Text(version, color = NuvioTheme.colors.TextPrimary, fontSize = 17.sp)
        }
        var updateFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (updateFocused) NuvioTheme.palette.secondary.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.08f))
                .then(
                    if (updateFocused) Modifier.border(
                        NuvioTheme.strokes.focus,
                        NuvioTheme.colors.FocusRing,
                        RoundedCornerShape(8.dp)
                    ) else Modifier
                )
                .onFocusChanged { updateFocused = it.hasFocus }
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    // KeyUp 消费，避免 clickable 重复触发。
                    if (event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        onCheckUpdate()
                        true
                    } else false
                }
                .clickable(onClick = onCheckUpdate)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                NuvioStrings.get(R.string.about_check_update),
                color = if (updateFocused) Color.White else NuvioTheme.colors.TextPrimary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun RowScope.AboutCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = NuvioTheme.colors.TextSecondary, fontSize = 12.sp)
        Text(value, color = NuvioTheme.colors.TextPrimary, fontSize = 17.sp)
    }
}

@Composable
private fun AboutBlock(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = NuvioTheme.colors.TextPrimary, fontSize = 16.sp)
        content()
    }
}
