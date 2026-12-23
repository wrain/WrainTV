package com.fongmi.android.tv.ui.stremio

import android.content.Context
import com.fongmi.android.tv.App
import com.fongmi.android.tv.ui.stremio.nuvio.LocaleCache
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale

/** 统一取应用内语言的字符串，供非 Compose 与回调代码使用；Compose 顶层也复用同一份本地化 Context。 */
object NuvioStrings {

    private var cachedTag: String? = null
    private var cachedContext: Context? = null

    fun context(): Context {
        val tag = LocaleCache.localeTag
        val cached = cachedContext
        if (tag == cachedTag && cached != null) return cached
        return App.get().withAppLocale().also {
            cachedTag = tag
            cachedContext = it
        }
    }

    /** 无参数时走单参 getString，避免文案中的字面 "%" 被 String.format 误当格式符。 */
    fun get(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context().getString(id) else context().getString(id, *args)

    /** 语言切换时丢弃旧 locale 的 Context 缓存。 */
    fun clearCache() {
        cachedTag = null
        cachedContext = null
    }
}
