@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.vod

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.CategoryPage
import com.fongmi.android.tv.ui.stremio.MediaEnrichState
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.UnifiedCategory
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.VodCatalogMeta
import com.fongmi.android.tv.ui.stremio.VodFilterGroup
import com.fongmi.android.tv.ui.stremio.VodFilterOption
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.CinematicPosterScreen
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.detectCinematicActivity
import com.fongmi.android.tv.ui.stremio.nuvio.components.expandSidebarOnLeftEdge
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberCinematicIdleDetector
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.components.CardBottomInfo
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.launch

/**
 * Nuvio 风格点播页：共用首页侧栏 + 分类胶囊/筛选下拉 + 海报网格 + 右侧详情面板。
 * 数据全部来自当前订阅源；筛选维度来自订阅源 filters；播放复用 FongMi 播放页。
 */
@Composable
fun VodCatalogScreen(
    meta: VodCatalogMeta,
    loading: Boolean,
    error: String?,
    cinematicEnabled: Boolean = true,
    cinematicIdleSeconds: Int = 20,
    cinematicSlideSeconds: Int = 10,
    resumed: Boolean = true,
    onLoadCategory: suspend (String, Int, Map<String, String>) -> CategoryPage,
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia,
    onEnrichState: (UnifiedMedia) -> MediaEnrichState = { MediaEnrichState.READY },
    onResolveMedia: (UnifiedMedia) -> UnifiedMedia = { it },
    onPlay: (UnifiedMedia) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    NuvioTheme() {
        VodCatalogContent(
            meta = meta,
            loading = loading,
            error = error,
            cinematicEnabled = cinematicEnabled,
            cinematicIdleSeconds = cinematicIdleSeconds,
            cinematicSlideSeconds = cinematicSlideSeconds,
            resumed = resumed,
            onLoadCategory = onLoadCategory,
            onEnrich = onEnrich,
            onEnrichState = onEnrichState,
            onResolveMedia = onResolveMedia,
            onPlay = onPlay,
            onNavigate = onNavigate,
            onBack = onBack
        )
    }
}

/** 内容区焦点所在区域，用于返回键按焦点位置分层回退。 */
private enum class VodFocusZone { CONTENT, CATEGORY, FILTER }

