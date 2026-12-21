package com.fongmi.android.tv.ui.stremio.nuvio.core.tracking

data class TrackingExternalIds(
    val imdb: String? = null,
    val tmdb: Long? = null,
    val tvdb: String? = null,
    val trakt: Long? = null,
    val simkl: Long? = null,
    val mal: Long? = null
) {
    val hasAny: Boolean get() = listOf(imdb, tmdb, tvdb, trakt, simkl, mal).any { it != null }
}
