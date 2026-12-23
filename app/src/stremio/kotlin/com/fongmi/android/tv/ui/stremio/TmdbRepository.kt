package com.fongmi.android.tv.ui.stremio

import com.fongmi.android.tv.ui.stremio.AppLanguage
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 从订阅源标题里解析出的结构化线索，用于年份消歧和季精确定位。
 * 参考 Jellyfin/Radarr：优先用「标题 + 年份」消歧同名作品，再用季号定位对应季。
 */
private data class TitleHints(
    /** 明确季标记：第X季 / SX / Season X。 */
    val season: Int? = null,
    /** 裸数字季（如「喜人奇妙夜3」），仅当匹配到剧集时才当季号，避免电影序号误判。 */
    val looseSeason: Int? = null,
    val year: Int? = null
)

/** TMDB 推荐条目，已转换为首页直接可展示的形态。 */
data class TmdbMedia(
    val id: Int,
    val mediaType: String,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val voteAverage: Float,
    val releaseDate: String?,
    val genreIds: List<Int>,
    val logoPath: String? = null,
    val runtime: Int? = null,
    /** 年龄分级：电影取 release_dates.certification，剧集取 content_ratings.rating。 */
    val ageRating: String? = null,
    /** TMDB 原名，用于中英文混合标题的匹配评分，不参与 UI 展示。 */
    val originalTitle: String = ""
) {
    val year: String
        get() = releaseDate?.take(4).orEmpty()

    val fullDate: String
        get() = releaseDate.orEmpty()

    val mediaLabel: String
        get() = if (mediaType == "tv") "剧集" else "电影"

    val genreText: String
        get() = genreIds.mapNotNull { GENRE_NAMES[it] }.take(2).joinToString(" · ")

    val runtimeText: String
        get() = runtime?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" }.orEmpty()

    val searchTitle: String
        get() = title.trim()

    companion object {
        private val GENRE_NAMES = mapOf(
            28 to "动作", 12 to "冒险", 16 to "动画", 35 to "喜剧", 18 to "剧情",
            14 to "奇幻", 27 to "恐怖", 10749 to "爱情", 878 to "科幻", 53 to "惊悚",
            36 to "历史", 37 to "西部", 804 to "犯罪", 99 to "纪录片", 10402 to "音乐",
            9648 to "悬疑", 10751 to "家庭", 10752 to "战争", 10759 to "动作冒险",
            10762 to "儿童", 10763 to "新闻", 10764 to "真人秀", 10765 to "科幻奇幻",
            10766 to "肥皂剧", 10767 to "脱口秀", 10768 to "政治"
        )
    }
}

private data class TmdbListResponse(
    @SerializedName("results") val results: List<TmdbRaw>?
)

private data class TmdbAlternativeTitlesResponse(
    @SerializedName("titles") val titles: List<TmdbAlternativeTitle>?,
    @SerializedName("results") val results: List<TmdbAlternativeTitle>?
)

private data class TmdbAlternativeTitle(
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?
)

private data class TmdbRaw(
    @SerializedName("id") val id: Int?,
    @SerializedName("media_type") val mediaType: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("vote_average") val voteAverage: Float?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("genre_ids") val genreIds: List<Int>?,
    @SerializedName("original_title") val originalTitle: String?,
    @SerializedName("original_name") val originalName: String?
) {
    fun toMedia(fallbackType: String? = null): TmdbMedia? {
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: name?.takeIf { it.isNotBlank() }
        if (id == null || resolvedTitle == null) return null
        val type = mediaType?.takeIf { it == "movie" || it == "tv" } ?: fallbackType ?: "movie"
        return TmdbMedia(
            id = id,
            mediaType = type,
            title = resolvedTitle,
            overview = overview.orEmpty(),
            posterPath = posterPath,
            backdropPath = backdropPath,
            voteAverage = voteAverage ?: 0f,
            releaseDate = releaseDate?.takeIf { it.isNotBlank() } ?: firstAirDate,
            genreIds = genreIds.orEmpty(),
            originalTitle = originalTitle?.takeIf { it.isNotBlank() }
                ?: originalName?.takeIf { it.isNotBlank() }
                ?: resolvedTitle
        )
    }
}

private data class TmdbDetailResponse(
    @SerializedName("logo_path") val logoPath: String?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("episode_run_time") val episodeRunTime: List<Int>?,
    @SerializedName("images") val images: TmdbImages?,
    @SerializedName("seasons") val seasons: List<TmdbSeasonBrief>?,
    @SerializedName("release_dates") val releaseDates: TmdbReleaseDates?,
    @SerializedName("content_ratings") val contentRatings: TmdbContentRatings?
)

/** 电影分级：results[].release_dates[].certification，按地区取。 */
private data class TmdbReleaseDates(
    @SerializedName("results") val results: List<TmdbReleaseDateCountry>?
)

private data class TmdbReleaseDateCountry(
    @SerializedName("iso_3166_1") val country: String?,
    @SerializedName("release_dates") val dates: List<TmdbReleaseDateEntry>?
)

private data class TmdbReleaseDateEntry(
    @SerializedName("certification") val certification: String?
)

/** 剧集分级：results[].rating，按地区取。 */
private data class TmdbContentRatings(
    @SerializedName("results") val results: List<TmdbContentRatingEntry>?
)

