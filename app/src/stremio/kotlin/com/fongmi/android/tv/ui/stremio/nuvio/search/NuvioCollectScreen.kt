@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.search

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.ui.stremio.NuvioSearchRepository
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.components.CardBottomInfo
import com.fongmi.android.tv.ui.stremio.nuvio.components.SiteBadge
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Nuvio 风格搜索结果页。
 *
 * 线路规则与原 CollectActivity 一致：不预置全部可搜索站点，只有实际返回了片单的
 * 站点才会出现在线路栏；焦点停在哪条线路，网格就只显示哪条线路的结果。
 * 点击条目复用原 CollectFragment 的详情/播放入口。
 */
@Composable
fun NuvioCollectScreen(
    repository: NuvioSearchRepository,
    keyword: String,
    onPlay: (Vod) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    NuvioTheme() {
        NuvioCollectContent(
            repository = repository,
            keyword = keyword,
            onPlay = onPlay,
            onNavigate = onNavigate,
            onBack = onBack
        )
    }
}

private data class LineTab(val key: String, val name: String)

@Composable
private fun NuvioCollectContent(
    repository: NuvioSearchRepository,
    keyword: String,
    onPlay: (Vod) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth

    var sites by remember { mutableStateOf<List<Site>>(emptyList()) }
    // 线路栏：初始为空，只有搜到结果的站点才会被追加进来。
    var tabs by remember { mutableStateOf<List<LineTab>>(emptyList()) }
    // 站点首次返回结果的先后顺序。并发搜索时谁先出结果谁排在前面，之后只追加不重排，
    // 避免每个站点回调都按 sites 配置顺序整体重建 tabs，把已显示的 chip 挤来挤去。
    val tabOrder = remember { mutableStateListOf<String>() }
    var selectedLine by remember { mutableStateOf("all") }
    val siteResults = remember { mutableStateMapOf<String, List<Vod>>() }
    val siteHasMore = remember { mutableStateMapOf<String, Boolean>() }
    val siteNextPage = remember { mutableStateMapOf<String, Int>() }
    val allItems = remember { mutableStateListOf<Vod>() }
    val items = remember { mutableStateListOf<Vod>() }
    var loading by remember { mutableStateOf(true) }
    var hasMore by remember { mutableStateOf(false) }
    var nextPage by remember { mutableIntStateOf(2) }
    var isLoadingMore by remember { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    val firstCardFocus = remember { FocusRequester() }
    val tabFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val contentFocusRequester = remember { FocusRequester() }

    fun vodKey(vod: Vod): String = vod.siteKey + ":" + vod.id

    fun rebuildTabs() {
        if (tabOrder.isEmpty()) {
            tabs = emptyList()
            return
        }
        val siteByName = sites.associateBy { it.key }
        // 严格按 tabOrder（首次出结果顺序）生成；已入列的站点位置不再变动，只会在末尾追加。
        tabs = listOf(LineTab("all", NuvioStrings.get(R.string.search_all))) + tabOrder.mapNotNull { key ->
            siteByName[key]?.let { LineTab(it.key, it.name) }
        }
    }

    fun focusFirstTab() {
        val first = tabs.firstOrNull() ?: return
        scope.launch {
            repeat(3) { withFrameNanos { } }
            runCatching { tabFocusRequesters[first.key]?.requestFocus() }
        }
    }

    fun focusFirstCard() {
        if (items.isEmpty()) return
        scope.launch {
            runCatching { gridState.scrollToItem(0) }
            repeat(2) { withFrameNanos { } }
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    // 首次进入搜索结果页：结果异步到达后默认焦点落到第一个内容卡片（只执行一次）。
    var initialCardFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(items.size) {
        if (initialCardFocusDone || items.isEmpty()) return@LaunchedEffect
        initialCardFocusDone = true
        focusFirstCard()
    }

    fun showLine(key: String) {
        if (selectedLine == key) return
        selectedLine = key
        val source = if (key == "all") allItems.toList() else siteResults[key].orEmpty()
        items.clear()
        items.addAll(source)
        hasMore = key != "all" && siteHasMore[key] == true
        nextPage = siteNextPage[key] ?: 2
    }

    fun applyFirstPage(site: Site, page: com.fongmi.android.tv.ui.stremio.SearchPage) {
        if (page.items.isEmpty()) return
        siteResults[site.key] = page.items
        siteHasMore[site.key] = page.hasMore
        siteNextPage[site.key] = page.nextPage

        // 增量收集本次新条目：不清空已显示的网格，避免每个站点回调都让整屏卡片退出/重进组合。
        val seen = allItems.map { vodKey(it) }.toHashSet()
        val fresh = mutableListOf<Vod>()
        page.items.forEach { vod ->
            if (seen.add(vodKey(vod))) {
                allItems.add(vod)
                fresh.add(vod)
            }
        }
        // 首次出结果的站点追加到末尾；已入列的不再动位置。并发回调天然按完成先后入列。
        if (site.key !in tabOrder) tabOrder.add(site.key)
        rebuildTabs()

        if (selectedLine == "all") {
            items.addAll(fresh)
            hasMore = false
        } else if (selectedLine == site.key) {
            items.clear()
            items.addAll(page.items)
            hasMore = page.hasMore
            nextPage = page.nextPage
        }
        loading = false
    }

    // 只初始化一次：先拿站点，再按站点并发搜索。原版是「哪个站点先返回结果，
    // 线路栏就先追加哪条线路」，这里保持一致，不让空结果的站点占位。
    LaunchedEffect(Unit) {
        val searchable = repository.searchableSites()
        sites = searchable
        if (searchable.isEmpty()) {
            loading = false
            return@LaunchedEffect
        }
        coroutineScope {
            searchable.map { site ->
                async {
                    runCatching { repository.search(site, keyword, "1") }.getOrNull()
                        ?.let { page -> applyFirstPage(site, page) }
                }
            }.awaitAll()
        }
        loading = false
    }

    fun loadMore() {
        val key = selectedLine
        if (key == "all" || isLoadingMore || !hasMore) return
        val site = sites.firstOrNull { it.key == key } ?: return
        val targetPage = nextPage
        isLoadingMore = true
        scope.launch {
            val result = runCatching { repository.search(site, keyword, targetPage.toString()) }.getOrNull()
            if (result != null) {
                val merged = (siteResults[key].orEmpty() + result.items).distinctBy { vodKey(it) }
                siteResults[key] = merged
                siteHasMore[key] = result.hasMore
                siteNextPage[key] = result.nextPage

                val seen = allItems.map { vodKey(it) }.toHashSet()
                val fresh = mutableListOf<Vod>()
                result.items.forEach { vod ->
                    if (seen.add(vodKey(vod))) {
                        allItems.add(vod)
                        fresh.add(vod)
                    }
                }
                if (selectedLine == key) {
                    // 只追加新条目：merged 含旧数据，清表重建会让已显示的整屏图片重新加载。
                    items.addAll(fresh)
                    hasMore = result.hasMore
                    nextPage = result.nextPage
                }
            }
            isLoadingMore = false
        }
    }

    LaunchedEffect(gridState, items.size, selectedLine, hasMore) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            last to total
        }.collect { (last, total) ->
            if (total > 0 && last >= total - 6 && hasMore) loadMore()
        }
    }

    BackHandler {
        if (sidebarExpanded) sidebarExpanded = false else onBack()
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = NuvioStrings.get(R.string.search_results, keyword),
                    color = NuvioTheme.colors.TextSecondary,
                    fontSize = 18.sp
                )
            }

            if (tabs.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(tabs, key = { _, tab -> tab.key }) { _, tab ->
                        TabChip(
                            label = tab.name,
                            selected = selectedLine == tab.key,
                            focusRequester = tabFocusRequesters.getOrPut(tab.key) { FocusRequester() },
                            onFocus = { showLine(tab.key) },
                            onClick = { showLine(tab.key) },
                            onDown = { focusFirstCard() }
                        )
                    }
                }
            }

            if (loading && items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(NuvioStrings.get(R.string.searching), color = NuvioTheme.colors.TextSecondary, fontSize = 16.sp)
                }
            } else if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(NuvioStrings.get(R.string.search_no_result), color = NuvioTheme.colors.TextSecondary, fontSize = 16.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(contentFocusRequester),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(items, key = { _, vod -> vodKey(vod) }) { index, vod ->
                        ResultPosterCard(
                            vod = vod,
                            focusRequester = if (index == 0) firstCardFocus else null,
                            onClick = { onPlay(vod) }
                        )
                    }
                }
            }
        }

        ModernSidebar(
            items = rememberAppNavItems(),
            selectedRoute = "搜索",
            isExpanded = sidebarExpanded,
            onExpandedChange = { sidebarExpanded = it },
            contentFocusRequester = contentFocusRequester,
            onNavigate = onNavigate,
            enableBackToExpand = false,
            onFocusContent = {
                if (tabs.isNotEmpty()) focusFirstTab() else focusFirstCard()
            }
        )
    }
}

