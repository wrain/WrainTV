package com.fongmi.android.tv.ui.stremio.nuvio.core.tracking


enum class TrackingProviderId(val storageId: String) {
    TRAKT("trakt"),
    SIMKL("simkl"),
    MDBLIST("mdblist");

    companion object {
        fun fromStorage(value: String?): TrackingProviderId? {
            val normalized = value?.trim() ?: return null
            return entries.firstOrNull { provider ->
                provider.storageId.equals(normalized, ignoreCase = true) ||
                    provider.name.equals(normalized, ignoreCase = true)
            }
        }
    }
}

// 精简版：仅保留首页视觉需要的 provider id 定义，移除 Hilt/StateFlow/Scrobbler 复杂依赖。
