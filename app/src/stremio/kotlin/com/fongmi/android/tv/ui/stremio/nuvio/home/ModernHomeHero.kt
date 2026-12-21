package com.fongmi.android.tv.ui.stremio.nuvio.home

import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioMotion

import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.fongmi.android.tv.ui.stremio.nuvio.LocalHeroCinematicBridge
import com.fongmi.android.tv.ui.stremio.nuvio.util.LocalRecompositionHighlighterEnabled
import com.fongmi.android.tv.ui.stremio.nuvio.util.contentTextDirection
import com.fongmi.android.tv.ui.stremio.nuvio.util.recompositionHighlighter
import coil3.request.transitionFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import com.fongmi.android.tv.ui.stremio.nuvio.components.TrailerPlayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import com.fongmi.android.tv.ui.stremio.nuvio.core.player.BackgroundTrailerRequest
import com.fongmi.android.tv.ui.stremio.nuvio.core.player.LocalBackgroundTrailerController
import com.fongmi.android.tv.ui.stremio.nuvio.components.BackgroundTrailerRequestEffect
import com.fongmi.android.tv.ui.stremio.nuvio.components.AutoScrollingText
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroAgeRatingStatusBadges
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroDoubanRating
import com.fongmi.android.tv.ui.stremio.nuvio.components.HeroTmdbRating
import com.fongmi.android.tv.ui.stremio.nuvio.components.heroAgeRatingBadgeText
import com.fongmi.android.tv.ui.stremio.nuvio.components.rememberHeroStatusBadgeText

private data class ModernHeroSecondaryMeta(
    val highlightText: String?,
    val ageRating: String?,
    val status: String?,
    val details: List<String>
)

internal data class HeroBackdropSlotPlan(
    val targetSlot: Int,
    val writeSlot: Int?,
    val snapBlendFirst: Float?,
    val targetBlend: Float,
    val isNoOp: Boolean = false
)

internal fun <T : Any> planHeroBackdropSlotTransition(
    activeSlot: Int,
    blend: Float,
    slotAModel: T?,
    slotBModel: T?,
    newModel: T,
    slotALoaded: Boolean = slotAModel != null,
    slotBLoaded: Boolean = slotBModel != null
): HeroBackdropSlotPlan {
    val activeModel = if (activeSlot == 0) slotAModel else slotBModel
    if (activeModel == newModel) {
        val targetBlend = if (activeSlot == 0) 0f else 1f
        return HeroBackdropSlotPlan(
            targetSlot = activeSlot,
            writeSlot = null,
            snapBlendFirst = null,
            targetBlend = targetBlend,
            isNoOp = blend == targetBlend
        )
    }

    val inactiveSlot = if (activeSlot == 0) 1 else 0
    val inactiveModel = if (inactiveSlot == 0) slotAModel else slotBModel
    if (inactiveModel == newModel) {
        return HeroBackdropSlotPlan(
            targetSlot = inactiveSlot,
            writeSlot = null,
            snapBlendFirst = null,
            targetBlend = if (inactiveSlot == 0) 0f else 1f
        )
    }

    val isMidFade = blend > 0f && blend < 1f
    val survivingSlot = if (isMidFade) {
        // When mid-fade, prefer keeping a non-null slot that has actually finished loading so
        // snapping never hides the only drawn image in favor of an unloaded or errored slot.
        val slotAReady = slotAModel != null && slotALoaded
        val slotBReady = slotBModel != null && slotBLoaded
        when {
            slotAReady && !slotBReady -> 0
            slotBReady && !slotAReady -> 1
            slotAModel != null && slotBModel == null -> 0
            slotBModel != null && slotAModel == null -> 1
            else -> if (blend < 0.5f) 0 else 1
        }
    } else {
        if (blend < 0.5f) 0 else 1
    }
    val targetSlot = if (survivingSlot == 0) 1 else 0
    return HeroBackdropSlotPlan(
        targetSlot = targetSlot,
        writeSlot = targetSlot,
        snapBlendFirst = if (isMidFade) (if (survivingSlot == 0) 0f else 1f) else null,
        targetBlend = if (targetSlot == 0) 0f else 1f
    )
}

internal class HeroBackdropSlotLoadState<T : Any> {
    private val lastLoaded = arrayOfNulls<Any?>(2)
    private val hasError = booleanArrayOf(false, false)

    fun onSlotAssigned(slot: Int) {
        lastLoaded[slot] = null
        hasError[slot] = false
    }

    fun onSlotSuccess(slot: Int, model: T) {
        lastLoaded[slot] = model
        hasError[slot] = false
    }

    fun onSlotError(slot: Int) {
        lastLoaded[slot] = null
        hasError[slot] = true
    }

    fun isLoaded(slot: Int, model: T): Boolean =
        !hasError[slot] && lastLoaded[slot] == model
}

internal fun isHeroBackdropReadyForTrailerRelease(
    currentDisplayedBackdrop: String?,
    trailerBackdrop: String?,
    loadedImageModel: Any?,
    currentImageModel: Any?
): Boolean = currentDisplayedBackdrop != trailerBackdrop && loadedImageModel == currentImageModel

