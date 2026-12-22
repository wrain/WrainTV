package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.fongmi.android.tv.ui.stremio.nuvio.home.NuvioFastText
import com.fongmi.android.tv.ui.stremio.nuvio.model.MDBListRatings
import com.fongmi.android.tv.ui.stremio.nuvio.model.MDBListSettings
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.ui.stremio.nuvio.util.isGenericTypeLabel
import com.fongmi.android.tv.ui.stremio.nuvio.util.localizedGenreLabel

/**
 * Hero 与画报共用的「第二排元信息行」。
 *
 * 字段顺序、分隔符、图标与徽章样式与 Nuvio 原版 Hero 完全一致；缺值自动跳过。
 * Hero 侧由 HeroPreview 填字段，画报侧由 UnifiedMedia 填字段，保证两处展现相同。
 */
internal data class HeroMetaFields(
    val contentTypeText: String?,
    val genres: List<String>,
    val runtimeText: String?,
    val yearText: String?,
    val doubanText: String?,
    val imdbText: String?,
    val ageRatingText: String?,
    val statusText: String?,
    val languageText: String?,
    val secondaryHighlightText: String?,
    val mdbListRatings: MDBListRatings?,
    val isSeries: Boolean,
    /** 订阅源备注（如「更新至第24集」），统一放在标签行最后。 */
    val remarkText: String? = null
)

@Composable
internal fun HeroMetaRow(
    fields: HeroMetaFields,
    textStyle: TextStyle,
    contentColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    showImdbRatings: Boolean = true,
    mdbListShowOnHero: Boolean = false,
    mdbListRatingOrder: List<String> = MDBListSettings.DEFAULT_RATING_ORDER,
    metaSpacing: Dp,
    imdbMetaSpacing: Dp,
    dividerScale: Float = 1f,
    /** 扁平化评分/年龄徽章（画报用）：去描边、降粗体、薄底色，颜色不变。 */
    flatBadges: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semiBoldStyle = remember(textStyle) { textStyle.copy(fontWeight = FontWeight.SemiBold) }

    // 类型（genres[0] 作类别）+ 第二类型（本地化），用 • 连接，避免「综艺 • 综艺」重复。
    val leadingMetaText = remember(fields.contentTypeText, fields.genres, context) {
        buildList {
            fields.contentTypeText?.takeIf { it.isNotBlank() && !isGenericTypeLabel(it) }?.let(::add)
            fields.genres.drop(1).firstOrNull()?.takeIf { it.isNotBlank() }?.let { genre ->
                add(localizedGenreLabel(context, genre))
            }
        }.joinToString(separator = " • ")
    }

    val localizedStatus = rememberHeroStatusBadgeText(fields.statusText, fields.isSeries)
    val ageRatingBadge = heroAgeRatingBadgeText(fields.ageRatingText)
    val hasDouban = !fields.doubanText.isNullOrBlank()
    val hasImdb = !fields.imdbText.isNullOrBlank()
    val hasMdbList = mdbListShowOnHero && fields.mdbListRatings != null && !fields.mdbListRatings.isEmpty()
    val secondaryHighlight = fields.secondaryHighlightText?.trim()?.takeIf { it.isNotBlank() }

    val segments = buildList<@Composable RowScope.() -> Unit> {
        if (leadingMetaText.isNotBlank()) add {
            NuvioFastText(
                text = leadingMetaText,
                style = textStyle,
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (!fields.runtimeText.isNullOrBlank()) add {
            NuvioFastText(text = fields.runtimeText, style = textStyle, color = secondaryColor, maxLines = 1)
        }
        if (!fields.yearText.isNullOrBlank()) add {
            NuvioFastText(text = fields.yearText, style = textStyle, color = secondaryColor, maxLines = 1)
        }
        if (hasDouban) add {
            HeroDoubanRating(
                score = fields.doubanText.orEmpty(),
                textStyle = textStyle,
                contentColor = contentColor,
                flat = flatBadges
            )
        }
        secondaryHighlight?.let { text -> add {
            NuvioFastText(text = text, style = semiBoldStyle, color = contentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } }
        if (ageRatingBadge != null || localizedStatus != null) add {
            HeroAgeRatingStatusBadges(
                ageRatingBadge = ageRatingBadge,
                statusBadge = localizedStatus,
                textStyle = textStyle,
                contentColor = contentColor,
                flat = flatBadges
            )
        }
        if (showImdbRatings && hasImdb) add {
            HeroTmdbRating(
                score = fields.imdbText.orEmpty(),
                textStyle = textStyle,
                contentColor = secondaryColor,
                flat = flatBadges
            )
        }
        fields.languageText?.trim()?.takeIf { it.isNotBlank() }?.let { value -> add {
            NuvioFastText(text = value, style = textStyle, color = tertiaryColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } }
        if (showImdbRatings && hasMdbList) add {
            MDBListRatingsRow(
                ratings = fields.mdbListRatings!!,
                maxItems = 3,
                order = mdbListRatingOrder
            )
        }
        fields.remarkText?.trim()?.takeIf { it.isNotBlank() }?.let { value -> add {
            NuvioFastText(
                text = value,
                style = textStyle,
                color = tertiaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        } }
    }

    if (segments.isNotEmpty()) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metaSpacing)
        ) {
            segments.forEachIndexed { index, segment ->
                if (index > 0) HeroMetaDivider(dividerScale)
                segment()
            }
        }
    }
}

@Composable
private fun HeroMetaDivider(scale: Float) {
    Box(
        modifier = Modifier
            .size((NuvioTheme.spacing.xs * scale).coerceAtLeast(NuvioTheme.spacing.xxs))
            .clip(RoundedCornerShape(percent = 50))
            .background(NuvioTheme.colors.TextTertiary.copy(alpha = 0.78f))
    )
}
