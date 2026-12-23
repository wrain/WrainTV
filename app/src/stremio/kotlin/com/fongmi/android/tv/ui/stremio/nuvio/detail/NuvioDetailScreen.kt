package com.fongmi.android.tv.ui.stremio.nuvio.detail

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.components.FrostedFallbackBackdrop
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroMetaFields
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroMetaRow
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 截断焦点自动滚动的节点。
 *
 * Compose 焦点系统在控件获焦时会沿父链发起 bringIntoView，最终让外层 verticalScroll 滚动。
 * 顶排按钮（播放/收藏）同处首屏、始终可见，左右切换时根本不需要滚动；若不截断，
 * 焦点系统的 bringIntoView 会把按钮滚到视口边缘，表现为「跳顶」，并与手动回顶打架。
 * 空实现即「消费」请求、不向父传播，从源头杜绝焦点自动滚动。下方选集/Tab 不挂此节点，
 * 保持默认的 bringIntoView（下移焦点时正常滚动到内容）。
 */
private class NoFocusScrollNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(
        childCoordinates: LayoutCoordinates,
        boundsProvider: () -> Rect?
    ) {
        // 空实现：不调用父节点，截断 bringIntoView 传播链。
    }
}

private object NoFocusScrollElement : ModifierNodeElement<NoFocusScrollNode>() {
    override fun create(): NoFocusScrollNode = NoFocusScrollNode()
    override fun update(node: NoFocusScrollNode) {}
    override fun InspectorInfo.inspectableProperties() {
        name = "noFocusScroll"
    }
    override fun hashCode(): Int = System.identityHashCode(this)
    override fun equals(other: Any?): Boolean = other === this
}

private val Modifier.noFocusScroll: Modifier get() = this.then(NoFocusScrollElement)

/**
 * 遥控器 OK 键拦截（对齐首页 LightweightCard 的做法）。
 *
 * 详情页继承 PlaybackActivity（原版播放页骨架），与纯 Nuvio 页不同：标准 Compose
 * .clickable() 依赖焦点系统把 DPAD_CENTER/ENTER 转成点击，在这套 Activity 下按键
 * 被上层消费、到不了 clickable，表现为「焦点在卡片上、按 OK 失焦且无反应」。
 * 这里显式在 ACTION_UP 拦下 OK 键并调用 onClick，且 return true 消费事件，
 * 杜绝按键冒泡引起失焦。触摸点击仍由标准 .clickable() 处理，两者并存互不干扰。
 */
private val SELECT_KEY_CODES = intArrayOf(
    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
    AndroidKeyEvent.KEYCODE_ENTER,
    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
)

private fun Modifier.okKeyClick(onClick: () -> Unit): Modifier = this.onKeyEvent { event ->
    val native = event.nativeKeyEvent
    if (native.keyCode !in SELECT_KEY_CODES) {
        false
    } else {
        if (native.action == AndroidKeyEvent.ACTION_UP && native.repeatCount == 0) onClick()
        true
    }
}