internal class HeroBackdropSlotController<T : Any>(
    initialModel: T? = null
) {
    var slotAModel by mutableStateOf<T?>(initialModel)
        private set
    var slotBModel by mutableStateOf<T?>(null)
        private set
    var slotAGeneration by mutableIntStateOf(0)
        private set
    var slotBGeneration by mutableIntStateOf(0)
        private set
    var activeSlot: Int = 0
        private set
    var loadedImageModel by mutableStateOf<T?>(null)
        private set
    private val loadState = HeroBackdropSlotLoadState<T>()

    fun planTransition(newModel: T, blend: Float): HeroBackdropSlotPlan {
        val currentA = slotAModel
        val currentB = slotBModel
        return planHeroBackdropSlotTransition(
            activeSlot = activeSlot,
            blend = blend,
            slotAModel = currentA,
            slotBModel = currentB,
            newModel = newModel,
            slotALoaded = currentA != null && loadState.isLoaded(0, currentA),
            slotBLoaded = currentB != null && loadState.isLoaded(1, currentB)
        )
    }

    fun applyPlan(plan: HeroBackdropSlotPlan, newModel: T) {
        if (plan.writeSlot == 0) {
            loadState.onSlotAssigned(0)
            slotAModel = newModel
        } else if (plan.writeSlot == 1) {
            loadState.onSlotAssigned(1)
            slotBModel = newModel
        }
        activeSlot = plan.targetSlot
        loadedImageModel = if (loadState.isLoaded(activeSlot, newModel)) newModel else null
    }

    suspend fun applyTransition(
        newModel: T,
        currentBlend: () -> Float,
        isTrailerOverlayVisible: () -> Boolean,
        snapBlend: suspend (Float) -> Unit,
        animateBlend: suspend (Float) -> Unit
    ): HeroBackdropSlotPlan {
        val plan = planTransition(newModel, currentBlend())
        if (plan.snapBlendFirst != null && !isTrailerOverlayVisible()) {
            snapBlend(plan.snapBlendFirst)
        }
        applyPlan(plan, newModel)
        if (plan.isNoOp) return plan
        if (isTrailerOverlayVisible()) {
            snapBlend(plan.targetBlend)
        } else {
            animateBlend(plan.targetBlend)
        }
        return plan
    }

    fun onNewModel(newModel: T, blend: Float): HeroBackdropSlotPlan =
        planTransition(newModel, blend).also { applyPlan(it, newModel) }

    /**
     * 从「只有竖海报」降级切回横版大图时专用：把新图直接写入当前活动 slot，
     * 清空另一 slot 并递增 generation 强制 AsyncImage 重建（避免复用 painter 残留旧图）。
     * 不经过 crossfade——降级期间 slot 可能被竖图污染，若再 animate blend 会先露出旧图残影。
     */
    fun snapToModel(newModel: T) {
        if (activeSlot == 0) {
            loadState.onSlotAssigned(0)
            slotAModel = newModel
            slotAGeneration++
            loadState.onSlotAssigned(1)
            slotBModel = null
        } else {
            loadState.onSlotAssigned(1)
            slotBModel = newModel
            slotBGeneration++
            loadState.onSlotAssigned(0)
            slotAModel = null
        }
        loadedImageModel = newModel
    }

    fun onSuccess(slot: Int, model: T) {
        val slotModel = if (slot == 0) slotAModel else slotBModel
        if (slotModel == model) {
            loadState.onSlotSuccess(slot, model)
            if (activeSlot == slot) {
                loadedImageModel = model
            }
        }
    }

    fun onError(slot: Int, model: T) {
        val slotModel = if (slot == 0) slotAModel else slotBModel
        if (slotModel == model) {
            loadState.onSlotError(slot)
            if (activeSlot == slot || loadedImageModel == model) {
                loadedImageModel = null
            }
            if (slot == 0) {
                slotAModel = null
                slotAGeneration++
            } else {
                slotBModel = null
                slotBGeneration++
            }
        }
    }

    fun isReadyForRelease(
        currentDisplayedBackdrop: String?,
        trailerBackdrop: String?,
        currentImageModel: T?
    ): Boolean = isHeroBackdropReadyForTrailerRelease(
        currentDisplayedBackdrop = currentDisplayedBackdrop,
        trailerBackdrop = trailerBackdrop,
        loadedImageModel = loadedImageModel,
        currentImageModel = currentImageModel
    )
}

@Composable
internal fun ModernHeroScene(
    state: () -> ModernHeroSceneState,
    isFullScreen: () -> Boolean,
    bgColor: Color,
    modifier: Modifier,
    requestWidthPx: Int,
    requestHeightPx: Int,
    onTrailerEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit,
    onImageReady: () -> Unit = {}
) {
    // posterOnlyFallback 已在 state 构造时用 resolvedHero 算好（preview 在补齐期是 null，不可靠）。
    // 仅竖版 poster 兜底时走磨砂背景 + 右侧前景卡片，与详情页/画报模式降级保持一致。
    // 必须传 lambda 而非 composition 阶段的普通值：首页为性能做了重组隔离，
    // Hero 数据变化时本函数不重组，普通值会一直是旧的 null，导致降级永不生效。
    ModernHeroMediaLayer(
        heroBackdrop = { state().heroBackdrop },
        heroPosterFallback = { state().posterOnlyFallback },
        enrichmentActive = { state().enrichmentActive },
        shouldPlayHeroTrailer = { state().shouldPlayTrailer },
        heroTrailerFirstFrameRendered = { state().trailerFirstFrameRendered },
        heroTrailerUrl = { state().trailerUrl },
        heroTrailerAudioUrl = { state().trailerAudioUrl },
        heroTrailerPlaybackKey = { state().trailerPlaybackKey },
        muted = { state().trailerMuted },
        isFullScreen = isFullScreen,
        onTrailerEnded = onTrailerEnded,
        onFirstFrameRendered = onFirstFrameRendered,
        onImageReady = onImageReady,
        modifier = modifier,
        requestWidthPx = requestWidthPx,
        requestHeightPx = requestHeightPx
    )
    ModernHeroGradientLayer(
        bgColor = bgColor,
        isFullScreen = isFullScreen,
        modifier = modifier
    )
}

