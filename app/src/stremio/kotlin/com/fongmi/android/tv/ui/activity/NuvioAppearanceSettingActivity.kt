package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.FontPrefs
import com.fongmi.android.tv.ui.stremio.ThemePrefs
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem

/** 画报闲置时长的展示：整分钟档用「分钟」，其余仍用「秒」。 */
private fun formatIdleSeconds(seconds: Int): String =
    if (seconds >= 60 && seconds % 60 == 0) NuvioStrings.get(R.string.app_minutes, seconds / 60) else NuvioStrings.get(R.string.app_seconds, seconds)

/** 字体大小档位的展示。 */
private fun formatFontScale(scale: Float): String = when (scale) {
    1.0f -> NuvioStrings.get(R.string.app_font_scale_100)
    1.15f -> NuvioStrings.get(R.string.app_font_scale_115)
    1.30f -> NuvioStrings.get(R.string.app_font_scale_130)
    else -> "${(scale * 100).toInt()}%"
}

/** Nuvio 风格外观二级设置页：全屏 Hero / 紧凑海报 / 焦点缩放，切换即时生效。 */
class NuvioAppearanceSettingActivity : FragmentActivity() {

    private var tick by mutableIntStateOf(0)

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioAppearanceSettingActivity::class.java))
        }
    }

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearancePrefs.init(this)
        setContent {
            val t = tick
            val cfg = AppearancePrefs.current()
            val theme = ThemePrefs.current()
            val items = listOf(
                SubSettingItem(
                    "themeColor", NuvioStrings.get(R.string.app_theme),
                    value = when (theme) {
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.ARCTIC_BLUE -> NuvioStrings.get(R.string.theme_arctic_blue)
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.GOLD -> NuvioStrings.get(R.string.theme_gold)
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.JADE -> NuvioStrings.get(R.string.theme_jade)
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.GRAPHITE -> NuvioStrings.get(R.string.theme_graphite)
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.OCEAN -> NuvioStrings.get(R.string.theme_ocean)
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.WHITE -> NuvioStrings.get(R.string.theme_white)
                        else -> theme.displayName
                    },
                    presetThemes = ThemePrefs.PRESETS,
                    currentTheme = theme
                ),
                SubSettingItem(
                    "fontScale", NuvioStrings.get(R.string.app_font_size),
                    value = formatFontScale(FontPrefs.currentScale())
                ),
                SubSettingItem(
                    "fontFamily", NuvioStrings.get(R.string.app_font),
                    value = FontPrefs.currentFont().displayName,
                    description = NuvioStrings.get(R.string.app_font_note)
                ),
                SubSettingItem("heroFullscreen", NuvioStrings.get(R.string.app_hero_fullscreen), switch = cfg.heroFullscreen),
                SubSettingItem("cinematicEnabled", NuvioStrings.get(R.string.app_cinematic), switch = cfg.cinematicEnabled),
                SubSettingItem(
                    "cinematicIdleSeconds", NuvioStrings.get(R.string.app_cinematic_idle),
                    value = formatIdleSeconds(cfg.cinematicIdleSeconds),
                    visible = cfg.cinematicEnabled
                ),
                SubSettingItem(
                    "cinematicSlideSeconds", NuvioStrings.get(R.string.app_cinematic_interval),
                    value = NuvioStrings.get(R.string.app_seconds, cfg.cinematicSlideSeconds),
                    visible = cfg.cinematicEnabled
                )
            )
            NuvioSettingSubScreen(
                title = NuvioStrings.get(R.string.set_appearance),
                items = items,
                onItemClick = { handle(it) },
                onNavigate = { NuvioSettingNav.handle(this@NuvioAppearanceSettingActivity, it) },
                onBack = { finish() },
                onThemeSelected = { ThemePrefs.set(it); tick++ }
            )
        }
    }

    private fun handle(key: String) {
        val cfg = AppearancePrefs.current()
        when (key) {
            "fontScale" -> {
                val options = FontPrefs.SCALE_OPTIONS
                val current = FontPrefs.currentScale()
                val index = options.indexOfFirst { it >= current - 0.001f }.let { if (it < 0) 0 else it }
                FontPrefs.setScale(options[(index + 1) % options.size])
            }
            "fontFamily" -> {
                val options = FontPrefs.FONT_OPTIONS
                val next = options[(options.indexOf(FontPrefs.currentFont()) + 1) % options.size]
                FontPrefs.setFont(next)
            }
            "heroFullscreen" -> AppearancePrefs.save(cfg.copy(heroFullscreen = !cfg.heroFullscreen))
            "cinematicEnabled" -> AppearancePrefs.save(cfg.copy(cinematicEnabled = !cfg.cinematicEnabled))
            // 数值项沿用设置页「点按切换」的交互：每按一次 OK 切到下一档，循环。
            "cinematicIdleSeconds" -> {
                val options = listOf(10, 15, 20, 30, 60, 120, 180, 600)
                val next = options[(options.indexOf(cfg.cinematicIdleSeconds) + 1) % options.size]
                AppearancePrefs.save(cfg.copy(cinematicIdleSeconds = next))
            }
            "cinematicSlideSeconds" -> {
                val options = listOf(5, 8, 10, 15, 20, 30)
                val next = options[(options.indexOf(cfg.cinematicSlideSeconds) + 1) % options.size]
                AppearancePrefs.save(cfg.copy(cinematicSlideSeconds = next))
            }
        }
        tick++
    }
}