@Composable
private fun VodCatalogContent(
    meta: VodCatalogMeta,
    loading: Boolean,
    error: String?,
    cinematicEnabled: Boolean,
    cinematicIdleSeconds: Int,
    cinematicSlideSeconds: Int,
    resumed: Boolean,
    onLoadCategory: suspend (String, Int, Map<String, String>) -> CategoryPage,
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia,
    onEnrichState: (UnifiedMedia) -> MediaEnrichState,
    onResolveMedia: (UnifiedMedia) -> UnifiedMedia,
    onPlay: (UnifiedMedia) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentFocusRequester = remember { FocusRequester() }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth
    val categories = remember(meta) { meta.categories }
    val categoryListState = rememberLazyListState()

    var selectedCategory by remember { mutableStateOf<UnifiedCategory?>(null) }
    LaunchedEffect(categories) {
        if (selectedCategory == null && categories.isNotEmpty()) selectedCategory = categories.first()
    }
    LaunchedEffect(selectedCategory, categories) {
        val index = categories.indexOfFirst { it.id == selectedCategory?.id }
        if (index < 0) return@LaunchedEffect
        // 分类 chip 获得焦点时 LazyRow 自身会自动把它滚进可视区；这里若再做 animateScrollToItem，
        // 两股滚动叠加到同一行就是左右切分类时来回抖动的根因。
        // 只在目标分类完全不可见时才补一次无动画滚动，避免与系统焦点滚动打架。
        val alreadyVisible = categoryListState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (!alreadyVisible) runCatching { categoryListState.scrollToItem(index) }
    }

    // 当前生效的筛选：维度 key -> 选项 value；空 value 表示「全部」。
    val selections = remember { mutableStateMapOf<String, String>() }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    // 筛选区是否展开：仅在选中分类上按 OK/点击后显示，切分类自动收起。
    var filtersVisible by remember { mutableStateOf(false) }
    val filterFocusRequesters = remember(meta) { mutableMapOf<String, FocusRequester>() }
    // 每个分类独立的焦点锚点：开合筛选区后拉回焦点、筛选上移时回到当前分类都靠它，
    // 不再依赖默认焦点搜索（默认搜索按几何位置会落到别的分类 chip 上）。
    val categoryFocusRequesters = remember(meta) { mutableMapOf<String, FocusRequester>() }

    var items by remember { mutableStateOf<List<UnifiedMedia>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var nextPage by remember { mutableIntStateOf(2) }
    var listLoading by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var focusedMedia by remember { mutableStateOf<UnifiedMedia?>(null) }
    // 当前焦点所在的区域：只由各组件的 onFocus 更新，不被列表加载逻辑改写，
    // 供返回键判断该把焦点退到哪一层（内容非首卡→首卡→分类→首页）。
    var focusZone by remember { mutableStateOf(VodFocusZone.CONTENT) }
    // 每次分类/筛选变化递增；旧的加载结果必须丢弃，避免串数据。
    var generation by remember { mutableIntStateOf(0) }

    // 大海报轮播模式：与首页完全同源。关闭开关、离开页面（进详情/后台）、侧栏展开、
    // 筛选下拉弹窗展开、加载错误时都暂停闲置计时；节目源为当前分类已加载列表，首张为当前焦点节目。
    // 注意筛选区本身展开（filtersVisible）不再禁用——选完筛选后无操作应能照常进画报，
    // 只有真正挡住交互的下拉 Popup（expandedKey != null）才暂停。
    var cinematicActive by remember { mutableStateOf(false) }
    val cinematicSource = items
    val cinematicInitialIndex = remember(items, focusedMedia) {
        focusedMedia?.let { target -> items.indexOfFirst { it.id == target.id } }
            ?.takeIf { it >= 0 } ?: 0
    }
    val cinematicIdleEnabled = cinematicEnabled && resumed && !sidebarExpanded && !cinematicActive &&
        !loading && !listLoading && error == null && items.isNotEmpty() && expandedKey == null
    val cinematicIdle = rememberCinematicIdleDetector(
        enabled = cinematicIdleEnabled,
        timeoutMs = cinematicIdleSeconds * 1000L
    ) {
        if (items.isNotEmpty()) cinematicActive = true
    }
    // 关闭开关或离开页面时立即退出画报，避免返回后停留在画报。
    LaunchedEffect(resumed, cinematicEnabled) {
        if (!resumed || !cinematicEnabled) cinematicActive = false
    }
    // 进入画报时正文/侧栏淡出，退出恢复，与首页观感一致。
    val contentFade by animateFloatAsState(
        targetValue = if (cinematicActive) 0f else 1f,
        animationSpec = tween(750, easing = FastOutSlowInEasing),
        label = "vodContentFade"
    )

    val gridState = rememberLazyGridState()
    val firstCardFocus = remember { FocusRequester() }
    val activeGroups = remember(selectedCategory, meta) {
        selectedCategory?.let { meta.filtersByCategory[it.id].orEmpty() }.orEmpty()
    }

    fun returnFilterFocus(key: String) {
        scope.launch {
            repeat(2) { withFrameNanos { } }
            runCatching { filterFocusRequesters[key]?.requestFocus() }
        }
    }

    // 侧栏收起/导航回来时，把焦点还给当前选中分类（唯一锚点，避免游离 requester）。
    fun focusSelectedCategory() {
        scope.launch {
            repeat(3) { withFrameNanos { } }
            val target = selectedCategory?.id?.let { categoryFocusRequesters[it] }
            when {
                target != null -> runCatching { target.requestFocus() }
                items.isNotEmpty() -> runCatching { firstCardFocus.requestFocus() }
                else -> runCatching { contentFocusRequester.requestFocus() }
            }
        }
    }

    // 进入内容区统一落到第一条：分类下移、筛选区下移都走这里，避免默认几何搜索落到非首卡。
    fun focusFirstCard() {
        if (items.isEmpty()) return
        scope.launch {
            runCatching { gridState.scrollToItem(0) }
            repeat(2) { withFrameNanos { } }
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    // 首次进入点播页：默认焦点落到第一个分类 chip（而非侧栏或内容卡）。
    // 等分类 chip 挂载并避开切页动画/离页焦点锁后再请求，只执行一次。
    var initialCategoryFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(categories) {
        if (initialCategoryFocusDone || categories.isEmpty()) return@LaunchedEffect
        initialCategoryFocusDone = true
        repeat(12) { withFrameNanos { } }
        val target = categoryFocusRequesters[categories.first().id]
        if (target != null) runCatching { target.requestFocus() }
        else runCatching { contentFocusRequester.requestFocus() }
    }

    // 分类与内容都加载不出来时，页面没有任何可聚焦控件；给内容区挂焦点锚点，
    // 保证左键双击能触发 expandSidebarOnLeftEdge、返回键也有明确的作用区域。
    LaunchedEffect(categories.isEmpty(), items.isEmpty(), loading, listLoading) {
        if (categories.isEmpty() && items.isEmpty() && !loading && !listLoading) {
            repeat(2) { withFrameNanos { } }
            runCatching { contentFocusRequester.requestFocus() }
        }
    }

    // 返回键优先级：筛选菜单展开时先收起菜单并把焦点还给对应下拉，而不是直接退出页面。
    BackHandler(enabled = expandedKey != null) {
        val key = expandedKey
        expandedKey = null
        if (key != null) returnFilterFocus(key)
    }
    BackHandler(enabled = expandedKey == null) {
        if (sidebarExpanded) {
            sidebarExpanded = false
            focusSelectedCategory()
            return@BackHandler
        }
        // 分类和内容都加载不出来时，返回键与首页一致用于呼出侧栏菜单，避免按键无响应
        if (categories.isEmpty() && items.isEmpty()) {
            sidebarExpanded = true
            return@BackHandler
        }
        // 返回键按焦点所在区域分层回退：
        // 内容区非首卡 → 首卡；首卡 → 当前分类；筛选区/分类 → 退出到首页。
        when (focusZone) {
            VodFocusZone.CONTENT -> {
                val firstId = items.firstOrNull()?.id
                if (firstId != null && focusedMedia?.id != null && focusedMedia?.id != firstId) {
                    focusFirstCard()
                } else {
                    focusSelectedCategory()
                }
            }
            VodFocusZone.CATEGORY, VodFocusZone.FILTER -> onBack()
        }
    }

    // 分类或筛选变化后重新加载第一页。
    val filterVersion = filterSelectionsVersion(filterSelections = selections)
    LaunchedEffect(selectedCategory, filterVersion, selections.size) {
        val category = selectedCategory ?: return@LaunchedEffect
        val gen = ++generation
        // 不再清空 items：保留旧列表直到新数据到达再一次性替换，消除「真实卡片→骨架→新数据」
        // 两次高度突变造成的整屏跳动。新数据替换后拉回顶部，旧结果仍由 generation 丢弃防串数据。
        hasMore = false
        nextPage = 2
        listLoading = true
        listError = null
        focusedMedia = null
        // 不要在这里重置 expandedKey：首次加载触发时点击筛选 chip 会被这里竞态关掉，
        // 表现为「第一下弹不出」。展开态只在切分类/选完条件/重置时显式收起。
        val snapshot = selections.toMap()
        val result = runCatching { onLoadCategory(category.id, 1, snapshot) }
        if (gen != generation) return@LaunchedEffect
        result.onSuccess { page ->
            items = page.items
            hasMore = page.hasMore
            // 首屏可能已由仓库合并多页，下一段必须从仓库给出的页码继续。
            nextPage = page.nextPage
            page.items.firstOrNull()?.let { first -> focusedMedia = first }
            // 数据整体替换后拉回顶部，避免沿用上一分类的滚动位置（列表仍处于 attach 态，安全）。
            if (page.items.isNotEmpty()) runCatching { gridState.scrollToItem(0) }
        }.onFailure { throwable ->
            listError = throwable.message?.takeIf { it.isNotBlank() } ?: NuvioStrings.get(R.string.vod_load_failed)
        }
        listLoading = false
    }

    // 焦点项提前补 TMDB（写入仓库缓存），使画报首张进入时通常已 READY、无补齐等待；
    // 与首页「后台只补当前 1 部」策略一致，避免首屏大量请求。
    LaunchedEffect(focusedMedia) {
        val media = focusedMedia ?: return@LaunchedEffect
        onEnrich(media)
    }

    // 加载下一页（滚动到底部与画报轮播共用）：只追加、不重建列表，返回是否真的追加了新条目。
    // listLoading 兼作防重入，避免滚动与画报同时触发重复请求。
    suspend fun loadNextPage(): Boolean {
        if (!hasMore || listLoading) return false
        val gen = generation
        listLoading = true
        val targetPage = nextPage
        val result = runCatching {
            onLoadCategory(selectedCategory?.id.orEmpty(), targetPage, selections.toMap())
        }
        if (gen != generation) {
            listLoading = false
            return false
        }
        var appended = false
        result.onSuccess { page ->
            val existing = items.map { it.id }.toSet()
            val fresh = page.items.filterNot { it.id in existing }
            if (fresh.isNotEmpty()) {
                items = items + fresh
                appended = true
            }
            hasMore = page.hasMore
            nextPage = page.nextPage
        }.onFailure {
            hasMore = false
            listError = NuvioStrings.get(R.string.vod_next_page_failed)
        }
        listLoading = false
        return appended
    }

    // 滚动到底部加载下一页；只追加，不重建列表。
    LaunchedEffect(gridState, items.size, generation) {
        val gen = generation
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            last to total
        }.collect { (last, total) ->
            if (gen != generation || total == 0 || last < total - 6) return@collect
            loadNextPage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .detectCinematicActivity(cinematicIdle)
    ) {
        // 侧栏收起占位参与布局；展开态只叠加更宽的菜单面板，正文框架不移动（与首页一致）。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = contentInset)
                .graphicsLayer { alpha = contentFade }
                .focusRequester(contentFocusRequester)
                .focusable()
                .expandSidebarOnLeftEdge(
                    enabled = !sidebarExpanded && !cinematicActive,
                    focusManager = focusManager,
                    expander = sidebarLeftEdge
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 分类胶囊：横向可滚动，选中项高亮，切换即重新加载。
                LazyRow(
                    state = categoryListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(categories, key = { _, category -> category.id }) { index, category ->
                        val categoryFilters = meta.filtersByCategory[category.id].orEmpty()
                        val isSelected = category.id == selectedCategory?.id
                        fun selectCategory() {
                            if (selectedCategory?.id != category.id) {
                                selections.clear()
                                expandedKey = null
                                filtersVisible = false
                                selectedCategory = category
                            }
                        }
                        CategoryChip(
                            label = category.name,
                            selected = isSelected,
                            hasFilters = categoryFilters.isNotEmpty(),
                            filtersOpen = isSelected && filtersVisible,
                            modifier = Modifier
                                // 每个分类只挂一个焦点锚点（链式多 requester 会导致 requestFocus 失败/失焦）。
                                .focusRequester(categoryFocusRequesters.getOrPut(category.id) { FocusRequester() })
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        // 分类上下键：筛选区展开则进第一个筛选项，否则落到第一个内容卡片。
                                        Key.DirectionDown -> {
                                            if (filtersVisible && categoryFilters.isNotEmpty()) {
                                                val target = filterFocusRequesters.getOrPut(categoryFilters.first().key) { FocusRequester() }
                                                scope.launch {
                                                    repeat(2) { withFrameNanos { } }
                                                    runCatching { target.requestFocus() }
                                                }
                                                true
                                            } else if (items.isNotEmpty()) {
                                                // 无筛选区：进入内容区统一落到第一条。
                                                focusFirstCard()
                                                true
                                            } else false
                                        }
                                        // 分类上的上键交给侧栏/默认处理，保持上层行为。
                                        else -> false
                                    }
                                },
                            // 焦点移到分类即切换数据（电视上无需再按确认）。
                            onFocus = {
                                focusZone = VodFocusZone.CATEGORY
                                selectCategory()
                            },
                            onClick = {
                                // 必须读 selectedCategory 的实时状态，而不是重组时捕获的 isSelected：
                                // 焦点刚落到该分类时 onFocus 已同步切了 selectedCategory，但重组未完成，
                                // isSelected 仍是旧值，会导致第一下 OK 误走「切分类」分支而不开筛选区。
                                if (selectedCategory?.id != category.id) {
                                    selectCategory()
                                } else if (categoryFilters.isNotEmpty()) {
                                    // 焦点已在当前分类时，OK/点击只开合筛选区，不改焦点。
                                    // 不做 requestFocus：焦点本就在该分类上，插入筛选行不会让它失焦；
                                    // 强行请求一个可能未注册的 requester 反而会导致失焦。
                                    filtersVisible = !filtersVisible
                                    expandedKey = null
                                }
                            }
                        )
                    }
                }

                // 筛选区仅在选中分类按 OK/点击后显示；每项独立下拉浮层，不推挤下方网格。
                if (filtersVisible && activeGroups.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(activeGroups.size) { index ->
                            val group = activeGroups[index]
                            val requester = filterFocusRequesters.getOrPut(group.key) { FocusRequester() }
                            FilterDropdown(
                                group = group,
                                currentValue = selections[group.key].orEmpty(),
                                expanded = expandedKey == group.key,
                                focusRequester = requester,
                                onToggle = {
                                    // 只切换展开态；不要在展开后把焦点拉回 chip。Popup 是 focusable 的，
                                    // 展开即接管焦点，若此刻再请求 chip 焦点，焦点离开 Popup 会立即触发
                                    // onDismissRequest 把菜单关掉，表现为「点不出筛选」。
                                    expandedKey = if (expandedKey == group.key) null else group.key
                                },
                                onDismiss = {
                                    // 必须是幂等的「关闭」，不能用 toggle，否则会和返回键处理互相弹开。
                                    if (expandedKey == group.key) expandedKey = null
                                },
                                onSelect = { value ->
                                    if (value.isNullOrEmpty()) selections.remove(group.key)
                                    else selections[group.key] = value
                                    expandedKey = null
                                    returnFilterFocus(group.key)
                                },
                                onFocusUp = {
                                    // 上移显式回到当前选中分类，不走默认几何焦点搜索
                                    // （默认会落到横向最近的其它分类 chip，触发 onFocus 误切分类并重新加载）。
                                    scope.launch {
                                        repeat(2) { withFrameNanos { } }
                                        runCatching { selectedCategory?.id?.let { categoryFocusRequesters[it]?.requestFocus() } }
                                    }
                                },
                                onFocusDown = { focusFirstCard() },
                                onFocus = { focusZone = VodFocusZone.FILTER }
                            )
                        }
                        item {
                            ResetFiltersChip(
                                onClick = {
                                    selections.clear()
                                    expandedKey = null
                                },
                                onFocusUp = {
                                    scope.launch {
                                        repeat(2) { withFrameNanos { } }
                                        runCatching { selectedCategory?.id?.let { categoryFocusRequesters[it]?.requestFocus() } }
                                    }
                                },
                                onFocusDown = { focusFirstCard() },
                                onFocus = { focusZone = VodFocusZone.FILTER }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 筛选行自身已有 vertical=4.dp 的上下留白，内容区不再额外加大间距，
                        // 保持与分类↔筛选一致的节奏（约 14dp），避免筛选与内容之间空一大块。
                        .padding(
                            start = 28.dp,
                            end = 28.dp,
                            bottom = 16.dp
                        )
                        .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionUp) {
                                    return@onPreviewKeyEvent false
                                }
                                // 只在「焦点位于网格首行」时拦截：非首行保持默认（回到上一行卡片）。
                                val focusedIndex = items.indexOfFirst { it.id == focusedMedia?.id }
                                val row = gridState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.index == focusedIndex }?.row
                                if (row != 0) return@onPreviewKeyEvent false
                                // 首行上移：筛选区展开则进第一个筛选项；否则回到当前选中分类。
                                // 统一拦截避免走 Compose 默认几何搜索落到别的分类 chip 上。
                                val target = if (filtersVisible && activeGroups.isNotEmpty()) {
                                    filterFocusRequesters.getOrPut(activeGroups.first().key) { FocusRequester() }
                                } else {
                                    selectedCategory?.id?.let { categoryFocusRequesters[it] }
                                }
                                if (target == null) return@onPreviewKeyEvent false
                                scope.launch {
                                    repeat(2) { withFrameNanos { } }
                                    runCatching { target.requestFocus() }
                                }
                                true
                            }
                    ) {
                        when {
                            loading || (listLoading && items.isEmpty()) -> VodGridSkeleton()
                            (error ?: listError) != null && items.isEmpty() -> VodErrorState((error ?: listError).orEmpty())
                            items.isEmpty() -> VodEmptyState()
                            else -> VodPosterGrid(
                                items = items,
                                state = gridState,
                                firstCardFocus = firstCardFocus,
                                // 不传 selectedId：卡片高亮只看真实焦点（highlight = focused），
                                // 传它只会让每次左右切焦点都把整个网格重组一遍，造成抖动。
                                onFocus = {
                                    focusedMedia = it
                                    focusZone = VodFocusZone.CONTENT
                                },
                                onClick = onPlay
                            )
                        }
                    }
            }
        }

        // 与首页完全共用的侧栏组件；进入画报时一起淡出。
        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = contentFade }) {
            ModernSidebar(
                items = rememberAppNavItems(),
                selectedRoute = "点播",
                isExpanded = sidebarExpanded,
                onExpandedChange = { sidebarExpanded = it },
                contentFocusRequester = contentFocusRequester,
                onFocusContent = { focusSelectedCategory() },
                onNavigate = { route ->
                    onNavigate(route)
                    if (route == "点播") {
                        // 点击当前页时侧栏会收起，但公共组件此时不会把焦点交还内容。
                        focusSelectedCategory()
                    }
                },
                enableBackToExpand = false
            )
        }

        // 闲置后全屏覆盖的大海报轮播模式（与首页共用同一组件，参数对齐）。
        CinematicPosterScreen(
            active = cinematicActive,
            mediaList = cinematicSource,
            initialIndex = cinematicInitialIndex,
            resolveMedia = onResolveMedia,
            enrichState = onEnrichState,
            onEnrich = onEnrich,
            onPlay = { media ->
                cinematicActive = false
                onPlay(media)
            },
            onExit = {
                cinematicActive = false
                cinematicIdle.noteAction()
            },
            // 首页从 Hero 原位放大 + 右下角圆形秒数进度；点播页无 Hero，普通淡入但同样圆形进度。
            circularProgress = true,
            intervalMs = cinematicSlideSeconds * 1000L,
            // 轮播到末尾且还有下一页时自动加载，续播新数据。
            hasMore = { hasMore },
            onLoadMore = { loadNextPage() }
        )
    }
}