@Composable
internal fun ModernHeroMediaLayer(
    heroBackdrop: () -> String?,
    heroPosterFallback: () -> String? = { null },
    enrichmentActive: () -> Boolean,
    shouldPlayHeroTrailer: () -> Boolean,
    heroTrailerFirstFrameRendered: () -> Boolean,
    heroTrailerUrl: () -> String?,
    heroTrailerAudioUrl: () -> String?,
    heroTrailerPlaybackKey: () -> String?,
    muted: () -> Boolean,
    isFullScreen: () -> Boolean,
    onTrailerEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit,
    onImageReady: () -> Unit = {},
    modifier: Modifier,
    requestWidthPx: Int,
    requestHeightPx: Int
) {
    val latestShouldPlayHeroTrailer = rememberUpdatedState(shouldPlayHeroTrailer)
    val latestOnImageReady = rememberUpdatedState(onImageReady)
    val latestHeroTrailerFirstFrameRendered = rememberUpdatedState(heroTrailerFirstFrameRendered)
    val latestHeroBackdrop = rememberUpdatedState(heroBackdrop)
    val latestHeroPosterFallback = rememberUpdatedState(heroPosterFallback)
    val latestEnrichmentActive = rememberUpdatedState(enrichmentActive)
    val shouldPlay by remember { derivedStateOf { latestShouldPlayHeroTrailer.value() } }
    val trailerRendered by remember { derivedStateOf { latestHeroTrailerFirstFrameRendered.value() } }
    val transitionProgressState = remember { Animatable(0f) }
    var trailerBackdrop by remember { mutableStateOf<String?>(null) }
    var releasingTrailer by remember { mutableStateOf(false) }
    var trailerVisible by remember { mutableStateOf(false) }
    LaunchedEffect(transitionProgressState) {
        snapshotFlow { transitionProgressState.value > 0f }
            .collect { visible -> trailerVisible = visible }
    }
    val backgroundTrailerController = LocalBackgroundTrailerController.current
    val retainedRequest = remember { arrayOfNulls<BackgroundTrailerRequest>(1) }
    val localContext = LocalContext.current

    // Backdrop URL is managed upstream (heroSceneStateLambda freezes it
    // during rapid nav / scroll). Only update when enrichment is not active.
    val rawBackdrop by remember { derivedStateOf { latestHeroBackdrop.value() } }
    val enriching by remember { derivedStateOf { latestEnrichmentActive.value() } }
    // Seeded from the last displayed backdrop so returning from Details does not flash. The seed is
    // reset when a nav session ends and when HomeViewModel starts a new Home session, so a profile
    // switch starts from the neutral background.
    // Do NOT seed from rawBackdrop here: on the very first Hero during enrichment, rawBackdrop is the
    // un-enriched addon poster (a portrait image that would be stretched). With a null seed, the
    // enrichment period shows the gradient base underneath; the real backdrop lands once enrichment
    // completes (or the poster fallback takes over if enrichment fails).
    val displayedBackdropRef = remember { arrayOf(HeroBackdropState.lastDisplayedUrl) }
    val displayedBackdrop = if (rawBackdrop != null && !enriching) {
        rawBackdrop!!.also { displayedBackdropRef[0] = it }
    } else {
        displayedBackdropRef[0]
    }
    val imageModel = remember(
        localContext,
        displayedBackdrop,
        requestWidthPx,
        requestHeightPx
    ) {
        displayedBackdrop?.let { rawUrl ->
            ImageRequest.Builder(localContext)
                .data(rawUrl)
                .size(width = requestWidthPx, height = requestHeightPx)
                .build()
        }
    }
    val currentImageModel by rememberUpdatedState(imageModel)
    val currentDisplayedBackdrop by rememberUpdatedState(displayedBackdrop)
    // Persistent 2-slot A/B ping-pong layers keep AsyncImagePainter alive across focus moves
    // and crossfade strictly inside graphicsLayer draw phase (0 painter teardowns, 0 black flashes).
    val slotController = remember { HeroBackdropSlotController<ImageRequest>(initialModel = imageModel) }
    val backdropBlend = remember { Animatable(0f) }
    // 降级期间（只有竖海报）双缓冲层不渲染，但 imageModel 仍会变（竖海报 URL）。
    // 若此时照常 applyTransition，竖图会写进 slot，切回横图时先露残影再 crossfade。
    // 因此降级期间跳过 slot 更新；恢复的第一次直接 snap 到新横图（无 crossfade、无残影）。
    var wasFallback by remember { mutableStateOf(false) }
    // 关键：LaunchedEffect 是异步的，切回横图的第一帧 fallback 已变 null、双缓冲层条件已满足，
    // 但 snap 还没执行，slot 里残留的旧大图会被渲染出来（大A→小B→大C 时闪大A）。
    // 用同步可读的 restoringFallbackUrl 让降级层多留一帧、双缓冲层延迟到 snap 完成后再渲染。
    var restoringFallbackUrl by remember { mutableStateOf<String?>(null) }
    // Crossfade between the frosted-poster fallback layer and the real backdrop layers.
    // 0f = fallback fully visible, 1f = backdrop fully visible. Kept separate from backdropBlend
    // (which crossfades the two A/B slots) so the fallback↔backdrop transition can fade smoothly
    // without disturbing the slot machinery that prevents ghosting.
    val fallbackCrossfade = remember { Animatable(1f) }
    LaunchedEffect(imageModel) {
        // latestHeroPosterFallback 是 rememberUpdatedState，此处读到的是本次重组的最新值。
        val fallbackNow = latestHeroPosterFallback.value()
        if (fallbackNow != null) {
            wasFallback = true
            restoringFallbackUrl = fallbackNow
            fallbackCrossfade.snapTo(0f)
            return@LaunchedEffect
        }
        if (imageModel == null) return@LaunchedEffect
        if (wasFallback) {
            wasFallback = false
            slotController.snapToModel(imageModel)
            backdropBlend.snapTo(if (slotController.activeSlot == 0) 0f else 1f)
            // Fade the frosted poster out and the freshly-snapped real backdrop in together,
            // then release the gate so the fallback layer unmounts. Keeping restoringFallbackUrl
            // set during the fade is what keeps the old ghost from flashing through.
            // try/finally: if a new switch cancels this effect mid-fade, still release the gate
            // and settle the crossfade — otherwise the gate would stay stuck and the Hero would
            // be permanently frozen on the fallback layer. A new fallback switch re-sets the gate
            // in its own branch, so clearing here is always safe.
            try {
                fallbackCrossfade.animateTo(1f, tween(durationMillis = 220))
            } finally {
                restoringFallbackUrl = null
                fallbackCrossfade.snapTo(1f)
            }
            return@LaunchedEffect
        }
        slotController.applyTransition(
            newModel = imageModel,
            currentBlend = { backdropBlend.value },
            isTrailerOverlayVisible = { transitionProgressState.value > 0f },
            snapBlend = { target -> backdropBlend.snapTo(target) },
            animateBlend = { target ->
                backdropBlend.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.overlay)
                )
            }
        )
    }
    // Keep HeroBackdropState in sync for navigation transitions.
    LaunchedEffect(displayedBackdrop) {
        displayedBackdrop?.let { HeroBackdropState.update(it) }
    }
    LaunchedEffect(shouldPlay && trailerRendered) {
        if (shouldPlay && trailerRendered) {
            trailerBackdrop = displayedBackdrop
            transitionProgressState.animateTo(1f, tween(durationMillis = 480))
            return@LaunchedEffect
        }
        if (transitionProgressState.value == 0f) return@LaunchedEffect
        if (backgroundTrailerController == null) {
            transitionProgressState.animateTo(0f, tween(durationMillis = 480))
            return@LaunchedEffect
        }
        releasingTrailer = true
        try {
            withTimeoutOrNull(HERO_TRAILER_HOLD_MS) {
                snapshotFlow {
                    slotController.isReadyForRelease(
                        currentDisplayedBackdrop = currentDisplayedBackdrop,
                        trailerBackdrop = trailerBackdrop,
                        currentImageModel = currentImageModel
                    )
                }.first { it }
            }
            transitionProgressState.animateTo(0f, tween(durationMillis = NuvioMotion.tokens.durations.overlay))
            delay(HERO_TRAILER_RELEASE_DELAY_MS)
        } finally {
            releasingTrailer = false
        }
    }

    var heroMediaRect by remember { mutableStateOf<Rect?>(null) }
    // 桥接：把 Hero 背景图的窗口矩形与当前图片 URL 抛给首页，用于画报「原位放大」。
    val heroCinematicBridge = LocalHeroCinematicBridge.current
    LaunchedEffect(heroMediaRect, displayedBackdrop) {
        heroCinematicBridge.rect = heroMediaRect
        heroCinematicBridge.backdropUrl = displayedBackdrop
    }
    // 直接读取最新 lambda（ModernHeroScene 每次重组都会重算并传入新值），
    // 不用 derivedStateOf —— 这里读的是普通 lambda 而非 snapshot state，derivedStateOf 不会重算。
    val posterFallback = latestHeroPosterFallback.value()
    Box(
        modifier = modifier.onGloballyPositioned { coordinates ->
            val rect = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
            if (heroMediaRect != rect) heroMediaRect = rect
        }
    ) {
        // 仅 poster 兜底（无横版 backdrop）时，用磨砂背景 + 前景卡片，与详情页/画报模式一致。
        // 双缓冲层此时渲染同一张 poster 会拉伸成横幅，故降级时跳过双缓冲层。
        val fallback = posterFallback
        // 恢复期降级层继续显示旧竖海报，直到 snap 完成（restoringFallbackUrl 清空）。
        // 这样切回横图的第一帧不会露出双缓冲 slot 里残留的上一张横图。
        val effectiveFallback = fallback ?: restoringFallbackUrl
        // 交叉淡入期间降级层逐渐透明；非恢复期(稳态降级)恒为 1。
        val fallbackLayerAlpha = 1f - fallbackCrossfade.value
        if (effectiveFallback != null && fallbackLayerAlpha > 0f) {
            // key(effectiveFallback) 强制每张降级图用独立实例：否则 AsyncImage 在 url 变化时复用同一个
            // painter，Coil 会保留上一张已加载的图直到新图就绪，切下一张时出现「上一张残影」。
            // 与双缓冲层的 key(slotGeneration) 同理，切换时干净换图、不残留。
            key(effectiveFallback) {
                Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fallbackLayerAlpha }) {
                    com.fongmi.android.tv.ui.stremio.nuvio.components.FrostedBackdropImage(
                        url = effectiveFallback,
                        modifier = Modifier.fillMaxSize(),
                        onSuccess = { latestOnImageReady.value() }
                    )
                }
            }
            val fullVal = isFullScreen()
            val cardW = if (fullVal) 280 else 180
            val cardH = if (fullVal) 410 else 264
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val endPad = (cfg.screenWidthDp * 0.28f - cardW / 2f).coerceAtLeast(48f).dp
            key(effectiveFallback) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = endPad)
                        .size(width = cardW.dp, height = cardH.dp)
                        .graphicsLayer { alpha = fallbackLayerAlpha * (1f - transitionProgressState.value) }
                ) {
                    com.fongmi.android.tv.ui.stremio.nuvio.components.ForegroundPosterCard(
                        url = effectiveFallback,
                        contentDescription = null
                    )
                }
            }
        }
        // 双缓冲层：除降级态外，恢复期也必须等到 snap 完成才渲染，避免残留旧图闪现。
        // 交叉淡入期间(fallbackCrossfade>0)也渲染，与新 snap 的大图一起淡入。
        val showBuffered = (fallback == null && restoringFallbackUrl == null) ||
            (restoringFallbackUrl != null && fallbackCrossfade.value > 0f)
        val currentSlotAModel = slotController.slotAModel
        if (currentSlotAModel != null && showBuffered) {
            key(slotController.slotAGeneration) {
                AsyncImage(
                    model = currentSlotAModel,
                    contentDescription = null,
                    onSuccess = {
                        slotController.onSuccess(0, currentSlotAModel)
                        latestOnImageReady.value()
                    },
                    onError = { slotController.onError(0, currentSlotAModel) },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = (1f - backdropBlend.value) * (1f - transitionProgressState.value) * fallbackCrossfade.value
                        },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }
        }
        val currentSlotBModel = slotController.slotBModel
        if (currentSlotBModel != null && showBuffered) {
            key(slotController.slotBGeneration) {
                AsyncImage(
                    model = currentSlotBModel,
                    contentDescription = null,
                    onSuccess = {
                        slotController.onSuccess(1, currentSlotBModel)
                        latestOnImageReady.value()
                    },
                    onError = { slotController.onError(1, currentSlotBModel) },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = backdropBlend.value * (1f - transitionProgressState.value) * fallbackCrossfade.value
                        },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }
        }
        if (backgroundTrailerController != null) {
            val fullScreenVal = isFullScreen()
            val mediaRect = heroMediaRect
            val trailerUrlVal = if (shouldPlay && (fullScreenVal || mediaRect != null)) heroTrailerUrl() else null
            val audioUrlVal = if (trailerUrlVal != null) heroTrailerAudioUrl() else null
            val mutedVal = if (trailerUrlVal != null) muted() else false
            val latestOnTrailerEnded by rememberUpdatedState(onTrailerEnded)
            val latestOnFirstFrameRendered by rememberUpdatedState(onFirstFrameRendered)
            val request = remember(trailerUrlVal, audioUrlVal, mutedVal, fullScreenVal, mediaRect) {
                trailerUrlVal?.let { url ->
                    BackgroundTrailerRequest(
                        videoUrl = url,
                        audioUrl = audioUrlVal,
                        muted = mutedVal,
                        autoCropLetterbox = fullScreenVal,
                        bounds = if (fullScreenVal) null else mediaRect,
                        overscanZoom = if (fullScreenVal) 1f else MODERN_TRAILER_OVERSCAN_ZOOM,
                        alpha = { if (releasingTrailer) 1f else transitionProgressState.value },
                        onEnded = { latestOnTrailerEnded() },
                        onFirstFrameRendered = { latestOnFirstFrameRendered() }
                    )
                }
            }
            val keepRetainedRequest = trailerVisible || releasingTrailer
            if (request != null) {
                retainedRequest[0] = request
            } else if (!keepRetainedRequest) {
                retainedRequest[0] = null
            } else if (releasingTrailer) {
                retainedRequest[0] = retainedRequest[0]?.let { if (it.isPaused) it else it.paused() }
            }
            BackgroundTrailerRequestEffect(
                controller = backgroundTrailerController,
                owner = HOME_HERO_TRAILER_OWNER,
                request = request ?: retainedRequest[0]?.takeIf { keepRetainedRequest }
            )
        } else if (shouldPlay) {
            val trailerUrlVal = heroTrailerUrl()
            val playbackKeyVal = heroTrailerPlaybackKey()
            val audioUrlVal = heroTrailerAudioUrl()
            val mutedVal = muted()
            key(playbackKeyVal ?: trailerUrlVal) {
                TrailerPlayer(
                    trailerUrl = trailerUrlVal,
                    trailerAudioUrl = audioUrlVal,
                    isPlaying = true,
                    onEnded = onTrailerEnded,
                    onFirstFrameRendered = onFirstFrameRendered,
                    muted = mutedVal,
                    cropToFill = true,
                    overscanZoom = MODERN_TRAILER_OVERSCAN_ZOOM,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = transitionProgressState.value
                        }
                )
            }
        }
    }
}