private data class TmdbContentRatingEntry(
    @SerializedName("iso_3166_1") val country: String?,
    @SerializedName("rating") val rating: String?
)

/** 剧集详情里的季摘要，用于判断某季是否存在、定位订阅源年份对应的季。 */
private data class TmdbSeasonBrief(
    @SerializedName("season_number") val seasonNumber: Int?,
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("episode_count") val episodeCount: Int?
)

/** 单季详情：海报、首播、评分、简介都是这一季自己的，用于精确匹配季元数据。 */
private data class TmdbSeasonDetail(
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("vote_average") val voteAverage: Float?,
    @SerializedName("overview") val overview: String?
)

private data class TmdbImages(
    @SerializedName("logos") val logos: List<TmdbLogo>?
)

private data class TmdbLogo(
    @SerializedName("file_path") val filePath: String?,
    @SerializedName("iso_639_1") val language: String?,
    @SerializedName("iso_3166_1") val country: String?
)

/** 一条演职人员：详情页演员横滑头像用。头像 URL 由 profilePath 拼出。 */
data class TmdbCredit(
    val name: String,
    val character: String = "",
    val profilePath: String? = null
) {
    val avatarUrl: String? get() = TmdbRepository.imageUrl(profilePath, "w185")
}

/** /credits 的解析结果：演员取前若干位，导演/编剧作为 leading 排在演员前面。 */
data class TmdbCredits(
    val cast: List<TmdbCredit> = emptyList(),
    val leading: List<TmdbCredit> = emptyList(),
    val directors: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = cast.isEmpty() && leading.isEmpty() && directors.isEmpty()
}

private data class TmdbCreditsResponse(
    @SerializedName("cast") val cast: List<TmdbCastRaw>?,
    @SerializedName("crew") val crew: List<TmdbCrewRaw>?
)

private data class TmdbCastRaw(
    @SerializedName("name") val name: String?,
    @SerializedName("character") val character: String?,
    @SerializedName("profile_path") val profilePath: String?,
    @SerializedName("order") val order: Int?
)

private data class TmdbCrewRaw(
    @SerializedName("name") val name: String?,
    @SerializedName("job") val job: String?,
    @SerializedName("profile_path") val profilePath: String?
)

// 订阅源标题常见噪声：括号标签、季/集标记、画质语言标签、副标题分隔符。
private val BRACKETED_TAG_REGEX = Regex("[\\[\\(（【〔《].*?[\\]\\)）】〕》]")
private val WHITESPACE_REGEX = Regex("\\s+")
private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
private val SUBTITLE_SPLIT_REGEX = Regex("[:：|｜·•—–/]")
private val SUBTITLE_SPLIT_CHARS = charArrayOf(':', '：', '|', '｜', '·', '•', '—', '–', '/')
private val TRAILING_SEASON_NUMBER_REGEX = Regex("(?<=\\p{L})\\s*\\d{1,2}\\s*$")
private val SUBTITLE_SPECIAL_SUFFIX_REGEX = Regex(".*(篇|季|特辑|番外|版|合集|纯享)$")
private val SEASON_MARKER_REGEX = Regex(
    "(?:第\\s*[0-9零一二三四五六七八九十百千两]+\\s*[季部篇])" +
        "|(?:[Ss]\\s*\\d{1,2}\\b)" +
        "|(?:Season\\s*\\d{1,2}\\b)" +
        "|(?:\\d{1,2}\\s*季)" +
        "|(?:全\\s*[0-9零一二三四五六七八九十]+\\s*[季部])",
    RegexOption.IGNORE_CASE
)
private val EPISODE_MARKER_REGEX = Regex(
    "(?:更新至|全)?\\s*第?\\s*\\d{1,4}\\s*集" +
        "|(?:EP|E)\\s*\\d{1,4}\\b" +
        "|(?:\\d{1,4}\\s*集全)" +
        "|(?:大结局|完结版|最终季)",
    RegexOption.IGNORE_CASE
)
private val QUALITY_TAG_REGEX = Regex(
    "(?:国语|粤语|普通话|中字|双语|蓝光|高清|超清|4K|1080P|720P|2160P|WEB-?DL|HDR|DV|" +
        "完整版|未删减|加长版|导演剪辑版|HD|TC|TS|枪版|抢先版)",
    RegexOption.IGNORE_CASE
)
private val QUERY_TRIM_CHARS = charArrayOf(
    ' ', '-', '—', '–', ':', '：', '·', '•', '|', '｜', '/', ',', '，', '.', '。'
)

// 结构化线索：中文/阿拉伯数字季、裸数字季、四位年份。
private val SEASON_CN_DIGIT_MAP = mapOf(
    '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
    '六' to 6, '七' to 7, '八' to 8, '九' to 9
)
private val SEASON_CN_REGEX = Regex("第\\s*([0-9零一二三四五六七八九十百]+)\\s*[季部]")
private val SEASON_S_REGEX = Regex("(?:^|[^A-Za-z0-9])[Ss]\\s*(\\d{1,2})(?![0-9])")
private val SEASON_WORD_REGEX = Regex("Season\\s*(\\d{1,2})", RegexOption.IGNORE_CASE)
private val SEASON_TRAILING_REGEX = Regex("(?<=\\p{L})\\s*(\\d{1,2})\\s*$")
private val YEAR_REGEX = Regex("(?<!\\d)((?:19|20)\\d{2})(?!\\d)")