@Composable
private fun TabChip(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onDown: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = label,
        color = if (selected || focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextTertiary,
        fontSize = 15.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.28f)
                else if (selected) NuvioTheme.palette.secondary.copy(alpha = 0.15f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(18.dp)
                ) else Modifier
            )
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                val nowFocused = state.hasFocus
                if (nowFocused != focused) {
                    focused = nowFocused
                    // 与原 CollectActivity 一致：焦点落到线路即切换数据，不必再按 OK。
                    if (nowFocused) onFocus()
                }
            }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> { onClick(); true }
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp)
    )
}

@Composable
private fun ResultPosterCard(
    vod: Vod,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val imageLoader = StremioImageLoader.get(context)
    val width = NuvioTheme.sizes.cards.posterWidth
    val height = NuvioTheme.sizes.cards.posterHeight
    val corner = NuvioTheme.radii.md
    val density = LocalDensity.current
    val widthPx = with(density) { width.toPx() }.toInt()
    val heightPx = with(density) { height.toPx() }.toInt()
    // 订阅源海报常是原尺寸大图，按卡片实际像素请求解码，避免整图解码拖慢滚动。
    val imageModel = remember(vod.pic, widthPx, heightPx) {
        if (vod.pic.isNullOrBlank()) null
        else ImageRequest.Builder(context).data(vod.pic).size(widthPx, heightPx).build()
    }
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
                .onFocusChanged { focused = it.hasFocus }
                .focusable()
                // TV 上 clickable 与外层 focusable 组合会吞掉 DPAD_CENTER，必须显式处理 OK。
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        onClick()
                        true
                    } else false
                }
                .clickable(onClick = onClick)
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = vod.name,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // 图片底部叠「更新至XX集 · 评分」透明阴影信息（从订阅源备注解析，有则显示）。
            val remarks = remember(vod.remarks) { UnifiedMedia.parseRemarks(vod.remarks) }
            CardBottomInfo(
                remark = remarks.clean,
                rating = remarks.score,
                modifier = Modifier.align(Alignment.BottomStart)
            )
            SiteBadge(
                siteName = vod.getSiteName(),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
            )
        }
        Text(
            text = vod.name,
            color = if (focused) androidx.compose.ui.graphics.Color.White else NuvioTheme.colors.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp).width(width)
        )
    }
}