@Composable
internal fun ModernHeroGradientLayer(
    bgColor: Color,
    isFullScreen: () -> Boolean,
    modifier: Modifier
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val fullScreen = isFullScreen()
                val horizontalFadeEndX = size.width * if (fullScreen) 0.65f else 0.45f
                val colorStops = if (fullScreen) {
                    arrayOf(
                        0.0f to bgColor,
                        0.22f to bgColor.copy(alpha = 0.90f),
                        0.46f to bgColor.copy(alpha = 0.80f),
                        0.76f to bgColor.copy(alpha = 0.42f),
                        1.0f to Color.Transparent
                    )
                } else {
                    arrayOf(
                        0.0f to bgColor,
                        0.22f to bgColor.copy(alpha = 0.86f),
                        0.46f to bgColor.copy(alpha = 0.56f),
                        0.76f to bgColor.copy(alpha = 0.16f),
                        1.0f to Color.Transparent
                    )
                }
                val horizontalGradient = if (isRtl) {
                    Brush.horizontalGradient(
                        colorStops = colorStops,
                        startX = size.width,
                        endX = size.width - horizontalFadeEndX
                    )
                } else {
                    Brush.horizontalGradient(
                        colorStops = colorStops,
                        startX = 0f,
                        endX = horizontalFadeEndX
                    )
                }

                val bottomStripStartY = size.height * if (fullScreen) 0.64f else 0.82f
                val verticalGradient = Brush.verticalGradient(
                    colorStops = if (fullScreen) {
                        arrayOf(
                            0.0f to Color.Transparent,
                            0.30f to bgColor.copy(alpha = 0.35f),
                            0.60f to bgColor.copy(alpha = 0.75f),
                            1.0f to bgColor
                        )
                    } else {
                        arrayOf(
                            0.0f to Color.Transparent,
                            0.40f to bgColor.copy(alpha = 0.25f),
                            0.75f to bgColor.copy(alpha = 0.65f),
                            1.0f to bgColor
                        )
                    },
                    startY = bottomStripStartY,
                    endY = size.height
                )

                onDrawBehind {
                    // 1. Horizontal fade (reversed in RTL)
                    val rectLeft = if (isRtl) size.width - horizontalFadeEndX else 0f
                    drawRect(
                        brush = horizontalGradient,
                        topLeft = Offset(rectLeft, 0f),
                        size = Size(horizontalFadeEndX, size.height)
                    )
                    
                    // 2. Bottom vertical strip
                    drawRect(
                        brush = verticalGradient,
                        topLeft = Offset(0f, bottomStripStartY),
                        size = Size(size.width, size.height - bottomStripStartY)
                    )
                }
            }
    )
}