/**
 * Nuvio 风格详情页（布局优先实现，严格对齐 Nuvio 原版视觉）。
 *
 * 分区自上而下：
 * 1. 全屏 backdrop + 顶部/底部渐变遮罩；
 * 2. Hero：logo（失败回退文字标题）+ 第二排元信息行（复用首页 HeroMetaRow）；
 * 3. 操作按钮：白色胶囊「播放」、收藏、评分（defaults 焦点白底黑字，聚焦圆环）；
 * 4. 简介（超过 3 行可展开）；
 * 5. 分集行（线路 tab + 分集卡片，Nuvio 横滑焦点）；
 * 6. 演员行 + 评分区。
 *
 * 数据与播放由外层 Activity 提供，页面本身只做纯 UI 呈现与焦点导航。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioDetailScreen(
    data: NuvioDetailData,
    inLibrary: Boolean,
    siteName: String = "",
    /** 播放器是否已盖住详情。播放态禁用两段式返回，交给 Activity 收起播放器回详情。 */
    playerShown: Boolean = false,
    /** 正在查找线路/换源（状态栏在转、还没出画面）。此时也禁用两段式返回，
     *  让返回键冒泡到 Activity.onBackInvoked() → abortSearch() 中止搜索，不退出页面。 */
    searching: Boolean = false,
    currentPlayId: String? = null,
    /** 历史播放集的集名（vodRemarks），用于跨线路 seamless 定位对应集。 */
    currentPlayName: String? = null,
    /** controller 回传的真正选中线路名，驱动线路 Tab 高亮（避免停在第一个）。 */
    selectedFlagName: String? = null,
    /** 该片是否存在未看完的播放进度，播放按钮显示「继续播放」。 */
    hasPlaybackProgress: Boolean = false,
    /** 当前集的观看进度（0..1），仅当前集卡片底部进度条使用；无进度为 0f。 */
    playbackProgress: Float = 0f,
    onPlay: (playId: String?) -> Unit,
    onToggleLibrary: () -> Unit,
    onBack: () -> Unit,
    /** 返回键即时分发：先问 Activity 播放/查找三态（读普通字段，零重组延迟），
     *  返回 true 表示已被消费（中止查找/收起播放器），Compose 不再做两段式返回。 */
    onBackDispatch: () -> Boolean = { false },
    onEpisodeClick: (DetailEpisode) -> Unit = { onPlay(it.playId) },
    /** 点线路：转发给原版 controller.selectFlag，行为与原版播放页一致。 */
    onFlagClick: (DetailFlag) -> Unit = {}
) {
    NuvioTheme() {
        val playFocus = remember { FocusRequester() }
        val scrollState = rememberScrollState()
        val scope = rememberCoroutineScope()
        // 焦点滚动策略（本轮根治）：顶排按钮挂 noFocusScroll，获焦时焦点系统不会自动滚动，
        // 因此左右切换按钮完全无滚动、不跳顶；只有下方内容区（选集/演员）依赖默认 bringIntoView
        // 正常滚动。回顶（焦点从下方重新回到 Hero）用瞬时 scrollTo(0)，不再用 animateScrollTo，
        // 避免动画与焦点系统竞争——这是前几轮「跳顶/初始位置错/返回要按两次」的真正根因。
        var heroHadFocus by remember { mutableStateOf(false) }
        // 播放按钮自身是否获焦：顶排按钮挂了 noFocusScroll（获焦不自动滚），上移到播放按钮
        // 必须手动置顶；且返回时焦点在播放按钮=用户已回初始态，应一次返回就退出详情。
        var playBtnFocused by remember { mutableStateOf(false) }
        // 起播前只让触发播放的按钮（播放按钮 / 被点的集卡）主动失焦；其它按钮焦点原样保留，
        // 查找期间方向键仍可自由导航。第一下返回由 Activity.dispatchKeyEvent 在焦点系统之前
        // 直接分发，不再依赖"锁焦到吞噬层"那套绕法。中止 / 收起后焦点归还触发源。
        var lastPlaySource by remember { mutableStateOf<FocusRequester?>(null) }
        val parkAndPlay: (FocusRequester?, () -> Unit) -> Unit = { source, play ->
            lastPlaySource = source
            runCatching { source?.freeFocus() }
            play()
        }
        val returnToTop: () -> Unit = { scope.launch { scrollState.scrollTo(0) } }
        val onHeroFocusChanged: (Boolean) -> Unit = { focused ->
            // 冻结焦点回顶：播放态（播放器盖住详情）或查找/换源中（内容重建、原焦点项消失，
            // 焦点系统回退到 Hero）都不得 scrollTo(0)，否则用户滚动位置被冲掉、页面跳动。
            // 只有稳定详情页（非播放、非查找）里焦点从下方回到 Hero 才回顶。
            if (!playerShown && !searching && focused && !heroHadFocus) returnToTop()
            heroHadFocus = focused
        }
        // 播放按钮（顶排操作区）自身焦点变化：获焦即置顶，并同步 hero 焦点标记。
        // 这样遥控器上移到播放按钮时页面回到顶部，返回判定也走"已回初始态"分支，一次退出。
        val onPlayFocusChanged: (Boolean) -> Unit = { focused ->
            playBtnFocused = focused
            if (focused && !playerShown && !searching) {
                returnToTop()
                heroHadFocus = true
            }
            Log.i("NuvioDetailScreen", "播放按钮焦点 focused=$focused heroHadFocus=$heroHadFocus scroll=${scrollState.value}")
        }
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { playFocus.requestFocus() }
            // 初始进入强制瞬时复位一次，保证默认位置（Hero 贴底）准确。
            scrollState.scrollTo(0)
            heroHadFocus = true
        }
        // 中止查找 / 收起播放器回到稳定详情态后，把焦点还给触发播放的那颗按钮。
        // 用 lastPlaySource 是否为空驱动：点播放时置位，归还后置空。
        // 延迟确认：点播放当帧 searching 尚未重组到位，不能立刻归还；等状态稳定再还。
        LaunchedEffect(searching, playerShown) {
            if (lastPlaySource != null && !searching && !playerShown) {
                delay(260)
                if (!searching && !playerShown) {
                    runCatching { lastPlaySource?.requestFocus() }
                    Log.i("NuvioDetailScreen", "焦点归还 toSource=${lastPlaySource != null}")
                    lastPlaySource = null
                }
            }
        }
        // 始终 enabled：第一下返回先问 Activity 即时状态，命中播放/查找三态就地消费，
        // 不再依赖 searching 经过 flow→重组才翻转（那是"第一下没反应"的竞态根因）。
        BackHandler(enabled = true) {
            Log.i("NuvioDetailScreen", "BackHandler 触发 playerShown=$playerShown searching=$searching scroll=${scrollState.value} heroHadFocus=$heroHadFocus")
            if (onBackDispatch()) return@BackHandler
            // 走到这里说明是详情稳定态：两段式返回。
            // 页面已滚离顶部、或焦点不在 Hero 操作区（播放/收藏/切源）时，
            // 先把焦点交还播放按钮并瞬时回初始位置；只有已处于初始状态时才真正返回上一页。
            val atTop = scrollState.value <= 4
            // 焦点在播放按钮（playBtnFocused）= 用户已上移回初始操作区，一次返回直接退出；
            // 否则保留两段式：滚离顶部时先把焦点交还播放按钮并回顶，第二下才退出。
            if ((atTop && heroHadFocus) || playBtnFocused) {
                onBack()
            } else {
                runCatching { playFocus.requestFocus() }
                scope.launch { scrollState.scrollTo(0) }
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            // 1. 背景层：随下划深度渐暗（Nuvio 的滚动背景收敛方式）
            DetailBackdrop(media = data.media)
            val scrollDim = (scrollState.value.toFloat() / 700f).coerceIn(0f, 1f) * 0.34f
            if (scrollDim > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrollDim))
                )
            }
            // 顶部保留透明占位条：站源已移回操作区收藏按钮右侧，返回键由 BackHandler 隐式处理。
            DetailTopBar()

            // 主体：可纵向滚动。Hero 区占首屏大部分高度且内容贴底（对齐 Nuvio 的
            // HeroSection 固定高度 + Arrangement.Bottom），刚进详情页信息不会顶到屏幕顶部。
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(start = 56.dp, end = 56.dp, top = 24.dp, bottom = 40.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(460.dp)
                        // 聚合监听 Hero 子树焦点：仅焦点从下方内容区回来时回顶，左右切换不触发。
                        .onFocusChanged { onHeroFocusChanged(it.hasFocus) },
                    verticalArrangement = Arrangement.Bottom
                ) {
                    // 2. Hero
                    DetailHero(data = data)

                    Spacer(Modifier.height(20.dp))

                    // 3. 操作按钮
                    DetailActions(
                        data = data,
                        inLibrary = inLibrary,
                        siteName = siteName,
                        hasPlaybackProgress = hasPlaybackProgress,
                        playFocus = playFocus,
                        // 播放按钮用 controller 已恢复的历史集（currentPlayId），不再写死第1集。
                        // 重进详情时 controller 已 restoreDetail 到上次集，currentPlayIdFlow 已置为该集 url。
                        // parkAndPlay：起播前只让本按钮失焦，其它按钮焦点保留；中止后归还到本按钮。
                        onPlay = { parkAndPlay(playFocus) { onPlay(currentPlayId) } },
                        onFocusChanged = onPlayFocusChanged,
                        onToggleLibrary = onToggleLibrary
                    )

                    // 4. 元信息标签行（置于播放按钮下方）
                    Spacer(Modifier.height(14.dp))
                    DetailMetaRow(data = data)
                }

                Spacer(Modifier.height(18.dp))

                // 5. 简介（纯展示，不参与焦点）
                DetailSynopsis(description = data.description)

                // 5. 分集与线路：只展示订阅源真实数据，无数据显示空态（不再用模拟分集冒充）
                Spacer(Modifier.height(22.dp))
                DetailEpisodes(
                    flags = data.flags,
                    currentPlayId = currentPlayId,
                    currentPlayName = currentPlayName,
                    selectedFlagName = selectedFlagName,
                    loading = data.isLoading,
                    searching = searching,
                    playbackProgress = playbackProgress,
                    // parkAndPlay：点某集起播前只让这颗集失焦并记住它的 requester，
                    // 其它集/线路 tab 焦点保留；中止后归还焦点到这颗集（而不是播放按钮）。
                    onClick = { ep, fr -> parkAndPlay(fr) { onEpisodeClick(ep) } },
                    onFlagClick = onFlagClick
                )

                // 6. 演员（导演/编剧作为 leading 排最前）；地区/年份/评分统一在 Hero 元信息行展示
                if (data.cast.isNotEmpty()) {
                    Spacer(Modifier.height(22.dp))
                    DetailCastAndRating(cast = data.cast)
                }

                Spacer(Modifier.height(12.dp))
            }

        }
    }
}

