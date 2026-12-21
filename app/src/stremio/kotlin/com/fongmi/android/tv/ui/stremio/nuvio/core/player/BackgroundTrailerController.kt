package com.fongmi.android.tv.ui.stremio.nuvio.core.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect

/** 精简版预告片请求；视觉组件需要其字段签名，但实际不播放。 */
@Stable
class BackgroundTrailerRequest(
    val videoUrl: String,
    val audioUrl: String? = null,
    val isPlaying: Boolean = true,
    val isPaused: Boolean = false,
    val muted: Boolean = false,
    val cropToFill: Boolean = true,
    val autoCropLetterbox: Boolean = true,
    val seekRequestToken: Int = 0,
    val seekDeltaMs: Long = 0L,
    val bounds: Rect? = null,
    val overscanZoom: Float = 1f,
    val alpha: () -> Float = { 1f },
    val onEnded: () -> Unit = {},
    val onFirstFrameRendered: () -> Unit = {},
    val onProgressChanged: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    val onRemoteKey: (keyCode: Int, action: Int, repeatCount: Int) -> Boolean = { _, _, _ -> false }
) {
    fun paused(): BackgroundTrailerRequest = this
    fun hasSamePlayback(other: BackgroundTrailerRequest): Boolean = videoUrl == other.videoUrl
}

/** 空控制器：所有预告片请求都被忽略，避免引入 ExoPlayer 私有引擎。 */
@Stable
class BackgroundTrailerController {
    fun update(owner: String, request: BackgroundTrailerRequest?) {}
    fun release(owner: String) {}
    fun clearRendered(owner: String) {}
    fun markRendered(owner: String) {}
    fun isRenderingFor(owner: String): Boolean = false
}

val LocalBackgroundTrailerController = staticCompositionLocalOf { BackgroundTrailerController() }
