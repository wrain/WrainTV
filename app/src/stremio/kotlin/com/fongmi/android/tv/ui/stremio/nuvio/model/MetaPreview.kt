package com.fongmi.android.tv.ui.stremio.nuvio.model

import androidx.compose.runtime.Immutable

@Immutable
data class MetaPreview(
    val id: String,
    val type: ContentType,
    val rawType: String = type.toApiString(),
    val name: String,
    val poster: String?,
    val posterShape: PosterShape,
    val background: String?,
    val logo: String?,
    val description: String?,
    val releaseInfo: String?,
    val imdbRating: Float?,
    /** 订阅源自带的豆瓣评分，无数据源时为空。 */
    val doubanRating: Float? = null,
    val genres: List<String>,
    val runtime: String? = null,
    /** 订阅源原始备注（「更新至第N集」「全N集」等），供节目卡片底部信息显示。 */
    val subscriptionRemark: String? = null,
    val status: String? = null,
    val ageRating: String? = null,
    val language: String? = null,
    val released: String? = null,
    val country: String? = null,
    val imdbId: String? = null,
    val slug: String? = null,
    val landscapePoster: String? = null,
    val rawPosterUrl: String? = null,
    val director: List<String> = emptyList(),
    val writer: List<String> = emptyList(),
    val links: List<MetaLink> = emptyList(),
    val behaviorHints: MetaBehaviorHints? = null,
    val trailers: List<MetaTrailer> = emptyList(),
    val trailerYtIds: List<String> = emptyList(),
    val trailerUrls: List<String> = emptyList(),
    val seasonCount: Int? = null,
    val voteCount: Int? = null,
    val sourceAddonBaseUrl: String? = null,
    val mdbListRatings: MDBListRatings? = null,
    val mdbListRatingOrder: List<String> = MDBListSettings.DEFAULT_RATING_ORDER
) {
    val apiType: String
        get() = type.toApiString(rawType)

    val backdropUrl: String?
        get() = background ?: landscapePoster ?: poster
}