/** 背景：backdrop（优先）→ poster，带顶部与底部渐变遮罩，模拟 Nuvio 的暗角过渡。 */
@Composable
private fun DetailBackdrop(media: com.fongmi.android.tv.ui.stremio.UnifiedMedia) {
    // 无大海报时，用竖版海报做磨砂铺底 + 右侧居中的清晰海报卡片（见 FrostedFallbackBackdrop）。
    val hasBackdrop = !media.backdropUrl.isNullOrBlank()
    val posterUrl = media.posterUrl ?: media.vodPic
    val imageUrl = media.backdropUrl ?: posterUrl
    val showFrosted = !hasBackdrop && !posterUrl.isNullOrBlank()
    Box(modifier = Modifier.fillMaxSize()) {
        if (showFrosted) {
            FrostedFallbackBackdrop(
                posterUrl = posterUrl!!,
                contentDescription = media.title
            )
        } else if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                imageLoader = StremioImageLoader.get(LocalContext.current),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.BackgroundElevated))
        }
        // 底部深色渐变，让文字可读（Nuvio fadeBelowHero 的等效实现）
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xB3000000),
                        Color(0x00000000),
                        Color(0x33000000),
                        Color(0xB3000000),
                        Color(0xE0000000)
                    ),
                    startY = 0f,
                    endY = Float.POSITIVE_INFINITY
                )
            )
        )
        // 左侧渐变，强化 Hero 文字对比
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colors = listOf(Color(0x99000000), Color(0x00000000))
                )
            )
        )
    }
}

/** 顶部左上角当前站源（替代原返回文字）；收藏状态已由操作区收藏按钮体现，不再重复提示。 */
@Composable
private fun DetailTopBar() {
    // 顶部占位：站源胶囊已移回操作区（收藏右侧），这里保留高度让 Hero 起点不变。
    Spacer(Modifier.fillMaxWidth().padding(top = 24.dp))
}

