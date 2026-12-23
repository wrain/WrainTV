package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.MediaEnrichState
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.nuvio.components.FrostedBackdropImage
import com.fongmi.android.tv.ui.stremio.nuvio.components.ForegroundPosterCard
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroMetaFields
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroMetaRow
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.ui.stremio.nuvio.util.formatHeroRuntime
import com.fongmi.android.tv.ui.stremio.nuvio.util.isGenericTypeLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

private const val DEFAULT_POSTER_INTERVAL_MS = 10_000L
private const val HERO_EXPAND_MS = 750
private const val BACKDROP_FADE_IN_MS = 800
private const val TITLE_DELAY_MS = 200L
private const val TITLE_FADE_IN_MS = 500
private const val GENRES_DELAY_MS = 320L
private const val GENRES_FADE_IN_MS = 450
private const val GENRES_FADE_OUT_MS = 250
private const val TITLE_FADE_OUT_MS = 320
private const val BACKDROP_FADE_OUT_MS = 600
private const val BLACK_HOLD_MS = 200L
private fun motionDurationMs(intervalMs: Long): Int = BACKDROP_FADE_IN_MS + intervalMs.toInt()

/** Nuvio Ambient 风格运镜：缓慢缩放 + 平移，让静止海报产生呼吸感。 */
private data class PosterMotion(
    val startScale: Float,
    val endScale: Float,
    val startX: Float = 0f,
    val endX: Float = 0f,
    val startY: Float = 0f,
    val endY: Float = 0f
)

private val posterMotions = listOf(
    PosterMotion(startScale = 1.0f, endScale = 1.06f),
    PosterMotion(startScale = 1.07f, endScale = 1.01f),
    PosterMotion(startScale = 1.06f, endScale = 1.06f, startX = -0.025f, endX = 0.025f),
    PosterMotion(startScale = 1.06f, endScale = 1.06f, startX = 0.025f, endX = -0.025f),
    PosterMotion(startScale = 1.06f, endScale = 1.06f, startY = 0.02f, endY = -0.02f),
    PosterMotion(startScale = 1.02f, endScale = 1.08f, endX = -0.025f, endY = -0.02f),
    PosterMotion(startScale = 1.02f, endScale = 1.08f, endX = 0.025f, endY = 0.02f)
)

private fun nextPosterMotion(previous: PosterMotion?): PosterMotion =
    posterMotions.filter { it != previous }.random()