/**
 * TMDB 元数据补充源。
 *
 * 只按订阅源条目标题搜索并补 logo、简介、评分、年份、时长等展示信息；
 * 不提供首页片单，TMDB 请求失败时订阅源数据原样展示。
 *
 * API Key 与域名优先取运行时配置（TmdbPrefs，设置页可改），默认值来自 local.properties 编译期写入的 BuildConfig：
 * - tmdb.api.key：TMDB v3 Key 或 Bearer Token
 * - tmdb.api.base：API 域名，默认 https://api.tmdb.org（国内可达）
 * - tmdb.image.base：图片域名，默认 https://image.tmdb.org/t/p
 * - tmdb.image.proxy：可选图片代理；支持 {url} 占位符，或按「代理地址/原图 URL」拼接
 */
class TmdbRepository {

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val detailCache = mutableMapOf<Pair<String, Int>, TmdbMedia>()
    private val detailResponseCache = mutableMapOf<Pair<String, Int>, TmdbDetailResponse?>()
    private val alternativesCache = mutableMapOf<Pair<String, Int>, List<String>>()
    private val seasonDetailCache = mutableMapOf<Pair<Int, Int>, TmdbSeasonDetail?>()
    private val candidateCache = mutableMapOf<String, List<TmdbMedia>>()
    private val searchCache = mutableMapOf<String, TmdbMedia?>()
    private val creditsCache = mutableMapOf<Pair<String, Int>, TmdbCredits?>()

    init {
        INSTANCES.add(this)
    }

    private fun clearCache() {
        detailCache.clear()
        detailResponseCache.clear()
        alternativesCache.clear()
        seasonDetailCache.clear()
        candidateCache.clear()
        searchCache.clear()
        creditsCache.clear()
    }

    /**
     * 一条龙解析订阅源标题到对应「年份/季」的 TMDB 元数据。
     *
     * 参考 Jellyfin/Radarr 的做法：
     * 1. 从标题结构化解析出季号和年份；年份（含订阅源自带年份）用于同名作品消歧；
     * 2. 剧集按季号定位到具体季，用该季自己的海报、首播年份、评分、简介覆盖母剧元数据；
     * 3. 电影没有季，直接用母剧元数据。
     *
     * 任何一步失败都回退到已拿到的结果，绝不影响订阅源展示。
     */
    suspend fun resolve(title: String, typeHint: String?, sourceYear: String?): TmdbMedia? =
        withContext(Dispatchers.IO) {
            val hints = parseTitleHints(title)
            val targetYear = hints.year ?: sourceYear?.let { YEAR_REGEX.find(it)?.value?.toIntOrNull() }
            val candidates = searchCandidates(title, typeHint, targetYear)
            if (candidates.isEmpty()) return@withContext null

            val apiKey = TmdbPrefs.apiKey.trim()
            if (apiKey.isEmpty()) return@withContext candidates.first()
            val language = LocalePrefs.current().tmdbLanguage

            // 带季号时，在候选里挑「真正拥有这一季」的那部剧（如恋爱兄妹第2季属于 2024 那部，
            // 而非年份更新但只有第1季的 2025 版）。信息不足时退回年份最吻合的候选。
            val wantedSeason = hints.season ?: hints.looseSeason
            var chosen = candidates.first()
            var chosenDetail: TmdbDetailResponse? = null
            if (wantedSeason != null && candidates.first().mediaType == "tv") {
                val withDetail = candidates.filter { it.mediaType == "tv" }.map { media ->
                    val detail = fetchDetail("tv", media.id, apiKey, language)
                    media to detail
                }
                val matched = withDetail.filter { (_, detail) ->
                    detail?.seasons?.any { (it.seasonNumber ?: 0) == wantedSeason } == true
                }
                if (matched.isNotEmpty()) {
                    // 拥有该季的候选里，取年份最吻合的（季首播年 vs 目标年）。
                    val best = matched.maxByOrNull { (_, detail) ->
                        val seasonAir = detail?.seasons?.firstOrNull { (it.seasonNumber ?: 0) == wantedSeason }
                            ?.airDate?.take(4)?.toIntOrNull()
                        if (targetYear != null && seasonAir != null) -kotlin.math.abs(seasonAir - targetYear) else 0
                    }
                    if (best != null) {
                        chosen = best.first
                        chosenDetail = best.second
                    }
                }
            }

            // 只有剧集才按季定位；电影标题尾部的数字是系列序号，不是季。
            if (chosen.mediaType == "tv") {
                val detail = chosenDetail ?: fetchDetail("tv", chosen.id, apiKey, language)
                val seasonNumber = pickSeason(hints, targetYear, detail?.seasons)
                if (seasonNumber != null) {
                    fetchSeason(chosen.id, seasonNumber, apiKey, language)?.let { season ->
                        chosen = chosen.copy(
                            posterPath = season.posterPath ?: chosen.posterPath,
                            releaseDate = season.airDate?.takeIf { it.isNotBlank() } ?: chosen.releaseDate,
                            voteAverage = season.voteAverage?.takeIf { it > 0f } ?: chosen.voteAverage,
                            overview = season.overview?.takeIf { it.isNotBlank() } ?: chosen.overview
                        )
                    }
                }
            }
            enrich(chosen, apiKey, language)
        }