/** Hero：logo 优先，失败回退文字标题。元信息标签行见 [DetailMetaRow]，置于播放按钮下方。 */
@Composable
private fun DetailHero(data: NuvioDetailData) {
    val media = data.media
    var logoFailed by remember(media.logoUrl) { mutableStateOf(false) }
    val showLogo = !media.logoUrl.isNullOrBlank() && !logoFailed

    Column(modifier = Modifier.fillMaxWidth(0.62f)) {
        if (showLogo) {
            AsyncImage(
                model = media.logoUrl,
                imageLoader = StremioImageLoader.get(LocalContext.current),
                contentDescription = media.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier
                    .height(96.dp)
                    .fillMaxWidth(0.7f)
            )
        } else {
            Text(
                text = media.title,
                color = Color.White,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 元信息标签行（类型 · 地区 · 年份 · 评分等），复用首页同款 HeroMetaRow，位于播放按钮下方。 */
@Composable
private fun DetailMetaRow(data: NuvioDetailData) {
    val media = data.media
    val sourceGenres = media.genreText
        .split("，", ",", "/", "、")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val primaryLabel = media.mediaLabel.takeIf { it.isNotBlank() && it != "订阅推荐" }
    val displayGenres = (listOfNotNull(primaryLabel) + sourceGenres).distinctBy { it.lowercase() }
    val typeName = data.typeName.takeIf { it.isNotBlank() }

    // 地区并入首行（类型 · 地区），避免重复；缺值自动跳过。
    val contentTypeText = listOfNotNull(
        typeName ?: displayGenres.firstOrNull(),
        data.area.takeIf { it.isNotBlank() }
    ).joinToString(" · ").ifBlank { null }

    val fields = HeroMetaFields(
        contentTypeText = contentTypeText,
        genres = displayGenres,
        runtimeText = media.runtimeText.takeIf { it.isNotBlank() },
        yearText = data.year.takeIf { it.isNotBlank() },
        doubanText = media.doubanRatingText.takeIf { it.isNotBlank() },
        imdbText = media.ratingText.takeIf { it.isNotBlank() },
        ageRatingText = media.ageRating,
        statusText = null,
        languageText = null,
        secondaryHighlightText = null,
        mdbListRatings = null,
        isSeries = data.isSeriesLike,
        remarkText = data.remarkText.takeIf { it.isNotBlank() }
    )
    HeroMetaRow(
        fields = fields,
        textStyle = MaterialTheme.typography.labelMedium,
        contentColor = NuvioTheme.colors.TextPrimary,
        secondaryColor = NuvioTheme.colors.TextSecondary,
        tertiaryColor = NuvioTheme.colors.TextTertiary,
        metaSpacing = NuvioTheme.spacing.sm,
        imdbMetaSpacing = NuvioTheme.spacing.xs,
        flatBadges = true,
        modifier = Modifier.fillMaxWidth(0.72f)
    )
}

/** 操作按钮行：白色胶囊播放按钮 + 收藏 + 评分，焦点样式对齐 Nuvio（白底黑字 + 主题圆环）。 */
@Composable
private fun DetailActions(
    data: NuvioDetailData,
    inLibrary: Boolean,
    siteName: String = "",
    hasPlaybackProgress: Boolean = false,
    playFocus: FocusRequester,
    onPlay: () -> Unit,
    onToggleLibrary: () -> Unit,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    val playLabel = if (hasPlaybackProgress) NuvioStrings.get(R.string.detail_continue) else NuvioStrings.get(R.string.detail_play)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 播放（白色胶囊）
        NuvioPillButton(
            text = playLabel,
            modifier = Modifier
                .height(52.dp)
                .focusRequester(playFocus),
            loading = data.isLoading,
            onFocusChanged = onFocusChanged,
            onClick = onPlay
        )

        // 收藏（图标圆形按钮）
        NuvioCircleAction(
            glyph = if (inLibrary) "★" else "☆",
            contentDescription = if (inLibrary) NuvioStrings.get(R.string.detail_unfav) else NuvioStrings.get(R.string.detail_fav),
            selected = inLibrary,
            onClick = onToggleLibrary
        )

        // 当前站源：胶囊形态，前置网站图标；纯展示不聚焦（恢复最初的样式）。
        if (siteName.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.1f))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = null,
                    tint = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = siteName,
                    color = NuvioTheme.colors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun NuvioPillButton(
    text: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    onClick: () -> Unit,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    // 焦点状态由 interactionSource 持有：按 OK 触发重组时局部 remember 会被重置，
    // 但焦点仍在节点上（onFocusChanged 不补发），导致边框熄灭。改用 collectIsFocusedAsState 不丢。
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // 聚焦放大用 tween 平滑过渡，避免播放/收藏切换焦点时 scale 瞬间跳变造成布局抖动。
    val scale by animateFloatAsState(targetValue = if (focused) 1.06f else 1f, animationSpec = tween(150))
    // 加载态：站点/线路还没找到，按钮灰显、显示转圈 +「加载中」，点击无效（保留可聚焦，不破坏焦点链）。
    val enabled = !loading
    Box(
        modifier = modifier
            // 聚焦放大 + 深色粗边框：白底按钮上白色焦点环不可见，靠放大与深色边框给出明显焦点反馈。
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(28.dp))
            .background(if (loading) Color(0x66FFFFFF) else Color.White)
            .then(
                if (focused && !loading) {
                    Modifier.border(
                        // 边框宽度与全站统一（strokes.focus=2dp），不再用写死的 4dp 粗框。
                        width = NuvioTheme.strokes.focus,
                        // 聚焦边框改主题色（与全站高亮一致）；白底胶囊上主题色边框清晰可见。
                        brush = SolidColor(NuvioTheme.palette.secondary),
                        shape = RoundedCornerShape(28.dp)
                    )
                } else Modifier
            )
            // 顶排按钮截断焦点自动滚动：左右切换不滚、不跳顶。
            .noFocusScroll
            // focused 由 interactionSource 持有（重组不丢）；对外回调仍按焦点事件原样上报。
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .focusable(interactionSource = interactionSource)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .then(if (enabled) Modifier.okKeyClick(onClick) else Modifier)
            .padding(horizontal = 34.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                // 注意顺序：padding 必须在 size 之前，否则 end padding 会被算进 size，
                // 圈圈被压缩到只剩几 dp（之前"圈圈很小"的根因）。
                CircularProgressIndicator(
                    color = Color.Black,
                    strokeWidth = 3.dp,
                    modifier = Modifier.padding(end = 12.dp).size(26.dp)
                )
                Text(
                    text = NuvioStrings.get(R.string.common_loading),
                    color = Color.Black.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            } else {
                Text(
                    text = "▶",
                    color = Color.Black,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(end = 10.dp)
                )
                Text(text = text, color = Color.Black, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun NuvioCircleAction(
    glyph: String,
    contentDescription: String,
    selected: Boolean,
    showRating: Boolean = false,
    rating: String = "",
    onClick: () -> Unit
) {
    // 焦点状态由 interactionSource 持有：按 OK 触发重组时，局部 remember 状态会被重置，
    // 但焦点仍停留在节点上（onFocusChanged 不会补发），导致边框熄灭。
    // collectIsFocusedAsState 由 interactionSource 维护，重组不丢，边框稳定保持。
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        Log.i("NuvioDetailScreen", "圆按钮焦点 [$contentDescription] focused=$focused")
    }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (focused) NuvioTheme.colors.FocusBackground else Color(0x33FFFFFF))
            .then(
                if (focused) {
                    Modifier.border(width = 3.dp, brush = NuvioTheme.focusRing.brush(), shape = CircleShape)
                } else Modifier
            )
            // 顶排按钮截断焦点自动滚动：左右切换不滚、不跳顶。
            .noFocusScroll
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .okKeyClick(onClick),
        contentAlignment = Alignment.Center
    ) {
        if (showRating) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = contentDescription,
                    tint = NuvioTheme.palette.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(text = rating, color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Text(
                text = glyph,
                color = if (selected) NuvioTheme.palette.secondary else Color.White,
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

/** 简介：纯展示，不参与遥控器焦点；背景约 90% 透明，默认即可见。 */
@Composable
private fun DetailSynopsis(description: String) {
    if (description.isBlank()) return
    Column(
        modifier = Modifier
            .fillMaxWidth(0.72f)
            .clip(RoundedCornerShape(10.dp))
            // 透明度拉到约 90%（alpha 0.1），只留极淡底色衬托文字，不再随焦点变化。
            .background(Color.Black.copy(alpha = 0.1f))
            .padding(vertical = 6.dp, horizontal = 8.dp)
    ) {
        Text(
            text = description,
            color = NuvioTheme.colors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 模块标题：左侧低对比竖条 + 加粗标题，统一「选集」「创建者与演员」等分区观感。 */
@Composable
private fun SectionTitle(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = 12.dp)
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
            text = text,
            color = NuvioTheme.colors.TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        )
    }
}

/** 分集行：顶部线路 tab（多条线路时切换），下方横滑对应线路的分集卡片，聚焦放大 + 圆环。 */
@Composable
private fun DetailEpisodes(
    flags: List<DetailFlag>,
    currentPlayId: String? = null,
    currentPlayName: String? = null,
    selectedFlagName: String? = null,
    loading: Boolean = false,
    /** 查找/换源中：线路与集列表正在按新源重建，跳过自动 scrollToItem，避免页面跳动。 */
    searching: Boolean = false,
    /** 当前集观看进度（0..1），仅当前集卡片底部进度条使用。 */
    playbackProgress: Float = 0f,
    /** 第二参数为该集卡片的 FocusRequester，供起播中止后归还焦点。 */
    onClick: (DetailEpisode, FocusRequester) -> Unit,
    onFlagClick: (DetailFlag) -> Unit = {}
) {
    // 集卡片的 FocusRequester 按线路+集 index 稳定缓存：换源重建列表后同一颗集仍能归还焦点。
    val episodeFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    // 线路 Tab 的 FocusRequester 按索引缓存，供行内左右循环与下移默认落到选中线路。
    val flagFocusMap = remember { mutableMapOf<Int, FocusRequester>() }
    // 当前获焦的线路/集下标：用于各自单行左右到头时循环到另一端，不跨行。
    var focusedFlagIndex by remember { mutableIntStateOf(0) }
    var focusedEpisodeIndex by remember { mutableIntStateOf(0) }
    // seamless 初始线路：优先选「含当前播放集」的那条线路（url 精确 → 集名匹配），
    // 对齐 FongMi 的 findHistoryEpisode：跨线路时集名才是稳定的定位键。
    // 关键：初值只算一次。旧写法 remember(flags) 的 key 是每次重组都新建的 List，
    // data.flags 是 getter（filter 生成新列表），导致点击切换后重组时初值被重算、选中态被打回，
    // 表现为「点线路没反应」。用 Unit 作 key 保证初值稳定，用户点击的 selectedFlag 不会被重置。
    var selectedFlag by remember {
        mutableStateOf(initialFlagIndex(flags, currentPlayId, currentPlayName))
    }
    // controller 回传的真正选中线路优先：换源后 flags 重建、本地索引可能失效或停在第一个，
    // 此时以 controller 回传的线路名为准定位高亮。
    val controllerIndex = selectedFlagName?.let { name -> flags.indexOfFirst { it.name == name } }?.takeIf { it >= 0 }
    val safeIndex = when {
        flags.isEmpty() -> 0
        controllerIndex != null -> controllerIndex
        else -> selectedFlag.coerceIn(0, flags.lastIndex)
    }
    val episodes = flags.getOrNull(safeIndex)?.episodes.orEmpty()
    // 当前高亮集：本线路内先按 url 精确匹配，找不到再按集名 seamless 匹配。
    val currentEpisode = remember(episodes, currentPlayId, currentPlayName) {
        episodes.firstOrNull { !currentPlayId.isNullOrBlank() && it.playId == currentPlayId }
            ?: findEpisodeByName(episodes, currentPlayName)
    }
    val listState = rememberLazyListState()
    // 线路切换 / 数据到位后滚动到当前集，保证「当前正在播放」可见（seamless 定位）。
    // 查找/换源期间跳过：此时 flags 按新源重建、safeIndex 与 currentEpisode 频繁变化，
    // 自动 scrollToItem 会带动页面跳动；等稳定后再定位。
    LaunchedEffect(safeIndex, currentEpisode?.index, searching) {
        if (searching) return@LaunchedEffect
        currentEpisode?.index?.let { if (it in episodes.indices) listState.scrollToItem(it) }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = NuvioStrings.get(R.string.detail_episodes))
        if (flags.size > 1) {
            // 线路太多/名称太长时普通 Row 会挤压错乱，改为 LazyRow 一直横向排列、可遥控横滑。
            val flagListState = rememberLazyListState()
            // 选中线路变化时把它滚到可见，确保横滑后高亮线路不会停在屏幕外。
            LaunchedEffect(safeIndex) {
                if (safeIndex in flags.indices) flagListState.animateScrollToItem(safeIndex)
            }
            LazyRow(
                state = flagListState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                // 左侧留白 = 聚焦放大(1.08)后边框外扩量，避免最左线路聚焦时左边框被裁切显示不全。
                contentPadding = PaddingValues(start = 12.dp, end = 32.dp),
                // 焦点进入线路行时由 onEnter 指向当前选中线路；左右到头只在线路行内循环。
                modifier = Modifier
                    .focusProperties {
                        onEnter = {
                            val target = safeIndex.coerceIn(0, flags.lastIndex)
                            focusedFlagIndex = target
                            flagFocusMap.getOrPut(target) { FocusRequester() }
                        }
                    }
                    .onKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.action != AndroidKeyEvent.ACTION_DOWN || flags.isEmpty()) {
                            return@onKeyEvent false
                        }
                        val targetIndex = when (native.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (focusedFlagIndex <= 0) flags.lastIndex else return@onKeyEvent false
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (focusedFlagIndex >= flags.lastIndex) 0 else return@onKeyEvent false
                            else -> return@onKeyEvent false
                        }
                        val requester = flagFocusMap.getOrPut(targetIndex) { FocusRequester() }
                        focusedFlagIndex = targetIndex
                        runCatching { requester.requestFocus() }
                        true
                    }
            ) {
                itemsIndexed(flags) { index, flag ->
                    val requester = flagFocusMap.getOrPut(index) { FocusRequester() }
                    NuvioTab(
                        text = flag.name,
                        selected = index == safeIndex,
                        focusRequester = requester,
                        onFocused = { focusedFlagIndex = index }
                    ) {
                        // UI 即时反馈 + 转发给原版 controller 真正切线路（含 seamless 定位与切播放源）。
                        selectedFlag = index
                        onFlagClick(flag)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (episodes.isEmpty()) {
            // 无真实线路时给明确空态，不再用模拟分集冒充数据。
            Text(
                text = if (loading) NuvioStrings.get(R.string.detail_loading_lines) else NuvioStrings.get(R.string.detail_no_lines),
                color = NuvioTheme.colors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                // 左侧留白与线路行一致（start=12dp），保证「线路」与「选集」两行左边界对齐；
                // 同时给聚焦放大的卡片边框留出空间，避免最左一集边框被裁。
                contentPadding = PaddingValues(start = 12.dp, end = 32.dp),
                // 焦点进入选集行时由 onEnter 指向当前播放集；单行选集左右到头循环，
                // 仅消费首/末项的越界方向，中间交默认焦点导航。
                modifier = Modifier
                    .focusProperties {
                        onEnter = {
                            val target = (currentEpisode?.index ?: 0).coerceIn(0, episodes.lastIndex)
                            focusedEpisodeIndex = target
                            val targetEp = episodes[target]
                            episodeFocusMap.getOrPut("${safeIndex}:${targetEp.index}") { FocusRequester() }
                        }
                    }
                    .onKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.action != AndroidKeyEvent.ACTION_DOWN || episodes.isEmpty()) {
                            return@onKeyEvent false
                        }
                        val targetIndex = when (native.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (focusedEpisodeIndex <= 0) episodes.lastIndex else return@onKeyEvent false
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (focusedEpisodeIndex >= episodes.lastIndex) 0 else return@onKeyEvent false
                            else -> return@onKeyEvent false
                        }
                        val targetEp = episodes[targetIndex]
                        val targetKey = "${safeIndex}:${targetEp.index}"
                        val targetRequester = episodeFocusMap.getOrPut(targetKey) { FocusRequester() }
                        focusedEpisodeIndex = targetIndex
                        // requestFocus 触发 LazyRow 默认 bringIntoView，自动滚到目标集，无需手动 scrollToItem。
                        runCatching { targetRequester.requestFocus() }
                        true
                    }
            ) {
                itemsIndexed(episodes) { index, ep ->
                    val isCurrent = currentEpisode?.index == ep.index
                    val focusKey = "${safeIndex}:${ep.index}"
                    val requester = episodeFocusMap.getOrPut(focusKey) { FocusRequester() }
                    EpisodeCard(
                        episode = ep,
                        isCurrent = isCurrent,
                        progress = if (isCurrent) playbackProgress else 0f,
                        focusRequester = requester,
                        onFocused = { focusedEpisodeIndex = index },
                        onClick = { onClick(ep, requester) }
                    )
                }
            }
        }
    }
}

/** 选初始线路：第一条能按 url 或集名匹配到当前播放集的线路，否则第一条。 */
private fun initialFlagIndex(
    flags: List<DetailFlag>,
    currentPlayId: String?,
    currentPlayName: String?
): Int {
    if (flags.isEmpty()) return 0
    val urlHit = flags.indexOfFirst { flag ->
        !currentPlayId.isNullOrBlank() && flag.episodes.any { it.playId == currentPlayId }
    }
    if (urlHit >= 0) return urlHit
    val nameHit = flags.indexOfFirst { flag -> findEpisodeByName(flag.episodes, currentPlayName) != null }
    return if (nameHit >= 0) nameHit else 0
}

@Composable
private fun NuvioTab(
    text: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    // 焦点状态由 interactionSource 持有：按 OK 触发重组时，局部 remember 状态会被重置，
    // 但焦点仍停留在节点上（onFocusChanged 不会补发），导致边框熄灭。
    // collectIsFocusedAsState 由 interactionSource 维护，重组不丢，边框稳定保持。
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // 选中态风格与「集」一致：主题色淡底 + 主题色边框 + 主题色加粗文字；圆角仍保持 20.dp。
    val selectColor = NuvioTheme.palette.secondary
    Box(
        modifier = Modifier
            .graphicsLayer {
                val s = if (focused) 1.08f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(20.dp))
            // 焦点优先用焦点底；选中=主题色 22% 淡底（与集一致）；未选中=透明底。
            .background(
                when {
                    focused -> NuvioTheme.colors.FocusBackground
                    selected -> selectColor.copy(alpha = 0.22f)
                    else -> Color.Transparent
                }
            )
            .then(
                when {
                    focused -> Modifier.border(
                        NuvioTheme.strokes.focus,
                        brush = NuvioTheme.focusRing.brush(),
                        shape = RoundedCornerShape(20.dp)
                    )
                    // 选中态主题色边框（与集一致），宽度与全站焦点环统一。
                    selected -> Modifier.border(
                        NuvioTheme.strokes.focus,
                        brush = SolidColor(selectColor),
                        shape = RoundedCornerShape(20.dp)
                    )
                    else -> Modifier
                }
            )
            // focusable 与 clickable 共用同一 interactionSource：按 OK 重组后焦点
            // 即便落到 clickable 自建的 node，collectIsFocusedAsState 仍为 true，边框不灭。
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interactionSource)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .okKeyClick(onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            // 选中未获焦时主题色加粗字（与集一致），其余情况白色。
            color = if (selected && !focused) selectColor else Color.White,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Normal
            )
        )
    }
}

@Composable
private fun EpisodeCard(
    episode: DetailEpisode,
    isCurrent: Boolean = false,
    progress: Float = 0f,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    // 焦点状态由 interactionSource 持有：按 OK 起播触发重组时局部 remember 会被重置，
    // 但焦点仍在节点上（onFocusChanged 不补发），导致边框熄灭。改用 collectIsFocusedAsState 不丢。
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // 当前播放集用主题色常驻选中态（未获焦也可见）；获焦时让位给主题焦点环。
    val currentGold = NuvioTheme.palette.secondary
    // 当前集进度条的轻微呼吸：让「正在看」有动态感，但不喧宾夺主。
    // infiniteTransition 在 0.78→1 之间往复，形成柔和明暗起伏。
    val breathe = rememberInfiniteTransition(label = "episodeProgressBreathe").animateFloat(
        initialValue = 0.78f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable<Float>(
            animation = tween(durationMillis = 1400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "episodeProgressAlpha"
    )
    val showProgress = isCurrent && progress > 0f
    Box(
        modifier = Modifier
            // 宽度随集名自适应：短集名给最小宽度保证可点区域，长集名完整显示不省略。
            .widthIn(min = 64.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(
                when {
                    focused -> NuvioTheme.colors.FocusBackground
                    isCurrent -> currentGold.copy(alpha = 0.22f)
                    else -> Color(0x2BFFFFFF)
                }
            )
            .then(
                when {
                    focused -> Modifier.border(2.dp, brush = NuvioTheme.focusRing.brush(), shape = RoundedCornerShape(7.dp))
                    isCurrent -> Modifier.border(2.dp, brush = SolidColor(currentGold), shape = RoundedCornerShape(7.dp))
                    else -> Modifier
                }
            )
            // 下方选集不挂 noFocusScroll：获焦时依赖默认 bringIntoView 正常滚动到内容。
            // 焦点链修正：onFocusChanged 紧跟 focusable，clickable 放最后，否则边框不显示。
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interactionSource)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .okKeyClick(onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = episode.name,
                color = if (isCurrent && !focused) currentGold else Color.White,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = if (focused || isCurrent) FontWeight.Bold else FontWeight.Normal
                ),
                textAlign = TextAlign.Center
            )
            // 当前播放集：底部一条主题色进度条（带轻微呼吸），直观展示观看进度，替代原来的小圆点。
            if (showProgress) {
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.18f * breathe.value))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(currentGold.copy(alpha = breathe.value))
                    )
                }
            }
        }
    }
}

/** 演员区（对齐 Nuvio CastSection）：圆形头像横滑，导演/编剧作为 leading 排最前并用竖线分隔。 */
@Composable
private fun DetailCastAndRating(cast: List<DetailCast>) {
    if (cast.isEmpty()) return
    val leading = remember(cast) { cast.filter { it.isLead } }
    val actors = remember(cast) { cast.filterNot { it.isLead } }
    val total = leading.size + actors.size
    val hasDivider = leading.isNotEmpty() && actors.isNotEmpty()
    val cardSize = 100.dp
    val itemWidth = 150.dp
    val rowInteractionSource = remember { MutableInteractionSource() }
    val rowFocused by rowInteractionSource.collectIsFocusedAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 导演/编剧与演员同属一行：整行只设一个焦点节点，左右键在行内移动高亮，
    // 上下键因此只会离开整行（回到选集等上一行），不会误落到同行导演卡片。
    var focusedIndex by remember(cast) { mutableIntStateOf(0) }
    fun lazyIndex(memberIndex: Int): Int =
        if (hasDivider && memberIndex >= leading.size) memberIndex + 1 else memberIndex
    LaunchedEffect(rowFocused) {
        if (rowFocused) runCatching { listState.scrollToItem(lazyIndex(focusedIndex.coerceIn(0, total - 1))) }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = NuvioStrings.get(R.string.detail_cast))
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .focusable(interactionSource = rowInteractionSource)
                .onKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.action != AndroidKeyEvent.ACTION_DOWN || total <= 1) {
                        return@onKeyEvent false
                    }
                    val delta = when (native.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> -1
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> 1
                        else -> return@onKeyEvent false
                    }
                    val next = (focusedIndex + delta).coerceIn(0, total - 1)
                    if (next == focusedIndex) return@onKeyEvent false
                    focusedIndex = next
                    scope.launch { listState.animateScrollToItem(lazyIndex(next)) }
                    true
                }
        ) {
            itemsIndexed(leading) { index, person ->
                CastMemberItem(
                    cast = person,
                    itemWidth = itemWidth,
                    cardSize = cardSize,
                    focused = rowFocused && focusedIndex == index
                )
            }
            if (hasDivider) {
                // 分隔线只占自身 1dp 宽度（不占满 itemWidth），LazyRow 的 CenterVertically 让线垂直居中。
                item {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(48.dp)
                            .background(NuvioTheme.colors.SurfaceVariant.copy(alpha = 0.9f))
                    )
                }
            }
            itemsIndexed(actors) { index, person ->
                CastMemberItem(
                    cast = person,
                    itemWidth = itemWidth,
                    cardSize = cardSize,
                    focused = rowFocused && focusedIndex == leading.size + index
                )
            }
        }
    }
}

