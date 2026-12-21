package com.fongmi.android.tv.ui.stremio.nuvio.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.fongmi.android.tv.ui.stremio.nuvio.core.streams.PlaybackAvailability
import com.fongmi.android.tv.ui.stremio.nuvio.home.ContinueWatchingItem

internal val LocalPlaybackAvailability = compositionLocalOf { PlaybackAvailability() }

/** 精简版：无需 Hilt，直接提供"全部可播放"。 */
@Composable
internal fun PlaybackAvailabilityProvider(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPlaybackAvailability provides PlaybackAvailability(), content = content)
}

internal fun PlaybackAvailability.canStream(item: ContinueWatchingItem): Boolean = true
