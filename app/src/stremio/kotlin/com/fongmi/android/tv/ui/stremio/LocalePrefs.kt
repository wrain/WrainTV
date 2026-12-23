package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import com.fongmi.android.tv.ui.stremio.nuvio.LocaleCache

/** 应用内界面语言档位：仅影响 UI 文案与 TMDB 元数据请求语言，不翻译订阅站源/片名。 */
enum class AppLanguage(
    val tag: String,
    val displayName: String,
    val tmdbLanguage: String
) {
    ENGLISH("en", "English", "en-US"),
    SIMPLIFIED_CHINESE("zh-CN", "简体中文", "zh-CN"),
    TRADITIONAL_CHINESE("zh-TW", "繁體中文", "zh-TW");

    companion object {
        val OPTIONS: List<AppLanguage> = entries

        fun fromTag(tag: String?): AppLanguage =
            OPTIONS.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: SIMPLIFIED_CHINESE
    }
}

/** 语言偏好：与 [LocaleCache] 联动，所有 stremio Activity 通过 attachBaseContext 应用。 */
object LocalePrefs {

    private const val NAME = "wrain_locale"
    private const val KEY_LANGUAGE = "language"

    private var prefs: SharedPreferences? = null

    val languageState = mutableStateOf(AppLanguage.SIMPLIFIED_CHINESE)

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        languageState.value = AppLanguage.fromTag(prefs?.getString(KEY_LANGUAGE, AppLanguage.SIMPLIFIED_CHINESE.tag))
        LocaleCache.localeTag = languageState.value.tag
    }

    fun current(): AppLanguage = languageState.value

    fun setLanguage(language: AppLanguage) {
        languageState.value = language
        LocaleCache.localeTag = language.tag
        prefs?.edit()?.putString(KEY_LANGUAGE, language.tag)?.apply()
        NuvioStrings.clearCache()
        TmdbRepository.clearLanguageCache()
    }
}