/** Nuvio CastMemberItem：圆形头像（focus 圆形圆环）+ 左对齐的名字与角色两行。 */
@Composable
private fun CastMemberItem(cast: DetailCast, itemWidth: Dp, cardSize: Dp, focused: Boolean) {
    Column(
        modifier = Modifier.width(itemWidth),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(cardSize)
                .clip(CircleShape)
                .background(if (focused) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.SurfaceVariant)
                .then(
                    if (focused) Modifier.border(NuvioTheme.spacing.xxs, brush = NuvioTheme.focusRing.brush(), shape = CircleShape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            val avatar = cast.avatarUrl
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    imageLoader = StremioImageLoader.get(LocalContext.current),
                    contentDescription = cast.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    text = cast.name.take(1),
                    color = NuvioTheme.colors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = cast.name,
            color = NuvioTheme.colors.TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
        // 角色行：leading（导演/编剧）用 job 白名单映射中文职位；
        // 普通演员恢复显示 TMDB character（credits 请求已带 language=zh-CN，有中文译名则显示中文，
        // 无中文译名时显示原文），character 为空才回退「演员」。
        val role = if (cast.isLead) {
            roleLabel(cast.character)
        } else {
            cast.character.takeIf { it.isNotBlank() } ?: "演员"
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = role,
            color = NuvioTheme.colors.TextTertiary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 导演/编剧职位本地化（仅 leading 项）；普通演员不经过这里，直接显示 character 角色名。 */
private fun roleLabel(role: String): String = when (role.trim().lowercase()) {
    "director", "导演" -> "导演"
    "creator", "创作者" -> "创作者"
    "writer", "编剧" -> "编剧"
    else -> "演员"
}
