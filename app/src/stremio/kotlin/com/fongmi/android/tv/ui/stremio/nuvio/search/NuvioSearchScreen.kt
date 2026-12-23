@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.fongmi.android.tv.ui.stremio.nuvio.search

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioSearchRepository
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberAppNavItems
import com.fongmi.android.tv.ui.stremio.nuvio.components.ModernSidebar
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberSidebarLeftEdgeExpander
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Nuvio 风格搜索输入页。
 * 功能、布局、交互与原 SearchActivity 一致：语音 + 搜索框 + 7 列键盘（英文/注音切换）
 * + 搜索历史 + 热词/联想词，配色改为 Nuvio token，左侧复用公共侧栏。
 */
@Composable
fun NuvioSearchScreen(
    repository: NuvioSearchRepository,
    initialKeyword: String = "",
    onSearch: (String) -> Unit,
    onShowSiteDialog: () -> Unit,
    onRemote: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    NuvioTheme() {
        NuvioSearchContent(
            repository = repository,
            initialKeyword = initialKeyword,
            onSearch = onSearch,
            onShowSiteDialog = onShowSiteDialog,
            onRemote = onRemote,
            onNavigate = onNavigate,
            onBack = onBack
        )
    }
}

private val EN_LETTERS = ('A'..'Z').map { it.toString() } + ('0'..'9').map { it.toString() }
private val ZHUYIN_LETTERS = listOf(
    "ㄅ", "ㄆ", "ㄇ", "ㄈ", "ㄉ", "ㄊ", "ㄋ", "ㄌ", "ㄍ", "ㄎ", "ㄏ", "ㄐ", "ㄑ", "ㄒ", "ㄓ", "ㄔ", "ㄕ", "ㄖ", "ㄗ", "ㄘ", "ㄙ",
    "ㄧ", "ㄨ", "ㄩ", "ㄚ", "ㄛ", "ㄜ", "ㄝ", "ㄞ", "ㄟ", "ㄠ", "ㄡ", "ㄢ", "ㄣ", "ㄤ", "ㄥ", "ㄦ"
) + ('0'..'9').map { it.toString() }

private const val ICON_REMOTE = 0
private const val ICON_LEFT = 1
private const val ICON_RIGHT = 2
private const val ICON_BACK = 3
private const val ICON_SEARCH = 4
private const val ICON_KEYBOARD = 5
private const val ICON_SITE = 6
private const val KEYBOARD_COLUMNS = 7

/** 词条在屏幕上的位置，用来判断「首行/末行/行首/行尾」，对齐原 SearchActivity 的焦点规则。 */
private data class WordBounds(val x: Int, val y: Int)

private class WordFlowState {
    private val requesters = HashMap<String, FocusRequester>()
    private val bounds = HashMap<String, WordBounds>()

    fun requesterFor(word: String): FocusRequester = requesters.getOrPut(word) { FocusRequester() }

    fun updateBounds(word: String, value: WordBounds) {
        bounds[word] = value
    }

    /** 词条列表变化后丢掉旧词条坐标，避免上下移动误判行。 */
    fun retain(words: List<String>) {
        val set = words.toSet()
        requesters.keys.removeAll { it !in set }
        bounds.keys.removeAll { it !in set }
    }

    private fun rowOf(word: String): List<Map.Entry<String, WordBounds>> {
        val current = bounds[word] ?: return emptyList()
        return bounds.entries.filter { abs(it.value.y - current.y) <= 4 }
    }

    fun isFirstRow(word: String): Boolean {
        val current = bounds[word] ?: return true
        return bounds.values.none { it.y < current.y - 4 }
    }

    fun isLastRow(word: String): Boolean {
        val current = bounds[word] ?: return true
        return bounds.values.none { it.y > current.y + 4 }
    }

    fun isFirstInRow(word: String): Boolean {
        val current = bounds[word] ?: return true
        return rowOf(word).none { it.value.x < current.x - 4 }
    }

    fun isLastInRow(word: String): Boolean {
        val current = bounds[word] ?: return true
        return rowOf(word).none { it.value.x > current.x + 4 }
    }

    fun firstWord(): String? = bounds.entries
        .sortedWith(compareBy({ it.value.y }, { it.value.x }))
        .firstOrNull()?.key

