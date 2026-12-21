package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import com.fongmi.android.tv.BuildConfig

/**
 * TMDB 运行时配置。
 *
 * setValue 保存后首页可调用 refresh() 重新加载，无需重新编译 APK。
 * 默认值来自 BuildConfig（local.properties），用户填写后覆盖。
 */
object TmdbPrefs {

    private const val NAME = "wraintv_tmdb"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_API_BASE = "api_base"
    private const val KEY_IMAGE_BASE = "image_base"
    private const val KEY_PROXY = "image_proxy"

    private var prefs: SharedPreferences? = null
    private val listeners = mutableListOf<() -> Unit>()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        }
    }

    private fun sp(): SharedPreferences =
        prefs ?: throw IllegalStateException("TmdbPrefs 未初始化，请先调用 init(context)")

    var apiKey: String
        get() = sp().getString(KEY_API_KEY, BuildConfig.TMDB_API_KEY).orEmpty()
        set(value) = sp().edit().putString(KEY_API_KEY, value.trim()).apply().also { notifyChanged() }

    var apiBase: String
        get() = sp().getString(KEY_API_BASE, BuildConfig.TMDB_API_BASE).orEmpty()
            .ifEmpty { "https://api.tmdb.org" }
        set(value) = sp().edit().putString(KEY_API_BASE, value.trim()).apply()

    var imageBase: String
        get() = sp().getString(KEY_IMAGE_BASE, BuildConfig.TMDB_IMAGE_BASE).orEmpty()
            .ifEmpty { "https://image.tmdb.org/t/p" }
        set(value) = sp().edit().putString(KEY_IMAGE_BASE, value.trim()).apply()

    var imageProxy: String
        get() = sp().getString(KEY_PROXY, BuildConfig.TMDB_IMAGE_PROXY).orEmpty()
        set(value) = sp().edit().putString(KEY_PROXY, value.trim()).apply()

    data class Config(
        val apiKey: String,
        val apiBase: String,
        val imageBase: String,
        val imageProxy: String
    )

    fun current(): Config = Config(apiKey, apiBase, imageBase, imageProxy)

    fun save(config: Config) {
        sp().edit()
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_API_BASE, config.apiBase.trim())
            .putString(KEY_IMAGE_BASE, config.imageBase.trim())
            .putString(KEY_PROXY, config.imageProxy.trim())
            .apply()
        notifyChanged()
    }

    fun addListener(listener: () -> Unit) {
        if (listener !in listeners) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        listeners.toList().forEach { runCatching { it() } }
    }
}
