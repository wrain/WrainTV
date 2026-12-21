package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.runtime.Composable
import com.fongmi.android.tv.ui.stremio.nuvio.core.player.BackgroundTrailerController
import com.fongmi.android.tv.ui.stremio.nuvio.core.player.BackgroundTrailerRequest

/** 空实现：预告片层不渲染（WrainTV 使用订阅源播放，不播放预告片）。 */
@Composable
fun BackgroundTrailerRequestEffect(
    controller: BackgroundTrailerController,
    owner: String,
    request: BackgroundTrailerRequest?
) {
    // no-op
}