    /** 从另一区块上移时，落在末行里横向最近的词条（与原 findNearestInLastRow 一致）。 */
    fun nearestInLastRow(targetX: Int): String? {
        val lastY = bounds.values.maxOfOrNull { it.y } ?: return null
        return bounds.entries
            .filter { abs(it.value.y - lastY) <= 4 }
            .minByOrNull { abs(it.value.x - targetX) }?.key
    }

    fun xOf(word: String): Int = bounds[word]?.x ?: 0
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NuvioSearchContent(
    repository: NuvioSearchRepository,
    initialKeyword: String,
    onSearch: (String) -> Unit,
    onShowSiteDialog: () -> Unit,
    onRemote: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var sidebarExpanded by remember { mutableStateOf(false) }
    // 焦点在最左侧内容时，连续按两次左键展开侧栏（第一次提示）。
    val sidebarLeftEdge = rememberSidebarLeftEdgeExpander { sidebarExpanded = true }
    val contentInset = NuvioTheme.components.sidebar.legacyCollapsedWidth

    var field by remember {
        mutableStateOf(TextFieldValue(initialKeyword, TextRange(initialKeyword.length)))
    }
    var zhuyin by remember { mutableStateOf(repository.isZhuyin()) }
    val letters = if (zhuyin) ZHUYIN_LETTERS else EN_LETTERS

    val history = remember { mutableStateListOf<String>() }
    val suggestionWords = remember { mutableStateListOf<String>() }
    LaunchedEffect(Unit) { history.addAll(repository.getHistory()) }

    // 词条随输入变化：空取热词、非空取联想词（与原 SearchActivity.getWord 一致）。
    LaunchedEffect(field.text) {
        val words = repository.getWords(field.text)
        suggestionWords.clear()
        suggestionWords.addAll(words)
    }

    // 焦点锚点
    val micFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val keyboardFocusRequesters = remember { mutableStateMapOf<Int, FocusRequester>() }
    val historyState = remember { WordFlowState() }
    val suggestionState = remember { WordFlowState() }
    val keyboardState = rememberLazyGridState()
    val wordScroll = rememberScrollState()

    fun focusWithFrames(request: () -> Unit) {
        scope.launch {
            repeat(2) { withFrameNanos { } }
            runCatching(request)
        }
    }

    fun focusSearchBox() = focusWithFrames { searchFocus.requestFocus() }

    fun focusKeyboard(index: Int) = focusWithFrames {
        keyboardFocusRequesters[index]?.requestFocus()
    }

    fun focusWord(state: WordFlowState, word: String) = focusWithFrames {
        state.requesterFor(word).requestFocus()
    }

    // 语音识别结果回填到搜索框，并把焦点交还搜索框。
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val texts = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!texts.isNullOrEmpty()) {
                val text = texts[0]
                field = TextFieldValue(text, TextRange(text.length))
            }
        }
        focusSearchBox()
    }

    fun insertText(text: String) {
        val start = field.selection.start
        val end = field.selection.end
        val next = field.text.substring(0, start) + text + field.text.substring(end)
        field = TextFieldValue(next, TextRange(start + text.length))
    }

    fun backspace() {
        val start = field.selection.start
        val end = field.selection.end
        if (start == end && start <= 0) return
        val from = if (start == end) start - 1 else start
        val next = field.text.substring(0, from) + field.text.substring(end)
        field = TextFieldValue(next, TextRange(from))
    }

    fun clearText() {
        field = TextFieldValue("")
    }

    fun moveCursor(delta: Int) {
        val pos = (field.selection.start + delta).coerceIn(0, field.text.length)
        field = field.copy(selection = TextRange(pos))
    }

    fun submitSearch() {
        val keyword = field.text.trim()
        if (keyword.isEmpty()) return
        repository.saveHistory(keyword)
        onSearch(keyword)
    }

    // 搜索框右键：光标没到末尾时移动光标；到末尾时进入历史/热词（与原 handleKeywordKey 一致）。
    fun searchBoxRight(): Boolean {
        if (field.selection.end < field.text.length) {
            field = field.copy(selection = TextRange(field.selection.end + 1))
            return true
        }
        val target = history.firstOrNull()?.let { historyState.requesterFor(it) }
            ?: suggestionWords.firstOrNull()?.let { suggestionState.requesterFor(it) }
        focusWithFrames { target?.requestFocus() }
        return true
    }

    BackHandler {
        if (sidebarExpanded) sidebarExpanded = false else onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = contentInset)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                // 左：语音 + 搜索框 + 键盘
                Column(modifier = Modifier.width(430.dp).fillMaxHeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MicButton(
                            focusRequester = micFocus,
                            onStart = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                    )
                                }
                                runCatching { speechLauncher.launch(intent) }
                            },
                            onDown = { focusKeyboard(0) },
                            onExpandSidebar = { sidebarLeftEdge.onLeftEdge() }
                        )
                        Spacer(Modifier.width(12.dp))
                        SearchBox(
                            value = field,
                            modifier = Modifier.weight(1f),
                            focusRequester = searchFocus,
                            onConfirm = { submitSearch() },
                            onRight = { searchBoxRight() },
                            onLeft = {
                                if (field.selection.start > 0) {
                                    moveCursor(-1)
                                    true
                                } else false
                            },
                            onDown = { focusKeyboard(0) }
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    SearchKeyboard(
                        letters = letters,
                        state = keyboardState,
                        focusRequesters = keyboardFocusRequesters,
                        onText = { insertText(it) },
                        onToggleZhuyin = {
                            zhuyin = !zhuyin
                            repository.setZhuyin(zhuyin)
                        },
                        onBackspace = { backspace() },
                        onClear = { clearText() },
                        onMoveLeft = { moveCursor(-1) },
                        onMoveRight = { moveCursor(1) },
                        onSearch = { submitSearch() },
                        onSite = onShowSiteDialog,
                        onRemote = onRemote,
                        onUpFromFirstRow = { focusSearchBox() },
                        onExpandSidebar = { sidebarLeftEdge.onLeftEdge() }
                    )
                }

                // 右：搜索历史 + 热词/联想词
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(wordScroll)
                ) {
                    if (history.isNotEmpty()) {
                        WordSection(
                            title = NuvioStrings.get(R.string.search_history),
                            words = history,
                            state = historyState,
                            onClick = {
                                field = TextFieldValue(it, TextRange(it.length))
                                submitSearch()
                            },
                            onUp = { /* 首行上移留在自身 */ },
                            onDown = {
                                suggestionState.firstWord()?.let { focusWord(suggestionState, it) }
                            }
                        )
                        Spacer(Modifier.height(22.dp))
                    }
                    WordSection(
                        title = if (field.text.trim().isEmpty()) NuvioStrings.get(R.string.search_hot) else NuvioStrings.get(R.string.search_suggest),
                        words = suggestionWords,
                        state = suggestionState,
                        onClick = {
                            field = TextFieldValue(it, TextRange(it.length))
                            submitSearch()
                        },
                        onUp = { word ->
                            val target = historyState.nearestInLastRow(suggestionState.xOf(word))
                            if (target != null) {
                                scope.launch { wordScroll.animateScrollTo(0) }
                                focusWord(historyState, target)
                            }
                        },
                        onDown = { /* 末行下移留在自身 */ }
                    )
                }
            }
        }

        ModernSidebar(
            items = rememberAppNavItems(),
            selectedRoute = "搜索",
            isExpanded = sidebarExpanded,
            onExpandedChange = { sidebarExpanded = it },
            contentFocusRequester = searchFocus,
            onNavigate = onNavigate,
            enableBackToExpand = false,
            onFocusContent = { focusSearchBox() }
        )
    }
}

