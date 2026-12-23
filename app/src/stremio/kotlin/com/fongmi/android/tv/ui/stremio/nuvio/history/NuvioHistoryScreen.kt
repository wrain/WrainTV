@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.history

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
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
import kotlinx.coroutines.launch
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
import com.fongmi.android.tv.bean.History
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.components.CardBottomInfo
import com.fongmi.android.tv.ui.stremio.nuvio.components.SiteBadge
import com.fongmi.android.tv.ui.stremio.nuvio.components.DeleteOverlay
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

/**
 * Nuvio 风格观看历史页：全部 History 按时间倒序展示，点击续播、长按删除。
 */
@Composable
fun NuvioHistoryScreen(
    onPlay: (History) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onRegisterRefresh: (((() -> Unit)?) -> Unit)
) {
    NuvioTheme {
        NuvioHistoryContent(onPlay, onNavigate, onBack, onRegisterRefresh)
    }
}

@Composable
private fun NuvioHistoryContent(
    onPlay: (History) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onRegisterRefresh: (((() -> Unit)?) -> Unit)
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth

    val items = remember { mutableStateListOf<History>() }
    val gridState = rememberLazyGridState()
    val firstCardFocus = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }
    var deleteMode by remember { mutableStateOf(false) }

    fun reload() {
        items.clear()
        items.addAll(runCatching { History.get().orEmpty().sortedByDescending { it.createTime } }.getOrDefault(emptyList()))
    }

    // 与收藏页一致：侧栏收起时把焦点交给内容区第一张卡片，避免焦点落空导致「切不过去」。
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
        reload()
        // 首次进入默认焦点落到第一张卡片；延迟几帧避开切页动画/离页焦点锁。
        scope.launch {
            repeat(12) { withFrameNanos { } }
            focusFirstCard()
        }
        onDispose { onRegisterRefresh(null) }
    }

    BackHandler {
        if (deleteMode) deleteMode = false else onBack()
    }

    Box(modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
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
                    text = NuvioStrings.get(R.string.history_title),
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
                    Text(NuvioStrings.get(R.string.history_empty), color = NuvioTheme.colors.TextSecondary, fontSize = 16.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().focusRequester(contentFocusRequester),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                        HistoryCard(
                            item = item,
                            deleteMode = deleteMode,
                            focusRequester = if (index == 0) firstCardFocus else null,
                            onClick = {
                                if (deleteMode) {
                                    runCatching { item.delete() }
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
            selectedRoute = "历史",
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
private fun HistoryCard(
    item: History,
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
    val progress = if (item.duration > 0) (item.position.toFloat() / item.duration).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .clip(RoundedCornerShape(corner))
                .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.22f) else NuvioTheme.colors.BackgroundCard)
                .then(
                    if (focused) Modifier.border(
                        NuvioTheme.strokes.focus,
                        NuvioTheme.colors.FocusRing,
                        RoundedCornerShape(corner)
                    ) else Modifier
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { state -> focused = state.hasFocus }
                .focusable()
                .onPreviewKeyEvent { event ->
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
            // 图片底部叠「更新至XX集 · 评分」透明阴影信息（从订阅源备注解析，有则显示）。
            val historyRemarks = remember(item.vodRemarks) { UnifiedMedia.parseRemarks(item.vodRemarks) }
            CardBottomInfo(
                remark = historyRemarks.clean,
                rating = historyRemarks.score,
                modifier = Modifier.align(Alignment.BottomStart)
            )
            if (!deleteMode) {
                SiteBadge(
                    siteName = item.getSiteName(),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
            // 底部观看进度条（删除态不显示）
            if (progress > 0f && !deleteMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(NuvioTheme.palette.secondary)
                    )
                }
            }
            // 删除态：暗背景 + 居中垃圾桶（盖在最上层）；站源角标已隐藏，避免重叠。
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
    }
}
