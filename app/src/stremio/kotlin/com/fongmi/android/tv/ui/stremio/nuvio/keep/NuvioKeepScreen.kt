@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.keep

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.fongmi.android.tv.bean.Keep
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.ui.stremio.nuvio.components.DeleteOverlay
import kotlinx.coroutines.launch

/**
 * Nuvio 风格收藏页。数据、删除模式、播放入口与原 KeepActivity 保持一致。
 */
@Composable
fun NuvioKeepScreen(
    onPlay: (Keep) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onRegisterRefresh: (((() -> Unit)?) -> Unit),
    onRegisterDeleteToggle: (((() -> Unit)?) -> Unit)
) {
    NuvioTheme() {
        NuvioKeepContent(onPlay, onNavigate, onBack, onRegisterRefresh, onRegisterDeleteToggle)
    }
}

@Composable
private fun NuvioKeepContent(
    onPlay: (Keep) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onRegisterRefresh: (((() -> Unit)?) -> Unit),
    onRegisterDeleteToggle: (((() -> Unit)?) -> Unit)
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    var deleteMode by remember { mutableStateOf(false) }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth

    val items = remember { mutableStateListOf<Keep>() }
    val gridState = rememberLazyGridState()
    val firstCardFocus = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }

    fun reload() {
        items.clear()
        items.addAll(runCatching { Keep.getVod() }.getOrDefault(emptyList()))
    }

    fun focusFirstCard() {
        scope.launch {
            if (items.isEmpty()) {
                // 无数据时把焦点交给空态占位，保证内容区有可聚焦锚点，
                // 左键才能冒泡到 expandSidebarOnLeftEdge 触发双击展开侧栏。
                runCatching { contentFocusRequester.requestFocus() }
                return@launch
            }
            runCatching { gridState.scrollToItem(0) }
            repeat(2) { withFrameNanos { } }
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onRegisterRefresh { reload() }
        onRegisterDeleteToggle { deleteMode = !deleteMode }
        reload()
        // 首次进入默认焦点落到第一张卡片；延迟几帧避开切页动画/离页焦点锁。
        scope.launch {
            repeat(12) { withFrameNanos { } }
            focusFirstCard()
        }
        onDispose {
            onRegisterRefresh(null)
            onRegisterDeleteToggle(null)
        }
    }

    BackHandler {
        if (deleteMode) deleteMode = false else onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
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
        ) {
            // 与详情页「选集 / 创建者与演员」一致的分区标题：左侧竖条 + 加粗标题。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 28.dp, top = 22.dp, bottom = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.35f))
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = NuvioStrings.get(R.string.keep_title),
                    color = NuvioTheme.colors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
            if (items.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .focusRequester(contentFocusRequester)
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(NuvioStrings.get(R.string.keep_empty), color = NuvioTheme.colors.TextSecondary, fontSize = 16.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(contentFocusRequester),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                        KeepCard(
                            item = item,
                            deleteMode = deleteMode,
                            focusRequester = if (index == 0) firstCardFocus else null,
                            onClick = {
                                if (deleteMode) {
                                    item.delete()
                                    items.remove(item)
                                    if (items.isEmpty()) deleteMode = false
                                } else onPlay(item)
                            },
                            onLongClick = { deleteMode = true }
                        )
                    }
                }
            }
        }

        ModernSidebar(
            items = rememberAppNavItems(),
            selectedRoute = "收藏",
            isExpanded = sidebarExpanded,
            onExpandedChange = { sidebarExpanded = it },
            contentFocusRequester = contentFocusRequester,
            onNavigate = onNavigate,
            enableBackToExpand = false,
            onFocusContent = { focusFirstCard() }
        )
    }
}

@Composable
private fun KeepCard(
    item: Keep,
    deleteMode: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val imageLoader = StremioImageLoader.get(LocalContext.current)
    val width = NuvioTheme.sizes.cards.posterWidth
    val height = NuvioTheme.sizes.cards.posterHeight
    val corner = NuvioTheme.radii.md
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(150))
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(corner))
                .background(NuvioTheme.colors.BackgroundCard)
                .then(
                    if (focused) Modifier.border(
                        NuvioTheme.strokes.focus,
                        NuvioTheme.colors.FocusRing,
                        RoundedCornerShape(corner)
                    ) else Modifier
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { state ->
                    val now = state.hasFocus
                    if (now != focused) focused = now
                }
                .focusable()
                .onPreviewKeyEvent { event ->
                    // 用 KeyUp，配合 Activity 层的长按判定：短按进详情，长按进删除模式。
                    if (event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        onClick()
                        true
                    } else false
                }
                .combinedClickable(onClick = onClick, onLongClick = { onLongClick(); true })
        ) {
            if (item.vodPic.isNotBlank()) {
                AsyncImage(
                    model = item.vodPic,
                    contentDescription = item.vodName,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // 删除态：暗背景 + 居中垃圾桶（盖在最上层）。
            if (deleteMode) DeleteOverlay()
        }
        Text(
            text = item.vodName,
            color = if (focused) NuvioTheme.palette.secondary else NuvioTheme.colors.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp).width(width)
        )
        Text(
            text = item.siteName,
            color = NuvioTheme.colors.TextTertiary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(width)
        )
    }
}
