package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme

private val RATING_SEPARATOR_REGEX = Regex("""[\s_\-]""")
private val DIGIT_RATING_REGEX = Regex("""(\d{1,2})\+?""")

/**
 * Normalizes a raw age rating for display as a hero badge, or null when blank.
 *
 * TMDB 没有中国大陆官方分级，`CN` 经常缺失或为空，回退常落到 TW/HK/US。
 * 这里把常见地区分级统一成 0+/6+/12+/15+/18+ 这类年龄数字，避免直接显示
 * 「普遍级 / 保護級 / 輔12級」等地区专属文案。
 */
internal fun heroAgeRatingBadgeText(ageRating: String?): String? {
    val raw = ageRating?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val key = raw.lowercase().replace(RATING_SEPARATOR_REGEX, "")
    return when {
        key.contains("普遍") || key == "g" || key == "u" || key == "tvy" ||
            key == "tvg" || key == "i" -> "0+"
        key.startsWith("tvy7") -> "7+"
        key.contains("保护") || key.contains("保護") || key == "pg" ||
            key == "tvpg" || key == "iia" -> "6+"
        ((key.contains("辅") || key.contains("輔")) && key.contains("12")) ||
            key == "iib" -> "12+"
        key == "pg13" -> "13+"
        key == "tv14" -> "14+"
        (key.contains("辅") || key.contains("輔")) && key.contains("15") -> "15+"
        key.contains("限制") || key == "iii" || key == "nc17" ||
            key == "tvma" || key == "r18" -> "18+"
        key == "r" -> "17+"
        else -> DIGIT_RATING_REGEX.matchEntire(key)?.groupValues?.get(1)
            ?.let { "$it+" } ?: raw
    }
}

/**
 * Maps a raw TMDB/addon status (e.g. "Returning Series") to the localized, upper-cased
 * hero badge label, or null when blank. Unknown statuses are shown as-is, upper-cased.
 */
@Composable
internal fun rememberHeroStatusBadgeText(status: String?, isSeries: Boolean): String? {
    val trimmed = status?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val normalized = trimmed.lowercase()
    val resId = when (normalized) {
        "ended" -> if (isSeries) R.string.series_status_ended else R.string.movie_status_ended
        "continuing", "returning series" -> if (isSeries) R.string.series_status_continuing else R.string.movie_status_continuing
        "current" -> if (isSeries) R.string.series_status_current else R.string.movie_status_current
        "cancelled", "canceled" -> if (isSeries) R.string.series_status_cancelled else R.string.movie_status_cancelled
        "released" -> if (isSeries) R.string.series_status_released else R.string.movie_status_released
        "planned" -> if (isSeries) R.string.series_status_planned else R.string.movie_status_planned
        "rumored" -> if (isSeries) R.string.series_status_rumored else R.string.movie_status_rumored
        "in production" -> if (isSeries) R.string.series_status_in_production else R.string.movie_status_in_production
        "post production" -> if (isSeries) R.string.series_status_post_production else R.string.movie_status_post_production
        else -> 0
    }
    return if (resId != 0) {
        val localized = stringResource(resId)
        remember(localized) { localized.uppercase() }
    } else {
        remember(trimmed) { trimmed.uppercase() }
    }
}

/**
 * Renders the age rating and status badges used in home hero sections. When both are present
 * they are merged into a single outlined badge separated by a thin divider.
 */
@Composable
internal fun HeroAgeRatingStatusBadges(
    ageRatingBadge: String?,
    statusBadge: String?,
    textStyle: TextStyle,
    contentColor: Color,
    flat: Boolean = false
) {
    // 年龄分级用实心徽章（cattv 截图风格），status 仍用描边徽章。
    // flat=true（画报）：去掉白描边、降粗体，收敛为扁标签，但颜色不变。
    if (ageRatingBadge != null && statusBadge != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            HeroAgeRatingBadge(text = ageRatingBadge, textStyle = textStyle, flat = flat)
            HeroMetaBadge(text = statusBadge, textStyle = textStyle, contentColor = contentColor, flat = flat)
        }
    } else {
        ageRatingBadge?.let { HeroAgeRatingBadge(text = it, textStyle = textStyle, flat = flat) }
        statusBadge?.let { HeroMetaBadge(text = it, textStyle = textStyle, contentColor = contentColor, flat = flat) }
    }
}

/**
 * cattv 风格的年龄分级实心徽章：青绿底 + 白色分级文字（如 6+ / 12+ / 18+）。
 */
