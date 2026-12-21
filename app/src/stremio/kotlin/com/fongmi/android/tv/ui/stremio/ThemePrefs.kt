package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme

/**
 * 主题色偏好：全局单例 + Compose 可观察状态。
 * 切换主题时写磁盘并更新 [themeState]，所有包了 NuvioTheme 的页面会随之重组。
 */
object ThemePrefs {

    private const val NAME = "wrain_theme"
    private const val KEY_THEME = "app_theme"

    /** 外观页「主题色」项就地展示的预设主题（默认冰蓝）。 */
    val PRESETS: List<AppTheme> = listOf(
        AppTheme.ARCTIC_BLUE,
        AppTheme.GOLD,
        AppTheme.JADE,
        AppTheme.GRAPHITE,
        AppTheme.OCEAN,
        AppTheme.WHITE
    )

    private var prefs: SharedPreferences? = null

    /** 当前主题的可观察状态；默认冰蓝。 */
    val themeState = mutableStateOf(AppTheme.ARCTIC_BLUE)

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val name = prefs?.getString(KEY_THEME, AppTheme.ARCTIC_BLUE.name) ?: AppTheme.ARCTIC_BLUE.name
        themeState.value = runCatching { AppTheme.valueOf(name) }.getOrDefault(AppTheme.ARCTIC_BLUE)
    }

    fun current(): AppTheme = themeState.value

    fun set(theme: AppTheme) {
        themeState.value = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }
}
