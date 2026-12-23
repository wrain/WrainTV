package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import com.fongmi.android.tv.ui.stremio.nuvio.model.AppFont

/**
 * 字体偏好：字号缩放与字体家族，全局单例 + Compose 可观察状态。
 * 与 ThemePrefs 一致，在首页组合前调用 init，避免组合期间状态变更打断焦点认领。
 */
object FontPrefs {

    private const val NAME = "wrain_font"
    private const val KEY_SCALE = "font_scale"
    private const val KEY_FAMILY = "font_family"

    /** 外观页「字体大小」项循环使用的档位。 */
    val SCALE_OPTIONS: List<Float> = listOf(1.0f, 1.15f, 1.30f)

    /** 外观页「字体」项循环使用的字体家族。 */
    val FONT_OPTIONS: List<AppFont> = AppFont.entries

    private var prefs: SharedPreferences? = null

    val scaleState = mutableStateOf(1.0f)
    val fontState = mutableStateOf(AppFont.INTER)

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val scale = prefs?.getFloat(KEY_SCALE, 1.0f) ?: 1.0f
        val family = prefs?.getString(KEY_FAMILY, AppFont.INTER.name) ?: AppFont.INTER.name
        scaleState.value = scale.coerceIn(SCALE_OPTIONS.first(), SCALE_OPTIONS.last())
        fontState.value = runCatching { AppFont.valueOf(family) }.getOrDefault(AppFont.INTER)
    }

    fun currentScale(): Float = scaleState.value

    fun currentFont(): AppFont = fontState.value

    fun setScale(scale: Float) {
        val clamped = scale.coerceIn(SCALE_OPTIONS.first(), SCALE_OPTIONS.last())
        scaleState.value = clamped
        prefs?.edit()?.putFloat(KEY_SCALE, clamped)?.apply()
    }

    fun setFont(font: AppFont) {
        fontState.value = font
        prefs?.edit()?.putString(KEY_FAMILY, font.name)?.apply()
    }
}
