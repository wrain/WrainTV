package com.fongmi.android.tv.ui.stremio.nuvio.core.streams

/** 精简版：WrainTV 里订阅源条目默认都可以播放；不需要 Nuvio 的 Addon/Scraper 类型。 */
internal data class PlaybackAvailability(
    val isLoaded: Boolean = true
) {
    fun canStream(type: String, videoId: String, contentId: String = videoId): Boolean = true
}