/** 触发筛选重组用的稳定 key。 */
private fun filterSelectionsVersion(filterSelections: Map<String, String>): Int {
    var hash = 0
    filterSelections.forEach { (k, v) -> hash = 31 * hash + (k.hashCode() xor v.hashCode()) }
    return hash
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    hasFilters: Boolean,
    filtersOpen: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // 与左侧菜单同一套三态配色：选中 15% secondary 胶囊、聚焦加白描边、
    // 未选中未聚焦为更暗的纯文字。绝不挂 0.dp 描边——Android 会画成 1px hairline，
    // 正是「默认又有边框」的根因。
    val backgroundColor = when {
        focused && selected -> NuvioTheme.palette.secondary.copy(alpha = 0.28f)
        focused -> NuvioTheme.palette.secondary.copy(alpha = 0.12f)
        selected -> NuvioTheme.palette.secondary.copy(alpha = 0.15f)
        else -> Color.Transparent
    }
    val textColor = if (selected || focused) Color.White else NuvioTheme.colors.TextTertiary
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(backgroundColor)
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.focusRing.brush(),
                    RoundedCornerShape(20.dp)
                ) else Modifier
            )
            .onFocusChanged { state ->
                // 用 hasFocus 而非 isFocused：焦点实际落在 clickable 创建的子节点上，
                // 外层 focusable 节点的 isFocused 可能为 false，但 hasFocus 为 true。
                // 用 isFocused 会导致 onFocus(selectCategory) 从不触发——这正是
                // 「焦点已在某分类但按 OK 仍走切分类分支、焦点丢失」的根因。
                val nowFocused = state.hasFocus
                if (nowFocused != focused) {
                    focused = nowFocused
                    if (nowFocused) onFocus()
                }
            }
            .focusable()
            // 显式处理 OK 键：TV 上 clickable 对 DPAD_CENTER 的隐式处理在此组合焦点结构下不触发，
            // 必须显式拦截，否则按 OK 无响应且事件外泄导致失焦。
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            style = if (selected) {
                MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            } else {
                MaterialTheme.typography.labelLarge
            }
        )
        // 与原 TV 点播页一致：仅当分类有筛选维度时在名称后显示筛选图标，
        // on=筛选区收起、off=筛选区展开。
        if (hasFilters) {
            Icon(
                painter = painterResource(if (filtersOpen) R.drawable.ic_vod_filter_off else R.drawable.ic_vod_filter_on),
                contentDescription = NuvioStrings.get(R.string.vod_filter),
                tint = textColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun FilterDropdown(
    group: VodFilterGroup,
    currentValue: String,
    expanded: Boolean,
    focusRequester: FocusRequester,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    onFocusUp: () -> Unit,
    onFocusDown: () -> Unit,
    onFocus: () -> Unit
) {
    val currentLabel = group.options.firstOrNull { it.value == currentValue }?.label
        ?: group.options.firstOrNull()?.label ?: NuvioStrings.get(R.string.search_all)
    Box {
        VodChip(
            label = group.name,
            value = currentLabel,
            expanded = expanded,
            focusRequester = focusRequester,
            onClick = onToggle,
            onFocusUp = onFocusUp,
            onFocusDown = onFocusDown,
            onFocus = onFocus
        )
        if (expanded) {
            val dropdownOffset = with(LocalDensity.current) { 40.dp.toPx().toInt() }
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, dropdownOffset),
                // clippingEnabled=false：允许浮层在 LazyRow 之外/屏幕边缘正确显示，
                // 默认 true 时嵌在 LazyRow 里的下拉常被裁剪到看不见。
                properties = PopupProperties(focusable = true, clippingEnabled = false, dismissOnClickOutside = false),
                onDismissRequest = onDismiss
            ) {
                VodDropdownMenu(
                    options = group.options,
                    selectedValue = currentValue,
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun VodChip(
    label: String,
    value: String,
    expanded: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onFocusUp: () -> Unit,
    onFocusDown: () -> Unit,
    onFocus: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .height(32.dp)
            .focusRequester(focusRequester)
            .clip(RoundedCornerShape(16.dp))
            // 展开态用 28% 透明 secondary，避免 WHITE 主题下 secondary(#F5F5F5) 配白字看不见。
            .background(if (expanded) NuvioTheme.palette.secondary.copy(alpha = 0.28f) else NuvioTheme.colors.Surface)
            .then(
                if (focused) Modifier.border(
                    NuvioTheme.strokes.focus,
                    NuvioTheme.colors.FocusRing,
                    RoundedCornerShape(16.dp)
                ) else Modifier
            )
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .focusable()
            // 显式处理 TV 按键：上键回到当前分类（不靠默认几何搜索），确认键开合下拉。
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { onFocusUp(); true }
                    // 筛选区下移进入内容区统一落到第一条。
                    Key.DirectionDown -> { onFocusDown(); true }
                    Key.DirectionCenter, Key.Enter -> { onClick(); true }
                    else -> false
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (label.isBlank()) value else "$label：$value",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge
        )
        Text("▾", color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun VodDropdownMenu(
    options: List<VodFilterOption>,
    selectedValue: String,
    onSelect: (String?) -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    var focusRequested by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .padding(top = 4.dp)
            .widthIn(min = 180.dp, max = 260.dp)
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .clip(RoundedCornerShape(12.dp))
            .background(NuvioTheme.colors.BackgroundElevated)
            .border(
                androidx.compose.foundation.BorderStroke(1.dp, NuvioTheme.colors.SurfaceVariant),
                RoundedCornerShape(12.dp)
            )
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, option ->
            var focused by remember { mutableStateOf(false) }
            val selected = option.value == selectedValue || (selectedValue.isBlank() && index == 0)
            Text(
                text = option.label,
                color = if (focused || selected) Color.White else NuvioTheme.colors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            focused -> NuvioTheme.colors.FocusBackground
                            selected -> NuvioTheme.palette.secondary.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }
                    )
                    .then(
                        if (index == 0) Modifier
                            .focusRequester(firstFocus)
                            .onGloballyPositioned {
                                // 布局完成即抢焦点：此时 focusable 节点已 attach，比延迟两帧可靠，
                                // 避免 Popup 在焦点进入前被判失焦而 dismiss（第一下弹不出）。
                                if (!focusRequested) {
                                    focusRequested = true
                                    runCatching { firstFocus.requestFocus() }
                                }
                            } else Modifier
                    )
                    .onFocusChanged { focused = it.isFocused }
                    .focusable()
                    // 显式处理确认键，确保 TV 上选项能被真正选中。
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                            onSelect(option.value.takeIf { it.isNotBlank() })
                            true
                        } else false
                    }
                    .clickable { onSelect(option.value.takeIf { it.isNotBlank() }) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ResetFiltersChip(
    onClick: () -> Unit,
    onFocusUp: () -> Unit,
    onFocusDown: () -> Unit,
    onFocus: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = NuvioStrings.get(R.string.vod_reset_filter),
        color = if (focused) Color.White else NuvioTheme.colors.TextSecondary,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) NuvioTheme.colors.FocusBackground else Color.Transparent)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { onFocusUp(); true }
                    // 筛选区下移进入内容区统一落到第一条。
                    Key.DirectionDown -> { onFocusDown(); true }
                    Key.DirectionCenter, Key.Enter -> { onClick(); true }
                    else -> false
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun VodPosterGrid(
    items: List<UnifiedMedia>,
    state: androidx.compose.foundation.lazy.grid.LazyGridState,
    firstCardFocus: FocusRequester,
    onFocus: (UnifiedMedia) -> Unit,
    onClick: (UnifiedMedia) -> Unit
) {
    val cardTokens = NuvioTheme.components.posterCard
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(cardTokens.width + 14.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            VodPosterCard(
                media = item,
                focusRequester = if (index == 0) firstCardFocus else null,
                onFocus = { onFocus(item) },
                onClick = { onClick(item) }
            )
        }
    }
}

@Composable
private fun VodPosterCard(
    media: UnifiedMedia,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // 高亮只跟随真实焦点：焦点一旦离开内容区（如上移到筛选区），卡片立即恢复常态。
    // 不再接收 selected 参数——那会让每次左右切焦点都把整个网格重组一遍，是抖动根因。
    val highlight = focused
    // 尺寸/圆角/边框/缩放全部复用首页 PosterView 的 token，确保与首页观感一致。
    val cardWidth = NuvioTheme.sizes.cards.posterWidth
    val cardHeight = NuvioTheme.sizes.cards.posterHeight
    val corner = NuvioTheme.radii.md
    // 不做 graphicsLayer 缩放：左右切节目时相邻卡片随焦点放大/缩小会造成上下抖动。
    // 聚焦反馈只用主题色边框 + 背景（与首页一致），视觉稳定。
    val imageLoader = StremioImageLoader.get(LocalContext.current)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(cardWidth)
                .height(cardHeight)
                .clip(RoundedCornerShape(corner))
                .background(if (highlight) NuvioTheme.palette.secondary.copy(alpha = 0.22f) else NuvioTheme.colors.BackgroundCard)
                .then(
                    if (highlight) Modifier.border(
                        NuvioTheme.strokes.focus,
                        NuvioTheme.colors.FocusRing,
                        RoundedCornerShape(corner)
                    ) else Modifier
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { state ->
                    // 与分类 chip 同理：焦点可能落在外层可聚焦节点，isFocused 会漏报。
                    val nowFocused = state.hasFocus
                    if (nowFocused != focused) {
                        focused = nowFocused
                        if (nowFocused) onFocus()
                    }
                }
                .focusable()
                // 外层 focusable + 内层 clickable 的组合会吞掉 TV 的 DPAD_CENTER，
                // 必须显式处理 OK/ENTER，否则卡片无法进入原详情页。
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
            val poster = media.posterUrl ?: media.vodPic
            if (!poster.isNullOrBlank()) {
                // coil3 走显式 imageLoader（解析 @Referer/@User-Agent），订阅源图片才不会 418。
                AsyncImage(
                    model = poster,
                    contentDescription = media.title,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(media.title.take(2), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.headlineMedium)
                }
            }
            // 图片底部叠「更新至XX集 · 评分」透明阴影信息（有则显示）。
            CardBottomInfo(
                remark = media.subscriptionRemark,
                rating = media.doubanRating,
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }
        Text(
            text = media.title,
            color = if (highlight) NuvioTheme.palette.secondary else NuvioTheme.colors.TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(cardWidth).padding(top = 6.dp)
        )
    }
}

@Composable
private fun VodGridSkeleton() {
    val cardTokens = NuvioTheme.components.posterCard
    LazyVerticalGrid(
        columns = GridCells.Adaptive(cardTokens.width + 14.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(20) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(cardTokens.width)
                        .height(cardTokens.height)
                        .clip(RoundedCornerShape(cardTokens.cornerRadius))
                        .background(NuvioTheme.colors.Surface)
                )
                // 标题占位：与真实卡片标题（top=6dp + 单行 labelMedium）等高，
                // 切分类时骨架↔真实卡片高度一致，不再因高度突变造成整屏跳动。
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .width(cardTokens.width)
                        .height(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(NuvioTheme.colors.Surface)
                )
            }
        }
    }
}

@Composable
private fun VodEmptyState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(NuvioStrings.get(R.string.vod_no_content), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun VodErrorState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

