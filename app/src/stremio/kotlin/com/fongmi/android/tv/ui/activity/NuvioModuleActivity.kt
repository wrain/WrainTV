package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Observer
import com.fongmi.android.tv.R
import com.fongmi.android.tv.model.ModuleViewModel
import com.fongmi.android.tv.ui.dialog.ModuleDialog
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingNav
import com.fongmi.android.tv.ui.stremio.nuvio.setting.SubSettingItem
import com.fongmi.android.tv.ui.stremio.nuvio.theme.NuvioTheme
import com.fongmi.android.tv.utils.ModuleUtil
import com.fongmi.android.tv.utils.Notify
import com.fongmi.android.tv.utils.RuntimeInstaller
import com.github.catvod.utils.RuntimeModule

/** Nuvio 风格运行时模块页，复用原 ModuleViewModel 状态与安装逻辑。 */
class NuvioModuleActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioModuleActivity::class.java))
        }
    }

    private lateinit var models: Array<ModuleViewModel>

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        models = arrayOf(
            ModuleViewModel.get(this, RuntimeModule.BDJ),
            ModuleViewModel.get(this, RuntimeModule.PYTHON),
            ModuleViewModel.get(this, RuntimeModule.NODEJS),
            ModuleViewModel.get(this, RuntimeModule.QUICKJS),
            ModuleViewModel.get(this, RuntimeModule.THUNDER),
            ModuleViewModel.get(this, RuntimeModule.MPV)
        )
        setContent {
            NuvioTheme() {
                ModuleScreen()
            }
        }
    }

    @Composable
    private fun ModuleScreen() {
        // 用 tick 触发重组，状态文案从 ViewModel 现取。
        var tick by remember { mutableStateOf(0) }
        DisposableEffect(Unit) {
            val observers = models.map { model ->
                Observer<ModuleViewModel.State> { tick++ }.also { model.state.observeForever(it) }
            }
            onDispose { models.zip(observers).forEach { (m, o) -> m.state.removeObserver(o) } }
        }
        // LiveData 状态变化只递增 tick；Compose 只订阅被读取的 State，
        // 这里显式读取一次建立订阅，否则 tick++ 不触发重组，界面会一直停在首次渲染的「检查中」。
        @Suppress("UNUSED_VARIABLE")
        val stateTick = tick
        val items = models.mapIndexed { index, model ->
            val state = model.state.value
            val testing = state?.phase == ModuleViewModel.Phase.TESTING
            val busy = state?.isBusy() == true && !testing
            // 与原版 ModuleUtil.render 一致：testing 显示 runtime 文案，其余显示状态文案。
            val statusRes = when {
                state == null -> 0
                testing -> model.getRuntimeText(state.runtime())
                else -> model.getStatusText(state)
            }
            val status = if (statusRes != 0) getString(statusRes) else ""
            // 原版 getStatusIcon：可安装(更新/下载) / 已安装对勾 / 其余信息图标。busy 时隐藏由组件处理。
            val runtime = state?.runtime()
            val statusIcon = when {
                state?.canInstall() == true ->
                    if (runtime?.updateAvailable() == true) R.drawable.ic_module_update
                    else R.drawable.ic_sync_download
                runtime != null && runtime.abi() != null && runtime.installedVersion() != null &&
                    !runtime.restartRequired() && state?.isPending() == false -> R.drawable.ic_action_check
                else -> R.drawable.ic_module_info
            }
            // 原版 renderProgress：仅 INSTALLING 且下载中显示确定百分比。
            val downloading = state?.phase == ModuleViewModel.Phase.INSTALLING &&
                state.total() > 0 && state.downloaded() >= 0 && state.downloaded() < state.total()
            val progress = if (downloading) (100L * state.downloaded() / state.total()).toInt() else null
            SubSettingItem(
                key = index.toString(),
                label = model.title,
                value = status,
                busy = busy,
                statusIcon = statusIcon,
                progress = progress
            )
        } + listOf(SubSettingItem("check", NuvioStrings.get(R.string.module_check_all)))

        com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingSubScreen(
            title = getString(com.fongmi.android.tv.R.string.setting_module),
            items = items,
            onItemClick = { key ->
                if (key == "check") {
                    if (!ModuleUtil.isBusy(models)) models.forEach { it.check() }
                } else {
                    val index = key.toIntOrNull() ?: return@NuvioSettingSubScreen
                    select(index)
                }
                tick++
            },
            onNavigate = { NuvioSettingNav.handle(this@NuvioModuleActivity, it) },
            onBack = { finish() }
        )
    }

    private fun select(index: Int) {
        val model = models[index]
        val state = model.state.value ?: return
        when {
            state.isPending() -> {
                Notify.show(model.getStatusText(state))
                RuntimeInstaller.confirmInstallation(this)
            }
            state.canInstall() -> model.install()
            else -> ModuleDialog.create(index).show(this)
        }
    }

    override fun onResume() {
        super.onResume()
        models.forEach { it.refresh() }
    }
}
