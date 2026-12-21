package com.fongmi.android.tv.ui.stremio.nuvio.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.fongmi.android.tv.R

@Composable
fun localizedGenreLabel(genre: String): String {
    val context = LocalContext.current
    return localizedGenreLabel(context, genre)
}

/**
 * 订阅源分类名里的大类占位词（Movie/Series/剧集…）——它们不是影片真实类型，
 * 且常与内容不符（站源把剧集标成 Movie）。这类词不应当作类型标签展示；
 * 只保留真实类型（剧情/科幻/动作…）。中英文都过滤，大小写不敏感。
 */
private val GENERIC_TYPE_LABELS = setOf(
    "movie", "movies", "film", "films", "series", "tv", "电影", "电影片", "剧集", "电视剧",
    "电视", "电视片", "综艺", "动漫", "动画电影", "剧场", "视频"
)

fun isGenericTypeLabel(value: String?): Boolean {
    if (value.isNullOrBlank()) return false
    return value.trim().lowercase() in GENERIC_TYPE_LABELS
}

fun localizedGenreLabel(context: Context, genre: String): String {
    // 渲染层兜底：泛类型词（Movie/Series/电影/剧集…）返回空串，杜绝英文 Movie 漏到 Hero/画报。
    if (isGenericTypeLabel(genre)) return ""
    // Normalize Trakt-style slugs (science-fiction → science fiction) without inventing
    // non-existent genres. Hyphen collapse must keep '&' genres matchable: TMDB
    // "sci-fi & fantasy" becomes "sci fi & fantasy".
    val key = genre.lowercase().trim().replace("-", " ")
    return when (key) {
        "action" -> context.getString(R.string.genre_action)
        "adventure" -> context.getString(R.string.genre_adventure)
        "animation" -> context.getString(R.string.genre_animation)
        "comedy" -> context.getString(R.string.genre_comedy)
        "crime" -> context.getString(R.string.genre_crime)
        "documentary" -> context.getString(R.string.genre_documentary)
        "drama" -> context.getString(R.string.genre_drama)
        "family" -> context.getString(R.string.genre_family)
        "fantasy" -> context.getString(R.string.genre_fantasy)
        "history" -> context.getString(R.string.genre_history)
        "horror" -> context.getString(R.string.genre_horror)
        "music" -> context.getString(R.string.genre_music)
        "mystery" -> context.getString(R.string.genre_mystery)
        "romance" -> context.getString(R.string.genre_romance)
        "science fiction" -> context.getString(R.string.genre_science_fiction)
        "tv movie" -> context.getString(R.string.genre_tv_movie)
        "thriller" -> context.getString(R.string.genre_thriller)
        "war" -> context.getString(R.string.genre_war)
        "western" -> context.getString(R.string.genre_western)
        // Trakt-only genres (from Trakt get-genres movie + show lists)
        "anime" -> context.getString(R.string.genre_anime)
        "biography" -> context.getString(R.string.genre_biography)
        "children" -> context.getString(R.string.genre_children)
        "donghua" -> context.getString(R.string.genre_donghua)
        "game show" -> context.getString(R.string.genre_game_show)
        "holiday" -> context.getString(R.string.genre_holiday)
        "home and garden" -> context.getString(R.string.genre_home_and_garden)
        "mini series" -> context.getString(R.string.genre_mini_series)
        "musical" -> context.getString(R.string.genre_musical)
        "none" -> context.getString(R.string.genre_none)
        "short" -> context.getString(R.string.genre_short)
        "special interest" -> context.getString(R.string.genre_special_interest)
        "sporting event" -> context.getString(R.string.genre_sporting_event)
        "superhero" -> context.getString(R.string.genre_superhero)
        "suspense" -> context.getString(R.string.genre_suspense)
        "talk show" -> context.getString(R.string.genre_talk)
        // TMDB combined genres (already used by the app; keep after hyphen normalize)
        "action & adventure" -> context.getString(R.string.genre_action_adventure)
        "kids" -> context.getString(R.string.genre_kids)
        "news" -> context.getString(R.string.genre_news)
        "reality" -> context.getString(R.string.genre_reality)
        "sci fi & fantasy" -> context.getString(R.string.genre_sci_fi_fantasy)
        "soap" -> context.getString(R.string.genre_soap)
        "talk" -> context.getString(R.string.genre_talk)
        "war & politics" -> context.getString(R.string.genre_war_politics)
        else -> genre
    }
}

