package com.fongmi.android.tv.ui.activity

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
import com.fongmi.android.tv.R
import com.fongmi.android.tv.impl.DanmakuListener
import com.fongmi.android.tv.setting.DanmakuSetting
import com.fongmi.android.tv.ui.dialog.DanmakuApiDialog
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem

/** Nuvio 风格弹幕设置页，功能与原 SettingDanmakuActivity 一致。 */
class NuvioDanmakuSettingActivity : FragmentActivity(), DanmakuListener {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioDanmakuSettingActivity::class.java))
        }
    }

    private var tick by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val t = tick
            val load = DanmakuSetting.isLoad()
            val hasApi = DanmakuSetting.getEffectiveApiUrl().isNotBlank()
            val items = listOf(
                SubSettingItem("load", getString(R.string.danmaku_load), switch = load),
                SubSettingItem("api", getString(R.string.danmaku_api), value = getString(if (hasApi) R.string.yes else R.string.none), visible = load),
                SubSettingItem("auto", getString(R.string.danmaku_auto_load), switch = DanmakuSetting.isAuto(), visible = load && hasApi),
                SubSettingItem("spider", getString(R.string.danmaku_spider_first), switch = DanmakuSetting.isSpiderFirst(), visible = load && hasApi && DanmakuSetting.isAuto())
            )
            NuvioSettingSubScreen(
                title = getString(R.string.setting_danmaku),
                items = items,
                onItemClick = { handle(it) },
                onNavigate = { NuvioSettingNav.handle(this@NuvioDanmakuSettingActivity, it) },
                onBack = { finish() }
            )
        }
    }

    private fun handle(key: String) {
        when (key) {
            "load" -> { DanmakuSetting.putLoad(!DanmakuSetting.isLoad()); tick++ }
            "api" -> DanmakuApiDialog.show(this)
            "auto" -> { DanmakuSetting.putAuto(!DanmakuSetting.isAuto()); tick++ }
            "spider" -> { DanmakuSetting.putSpiderFirst(!DanmakuSetting.isSpiderFirst()); tick++ }
        }
    }

    override fun setDanmakuApi(url: String) {
        DanmakuSetting.putApiUrl(url)
        tick++
    }
}