@Composable
private fun MicButton(
    focusRequester: FocusRequester,
    onStart: () -> Unit,
    onDown: () -> Unit,
    onExpandSidebar: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, tween(150))
    Box(
        modifier = Modifier
            .size(44.dp)
            .scale(scale)
            .clip(RoundedCornerShape(22.dp))
            .background(if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.28f) else NuvioTheme.colors.Surface)
            .then(
                if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(22.dp))
                else Modifier
            )
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> { onStart(); true }
                    Key.DirectionDown -> { onDown(); true }
                    Key.DirectionLeft -> { onExpandSidebar(); true }
                    else -> false
                }
            }
            .focusable()
            .clickable(onClick = onStart)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_search_mic),
            contentDescription = NuvioStrings.get(R.string.search_voice),
            colorFilter = ColorFilter.tint(if (focused) Color.White else NuvioTheme.colors.TextSecondary),
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun SearchBox(
    value: TextFieldValue,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester,
    onConfirm: () -> Unit,
    onRight: () -> Boolean,
    onLeft: () -> Boolean,
    onDown: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var cursorX by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    // 搜索框用 focusable Box 显示文字而非真 EditText：TV 遥控器 OK(DPAD_CENTER) 会被
    // EditText 吞掉不产生 KeyEvent；原 TV 搜索也是靠自定义键盘输入，不需系统输入框。
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NuvioTheme.colors.Surface)
            .then(
                if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(12.dp))
                else Modifier
            )
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> { onConfirm(); true }
                    Key.DirectionRight -> onRight()
                    Key.DirectionLeft -> onLeft()
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            }
            .focusable()
            .clickable(onClick = onConfirm)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.text.isEmpty()) {
            Text(NuvioStrings.get(R.string.search_input_hint), color = NuvioTheme.colors.TextTertiary, fontSize = 22.sp)
        } else {
            Box(contentAlignment = Alignment.CenterStart) {
                Text(
                    text = value.text,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout ->
                        val offset = value.selection.start.coerceIn(0, value.text.length)
                        cursorX = layout.getHorizontalPosition(offset, true)
                    }
                )
                Box(
                    modifier = Modifier
                        .offset(x = with(density) { cursorX.toDp() })
                        .width(2.dp)
                        .height(22.dp)
                        .background(if (focused) NuvioTheme.colors.FocusRing else Color.Transparent)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordSection(
    title: String,
    words: List<String>,
    state: WordFlowState,
    onClick: (String) -> Unit,
    onUp: (String) -> Unit,
    onDown: (String) -> Unit
) {
    state.retain(words)
    Text(title, color = NuvioTheme.colors.TextSecondary, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(12.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        words.forEach { word ->
            WordChip(
                text = word,
                state = state,
                onClick = { onClick(word) },
                onUp = { onUp(word) },
                onDown = { onDown(word) }
            )
        }
    }
}

@Composable
private fun WordChip(
    text: String,
    state: WordFlowState,
    onClick: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(120))
    Text(
        text = text,
        color = if (focused) Color.White else NuvioTheme.colors.TextSecondary,
        fontSize = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.28f)
                else NuvioTheme.colors.Surface
            )
            .then(
                if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(18.dp))
                else Modifier
            )
            .focusRequester(state.requesterFor(text))
            .onFocusChanged { focused = it.isFocused }
            .onGloballyPositioned { coords ->
                val position = coords.positionInWindow()
                state.updateBounds(text, WordBounds(position.x.roundToInt(), position.y.roundToInt()))
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> { onClick(); true }
                    // 只在首/末行拦截，中间行交给 Compose 默认上下移动（与原版一致）。
                    Key.DirectionUp -> if (state.isFirstRow(text)) { onUp(); true } else false
                    Key.DirectionDown -> if (state.isLastRow(text)) { onDown(); true } else false
                    Key.DirectionRight -> state.isLastInRow(text)
                    else -> false
                }
            }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun SearchKeyboard(
    letters: List<String>,
    state: LazyGridState,
    focusRequesters: MutableMap<Int, FocusRequester>,
    onText: (String) -> Unit,
    onToggleZhuyin: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onSearch: () -> Unit,
    onSite: () -> Unit,
    onRemote: () -> Unit,
    onUpFromFirstRow: () -> Unit,
    onExpandSidebar: () -> Unit
) {
    val iconList = listOf(ICON_REMOTE, ICON_LEFT, ICON_RIGHT, ICON_BACK, ICON_SEARCH, ICON_KEYBOARD, ICON_SITE)
    val total = iconList.size + letters.size
    val lastRowStart = ((total - 1) / KEYBOARD_COLUMNS) * KEYBOARD_COLUMNS
    LazyVerticalGrid(
        columns = GridCells.Fixed(KEYBOARD_COLUMNS),
        state = state,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(2.dp)
    ) {
        items(total) { index ->
            val requester = focusRequesters.getOrPut(index) { FocusRequester() }
            val firstColumn = index % KEYBOARD_COLUMNS == 0
            val lastRow = index >= lastRowStart
            if (index < iconList.size) {
                KeyboardIconKey(
                    icon = iconList[index],
                    focusRequester = requester,
                    isFirstRow = true,
                    isFirstColumn = firstColumn,
                    isLastRow = lastRow,
                    onClick = {
                        when (iconList[index]) {
                            ICON_REMOTE -> onRemote()
                            ICON_LEFT -> onMoveLeft()
                            ICON_RIGHT -> onMoveRight()
                            ICON_BACK -> onBackspace()
                            ICON_SEARCH -> onSearch()
                            ICON_KEYBOARD -> onToggleZhuyin()
                            ICON_SITE -> onSite()
                        }
                    },
                    onLongClick = { if (iconList[index] == ICON_BACK) onClear() },
                    onUp = onUpFromFirstRow,
                    onExpandSidebar = onExpandSidebar
                )
            } else {
                KeyboardTextKey(
                    text = letters[index - iconList.size],
                    focusRequester = requester,
                    isFirstRow = false,
                    isFirstColumn = firstColumn,
                    isLastRow = lastRow,
                    onClick = { onText(letters[index - iconList.size]) },
                    onUp = onUpFromFirstRow,
                    onExpandSidebar = onExpandSidebar
                )
            }
        }
    }
}