    /**
     * 补充 Hero 所需详情：logo、运行时长。失败时返回原始条目，绝不影响首页展示。
     * 用 append_to_response=images 一次请求拿 logo，避免 N+1。
     */
    private suspend fun enrich(media: TmdbMedia, apiKey: String, language: String): TmdbMedia =
        withContext(Dispatchers.IO) {
            val key = media.mediaType to media.id
            detailCache[key]?.let { cached ->
                return@withContext media.copy(runtime = cached.runtime, logoPath = cached.logoPath, ageRating = cached.ageRating)
            }
            try {
                val detail = fetchDetail(media.mediaType, media.id, apiKey, language)
                val runtime = detail?.runtime
                    ?: detail?.episodeRunTime?.firstOrNull()
                    ?: media.runtime
                val logo = detail?.images?.logos
                    ?.sortedWith(compareBy({ logoPriority(it.language, it.country) }, { it.filePath.orEmpty() }))
                    ?.firstOrNull()
                    ?.filePath
                    ?: detail?.logoPath
                    ?: media.logoPath
                val ageRating = resolveAgeRating(media.mediaType, detail)
                val enriched = media.copy(runtime = runtime, logoPath = logo, ageRating = ageRating)
                detailCache[key] = enriched
                enriched
            } catch (_: Exception) {
                media
            }
        }

    /**
     * 取年龄分级：优先中国/香港/台湾地区，其次美国，最后任意非空。
     * 电影看 release_dates.certification，剧集看 content_ratings.rating。
     */
    private fun resolveAgeRating(mediaType: String, detail: TmdbDetailResponse?): String? {
        if (detail == null) return null
        val preferred = listOf("CN", "HK", "TW", "US")
        return if (mediaType == "tv") {
            val entries = detail.contentRatings?.results.orEmpty().mapNotNull { entry ->
                val country = entry.country.orEmpty()
                val rating = entry.rating?.trim()?.takeIf { it.isNotBlank() }
                if (rating != null) country to rating else null
            }
            pickRatingByCountry(entries, preferred)
        } else {
            val entries = detail.releaseDates?.results.orEmpty().mapNotNull { country ->
                val code = country.country.orEmpty()
                // 同一地区多条发行记录，取第一条非空分级。
                val cert = country.dates.orEmpty().firstNotNullOfOrNull { it.certification?.trim()?.takeIf { v -> v.isNotBlank() } }
                if (cert != null) code to cert else null
            }
            pickRatingByCountry(entries, preferred)
        }
    }

    private fun pickRatingByCountry(entries: List<Pair<String, String>>, preferred: List<String>): String? {
        if (entries.isEmpty()) return null
        for (code in preferred) {
            entries.firstOrNull { it.first.equals(code, ignoreCase = true) }?.let { return it.second }
        }
        return entries.first().second
    }

    /** 从剧集季列表里挑出与标题线索最吻合的季：明确季号优先，其次年份吻合，否则不覆盖。 */
    private fun pickSeason(hints: TitleHints, targetYear: Int?, seasons: List<TmdbSeasonBrief>?): Int? {
        if (seasons.isNullOrEmpty()) return hints.season ?: hints.looseSeason
        val numbered = seasons.mapNotNull { it.seasonNumber?.takeIf { n -> n > 0 } }
        val wanted = hints.season ?: hints.looseSeason
        if (wanted != null) {
            // 季存在则用标题季号；不存在时退而用年份找最接近的一季。
            if (wanted in numbered) return wanted
        }
        if (targetYear != null) {
            seasons.firstOrNull { s ->
                (s.seasonNumber ?: 0) > 0 && s.airDate?.take(4)?.toIntOrNull() == targetYear
            }?.seasonNumber?.let { return it }
        }
        return wanted?.takeIf { it in numbered }
    }

