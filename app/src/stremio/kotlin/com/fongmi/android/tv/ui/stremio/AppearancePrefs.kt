package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences

/** 外观配置：由「外观」菜单页维护，首页读取后即时生效。 */
object AppearancePrefs {

    private const val NAME = "wrain_appearance"
    private const val KEY_HERO_FULLSCREEN = "hero_fullscreen"
    private const val KEY_POSTER_COMPACT = "poster_compact"
    private const val KEY_FOCUS_SCALE = "focus_scale"
    private const val KEY_CINEMATIC_ENABLED = "cinematic_enabled"
    private const val KEY_CINEMATIC_IDLE_SECONDS = "cinematic_idle_seconds"
    private const val KEY_CINEMATIC_SLIDE_SECONDS = "cinematic_slide_seconds"
    // 一次性迁移标记：把老版本保存的闲置时长统一到新的 20 秒默认。
    private const val KEY_IDLE_DEFAULT_MIGRATED = "cinematic_idle_default_20_migrated"

    data class Config(
        val heroFullscreen: Boolean = false,
        val posterCompact: Boolean = false,
        val focusScale: Boolean = true,
        // 画报模式：默认开启，20 秒无操作进入，10 秒切换下一张。
        val cinematicEnabled: Boolean = true,
        // 历史配置里有 5 秒档，读取时统一钳到最低 10 秒。
        val cinematicIdleSeconds: Int = 20,
        val cinematicSlideSeconds: Int = 10
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        // 老版本可能保存过 5/10/30/60 秒，升级到本版时统一回到 20 秒默认；只迁移一次，
        // 之后用户在该版本里选的档位照常保留。
        prefs?.let { p ->
            if (!p.getBoolean(KEY_IDLE_DEFAULT_MIGRATED, false)) {
                p.edit()
                    .putInt(KEY_CINEMATIC_IDLE_SECONDS, 20)
                    .putBoolean(KEY_IDLE_DEFAULT_MIGRATED, true)
                    .apply()
            }
        }
    }

    fun current(): Config {
        val p = prefs ?: return Config()
        return Config(
            heroFullscreen = p.getBoolean(KEY_HERO_FULLSCREEN, false),
            posterCompact = p.getBoolean(KEY_POSTER_COMPACT, false),
            focusScale = p.getBoolean(KEY_FOCUS_SCALE, true),
            cinematicEnabled = p.getBoolean(KEY_CINEMATIC_ENABLED, true),
            cinematicIdleSeconds = p.getInt(KEY_CINEMATIC_IDLE_SECONDS, 20).coerceAtLeast(10),
            cinematicSlideSeconds = p.getInt(KEY_CINEMATIC_SLIDE_SECONDS, 10)
        )
    }

    fun save(config: Config) {
        prefs?.edit()
            ?.putBoolean(KEY_HERO_FULLSCREEN, config.heroFullscreen)
            ?.putBoolean(KEY_POSTER_COMPACT, config.posterCompact)
            ?.putBoolean(KEY_FOCUS_SCALE, config.focusScale)
            ?.putBoolean(KEY_CINEMATIC_ENABLED, config.cinematicEnabled)
            ?.putInt(KEY_CINEMATIC_IDLE_SECONDS, config.cinematicIdleSeconds)
            ?.putInt(KEY_CINEMATIC_SLIDE_SECONDS, config.cinematicSlideSeconds)
            ?.apply()
    }
}