@Composable
internal fun HeroTitleBlock(
    previewProvider: () -> HeroPreview?,
    enrichmentActive: () -> Boolean = { false },
    portraitMode: Boolean,
    showImdbRatings: Boolean,
    mdbListShowOnHero: Boolean = false,
    mdbListRatingOrder: List<String> = com.fongmi.android.tv.ui.stremio.nuvio.model.MDBListSettings.DEFAULT_RATING_ORDER,
    trailerPlaying: () -> Boolean = { false },
    descriptionAutoScrollEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    // The providers read hero state that is rewritten on every focus move, often with an equal
    // value. Deriving the pair recomposes this block only when what it shows actually changes.
    val latestPreviewProvider = rememberUpdatedState(previewProvider)
    val latestEnrichmentActive = rememberUpdatedState(enrichmentActive)
    val displayInputs by remember {
        derivedStateOf { latestPreviewProvider.value() to latestEnrichmentActive.value() }
    }
    val currentPreview = displayInputs.first
    val isEnriching = displayInputs.second
    
    var stablePreview by remember { mutableStateOf<HeroPreview?>(null) }

    LaunchedEffect(Unit) {
        snapshotFlow { Pair(latestPreviewProvider.value(), latestEnrichmentActive.value()) }.collect { (p, e) ->
            if (!e && p != null) {
                if (stablePreview != p) stablePreview = p
            } else if (e) {
                if (stablePreview != null) stablePreview = null
            }
        }
    }

    val displayPreview = if (!isEnriching && currentPreview != null) currentPreview else stablePreview
    if (displayPreview == null) return
    
    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomStart
    ) {
        HeroTitleContent(
            previewProvider = { displayPreview },
            portraitMode = portraitMode,
            showImdbRatings = showImdbRatings,
            mdbListShowOnHero = mdbListShowOnHero,
            mdbListRatingOrder = mdbListRatingOrder,
            trailerPlaying = trailerPlaying,
            descriptionAutoScrollEnabled = descriptionAutoScrollEnabled
        )
    }
}

