package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
// matchParentSize replaced by fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.util.BlurTransformation

private val FrostedCornerRadius = 20.dp

/**
 * 磨砂背景：把竖版海报放大铺底并做高斯模糊，作为缺失大海报(backdrop)时的全屏背景。
 * 使用项目已有的 [BlurTransformation]（stack blur，跨 API、带降采样），结果由 Coil 内存缓存复用，
 * 因此同一张海报在切走再切回时不会重新计算模糊。
 *
 * 模糊只在图片加载时算一次；运镜由调用方通过 [modifier] 的 graphicsLayer 控制，不逐帧重算。
 */
@Composable
fun FrostedBackdropImage(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    blurRadius: Int = 64,
    onSuccess: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val requestWidth = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    }
    val requestHeight = remember(configuration.screenHeightDp, density) {
        with(density) { configuration.screenHeightDp.dp.roundToPx() }.coerceAtLeast(1)
    }
    val model = remember(context, url, requestWidth, requestHeight, blurRadius) {
        ImageRequest.Builder(context)
            .data(url)
            .size(width = requestWidth, height = requestHeight)
            .transformations(BlurTransformation(radius = blurRadius, downscale = 4))
            .build()
    }
    AsyncImage(
        model = model,
        imageLoader = StremioImageLoader.get(context),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        alignment = Alignment.Center,
        onSuccess = { onSuccess?.invoke() },
        modifier = modifier
    )
}

/**
 * 前景竖海报卡片：清晰海报 + 身后双层错位叠影 + 双层玻璃质感边框 + 底部溶解渐隐。
 * 放在右侧垂直居中，作为"无大海报"时画面里的实体锚点。
 *
 * 淡入淡出 / 入场上浮 / 呼吸缩放由调用方通过 [modifier] 的 graphicsLayer 驱动（绘制阶段读取，
 * 不触发重组）；边框为静态绘制，不参与动画、不触发重组。
 */
@Composable
fun ForegroundPosterCard(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val imageLoader = StremioImageLoader.get(context)
    val shape = remember { RoundedCornerShape(FrostedCornerRadius) }
    val cornerPx = with(LocalDensity.current) { FrostedCornerRadius.toPx() }

    Box(modifier = modifier) {
        // 后面那层：黑色透明径向渐变模拟高斯模糊阴影（API 28 无 Modifier.blur，纯绘制跨 API 通用）。
        // 保留右移 + 下移 + 倾斜的叠放层次，边缘由径向渐变自然羽化，底部同步沉入背景、无硬边。
        Box(
            modifier = Modifier
                .offset(x = 30.dp, y = 24.dp)
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = 9f
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithCache {
                    val radius = CornerRadius(cornerPx)
                    // 中心柔和黑 → 边缘全透明，模拟模糊后的柔和暗影。
                    val shadow = Brush.radialGradient(
                        colors = listOf(
                            Color(0xA6000000),
                            Color(0x6E000000),
                            Color(0x2E000000),
                            Color(0x00000000)
                        ),
                        center = Offset(size.width * 0.46f, size.height * 0.42f),
                        radius = size.maxDimension * 0.78f
                    )
                    // 底部与主海报同步渐隐：从 55% 高度开始向下擦除 alpha，
                    // 让叠影层同样"慢慢沉入背景"，不出现硬边。
                    val fade = Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black
                    )
                    onDrawWithContent {
                        drawRoundRect(
                            brush = shadow,
                            cornerRadius = radius
                        )
                        drawRect(fade, blendMode = BlendMode.DstOut)
                    }
                }
        )
        // 主海报放进离屏层，底部用 DstOut 擦除 alpha，"慢慢沉入背景"。
        // 阴影由身后那层黑色径向渐变的叠影层承担，不再单独绘制。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val fade = Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(fade, blendMode = BlendMode.DstOut)
                    }
                }
        ) {
            // 主海报：正常摆放、清晰，不加压暗、不加白色覆盖。
            AsyncImage(
                model = url,
                imageLoader = imageLoader,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(shape)
            )
            // 玻璃边框：加宽的冷白半透明描边（斜向明暗）+ 内侧细高光 + 最外侧深色收边。
            // drawWithCache builds the draw commands once per size change; plain drawBehind
            // rebuilt all three gradients/strokes on every recomposition even when unchanged.
            Box(
                modifier = Modifier.fillMaxSize().drawWithCache {
                    val radius = CornerRadius(cornerPx)
                    val diagonal = Offset(size.width, size.height)
                    val outerStroke = 3.dp.toPx()
                    val inner = 4.dp.toPx()
                    val innerStroke = 1.dp.toPx()
                    val outer = 1.dp.toPx()
                    val outerBrush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xF2FFFFFF),
                            Color(0x9EFFFFFF),
                            Color(0x6EFFFFFF),
                            Color(0xC8FFFFFF)
                        ),
                        start = Offset.Zero,
                        end = diagonal
                    )
                    onDrawBehind {
                        // 外层：加宽冷白描边，斜向明暗交替，模拟玻璃边缘反光。
                        drawRoundRect(
                            brush = outerBrush,
                            cornerRadius = radius,
                            style = Stroke(outerStroke)
                        )
                        // 内侧细高光：贴着内缘的一道亮线，强化玻璃厚度。
                        drawRoundRect(
                            color = Color(0x8CFFFFFF),
                            topLeft = Offset(inner / 2f, inner / 2f),
                            size = Size(size.width - inner, size.height - inner),
                            cornerRadius = CornerRadius((cornerPx - inner / 2f).coerceAtLeast(0f)),
                            style = Stroke(innerStroke)
                        )
                        // 最外侧 1px 深色收边，让玻璃边清晰不虚。
                        drawRoundRect(
                            color = Color(0x8C000000),
                            topLeft = Offset(-outer / 2f, -outer / 2f),
                            size = Size(size.width + outer, size.height + outer),
                            cornerRadius = CornerRadius(cornerPx + outer / 2f),
                            style = Stroke(outer)
                        )
                    }
                }
            )
        }
    }
}

/**
 * 详情页 Hero 背景的降级组合：磨砂海报铺底 + 右侧居中的前景海报卡片。
 * 渐变遮罩由调用方叠加，保证标题/按钮文字可读。
 */
@Composable
fun FrostedFallbackBackdrop(
    posterUrl: String,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 280.dp,
    cardHeight: Dp = 410.dp,
    cardEndPadding: Dp? = null,
    contentDescription: String? = null
) {
    // 右侧视觉中心：卡片中心落在屏宽约 72% 处，不贴右边缘。
    // CenterEnd + padding(end=P) 时卡片中心 = W - P - 半宽，故 P = 0.28W - 半宽。
    val configuration = LocalConfiguration.current
    val effectiveEndPadding = cardEndPadding ?: (configuration.screenWidthDp * 0.28f - cardWidth.value / 2f)
        .coerceAtLeast(48f).dp
    Box(modifier = modifier.fillMaxSize()) {
        FrostedBackdropImage(url = posterUrl, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = effectiveEndPadding)
                .size(width = cardWidth, height = cardHeight)
        ) {
            ForegroundPosterCard(url = posterUrl, contentDescription = contentDescription)
        }
    }
}