    /** 拉取单季详情（海报/年份/评分/简介），失败返回 null。 */
    private fun fetchSeason(
        tvId: Int,
        seasonNumber: Int,
        apiKey: String,
        language: String
    ): TmdbSeasonDetail? {
        val key = tvId to seasonNumber
        seasonDetailCache[key]?.let { return it }
        val result: TmdbSeasonDetail? = try {
            val builder = apiUrl("3/tv/$tvId/season/$seasonNumber")
                .addQueryParameter("language", language)
            val request = authRequest(builder, apiKey)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null
                else gson.fromJson(response.body?.string().orEmpty(), TmdbSeasonDetail::class.java)
            }
        } catch (_: Exception) {
            null
        }
        seasonDetailCache[key] = result
        return result
    }

    /**
     * 按订阅源标题搜索 TMDB，用于补元数据；失败返回 null，不影响订阅源展示。
     *
     * 订阅源标题常带「第几季」、冒号副标题、括号标签、集数和多余空格，
     * 这里会生成多个候选查询，并对返回结果做标题相似度评分，而不是盲取第一条。
     */
    suspend fun searchFirst(title: String, typeHint: String? = null, targetYear: Int? = null): TmdbMedia? =
        withContext(Dispatchers.IO) {
            searchCandidates(title, typeHint, targetYear).firstOrNull()
        }

    /**
     * 取演职员（演员 + 导演）供详情页使用。标题消歧复用 [searchFirst]，拿到 TMDB id/type 后
     * 请求 /credits；任何一步失败都返回 null，详情页会退回订阅源自带的演员/导演字段。
     */
    suspend fun credits(title: String, typeHint: String? = null, targetYear: Int? = null): TmdbCredits? =
        withContext(Dispatchers.IO) {
            val media = searchFirst(title, typeHint, targetYear) ?: return@withContext null
            fetchCredits(media.mediaType, media.id)
        }

    private fun fetchCredits(mediaType: String, id: Int): TmdbCredits? {
        val key = mediaType to id
        creditsCache[key]?.let { return it }
        val apiKey = TmdbPrefs.apiKey.trim()
        if (apiKey.isEmpty()) return null
        val result: TmdbCredits? = try {
            val type = if (mediaType == "tv") "tv" else "movie"
            val builder = apiUrl("3/$type/$id/credits").addQueryParameter("language", LocalePrefs.current().tmdbLanguage)
            val request = authRequest(builder, apiKey)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null
                else {
                    val parsed = gson.fromJson(response.body?.string().orEmpty(), TmdbCreditsResponse::class.java)
                    val cast = parsed.cast.orEmpty()
                        .asSequence()
                        .mapNotNull { raw ->
                            val name = raw.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            Triple(name, raw.order ?: Int.MAX_VALUE, raw)
                        }
                        .sortedBy { it.second }
                        .take(MAX_CREDITS)
                        .map { (name, _, raw) -> TmdbCredit(name, raw.character.orEmpty(), raw.profilePath) }
                        .toList()
                    val crew = parsed.crew.orEmpty()
                    // Nuvio 把导演/编剧作为 leading cast 排在演员最前，并带头像。
                    val leading = crew.filter { CREATOR_JOBS.contains(it.job?.trim()?.lowercase()) }
                        .asSequence()
                        .mapNotNull { raw ->
                            val name = raw.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            name to raw
                        }
                        .distinctBy { it.first }
                        .take(MAX_DIRECTORS)
                        .map { (name, raw) -> TmdbCredit(name, raw.job.orEmpty(), raw.profilePath) }
                        .toList()
                    val directors = leading.map { it.name }
                    TmdbCredits(cast, leading, directors)
                }
            }
        } catch (_: Exception) {
            null
        }
        creditsCache[key] = result
        return result
    }

    /**
     * 搜索并按「标题相似度 + 年份吻合度」排序，返回前若干候选。
     * 带季号的剧集需要在这里拿到多个候选，再逐个判断哪一部拥有目标季（如「恋爱兄妹2」属于 2024 那部）。
     */
    private suspend fun searchCandidates(
        title: String,
        typeHint: String?,
        targetYear: Int?
    ): List<TmdbMedia> = withContext(Dispatchers.IO) {
        val cacheKey = "$typeHint\u0000${targetYear ?: 0}\u0000$title"
        candidateCache[cacheKey]?.let { return@withContext it }
        val apiKey = TmdbPrefs.apiKey.trim()
        if (apiKey.isEmpty()) return@withContext emptyList()

        val preferredType = preferredMediaType(typeHint)
        val scored = LinkedHashMap<Int, Pair<TmdbMedia, Int>>()

        for ((queryIndex, query) in buildSearchQueries(title).withIndex()) {
            val results = runCatching { search(query, apiKey) }.getOrDefault(emptyList())
            if (results.isEmpty()) continue
            for (media in results.take(MAX_SEARCH_RESULTS)) {
                var score = matchScore(query, media, preferredType) + yearScore(targetYear, media.year)
                // TMDB 中文搜索常返回英文片名；用别名接口把中文别名也纳入评分。
                if (score < EXACT_MATCH_SCORE && queryIndex < MAX_ALTERNATIVE_CHECK_QUERIES) {
                    score = maxOf(score, matchScore(query, media, preferredType, fetchAlternativeTitles(media)) + yearScore(targetYear, media.year))
                }
                val prev = scored[media.id]
                if (prev == null || score > prev.second) scored[media.id] = media to score
            }
            val top = scored.values.maxOfOrNull { it.second } ?: Int.MIN_VALUE
            // 命中正式片名且年份也吻合（或没年份线索）时不再发起多余请求。
            if (top >= EXACT_MATCH_SCORE && (targetYear == null || scored.values.any { it.second >= EXACT_MATCH_SCORE && yearScore(targetYear, it.first.year) > 0 })) break
        }

        val result = scored.values
            .filter { it.second >= MIN_MATCH_SCORE }
            .sortedByDescending { it.second }
            .take(MAX_CANDIDATES)
            .map { it.first }
        candidateCache[cacheKey] = result
        result
    }

    /** 年份消歧：同名作品用年份区分（如「恋爱兄妹」2024/2025），吻合加分、冲突减分。 */
    private fun yearScore(targetYear: Int?, mediaYear: String): Int {
        if (targetYear == null) return 0
        val year = mediaYear.take(4).toIntOrNull() ?: return YEAR_MISMATCH_PENALTY
        val diff = kotlin.math.abs(year - targetYear)
        return when {
            diff == 0 -> YEAR_MATCH_BONUS
            diff == 1 -> YEAR_NEAR_BONUS
            diff >= 3 -> YEAR_MISMATCH_PENALTY
            else -> 0
        }
    }

    /** 生成候选查询：完整标题优先，再逐步去掉噪声；命中后立即停止。 */
    private fun buildSearchQueries(title: String): List<String> {
        val cleaned = title
            .replace(BRACKETED_TAG_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .trim(*QUERY_TRIM_CHARS)

        val queries = LinkedHashSet<String>()
        fun add(value: String) {
            val normalized = value
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .trim(*QUERY_TRIM_CHARS)
            if (normalized.length >= MIN_QUERY_LENGTH) queries += normalized
        }

        add(cleaned)
        add(cleaned.replace(QUALITY_TAG_REGEX, " "))

        val withoutEpisode = cleaned.replace(EPISODE_MARKER_REGEX, " ")
        add(withoutEpisode)
        val withoutSeason = withoutEpisode.replace(SEASON_MARKER_REGEX, " ")
        add(withoutSeason)
        add(withoutSeason.replace(QUALITY_TAG_REGEX, " "))

        // 「喜人奇妙夜3」这类把季数直接贴在片名后的写法。
        val withoutTrailingNumber = cleaned.replace(TRAILING_SEASON_NUMBER_REGEX, " ")
        add(withoutTrailingNumber)
        add(withoutSeason.replace(TRAILING_SEASON_NUMBER_REGEX, " "))

        // 冒号/竖线副标题：季/篇/特辑等标记优先用前半段，否则先试副标题再试主标题。
        val separatorIndex = cleaned.indexOfFirst { it in SUBTITLE_SPLIT_CHARS }
        if (separatorIndex > 0) {
            val suffix = cleaned.substring(separatorIndex + 1)
            val prefix = cleaned.substring(0, separatorIndex)
            val suffixHasMarker = SEASON_MARKER_REGEX.containsMatchIn(suffix) ||
                EPISODE_MARKER_REGEX.containsMatchIn(suffix) ||
                QUALITY_TAG_REGEX.containsMatchIn(suffix) ||
                SUBTITLE_SPECIAL_SUFFIX_REGEX.matches(suffix)
            if (suffixHasMarker) {
                add(prefix)
                add(withoutSeason.split(SUBTITLE_SPLIT_REGEX).firstOrNull().orEmpty())
            }
            val cleanedSuffix = suffix.replace(SEASON_MARKER_REGEX, " ")
                .replace(EPISODE_MARKER_REGEX, " ")
                .replace(QUALITY_TAG_REGEX, " ")
            add(cleanedSuffix)
            if (!suffixHasMarker) add(prefix)
        }

        // 中文标题常被订阅源插空格，补一个去空格候选（如「花 间 令」→「花间令」）。
        if (containsCjk(cleaned)) {
            queries.toList().take(MAX_COMPACT_VARIANTS).forEach { add(it.replace(WHITESPACE_REGEX, "")) }
        }
        return queries.take(MAX_SEARCH_QUERIES).toList()
    }

    private fun search(query: String, apiKey: String): List<TmdbMedia> {
        val builder = apiUrl("3/search/multi")
            .addQueryParameter("language", LocalePrefs.current().tmdbLanguage)
            .addQueryParameter("query", query)
            .addQueryParameter("page", "1")
            .addQueryParameter("include_adult", "false")
        val request = authRequest(builder, apiKey)
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) emptyList()
            else {
                val body = response.body?.string().orEmpty()
                gson.fromJson(body, TmdbListResponse::class.java)
                    .results.orEmpty()
                    .mapNotNull { it.toMedia(null) }
                    .filter { it.mediaType == "movie" || it.mediaType == "tv" }
            }
        }
    }

    private fun matchScore(
        query: String,
        media: TmdbMedia,
        preferredType: String?,
        alternatives: List<String> = emptyList()
    ): Int {
        val original = media.originalTitle.ifBlank { media.title }
        var score = maxOf(textScore(query, media.title), textScore(query, original))
        for (alternative in alternatives) {
            score = maxOf(score, textScore(query, alternative))
        }
        if (preferredType != null) {
            score += if (media.mediaType == preferredType) TYPE_MATCH_BONUS else -TYPE_MATCH_BONUS
        }
        return score
    }

    /** 拉取 TMDB 别名（电影用 titles，剧集用 results），用于匹配中文别名。 */
    private fun fetchAlternativeTitles(media: TmdbMedia): List<String> {
        val key = media.mediaType to media.id
        alternativesCache[key]?.let { return it }
        val apiKey = TmdbPrefs.apiKey.trim()
        if (apiKey.isEmpty()) return emptyList()
        val result: List<String> = try {
            val request = authRequest(apiUrl("3/${media.mediaType}/${media.id}/alternative_titles"), apiKey)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    emptyList()
                } else {
                    val body = response.body?.string().orEmpty()
                    val parsed = gson.fromJson(body, TmdbAlternativeTitlesResponse::class.java)
                    (parsed.titles ?: parsed.results).orEmpty()
                        .mapNotNull { alt -> alt.title?.takeIf { it.isNotBlank() } ?: alt.name }
                        .distinct()
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        alternativesCache[key] = result
        return result
    }

    private fun textScore(query: String, candidate: String): Int {
        val q = canonical(query)
        val c = canonical(candidate)
        if (q.isEmpty() || c.isEmpty()) return NO_MATCH_SCORE
        val qCompact = q.replace(" ", "")
        val cCompact = c.replace(" ", "")
        // 两字以内的短标题（如「倒退」）只接受精确命中，避免匹配到长片名里的片段。
        val shortQuery = qCompact.length <= 2
        val base = when {
            qCompact == cCompact -> EXACT_MATCH_SCORE + 30
            shortQuery -> NO_MATCH_SCORE
            cCompact.startsWith(qCompact) || qCompact.startsWith(cCompact) -> EXACT_MATCH_SCORE
            cCompact.contains(qCompact) || qCompact.contains(cCompact) -> PARTIAL_MATCH_SCORE
            else -> {
                val qTokens = q.split(' ').filter { it.length >= 2 }
                val cTokens = c.split(' ').filter { it.length >= 2 }
                qTokens.count { token ->
                    cTokens.any { it == token || it.contains(token) || token.contains(it) }
                } * TOKEN_MATCH_SCORE
            }
        }
        return if (base == 0) NO_MATCH_SCORE else base
    }

    private fun canonical(value: String): String = value
        .lowercase()
        .replace(NON_WORD_REGEX, " ")
        .replace(WHITESPACE_REGEX, " ")
        .trim()

    /** 解析标题里的季号和年份；年份既看副标题里的四位数字，也保留给调用方兜底。 */
    private fun parseTitleHints(title: String): TitleHints {
        val year = YEAR_REGEX.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        var season = SEASON_WORD_REGEX.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (season == null) {
            SEASON_CN_REGEX.find(title)?.groupValues?.getOrNull(1)?.let { season = parseCnSeason(it) }
        }
        if (season == null) {
            season = SEASON_S_REGEX.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
        // 裸数字季只在没有明确季标记时取，且只取结尾数字，避免把年份当季。
        val loose = if (season == null && year == null) {
            SEASON_TRAILING_REGEX.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
        } else null
        return TitleHints(season = season, looseSeason = loose, year = year)
    }

    /** 中文数字季：一~十、十一、二十一等，超出合理范围视为无效。 */
    private fun parseCnSeason(raw: String): Int? {
        val value = raw.toIntOrNull()
        if (value != null) return value.takeIf { it in 1..50 }
        if (raw == "十") return 10
        if (raw == "百") return null
        val tensIndex = raw.indexOf('十')
        if (tensIndex >= 0) {
            val tens = if (tensIndex == 0) 1 else SEASON_CN_DIGIT_MAP[raw[tensIndex - 1]] ?: return null
            val ones = if (tensIndex == raw.length - 1) 0 else SEASON_CN_DIGIT_MAP[raw[tensIndex + 1]] ?: return null
            return (tens * 10 + ones).takeIf { it in 1..50 }
        }
        if (raw.length == 1) return SEASON_CN_DIGIT_MAP[raw[0]]?.takeIf { it in 1..50 }
        return null
    }

    private fun preferredMediaType(hint: String?): String? {
        if (hint.isNullOrBlank()) return null
        return when {
            hint.contains("电影") || hint.contains("影片") -> "movie"
            hint.contains("剧") || hint.contains("综艺") || hint.contains("动画") ||
                hint.contains("动漫") || hint.contains("卡通") -> "tv"
            else -> null
        }
    }

    private fun containsCjk(value: String): Boolean = value.any { it in '\u4E00'..'\u9FFF' }

    /** 用指定配置测试连通性，返回 null 表示成功，否则返回错误信息。 */
    suspend fun testConnection(
        apiKey: String,
        apiBase: String,
        imageBase: String
    ): String? = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) return@withContext NuvioStrings.get(R.string.tmdb_key_empty)
        try {
            val base = apiBase.trim().ifEmpty { "https://api.tmdb.org" }.trimEnd('/')
            val parsed = base.toHttpUrlOrNull()
                ?: return@withContext NuvioStrings.get(R.string.tmdb_api_invalid)
            val url = parsed.newBuilder().addPathSegments("3/configuration")
            val req = authRequest(url, key)
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext when (resp.code) {
                        401 -> NuvioStrings.get(R.string.tmdb_auth_failed)
                        404, 502, 503 -> NuvioStrings.get(R.string.tmdb_api_unavailable, resp.code)
                        else -> "HTTP ${resp.code}"
                    }
                }
            }
            // 顺带验证图片域名
            val img = imageBase.trim().ifEmpty { "https://image.tmdb.org/t/p" }.trimEnd('/')
            val imgUrl = "$img/w92/1E5baAaEse26fej7uHcjOgEE2t2.jpg"
            val imgReq = Request.Builder().url(imgUrl).head().build()
            client.newCall(imgReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext NuvioStrings.get(R.string.tmdb_image_unavailable, resp.code)
            }
            null
        } catch (e: Exception) {
            NuvioStrings.get(R.string.tmdb_conn_failed, e.message ?: NuvioStrings.get(R.string.tmdb_unreachable))
        }
    }

    /**
     * Logo 语言优先级：简体中文(zh+CN) > 其它中文(港澳台繁体) > 英文 > 空 > 其它。
     * TMDB 的中文 logo 都标 iso_639_1=zh，靠 iso_3166_1 区分 CN(简体)/HK/TW(繁体)；
     * 只按 language 排序会把繁体排在前面，导致 Hero 标题显示繁体。
     */
    private fun logoPriority(language: String?, country: String?): Int {
        val isChinese = language == "zh" || language == "zh-CN" || language == "zh-Hans" || language == "zh-Hant"
        val isSimplified = isChinese && country == "CN"
        val isTraditional = isChinese && country != "CN"
        return when (LocalePrefs.current()) {
            AppLanguage.ENGLISH -> when {
                language == "en" -> 0
                language.isNullOrBlank() -> 1
                isSimplified -> 2
                isTraditional -> 3
                else -> 4
            }
            AppLanguage.TRADITIONAL_CHINESE -> when {
                isTraditional -> 0
                isSimplified -> 1
                language == "en" -> 2
                language.isNullOrBlank() -> 3
                else -> 4
            }
            else -> when {
                isSimplified -> 0
                isTraditional -> 1
                language == "en" -> 2
                language.isNullOrBlank() -> 3
                else -> 4
            }
        }
    }

    private fun fetchDetail(
        mediaType: String,
        id: Int,
        apiKey: String,
        language: String
    ): TmdbDetailResponse? {
        val key = mediaType to id
        detailResponseCache[key]?.let { return it }
        val type = if (mediaType == "tv") "tv" else "movie"
        val builder = apiUrl("3/$type/$id")
            .addQueryParameter("language", language)
            // 一次请求顺带拿分级，避免额外 N+1：电影用 release_dates，剧集用 content_ratings。
            .addQueryParameter("append_to_response", "images,release_dates,content_ratings")
            .addQueryParameter(
                "include_image_language",
                if (LocalePrefs.current() == AppLanguage.ENGLISH) "en,null,zh" else "zh,en,null"
            )
        val request = authRequest(builder, apiKey)
        val result = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null
            else gson.fromJson(response.body?.string().orEmpty(), TmdbDetailResponse::class.java)
        }
        detailResponseCache[key] = result
        return result
    }

    /** 基于可配置 API base（默认 api.tmdb.org，国内可达）构造 URL。 */
    private fun apiUrl(path: String): HttpUrl.Builder {
        val base = TmdbPrefs.apiBase.trim()
            .ifEmpty { "https://api.tmdb.org" }.trimEnd('/')
        val parsed = base.toHttpUrlOrNull()
            ?: throw IllegalStateException(NuvioStrings.get(R.string.tmdb_api_url_invalid, base))
        return parsed.newBuilder().addPathSegments(path)
    }

    /** 兼容 v3 API Key（query 参数）与 Bearer Read Access Token（eyJ 开头）。 */
    private fun authRequest(url: HttpUrl.Builder, apiKey: String): Request {
        val reqBuilder = Request.Builder().header("Accept", "application/json")
        if (apiKey.startsWith("eyJ")) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        } else {
            url.addQueryParameter("api_key", apiKey)
        }
        return reqBuilder.url(url.build()).build()
    }

    companion object {
        private const val MIN_QUERY_LENGTH = 2
        private const val MAX_SEARCH_QUERIES = 4
        private const val MAX_SEARCH_RESULTS = 5
        private const val MAX_CANDIDATES = 5
        private const val MAX_CREDITS = 12
        private const val MAX_DIRECTORS = 3
        private val CREATOR_JOBS = setOf("director", "creator", "writer")
        private const val MAX_ALTERNATIVE_CHECK_QUERIES = 2
        private const val MAX_COMPACT_VARIANTS = 2
        private const val MIN_MATCH_SCORE = 40
        private const val EXACT_MATCH_SCORE = 100
        private const val PARTIAL_MATCH_SCORE = 80
        private val INSTANCES = java.util.concurrent.CopyOnWriteArrayList<TmdbRepository>()

        /** 语言切换后清空所有实例内存缓存，避免继续返回旧语言的标题/简介/logo。 */
        fun clearLanguageCache() {
            INSTANCES.forEach { it.clearCache() }
        }

        private const val TOKEN_MATCH_SCORE = 25
        private const val TYPE_MATCH_BONUS = 10
        private const val YEAR_MATCH_BONUS = 45
        private const val YEAR_NEAR_BONUS = 12
        private const val YEAR_MISMATCH_PENALTY = -30
        private const val NO_MATCH_SCORE = Int.MIN_VALUE / 4

        /** 把 TMDB 图片路径转换为实际 URL，并按配置套用图片代理。 */
        fun imageUrl(path: String?, size: String = "w500"): String? {
            if (path.isNullOrBlank()) return null
            val normalized = if (path.startsWith("/")) path else "/$path"
            val base = TmdbPrefs.imageBase.trim()
                .ifEmpty { "https://image.tmdb.org/t/p" }.trimEnd('/')
            val original = "$base/$size$normalized"
            return applyProxy(original)
        }

        fun backdropUrl(path: String?): String? = imageUrl(path, "w1280")

        fun logoUrl(path: String?): String? = imageUrl(path, "w500")

        private fun applyProxy(original: String): String {
            val proxy = TmdbPrefs.imageProxy.trim()
            if (proxy.isEmpty()) return original
            return if (proxy.contains("{url}")) {
                proxy.replace("{url}", original)
            } else {
                proxy.trimEnd('/') + "/" + original
            }
        }
    }
}