@Composable
internal fun HeroAgeRatingBadge(text: String, textStyle: TextStyle, flat: Boolean = false) {
    // 压深绿色并提高边框亮度，让白色分级文字在 Hero 背景上更清楚。
    val badgeGreen = Color(0xFF006B4F)
    val badgeBorder = Color.White.copy(alpha = 0.28f)
    val labelStyle = remember(textStyle, flat) {
        if (flat) textStyle else textStyle.copy(fontWeight = FontWeight.Bold)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            // 扁平化：同色值但降为薄底（alpha 0.55），不抢眼；颜色本身不变。
            .background(if (flat) badgeGreen.copy(alpha = 0.55f) else badgeGreen)
            .then(
                if (flat) Modifier else Modifier.border(
                    border = BorderStroke(NuvioTheme.spacing.hairline, badgeBorder),
                    shape = RoundedCornerShape(4.dp)
                )
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xxs),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = labelStyle, color = Color.White, maxLines = 1)
    }
}

@Composable
internal fun HeroCombinedMetaBadge(
    leftText: String,
    rightText: String,
    textStyle: TextStyle,
    contentColor: Color
) {
    val dividerColor = contentColor.copy(alpha = 0.55f)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(
                border = BorderStroke(NuvioTheme.spacing.hairline, dividerColor),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        val semiBoldStyle = remember(textStyle) { textStyle.copy(fontWeight = FontWeight.SemiBold) }
        Text(
            text = leftText,
            style = semiBoldStyle,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .width(NuvioTheme.spacing.hairline)
                .height(NuvioTheme.spacing.md)
                .background(dividerColor)
        )
        Text(
            text = rightText,
            style = semiBoldStyle,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * cattv 风格的豆瓣评分标：绿色「豆」方块 + 分数。
 * 数据来自订阅源备注「评分：X.X」，无数据源时调用方不渲染。
 */
@Composable
internal fun HeroDoubanRating(
    score: String,
    textStyle: TextStyle,
    contentColor: Color,
    flat: Boolean = false
) {
    val brandGreen = Color(0xFF2E963D)
    val labelStyle = remember(textStyle, flat) {
        if (flat) textStyle else textStyle.copy(fontWeight = FontWeight.SemiBold)
    }
    val iconSize = NuvioTheme.spacing.md
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                // 扁平化：同色值降为薄底，收敛抢眼程度。
                .background(if (flat) brandGreen.copy(alpha = 0.55f) else brandGreen)
                .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_douban_logo),
                contentDescription = "豆瓣",
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(iconSize)
            )
        }
        Text(text = score, style = labelStyle, color = contentColor, maxLines = 1)
    }
}

/**
 * cattv 风格的 TMDB 评分标：TMDB 官方渐变胶囊 + 分数。
 * 渐变取自 TMDB 官方 logo 配色；分数来自 vote_average。
 */
@Composable
internal fun HeroTmdbRating(
    score: String,
    textStyle: TextStyle,
    contentColor: Color,
    flat: Boolean = false
) {
    val labelStyle = remember(textStyle, flat) {
        if (flat) textStyle else textStyle.copy(fontWeight = FontWeight.SemiBold)
    }
    val badgeStyle = remember(textStyle, flat) {
        if (flat) textStyle.copy(fontSize = textStyle.fontSize * 0.9f)
        else textStyle.copy(fontWeight = FontWeight.Bold, fontSize = textStyle.fontSize * 0.9f)
    }
    // 在 TMDB 官方渐变基础上压暗并加亮边框，提高白色文字与胶囊的对比度。
    val tmdbGradient = remember {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF14836E),
                0.56f to Color(0xFF0B6F8A),
                1.0f to Color(0xFF075A8F)
            )
        )
    }
    // 扁平化渐变：同色值降 alpha（0.55），颜色本身不变。
    val tmdbGradientFlat = remember {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF14836E).copy(alpha = 0.55f),
                0.56f to Color(0xFF0B6F8A).copy(alpha = 0.55f),
                1.0f to Color(0xFF075A8F).copy(alpha = 0.55f)
            )
        )
    }
    val badgeBorder = Color.White.copy(alpha = 0.28f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                // 扁平化：渐变同色值降 alpha、去白描边，仍是 TMDB 渐变但更收敛。
                .background(brush = if (flat) tmdbGradientFlat else tmdbGradient)
                .then(
                    if (flat) Modifier else Modifier.border(
                        border = BorderStroke(NuvioTheme.spacing.hairline, badgeBorder),
                        shape = RoundedCornerShape(4.dp)
                    )
                )
                .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "TMDB", style = badgeStyle, color = Color.White, maxLines = 1)
        }
        Text(text = score, style = labelStyle, color = contentColor, maxLines = 1)
    }
}

@Composable
internal fun HeroMetaBadge(
    text: String,
    textStyle: TextStyle,
    contentColor: Color,
    flat: Boolean = false
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (flat) Modifier else Modifier.border(
                    border = BorderStroke(NuvioTheme.spacing.hairline, contentColor.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(6.dp)
                )
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = remember(textStyle) {
                if (flat) textStyle else textStyle.copy(fontWeight = FontWeight.SemiBold)
            },
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
