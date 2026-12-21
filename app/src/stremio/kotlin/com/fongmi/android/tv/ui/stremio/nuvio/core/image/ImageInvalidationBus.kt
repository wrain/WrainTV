package com.fongmi.android.tv.ui.stremio.nuvio.core.image

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object ImageInvalidationBus {
    // DROP_OLDEST: on a burst of invalidations never silently drop the newest event (which is the
    // one that matters for refreshing an image); evict the stale ones instead. tryEmit now always
    // succeeds instead of returning false and losing the notification when the buffer is full.
    private val _events = MutableSharedFlow<String>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<String> = _events.asSharedFlow()
    private const val COUNTER_CACHE_MAX = 512
    // LRU with access order: frequently revalidated URLs stay, long-unseen ones are evicted.
    // Without a bound this map grew by one entry per image ever browsed, for the app's lifetime.
    private val counters = object : LinkedHashMap<String, MutableIntState>(COUNTER_CACHE_MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableIntState>?): Boolean {
            return size > COUNTER_CACHE_MAX
        }
    }
    fun counterFor(url: String): MutableIntState = counters.getOrPut(url) { mutableIntStateOf(0) }
    fun notifyInvalidated(url: String) {
        counters[url]?.intValue?.let { }
        _events.tryEmit(url)
    }
}
