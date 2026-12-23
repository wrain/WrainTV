package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.R
import com.fongmi.android.tv.impl.BufferListener
import com.fongmi.android.tv.impl.UaListener
import com.fongmi.android.tv.player.mpv.MpvUtil
import com.fongmi.android.tv.setting.PlayerSetting
import com.fongmi.android.tv.setting.Setting
import com.fongmi.android.tv.ui.dialog.BufferDialog
import com.fongmi.android.tv.ui.dialog.MpvConfDialog
import com.fongmi.android.tv.ui.dialog.UaDialog
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.utils.ResUtil

/** Nuvio 风格播放器设置页，功能与原 SettingPlayerActivity 一致。 */
class NuvioPlayerSettingActivity : FragmentActivity(), UaListener, BufferListener {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioPlayerSettingActivity::class.java))
        }
    }

    private var tick by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PlayerSetting.isBackgroundPiP()) PlayerSetting.putBackground(1)
        setContent {
            val t = tick
            val exo = PlayerSetting.isExo()
            val engine = remember(t) { ResUtil.getStringArray(R.array.select_engine) }
            val engineName = remember(t) { engine.getOrNull(PlayerSetting.getEngine()).orEmpty() }
            val items = buildItems(exo, engineName)
            NuvioSettingSubScreen(
                title = getString(R.string.setting_player),
                items = items,
                onItemClick = { handle(it, exo) },
                onNavigate = { NuvioSettingNav.handle(this@NuvioPlayerSettingActivity, it) },
                onBack = { finish() }
            )
        }
    }

    private fun buildItems(exo: Boolean, engineName: String): List<SubSettingItem> {
        return listOf(
            SubSettingItem("engine", getString(R.string.player_engine), value = engineName),
            SubSettingItem("mpvConf", getString(R.string.player_mpv_conf), visible = !exo),
            SubSettingItem("output", getString(R.string.player_output_setting)),
            SubSettingItem("preload", getString(R.string.player_preload_setting)),
            SubSettingItem("adblock", getString(R.string.player_adblock), switch = Setting.isAdblock()),
            SubSettingItem("background", getString(R.string.player_background), switch = PlayerSetting.isBackgroundOn()),
            SubSettingItem("buffer", getString(R.string.player_buffer), value = PlayerSetting.getBuffer().toString(), suffix = getString(R.string.times), visible = exo),
            SubSettingItem("ua", getString(R.string.player_ua))
        )
    }

    private fun handle(key: String, exo: Boolean) {
        when (key) {
            "engine" -> {
                val engine = ResUtil.getStringArray(R.array.select_engine)
                val index = (PlayerSetting.getEngine() + 1) % PlayerSetting.getEngineCount()
                if (index == PlayerSetting.ENGINE_MPV && !MpvUtil.checkInstalled()) return
                PlayerSetting.putEngine(index)
                tick++
            }
            "mpvConf" -> MpvConfDialog.show(this)
            "output" -> NuvioOutputSettingActivity.start(this)
            "preload" -> NuvioPreloadSettingActivity.start(this)
            "adblock" -> { Setting.putAdblock(!Setting.isAdblock()); tick++ }
            "background" -> { PlayerSetting.putBackground(if (PlayerSetting.isBackgroundOn()) 0 else 1); tick++ }
            "buffer" -> BufferDialog.show(this)
            "ua" -> UaDialog.show(this)
        }
    }

    override fun setBuffer(times: Int) {
        PlayerSetting.putBuffer(times)
        tick++
    }

    override fun setUa(ua: String) {
        Setting.putUa(ua)
    }

    override fun onResume() {
        super.onResume()
        tick++
    }

}