@Composable
private fun HeroTitleContent(
    previewProvider: () -> HeroPreview?,
    portraitMode: Boolean,
    showImdbRatings: Boolean,
    mdbListShowOnHero: Boolean = false,
    mdbListRatingOrder: List<String> = com.fongmi.android.tv.ui.stremio.nuvio.model.MDBListSettings.DEFAULT_RATING_ORDER,
    trailerPlaying: () -> Boolean = { false },
    descriptionAutoScrollEnabled: Boolean = false
) {
    val preview = previewProvider() ?: return
    val highlighterEnabled = LocalRecompositionHighlighterEnabled.current
    val descriptionMaxLines = 3
    val descriptionScale = if (portraitMode) 0.90f else 1f
    val titleScale = if (portraitMode) 0.92f else 1f
    val metaScale = 1f
    val titleSpacing = NuvioTheme.spacing.sm * titleScale
    val metaSpacing = NuvioTheme.spacing.sm * metaScale
    val imdbMetaSpacing = NuvioTheme.spacing.xs * metaScale
    val context = LocalContext.current
    val density = LocalDensity.current
    val headlineLarge = MaterialTheme.typography.headlineLarge
    val labelMedium = MaterialTheme.typography.labelMedium
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val logoMaxWidthPx = remember(density) { with(density) { 220.dp.roundToPx() } }
    val logoHeightPx = remember(density) { with(density) { 100.dp.roundToPx() } }

    val logoModel = remember(context, preview.logo, logoMaxWidthPx, logoHeightPx) {
        preview.logo?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(true)
                .size(width = logoMaxWidthPx, height = logoHeightPx)
                .build()
        }
    }
    // Same idea as in HeroTitleBlock: only a flip of the result should recompose this content.
    val latestTrailerPlaying = rememberUpdatedState(trailerPlaying)
    val trailerPlayingValue by remember { derivedStateOf { latestTrailerPlaying.value() } }
    val metaAlpha by animateFloatAsState(
        targetValue = if (trailerPlayingValue) 0f else 1f,
        animationSpec = tween(durationMillis = 480),
        label = "heroMetaFade"
    )
    val scaledTitleStyle = remember(headlineLarge, titleScale) {
        headlineLarge.copy(
            fontSize = headlineLarge.fontSize * titleScale,
            lineHeight = headlineLarge.lineHeight * titleScale
        )
    }
    val scaledDescriptionStyle = remember(bodyMedium, descriptionScale) {
        bodyMedium.copy(
            fontSize = bodyMedium.fontSize * descriptionScale,
            lineHeight = bodyMedium.lineHeight * descriptionScale
        )
    }

    Column(
        modifier = if (highlighterEnabled) Modifier.recompositionHighlighter() else Modifier,
        verticalArrangement = Arrangement.spacedBy(titleSpacing)
    ) {
        var logoLoadFailed by remember(preview.logo) { mutableStateOf(false) }
        val showLogo = !preview.logo.isNullOrBlank() && !logoLoadFailed
        if (showLogo) {
            AsyncImage(
                model = logoModel,
                contentDescription = preview.title,
                onError = { logoLoadFailed = true },
                modifier = Modifier
                    .height(100.dp)
                    .widthIn(min = 100.dp, max = 220.dp)
                    .fillMaxWidth(),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart
            )
        } else if (preview.title.isNotBlank()) {
            NuvioFastText(
                text = preview.title,
                style = scaledTitleStyle,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        val localizedStatus = rememberHeroStatusBadgeText(preview.statusText, preview.isSeries)
        val secondaryMeta = remember(
            preview.secondaryHighlightText,
            preview.ageRatingText,
            localizedStatus,
            preview.languageText
        ) {
            ModernHeroSecondaryMeta(
                highlightText = preview.secondaryHighlightText?.trim()?.takeIf { it.isNotBlank() },
                ageRating = heroAgeRatingBadgeText(preview.ageRatingText),
                status = localizedStatus,
                details = buildList {
                    preview.languageText?.trim()?.takeIf { it.isNotBlank() }?.let(::add)
                }
            )
        }

        val secondaryHighlightText = secondaryMeta.highlightText
        val ageRatingBadge = secondaryMeta.ageRating
        val statusBadge = secondaryMeta.status
        val secondaryDetails = secondaryMeta.details
        val hasSecondaryBadge = ageRatingBadge != null || statusBadge != null
        val hasImdbRatingForLayout = !preview.imdbText.isNullOrBlank()
        val hasMdbListRatings = mdbListShowOnHero && preview.mdbListRatings != null && !preview.mdbListRatings.isEmpty()
        // When MDBList ratings are shown, don't reserve space for standalone IMDb badge.
        val reserveImdbInPrimary = !hasMdbListRatings && !preview.isSeries && !hasSecondaryBadge && hasImdbRatingForLayout
        val reserveImdbInPrimaryWithHighlight = reserveImdbInPrimary && secondaryHighlightText == null
        val reserveImdbInSecondary = !hasMdbListRatings && hasImdbRatingForLayout &&
            (preview.isSeries || hasSecondaryBadge || secondaryHighlightText != null)
        val showImdbInPrimaryWithHighlight = showImdbRatings && reserveImdbInPrimaryWithHighlight
        val showImdbInSecondary = showImdbRatings && reserveImdbInSecondary
        // 豆瓣评分来自订阅源，独立于 IMDb 显示开关，有分数就展示。
        val hasDouban = !preview.doubanText.isNullOrBlank()

        // 类型、分级、IMDb(TMDB)、豆瓣等评分信息全部放在同一行；只在段与段之间加分隔点。
        val leadingMetaText = remember(preview.contentTypeText, preview.genres, context) {
            buildList {
                preview.contentTypeText?.takeIf {
                    it.isNotBlank() && !com.fongmi.android.tv.ui.stremio.nuvio.util.isGenericTypeLabel(it)
                }?.let(::add)
                // 类别已用 genres[0]，这里从第 2 个开始，避免「综艺 • 综艺」重复。
                preview.genres.drop(1).firstOrNull()?.takeIf { it.isNotBlank() }?.let { genre ->
                    add(com.fongmi.android.tv.ui.stremio.nuvio.util.localizedGenreLabel(context, genre))
                }
            }.joinToString(separator = " • ")
        }
        val runtimeText = preview.runtimeText
        val yearText = preview.yearText
        val semiBoldLabelMedium = remember(labelMedium) { labelMedium.copy(fontWeight = FontWeight.SemiBold) }

        val metaSegments = buildList<@Composable androidx.compose.foundation.layout.RowScope.() -> Unit> {
            if (leadingMetaText.isNotBlank()) add {
                NuvioFastText(
                    text = leadingMetaText,
                    style = labelMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (!runtimeText.isNullOrBlank()) add {
                NuvioFastText(text = runtimeText, style = labelMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
            }
            if (!yearText.isNullOrBlank()) add {
                NuvioFastText(text = yearText, style = labelMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
            }
            if (hasDouban) add {
                HeroDoubanRating(
                    score = preview.doubanText.orEmpty(),
                    textStyle = labelMedium,
                    contentColor = NuvioTheme.colors.TextPrimary,
                    flat = true
                )
            }
            secondaryHighlightText?.let { text -> add {
                NuvioFastText(text = text, style = semiBoldLabelMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } }
            if (ageRatingBadge != null || statusBadge != null) add {
                HeroAgeRatingStatusBadges(
                    ageRatingBadge = ageRatingBadge,
                    statusBadge = statusBadge,
                    textStyle = labelMedium,
                    contentColor = NuvioTheme.colors.TextPrimary,
                    flat = true
                )
            }
            if (showImdbRatings && hasImdbRatingForLayout) add {
                HeroImdbMeta(
                    imdbText = preview.imdbText.orEmpty(),
                    textStyle = labelMedium,
                    textColor = NuvioTheme.colors.TextSecondary,
                    logoSize = NuvioTheme.spacing.xl * metaScale,
                    spacing = imdbMetaSpacing,
                    flat = true
                )
            }
            secondaryDetails.forEach { value -> add {
                NuvioFastText(text = value, style = labelMedium, color = NuvioTheme.colors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } }
            if (showImdbRatings && hasMdbListRatings) add {
                com.fongmi.android.tv.ui.stremio.nuvio.components.MDBListRatingsRow(
                    ratings = preview.mdbListRatings!!,
                    maxItems = 3,
                    order = mdbListRatingOrder
                )
            }
        }

        if (metaSegments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = metaAlpha },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metaSpacing)
            ) {
                metaSegments.forEachIndexed { index, segment ->
                    if (index > 0) HeroMetaDivider(metaScale)
                    segment()
                }
            }
        }

        // 简介区固定三行高度：完整显示三行文字，没有介绍文字时也占位，避免不同条目之间布局跳动。
        val descriptionText = preview.description?.takeIf { it.isNotBlank() }.orEmpty()
        val descriptionLineHeight = scaledDescriptionStyle.lineHeight.let {
            if (it != androidx.compose.ui.unit.TextUnit.Unspecified) it else scaledDescriptionStyle.fontSize * 1.4f
        }
        val descriptionFixedHeight = with(density) { (descriptionLineHeight * descriptionMaxLines).toDp() }
        val descriptionStyle = remember(descriptionText, scaledDescriptionStyle) {
            scaledDescriptionStyle.copy(textDirection = descriptionText.contentTextDirection())
        }
        AutoScrollingText(
            text = descriptionText,
            style = descriptionStyle,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = descriptionMaxLines,
            autoScrollEnabled = descriptionAutoScrollEnabled,
            paused = trailerPlaying,
            modifier = Modifier
                .height(descriptionFixedHeight)
                .graphicsLayer { alpha = metaAlpha }
        )
    }
}

@Composable
private fun HeroImdbMeta(
    imdbText: String,
    textStyle: androidx.compose.ui.text.TextStyle,
    textColor: Color,
    logoSize: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
    visible: Boolean = true,
    flat: Boolean = false
) {
    // 这个分数实际来自 TMDB vote_average，按 cattv 风格用 TMDB 品牌标展示。
    Box(
        modifier = Modifier
            .graphicsLayer { alpha = if (visible) 1f else 0f }
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
    ) {
        HeroTmdbRating(score = imdbText, textStyle = textStyle, contentColor = textColor, flat = flat)
    }
}

@Composable
private fun HeroMetaDivider(
    scale: Float,
    visible: Boolean = true
) {
    Box(
        modifier = Modifier
            .size((NuvioTheme.spacing.xs * scale).coerceAtLeast(NuvioTheme.spacing.xxs))
            .clip(RoundedCornerShape(percent = 50))
            .graphicsLayer { alpha = if (visible) 1f else 0f }
            .background(NuvioTheme.colors.TextTertiary.copy(alpha = 0.78f))
    )
}

internal const val HOME_HERO_TRAILER_OWNER = "home_hero"
private const val HERO_TRAILER_HOLD_MS = 700L
private const val HERO_TRAILER_RELEASE_DELAY_MS = 1000L
