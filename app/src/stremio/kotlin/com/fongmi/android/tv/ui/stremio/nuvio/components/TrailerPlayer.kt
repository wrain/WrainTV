package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 空实现：Hero/卡片内的预告片播放器占位（WrainTV 不播放预告片）。 */
@Composable
fun TrailerPlayer(
    trailerUrl: String?,
    trailerAudioUrl: String? = null,
    isPlaying: Boolean,
    isPaused: Boolean = false,
    onEnded: () -> Unit,
    onError: () -> Unit = {},
    onFirstFrameRendered: () -> Unit = {},
    muted: Boolean = false,
    seekRequestToken: Int = 0,
    seekDeltaMs: Long = 0L,
    onProgressChanged: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onRemoteKey: (keyCode: Int, action: Int, repeatCount: Int) -> Boolean = { _, _, _ -> false },
    cropToFill: Boolean = false,
    overscanZoom: Float = 1f,
    autoCropLetterbox: Boolean = false,
    modifier: Modifier = Modifier
) {
    // no-op: 预告片渲染被省略
}
