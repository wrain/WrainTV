package com.fongmi.android.tv.ui.stremio.nuvio.core.tracking

import com.fongmi.android.tv.ui.stremio.nuvio.model.LibraryEntryInput
import com.fongmi.android.tv.ui.stremio.nuvio.model.ListMembershipChanges

/** 精简版：WrainTV 无第三方追踪服务， membership 操作全部空实现。 */
fun interface LibraryMembershipLookup {
    fun contains(itemId: String, itemType: String): Boolean
}

interface TrackingLibraryProvider {
    val providerId: TrackingProviderId
    suspend fun applyMembershipChanges(
        item: LibraryEntryInput,
        changes: ListMembershipChanges,
        destructiveRemovalConfirmed: Boolean = false
    ) {}
}
