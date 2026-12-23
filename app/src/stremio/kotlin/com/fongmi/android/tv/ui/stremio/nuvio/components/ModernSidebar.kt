package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.ui.stremio.nuvio.theme.accentBrush

/**
 * NuvioTV 侧栏。收起/展开是同一套组件连续变形：
 * - 容器宽度 72dp → 230dp 平滑增长，首页框架不参与；
 * - 深色面板底随进度淡入，收起时完全透明，与首页背景一体；
 * - 顶部 logo 与菜单文字随进度渐显，图标同步往右挪；
 * - 收起态不聚焦、不画焦点底块，仅对当前选中项高亮图标。
 *
 * 数据、菜单项仍是 FongMi 订阅源 + 自定义路由。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ModernSidebar(
    items: List<SidebarItem>,
    selectedRoute: String?,
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    contentFocusRequester: FocusRequester,
    onNavigate: (String) -> Unit,
    // 首页保持「返回键展开侧栏」；子页面（如点播页）传 false，由页面自己处理返回退出。
    enableBackToExpand: Boolean = true,
    // 侧栏收起后把焦点交还内容的自定义回调；子页面分类焦点是动态锚点时用它。首页不传则走默认。
    onFocusContent: (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val itemRequesters = remember(items) { items.associate { it.route to FocusRequester() } }
    var focusedIndex by remember { mutableIntStateOf(-1) }
    var pendingContentFocus by remember { mutableStateOf(false) }
    var collapsePending by remember { mutableStateOf(false) }
    // 切往其它页面时，本页内容区会在离页重组瞬间被焦点系统自动补焦，
    // clearFocus 反而触发补焦。改为把焦点锁到侧栏的焦点吞噬层，离页期间
    // 当前页任何元素都不该拿到焦点。
    var navigatingAway by remember { mutableStateOf(false) }
    val awayFocusRequester = remember { FocusRequester() }

    val sidebarTokens = NuvioTheme.components.sidebar

    // 单一进度驱动所有属性，保证宽度/底色/logo/文字/图标位移完全同步。
    val progress by animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isExpanded) NuvioTheme.motion.durations.sidebarPanelIn
            else NuvioTheme.motion.durations.sidebarPanelOut,
            easing = if (isExpanded) FastOutSlowInEasing else LinearOutSlowInEasing
        ),
        label = "sidebarProgress"
    )

    val currentWidth = lerpDp(sidebarTokens.legacyCollapsedWidth, sidebarTokens.expandedWidth, progress)
    // 半透明磨砂近似：展开态底色不是纯不透，透出底层首页画面形成玻璃质感；
    // 真背景模糊需 API 31+ 的 RenderEffect，电视是 Android 9 无法生效，故用透明度近似。
    val surfaceColor = Color(0xFF161618).copy(alpha = progress * 0.95f)
    val logoAlpha = ((progress - 0.2f) / 0.8f).coerceIn(0f, 1f)
    val textAlpha = ((progress - 0.3f) / 0.7f).coerceIn(0f, 1f)

    fun expand() {
        collapsePending = false
        onExpandedChange(true)
    }

    fun collapse(returnFocus: Boolean) {
        pendingContentFocus = returnFocus
        collapsePending = true
        onExpandedChange(false)
    }

    BackHandler(enabled = enableBackToExpand && !isExpanded) { expand() }

    LaunchedEffect(isExpanded, collapsePending, pendingContentFocus) {
        if (pendingContentFocus && !isExpanded && !collapsePending) {
            repeat(2) { withFrameNanosCompat() }
            if (onFocusContent != null) onFocusContent()
            else runCatching { contentFocusRequester.requestFocus() }
            pendingContentFocus = false
        }
    }

    LaunchedEffect(isExpanded, selectedRoute) {
        if (!isExpanded) return@LaunchedEffect
        val route = selectedRoute ?: items.firstOrNull()?.route ?: return@LaunchedEffect
        val requester = itemRequesters[route] ?: return@LaunchedEffect
        repeat(4) { withFrameNanosCompat() }
        runCatching { requester.requestFocus() }
    }

    LaunchedEffect(collapsePending, isExpanded) {
        if (collapsePending && !isExpanded) collapsePending = false
    }

    // 离页焦点锁：切走后跨帧把焦点反复拉回侧栏的吞噬层，覆盖内容卡片在
    // 重组后的每一次自动补焦，直到本页真正销毁。这样离开的页面不会有任何
    // 元素拿到焦点（含高亮动画），新页面起来后焦点由新页面自己决定。
    LaunchedEffect(navigatingAway) {
        if (!navigatingAway) return@LaunchedEffect
        // 逐帧把焦点拉回吞噬层，压住内容卡片在重组与退出动画期间的自动补焦。
        repeat(40) {
            runCatching { awayFocusRequester.requestFocus() }
            withFrameNanosCompat()
        }
        // 动画窗口过后复位：首页常驻，返回后不能被残留的吞噬层锁死焦点。
        navigatingAway = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // 菜单展开时给侧栏以外的区域盖一层蒙版，焦点与点击仍归侧栏，
        // 蒙版本身不可聚焦也不拦截事件，只做视觉压暗。随 progress 淡入淡出。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = progress * 0.55f))
        )
        // 侧栏本体：保持原有宽度动画与按键接管。
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(currentWidth)
                .background(surfaceColor)
            .onPreviewKeyEvent { event ->
                if (!isExpanded || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> {
                        if (focusedIndex <= 0) true
                        else { focusManager.moveFocus(FocusDirection.Up); true }
                    }
                    Key.DirectionDown -> {
                        if (focusedIndex >= items.lastIndex) true
                        else { focusManager.moveFocus(FocusDirection.Down); true }
                    }
                    Key.DirectionRight -> { collapse(returnFocus = true); true }
                    Key.DirectionLeft -> true
                    else -> false
                }
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 菜单始终按整屏高度居中，不再被 logo 占位往下推。
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(
                        NuvioTheme.spacing.sm - NuvioTheme.spacing.xxs
                    )
                ) {
                    items.forEachIndexed { index, item ->
                        UnifiedSidebarItem(
                            item = item,
                            selected = item.route == selectedRoute,
                            progress = progress,
                            textAlpha = textAlpha,
                            // 保持可聚焦的两个场景：
                            // 1) navigatingAway：离页时 collapse 若让菜单项 canFocus=false，
                            //    焦点会被系统补到内容卡片，先抢焦再被吞噬层拉走→闪一下。
                            // 2) pendingContentFocus：右键 collapse 归还焦点期间，菜单项若立即失焦，
                            //    系统会先把焦点自动补到页面上方（Hero/站源 chip），等下方 LaunchedEffect
                            //    再把焦点拉回内容区列表，视觉上就是"焦点从上面移下来"。
                            //    这段时间保持菜单项可聚焦，焦点停在原地，直到 contentFocusRequester
                            //    真正接管后再失焦，消除中间补焦跳变。
                            focusEnabled = isExpanded || navigatingAway || pendingContentFocus,
                            onFocusChanged = { focused -> if (focused) focusedIndex = index },
                            onClick = {
                                if (!isExpanded) expand()
                                else {
                                    // 是否真的离开本页：点的是别的菜单项，且不是「连接」弹窗。
                                    val leaving = item.route != selectedRoute && item.route != "连接"
                                    if (leaving) {
                                        // 不能用 clearFocus：清除后焦点系统会把焦点补到本页内容卡片上，
                                        // 反而在离页瞬间抢焦。改为标记离页，由吞噬层锁住全部焦点。
                                        navigatingAway = true
                                    }
                                    onNavigate(item.route)
                                    // 只有留在本页（点当前项/连接弹窗）才归还内容焦点；
                                    // 切走时绝不归还，否则正在离开的页面会闪一下拿到焦点。
                                    collapse(returnFocus = !leaving)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(itemRequesters.getValue(item.route))
                        )
                    }
                }
            }
            // 顶部 logo：浮层定位，不占菜单的居中计算；随进度淡入，收起时完全隐藏。
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(88.dp)
                    .graphicsLayer { alpha = logoAlpha },
                contentAlignment = Alignment.Center
            ) {
                BrandWordmark(
                    contentDescription = "NuvioTV",
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(40.dp),
                    alpha = logoAlpha
                )
            }
        }
        }
        // 离页焦点吞噬层：仅在切往其它页面时启用，可聚焦并消费所有方向键，
        // 把焦点锁在即将离开的本页，阻止内容卡片被焦点系统自动补焦抢走。
        // 铺满全屏但完全透明，不拦截点击；本页销毁后随之消失，新页自行接管焦点。
        if (navigatingAway) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(awayFocusRequester)
                    .focusable(enabled = true)
                    .onPreviewKeyEvent { true }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UnifiedSidebarItem(
    item: SidebarItem,
    selected: Boolean,
    progress: Float,
    textAlpha: Float,
    focusEnabled: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val colors = NuvioTheme.colors
    val palette = NuvioTheme.palette
    val shape = RoundedCornerShape(NuvioTheme.radii.full)

    // 高亮背景框到侧栏左右两边距离相等；图标在框内随进度往右挪。
    val panelInset = NuvioTheme.spacing.md
    val iconInset = lerpDp(6.dp, 28.dp, progress)

    // 焦点改为主题色高亮边框（不再铺白色背景块），选中态保留主题色淡背景表示当前页。
    val bgAlpha = when {
        selected -> 0.15f
        isFocused -> 0.10f
        else -> 0f
    } * progress
    val backgroundTarget = palette.secondary.copy(alpha = bgAlpha)
    val focusBorder = if (isFocused) {
        Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.focusRing.brush(alpha = progress), shape)
    } else Modifier

    // 收起态只高亮当前项图标；展开态焦点/选中统一为主题色。
    val collapsedTint = if (selected) NuvioTheme.colors.FocusRing else Color(0xFF8A8A92)
    val expandedTint = when {
        selected || isFocused -> NuvioTheme.colors.FocusRing
        else -> colors.text.onOverlay
    }
    val iconTint = lerpColor(collapsedTint, expandedTint, progress)

    val labelColor = when {
        selected || isFocused -> NuvioTheme.colors.FocusRing
        else -> colors.text.onOverlay
    }

    Row(
        modifier = modifier
            .padding(horizontal = panelInset)
            .height(NuvioTheme.components.sidebar.itemHeight)
            .clip(shape)
            .background(backgroundTarget)
            .then(focusBorder)
            .onFocusChanged {
                isFocused = it.hasFocus
                onFocusChanged(it.hasFocus)
            }
            .focusProperties { canFocus = focusEnabled }
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(modifier = Modifier.width(iconInset))
        val iconBrush = if (selected) palette.accentBrush() else null
        val iconModifier = if (iconBrush != null) {
            Modifier
                .size(NuvioTheme.components.sidebar.iconSize)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = iconBrush, blendMode = BlendMode.SrcIn)
                    }
                }
        } else {
            Modifier.size(NuvioTheme.components.sidebar.iconSize)
        }
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = iconTint,
            modifier = iconModifier
        )
        Spacer(modifier = Modifier.width(NuvioTheme.components.sidebar.contentGap))
        Text(
            text = item.label,
            color = labelColor,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = textAlpha }
                .semantics {
                    contentDescription = item.label
                    role = Role.Tab
                    this.selected = selected
                }
        )
    }
}

private suspend fun withFrameNanosCompat() {
    androidx.compose.runtime.withFrameNanos { }
}
