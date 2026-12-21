package com.fongmi.android.tv.ui.stremio.nuvio.home

import com.fongmi.android.tv.ui.stremio.nuvio.model.isPlaceholder

/**
 * A catalog row draws the sweeping placeholder shimmer only while it is still loading and its
 * cards are placeholders. Once the real posters arrive nothing reads the shimmer offset any more.
 */
internal fun showsPlaceholderShimmer(isLoading: Boolean, firstItemImageUrl: String?): Boolean =
    isLoading && firstItemImageUrl.isPlaceholder()

internal fun HeroCarouselRow.showsPlaceholderShimmer(): Boolean =
    showsPlaceholderShimmer(isLoading, items.list.firstOrNull()?.imageUrl)
