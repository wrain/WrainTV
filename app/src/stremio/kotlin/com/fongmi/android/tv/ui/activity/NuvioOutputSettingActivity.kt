package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.R
import com.fongmi.android.tv.player.mpv.MpvUtil
import com.fongmi.android.tv.setting.OutputSetting
import com.fongmi.android.tv.setting.PlayerSetting
import com.fongmi.android.tv.setting.Setting
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.utils.Notify
import com.fongmi.android.tv.utils.ResUtil
import androidx.media3.common.DolbyVisionOutputPolicy

/** Nuvio 风格输出设置页，功能与原 SettingOutputActivity 一致。 */
class NuvioOutputSettingActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioOutputSettingActivity::class.java))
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
            val exo = PlayerSetting.isExo()
            val vulkan = !exo && MpvUtil.isVulkanSupported()
            val motionSupported = if (exo) Build.VERSION.SDK_INT >= Build.VERSION_CODES.O else vulkan
            val showMpvOptions = !exo && !MpvUtil.isMotionEnabled()
            val renderModes = ResUtil.getStringArray(R.array.select_render)
            val dolbyModes = ResUtil.getStringArray(R.array.select_dolby_vision_output)
            val motionModes = ResUtil.getStringArray(R.array.select_motion)
            val items = listOf(
                SubSettingItem("render", getString(R.string.player_render), value = renderModes.getOrNull(OutputSetting.getRender()).orEmpty()),
                SubSettingItem("dolby", getString(R.string.player_dolby_vision_output), value = dolbyModes.getOrNull(OutputSetting.getDolbyVisionOutputPolicy()).orEmpty()),
                SubSettingItem("audioPass", getString(R.string.player_audio_pass_through), switch = OutputSetting.isAudioPassThrough()),
                SubSettingItem("tunnel", getString(R.string.player_tunnel), switch = OutputSetting.isTunnel(), visible = exo),
                SubSettingItem("motion", getString(R.string.player_motion), value = motionModes.getOrNull(OutputSetting.getMotion()).orEmpty(), visible = motionSupported),
                SubSettingItem("mpvGpuNext", getString(R.string.player_mpv_gpu_next), switch = OutputSetting.isMpvGpuNext(), visible = showMpvOptions),
                SubSettingItem("mpvVulkan", getString(R.string.player_mpv_vulkan), switch = OutputSetting.isMpvVulkan(), visible = showMpvOptions && vulkan),
                SubSettingItem("aac", getString(R.string.player_aac_track), switch = OutputSetting.isPreferAAC(), visible = exo)
            )
            NuvioSettingSubScreen(
                title = getString(R.string.player_output_setting),
                items = items,
                onItemClick = { handle(it, renderModes.size, dolbyModes.size, motionModes.size) },
                onNavigate = { NuvioSettingNav.handle(this@NuvioOutputSettingActivity, it) },
                onBack = { finish() }
            )
        }
    }

    private fun handle(key: String, renderCount: Int, dolbyCount: Int, motionCount: Int) {
        when (key) {
            "render" -> { OutputSetting.putRender((OutputSetting.getRender() + 1) % renderCount); tick++ }
            "dolby" -> {
                val max = DolbyVisionOutputPolicy.ASSUME_UNSUPPORTED
                OutputSetting.putDolbyVisionOutputPolicy((OutputSetting.getDolbyVisionOutputPolicy() + 1) % (max + 1)); tick++
            }
            "audioPass" -> { OutputSetting.putAudioPassThrough(!OutputSetting.isAudioPassThrough()); tick++ }
            "tunnel" -> { if (!PlayerSetting.isMpv()) { OutputSetting.putTunnel(!OutputSetting.isTunnel()); tick++ } }
            "motion" -> {
                OutputSetting.putMotion((OutputSetting.getMotion() + 1) % motionCount)
                tick++
                Notify.show(R.string.player_motion_restart)
            }
            "mpvGpuNext" -> { OutputSetting.putMpvGpuNext(!OutputSetting.isMpvGpuNext()); tick++ }
            "mpvVulkan" -> { OutputSetting.putMpvVulkan(!OutputSetting.isMpvVulkan()); tick++ }
            "aac" -> { OutputSetting.putPreferAAC(!OutputSetting.isPreferAAC()); tick++ }
        }
    }
}