/**
 * 节目大海报轮播模式（公共组件，Nuvio Ambient 风格）：
 * 全屏剧照 + Ken Burns 运镜 + 分层淡入淡出的标题/元信息/简介 + 轮播进度。
 *
 * 首页可传入 [heroRect]：进入时背景图从 Hero 的屏幕矩形原位放大铺满，
 * 首张的 media 即 Hero 当前项（同源），实现「Hero 顺滑变成画报」而非硬切淡入；
 * 进度改为右下角圆形秒数。点播页不传，保持原有整屏淡入 + 底部横条进度。
 *
 * - [active] 为 true 时显示；[mediaList] 为节目源；
 * - 每 [intervalMs] 自动切下一个并循环，切换带淡出→黑场→淡入；
 * - 左右键手动切上/下一个（同样走柔和过渡并重置进度），OK 播放当前节目，返回键退出；
 * - [initialIndex] 为进入时首先展示的节目（首页为当前 Hero 项）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicPosterScreen(
    active: Boolean,
    mediaList: List<UnifiedMedia>,
    initialIndex: Int = 0,
    onPlay: (UnifiedMedia) -> Unit,
    onExit: () -> Unit,
    heroRect: Rect? = null,
    circularProgress: Boolean = false,
    /** 每张停留时长，由外观设置传入；默认 10 秒。 */
    intervalMs: Long = DEFAULT_POSTER_INTERVAL_MS,
    resolveMedia: (UnifiedMedia) -> UnifiedMedia = { it },
    enrichState: (UnifiedMedia) -> MediaEnrichState = { MediaEnrichState.READY },
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia = { it },
    /** 当前列表是否还有下一页；轮播到末尾时据此触发加载。 */
    hasMore: () -> Boolean = { false },
    /** 加载下一页：suspend 直到新数据并入 [mediaList]（由上层更新 state）。返回是否成功加载到新数据。 */
    onLoadMore: suspend () -> Boolean = { false }
) {
    val fromHero = heroRect != null
    AnimatedVisibility(
        visible = active && mediaList.isNotEmpty(),
        enter = fadeIn(tween(if (fromHero) 120 else 900)),
        exit = fadeOut(tween(400))
    ) {
        CinematicPosterContent(
            mediaList = mediaList,
            initialIndex = initialIndex,
            onPlay = onPlay,
            onExit = onExit,
            heroRect = heroRect,
            circularProgress = circularProgress,
            intervalMs = intervalMs,
            resolveMedia = resolveMedia,
            enrichState = enrichState,
            onEnrich = onEnrich,
            hasMore = hasMore,
            onLoadMore = onLoadMore
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CinematicPosterContent(
    mediaList: List<UnifiedMedia>,
    initialIndex: Int,
    onPlay: (UnifiedMedia) -> Unit,
    onExit: () -> Unit,
    heroRect: Rect?,
    circularProgress: Boolean,
    intervalMs: Long,
    resolveMedia: (UnifiedMedia) -> UnifiedMedia,
    enrichState: (UnifiedMedia) -> MediaEnrichState,
    onEnrich: suspend (UnifiedMedia) -> UnifiedMedia,
    hasMore: () -> Boolean,
    onLoadMore: suspend () -> Boolean
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    // 画报层必须自己持有焦点：底层首页虽被淡出但仍可聚焦，若焦点留在那儿，
    // 左右/OK 会被底层卡片消费（左右切不了海报、OK 进上次聚焦的节目）。
    // 进入时把焦点抢到画报层，onPreviewKeyEvent 才会收到按键。
    val posterFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // 稍等一帧，等淡入/底层重组稳定后再抢焦点，避免焦点被首页内容回抢。
        delay(80)
        runCatching { posterFocus.requestFocus() }
    }

    // displayIndex 是实际渲染的节目；切换时先淡出旧图再更新它，保证手动/自动都走柔和过渡。
    var displayIndex by remember { mutableIntStateOf(initialIndex.coerceIn(mediaList.indices)) }
    // 手动切换累计步数：右 +1 / 左 -1，轮播循环读取后清零，支持连续快按准确跳转。
    var switchSteps by remember { mutableIntStateOf(0) }
    // onPlay 已消费标记：淡出动画期间再按 OK 不会重复进详情。
    var playConsumed by remember { mutableStateOf(false) }
    // 本地补齐结果：成功写 enrichedOverride、补不齐写 failedOverride，两者都会触发重组。
    val enrichedOverride = remember { mutableStateMapOf<String, UnifiedMedia>() }
    val failedOverride = remember { mutableStateMapOf<String, Boolean>() }

    // 轮播循环只启动一次（LaunchedEffect(Unit)），必须读最新值：
    // 分页加载后上层会换掉 mediaList，列表变长才能让轮播继续播新增项。
    val currentMediaList by rememberUpdatedState(mediaList)
    val currentHasMore by rememberUpdatedState(hasMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)

    val expand = remember { Animatable(0f) }
    val backdropAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val genresAlpha = remember { Animatable(0f) }
    val motionProgress = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    var motion by remember { mutableStateOf(nextPosterMotion(null)) }

    BackHandler { onExit() }

    // 按需补齐 + 预取下一张：切到某张时若尚未 TMDB 补齐就补这一部，并提前补下一部，
    // 这样轮播/左右切过去时下一张通常已经就绪，用户看不到「源信息→TMDB 信息」的跳变。
    // 首张通常已由 Hero 补好（enrichState=READY，跳过）。
    val enrichRequested = remember { mutableSetOf<String>() }
    suspend fun ensureEnriched(index: Int) {
        val raw = currentMediaList.getOrNull(index) ?: return
        if (raw.id in enrichRequested || enrichedOverride.containsKey(raw.id) || failedOverride.containsKey(raw.id)) return
        if (enrichState(raw) == MediaEnrichState.READY) return // Hero/缓存已补好
        enrichRequested.add(raw.id)
        val enriched = onEnrich(raw)
        if (enriched !== raw) enrichedOverride[raw.id] = enriched
        else failedOverride[raw.id] = true // 补不齐也记录，避免反复重试
    }
    LaunchedEffect(displayIndex) {
        ensureEnriched(displayIndex)
        // 提前补下一张（循环回绕），下一张就绪后再切过去就不会闪跳。
        if (mediaList.isNotEmpty()) ensureEnriched((displayIndex + 1) % mediaList.size)
    }

    // 等待某张就绪：TMDB 补齐成功或确认补不齐（FALLBACK）都算就绪；
    // 真正 PENDING 时宁可停在黑场等待，也不提前显示源信息再跳变。
    suspend fun awaitReady(index: Int) {
        val raw = currentMediaList.getOrNull(index) ?: return
        while (enrichState(raw) == MediaEnrichState.PENDING &&
            !enrichedOverride.containsKey(raw.id) && !failedOverride.containsKey(raw.id)) {
            delay(50L)
        }
    }

    // 轮播循环：首张从 Hero 原位放大（首页）或普通淡入（点播页）→ 运镜/进度 →
    // 分层淡出 → 切下一张。
    LaunchedEffect(Unit) {
        var index = initialIndex.coerceIn(currentMediaList.indices)
        var firstSlide = true
        while (true) {
            val listNow = currentMediaList
            if (listNow.isEmpty()) break
            val size = listNow.size
            index = index.coerceIn(0, size - 1)
            val fromHeroFirst = firstSlide && heroRect != null
            motion = nextPosterMotion(if (fromHeroFirst) null else motion)
            displayIndex = index
            // 先确保当前张已补齐（或确认补不齐），再开始计时/淡入：
            // PENDING 期间画面停在黑场，绝不先显示源信息。
            ensureEnriched(index)
            awaitReady(index)

            motionProgress.snapTo(0f)
            progress.snapTo(0f)
            val motionJob = launch {
                motionProgress.animateTo(1f, tween(motionDurationMs(intervalMs), easing = LinearEasing))
            }
            val progressJob = launch {
                progress.animateTo(1f, tween(intervalMs.toInt(), easing = LinearEasing))
            }

            if (fromHeroFirst) {
                // 首帧与 Hero 完全同位、同图：expand=0 时背景图正好落在 Hero 矩形内。
                expand.snapTo(0f)
                backdropAlpha.snapTo(1f)
                titleAlpha.snapTo(0f)
                genresAlpha.snapTo(0f)
                expand.animateTo(1f, tween(HERO_EXPAND_MS, easing = FastOutSlowInEasing))
                titleAlpha.animateTo(1f, tween(TITLE_FADE_IN_MS, easing = LinearOutSlowInEasing))
            } else {
                expand.snapTo(1f)
                backdropAlpha.snapTo(0f)
                titleAlpha.snapTo(0f)
                genresAlpha.snapTo(0f)
                backdropAlpha.animateTo(1f, tween(BACKDROP_FADE_IN_MS, easing = FastOutSlowInEasing))
                titleAlpha.animateTo(1f, tween(TITLE_FADE_IN_MS, easing = LinearOutSlowInEasing))
            }
            val genresJob = launch {
                delay(GENRES_DELAY_MS)
                genresAlpha.animateTo(1f, tween(GENRES_FADE_IN_MS, easing = LinearOutSlowInEasing))
            }

            // 停留：进度条走满设置的切换间隔，或被左右键提前打断；放大动画期间不计入停留。
            while (progress.value < 1f && switchSteps == 0) {
                delay(50L)
            }
            val steps = switchSteps
            switchSteps = 0

            genresJob.cancel()
            genresAlpha.animateTo(0f, tween(GENRES_FADE_OUT_MS, easing = FastOutSlowInEasing))
            titleAlpha.animateTo(0f, tween(TITLE_FADE_OUT_MS, easing = FastOutSlowInEasing))
            backdropAlpha.animateTo(0f, tween(BACKDROP_FADE_OUT_MS, easing = FastOutSlowInEasing))
            motionJob.cancel()
            progressJob.cancel()

            if (steps != 0) {
                // 手动切换维持循环回绕，不触发自动翻页。
                index = ((index + steps) % size + size) % size
            } else if (index >= size - 1) {
                // 自动轮播到末尾：若当前列表还有下一页，先加载并续播新增项；否则回绕。
                val loaded = if (currentHasMore()) currentOnLoadMore() else false
                if (loaded) {
                    // 等上层把新数据并入列表（带超时兜底，避免加载异常时卡在黑场）。
                    var waited = 0L
                    while (currentMediaList.size <= size && waited < 3000L) {
                        delay(100L)
                        waited += 100L
                    }
                    index = if (currentMediaList.size > size) size else 0
                } else {
                    index = 0
                }
            } else {
                index += 1
            }
            firstSlide = false
            delay(BLACK_HOLD_MS)
        }
    }

    // displayIndex 由轮播协程更新，按键回调里必须读最新值，否则 OK 可能进到上一张。
    val currentDisplayIndex by rememberUpdatedState(displayIndex)
    val currentOnPlay by rememberUpdatedState(onPlay)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(posterFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> { switchSteps++; true }
                    Key.DirectionLeft -> { switchSteps--; true }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!playConsumed) {
                            playConsumed = true
                            mediaList.getOrNull(currentDisplayIndex)?.let(currentOnPlay)
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val baseMedia = mediaList.getOrNull(displayIndex) ?: mediaList.firstOrNull() ?: return@Box
        // 三态：PENDING（补齐中）→ 图片与文字整块都不显示，宁可空着也不让用户看到源信息；
        // READY → 显示 TMDB 补齐后的对象；FALLBACK（补不齐）→ 才退回显示订阅源原始信息。
        val state = when {
            enrichedOverride.containsKey(baseMedia.id) -> MediaEnrichState.READY
            failedOverride.containsKey(baseMedia.id) -> MediaEnrichState.FALLBACK
            else -> enrichState(baseMedia)
        }
        val infoReady = state != MediaEnrichState.PENDING
        // 内容门控：补齐中门控为 0（图与文字都不显示），就绪后淡入；避免先露源信息再替换。
        val contentGate = remember { Animatable(0f) }
        LaunchedEffect(infoReady) {
            if (infoReady) contentGate.animateTo(1f, tween(450))
            else contentGate.snapTo(0f)
        }
        // 与 Hero/列表卡片共用同一个 enrich 后的对象：图片 URL 一致 → Coil 缓存命中。
        val media = if (state == MediaEnrichState.READY) {
            enrichedOverride[baseMedia.id] ?: resolveMedia(baseMedia)
        } else baseMedia
        val imageLoader = StremioImageLoader.get(LocalContext.current)

        // 补齐中（PENDING）图片不渲染：等 TMDB 图就绪再淡入，绝不先显示订阅源图再替换。
        // 无大海报(backdrop)但有竖版海报时，走磨砂背景 + 右侧居中前景卡片（见 Frosted*）。
        val hasBackdrop = !media.backdropUrl.isNullOrBlank()
        val posterFallback = media.posterUrl ?: media.vodPic
        val backdrop = if (infoReady) media.backdropUrl ?: posterFallback else null
        val showFrosted = infoReady && !hasBackdrop && !posterFallback.isNullOrBlank()

        // 运镜层：真实 backdrop 与磨砂背景共用同一套 Ken Burns / Hero 补间 / 内容门控。
        // overscan 安全放大：运镜平移最大 2.5%（posterMotions 的 ±0.025），
        // 中心锚点下四边溢出 = (scale-1)/2，稳态乘 1.08（四边各 4%）即可盖住平移，不留黑边。
        // 关键（修复放大生硬）：overscan 恒定，不随展开进度 e 渐变；Hero 基准 scale 预先
        // 除以 overscan，使首帧实际尺寸仍精确等于 Hero 矩形。这样 scale 与 translation
        // 都是 e 的一次函数——旧实现 overscan=(1+0.08e) 乘进 scale，且 translation 端点
        // txHero 依赖随 e 变化的 sx，形成 e 的二次/三次项，放大节奏忽快忽慢（生硬根因）。
        val overscan = 1.08f
        val backdropLayer = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = backdropAlpha.value * contentGate.value
                val p = motionProgress.value
                val kbScale = motion.startScale + (motion.endScale - motion.startScale) * p
                val kbX = (motion.startX + (motion.endX - motion.startX) * p) * size.width
                val kbY = (motion.startY + (motion.endY - motion.startY) * p) * size.height
                if (heroRect != null) {
                    // 从 Hero 矩形补间到全屏，锚点为中心：缩放时四边均匀扩展。
                    val e = expand.value
                    // Hero 基准预先抵消 overscan：首帧 (base*overscan) 仍等于 Hero 矩形尺寸。
                    val baseSx = ((heroRect.width / screenWidthPx) / overscan).coerceIn(0f, 1f)
                    val baseSy = ((heroRect.height / screenHeightPx) / overscan).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    // scale 为 e 的一次函数，overscan 作常数因子不破坏线性。
                    val sx = (baseSx + (1f - baseSx) * e) * kbScale * overscan
                    val sy = (baseSy + (1f - baseSy) * e) * kbScale * overscan
                    scaleX = sx
                    scaleY = sy
                    // translation 两端点都取固定基准（不含 e），按 e 线性插值：
                    // 首帧(e=0)：中心锚点下让图片左上角精确落在 Hero 矩形——
                    //   left = center + T - S*size/2  =>  T = left + (S-1)*size/2
                    //   S 取首帧固定基准 sHero（base*kbScale*overscan，恒等 Hero 矩形尺寸）。
                    // 稳态(e=1)：中心锚点、平移 kbX，四边溢出 4% 盖住 ±2.5% 运镜平移。
                    val sHeroX = baseSx * kbScale * overscan
                    val sHeroY = baseSy * kbScale * overscan
                    val txHero = heroRect.left + kbX + (sHeroX - 1f) * size.width / 2f
                    val tyHero = heroRect.top + kbY + (sHeroY - 1f) * size.height / 2f
                    translationX = txHero * (1f - e) + kbX * e
                    translationY = tyHero * (1f - e) + kbY * e
                } else {
                    // 点播页：中心锚点 + 恒定 overscan 1.08，四边各溢出 4% 盖住 ±2.5% 平移。
                    scaleX = kbScale * overscan
                    scaleY = kbScale * overscan
                    translationX = kbX
                    translationY = kbY
                }
            }
        if (!backdrop.isNullOrBlank()) {
            if (showFrosted) {
                FrostedBackdropImage(url = posterFallback!!, modifier = backdropLayer)
            } else {
                AsyncImage(
                    model = backdrop,
                    contentDescription = null,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd,
                    modifier = backdropLayer
                )
            }
        }

        // 渐变跟随背景透明度，淡出时一起退到纯黑，强化黑场过渡；补齐中同样隐藏。
        // 左侧横向阴影：给左下标题/logo 垫底，范围收窄（0.58 处即透明）少遮画面。
        val veilAlpha = backdropAlpha.value * contentGate.value
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = veilAlpha }
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xC0000000),
                        0.16f to Color(0xA6000000),
                        0.36f to Color(0x5C000000),
                        0.58f to Color(0x00000000),
                        1f to Color(0x00000000)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = veilAlpha }
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x00000000),
                        0.68f to Color(0x33000000),
                        0.88f to Color(0xB3000000),
                        1f to Color(0xFF000000)
                    )
                )
        )

        // 无大海报时的前景竖海报卡片：右侧垂直居中。
        // 与磨砂背景作为「一个整体」同步：alpha / 入场位移 / 呼吸全部跟随背景同一套动画源
        // （backdropAlpha 负责渐入渐出、motionProgress 负责运镜周期），不再用 titleAlpha，
        // 避免卡片与背景淡入淡出节奏错开。
        if (showFrosted) {
            // 右侧视觉中心：卡片中心落在屏宽约 72% 处，不贴右边缘。
            // CenterEnd + padding(end=P) 时卡片中心 = W - P - 半宽，故 P = 0.28W - 半宽。
            val cardWidthDp = 280
            val cardEndPadding = (configuration.screenWidthDp * 0.28f - cardWidthDp / 2f).coerceAtLeast(48f).dp
            ForegroundPosterCard(
                url = posterFallback!!,
                contentDescription = media.title,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = cardEndPadding)
                    .size(width = cardWidthDp.dp, height = 410.dp)
                    .graphicsLayer {
                        // 与背景 backdropLayer 完全一致的 alpha 门控，保证渐入渐出同步。
                        val a = backdropAlpha.value * contentGate.value
                        alpha = a
                        val p = motionProgress.value
                        // 呼吸与背景 Ken Burns 同周期（motionProgress），整体一起动。
                        val breath = 1f + 0.03f * kotlin.math.sin(p * kotlin.math.PI).toFloat()
                        // 入场位移跟随背景 alpha：背景淡入即上浮，淡出即下沉，整体同步。
                        val enter = 18f * (1f - a.coerceIn(0f, 1f))
                        scaleX = breath
                        scaleY = breath
                        translationY = enter
                    }
            )
        }

        // 左下信息区：标题、logo、元信息、简介分层淡入淡出（带轻微上移）。
        var logoFailed by remember(displayIndex) { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                // 与右下角圆形进度的 end/bottom 边距保持一致（同为 48dp）。
                .padding(start = 48.dp, end = 48.dp, bottom = 48.dp)
                .fillMaxWidth(0.62f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val titleModifier = Modifier.graphicsLayer {
                alpha = titleAlpha.value * contentGate.value
                translationY = (1f - titleAlpha.value) * 18
            }
            val logo = media.logoUrl
            if (!logo.isNullOrBlank() && !logoFailed) {
                // 还原原版：单个 logo、不加染黑阴影层（双层方案会压小 logo 且观感差）。
                AsyncImage(
                    model = logo,
                    contentDescription = media.title,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = titleModifier
                        .height(120.dp)
                        .widthIn(min = 120.dp, max = 320.dp)
                )
            } else {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier
                )
            }

            val metaModifier = Modifier.graphicsLayer {
                alpha = genresAlpha.value * contentGate.value
                translationY = (1f - genresAlpha.value) * 12
            }
            // 与 Hero 共用同一套第二排元信息行：字段顺序、分隔符、徽章、图标完全一致。
            // 字段来自 enrich 后的同一份 media，拆分规则与 toMetaPreview 保持一致。
            val sourceGenres = media.genreText.split("，", ",", "/", "、").map { it.trim() }
                .filter { it.isNotEmpty() && !isGenericTypeLabel(it) }
            // 过滤 Movie/Series/剧集 等大类占位词（常与内容不符），只保留真实类型。
            val primaryLabel = media.mediaLabel.takeIf { it.isNotBlank() && it != "订阅推荐" && !isGenericTypeLabel(it) }
            val displayGenres = (listOfNotNull(primaryLabel) + sourceGenres).distinctBy { it.lowercase() }
            val metaFields = HeroMetaFields(
                contentTypeText = displayGenres.firstOrNull(),
                genres = displayGenres,
                // TMDB runtimeText 是硬编码英文 "2h 11m"，走本地化格式化为中文（ICU）。
                runtimeText = formatHeroRuntime(media.runtimeText),
                yearText = media.year.takeIf { it.isNotBlank() },
                doubanText = media.doubanRatingText.takeIf { it.isNotBlank() },
                imdbText = media.ratingText.takeIf { it.isNotBlank() },
                ageRatingText = media.ageRating,
                statusText = null,
                languageText = null,
                secondaryHighlightText = null,
                mdbListRatings = null,
                isSeries = false
            )
            HeroMetaRow(
                fields = metaFields,
                textStyle = MaterialTheme.typography.labelMedium,
                contentColor = NuvioTheme.colors.TextPrimary,
                secondaryColor = NuvioTheme.colors.TextSecondary,
                tertiaryColor = NuvioTheme.colors.TextTertiary,
                metaSpacing = NuvioTheme.spacing.sm,
                imdbMetaSpacing = NuvioTheme.spacing.xs,
                // 画报专用：评分/年龄徽章扁平化（去白描边、降粗体、薄底色），颜色值不变。
                flatBadges = true,
                modifier = metaModifier
            )
            if (media.overview.isNotBlank()) {
                Text(
                    text = media.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = metaModifier
                )
            }
        }

        if (circularProgress) {
            // 首页：右下角小圆形进度，环中显示剩余秒数，透明度跟随背景一起淡出。
            val remaining = ceil((1f - progress.value) * intervalMs / 1000f).toInt().coerceAtLeast(0)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 48.dp)
                    .size(52.dp)
                    .graphicsLayer { alpha = backdropAlpha.value },
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    progress = { (1f - progress.value).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxSize(),
                    strokeWidth = 3.dp,
                    color = NuvioTheme.colors.FocusRing,
                    trackColor = Color(0x55FFFFFF)
                )
                Text(
                    text = remaining.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = NuvioTheme.colors.TextPrimary
                )
            }
        } else {
            // 点播页保持原样：底部整屏宽横条进度条，透明度跟随背景一起淡出。
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .graphicsLayer { alpha = backdropAlpha.value }
                    .background(Color(0x33FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                        .background(NuvioTheme.colors.FocusRing)
                )
            }
        }
    }
}