@Composable
private fun KeyboardIconKey(
    icon: Int,
    focusRequester: FocusRequester,
    isFirstRow: Boolean,
    isFirstColumn: Boolean,
    isLastRow: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUp: () -> Unit,
    onExpandSidebar: () -> Unit
) {
    val resId = when (icon) {
        ICON_REMOTE -> R.drawable.ic_keyboard_remote
        ICON_LEFT -> R.drawable.ic_keyboard_left
        ICON_RIGHT -> R.drawable.ic_keyboard_right
        ICON_BACK -> R.drawable.ic_keyboard_back
        ICON_SEARCH -> R.drawable.ic_keyboard_search
        ICON_KEYBOARD -> R.drawable.ic_keyboard
        else -> R.drawable.ic_setting_home
    }
    KeyBox(
        focusRequester = focusRequester,
        isFirstRow = isFirstRow,
        isFirstColumn = isFirstColumn,
        isLastRow = isLastRow,
        onClick = onClick,
        onLongClick = onLongClick,
        onUp = onUp,
        onExpandSidebar = onExpandSidebar
    ) {
        Image(
            painter = painterResource(resId),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun KeyboardTextKey(
    text: String,
    focusRequester: FocusRequester,
    isFirstRow: Boolean,
    isFirstColumn: Boolean,
    isLastRow: Boolean,
    onClick: () -> Unit,
    onUp: () -> Unit,
    onExpandSidebar: () -> Unit
) {
    KeyBox(
        focusRequester = focusRequester,
        isFirstRow = isFirstRow,
        isFirstColumn = isFirstColumn,
        isLastRow = isLastRow,
        onClick = onClick,
        onLongClick = {},
        onUp = onUp,
        onExpandSidebar = onExpandSidebar
    ) {
        Text(text, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
private fun KeyBox(
    focusRequester: FocusRequester,
    isFirstRow: Boolean,
    isFirstColumn: Boolean,
    isLastRow: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUp: () -> Unit,
    onExpandSidebar: () -> Unit,
    content: @Composable () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(120))
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 46.dp)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (focused) NuvioTheme.palette.secondary.copy(alpha = 0.28f)
                else NuvioTheme.colors.Surface
            )
            .then(
                if (focused) Modifier.border(NuvioTheme.strokes.focus, NuvioTheme.colors.FocusRing, RoundedCornerShape(10.dp))
                else Modifier
            )
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> { onClick(); true }
                    Key.DirectionUp -> if (isFirstRow) { onUp(); true } else false
                    Key.DirectionDown -> isLastRow
                    // 第一列再往左无处可走，展开侧栏；其余列交给默认焦点搜索。
                    Key.DirectionLeft -> if (isFirstColumn) { onExpandSidebar(); true } else false
                    else -> false
                }
            }
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
