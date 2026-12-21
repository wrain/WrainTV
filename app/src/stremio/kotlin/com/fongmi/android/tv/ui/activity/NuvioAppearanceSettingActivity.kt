package com.fongmi.android.tv.ui.activity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.ThemePrefs
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem

/** 画报闲置时长的展示：整分钟档用「分钟」，其余仍用「秒」。 */
private fun formatIdleSeconds(seconds: Int): String =
    if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} 分钟" else "$seconds 秒"

/** Nuvio 风格外观二级设置页：全屏 Hero / 紧凑海报 / 焦点缩放，切换即时生效。 */
class NuvioAppearanceSettingActivity : FragmentActivity() {

    private var tick by mutableIntStateOf(0)

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioAppearanceSettingActivity::class.java))
        }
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
                    "themeColor", "主题色",
                    value = when (theme) {
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.ARCTIC_BLUE -> "冰蓝"
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.GOLD -> "鎏金"
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.JADE -> "翡翠"
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.GRAPHITE -> "石墨"
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.OCEAN -> "海蓝"
                        com.fongmi.android.tv.ui.stremio.nuvio.model.AppTheme.WHITE -> "简约白"
                        else -> theme.displayName
                    },
                    presetThemes = ThemePrefs.PRESETS,
                    currentTheme = theme
                ),
                SubSettingItem("heroFullscreen", "首页全屏海报", switch = cfg.heroFullscreen),
                SubSettingItem("cinematicEnabled", "画报模式", switch = cfg.cinematicEnabled),
                SubSettingItem(
                    "cinematicIdleSeconds", "无操作进入画报",
                    value = formatIdleSeconds(cfg.cinematicIdleSeconds),
                    visible = cfg.cinematicEnabled
                ),
                SubSettingItem(
                    "cinematicSlideSeconds", "画报切换间隔",
                    value = "${cfg.cinematicSlideSeconds} 秒",
                    visible = cfg.cinematicEnabled
                )
            )
            NuvioSettingSubScreen(
                title = "外观设置",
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
