package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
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
import com.fongmi.android.tv.api.config.LiveConfig
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.api.config.WallConfig
import com.fongmi.android.tv.bean.Config
import com.fongmi.android.tv.bean.Live
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.db.BackupManager
import com.fongmi.android.tv.event.ConfigEvent
import com.fongmi.android.tv.impl.Callback
import com.fongmi.android.tv.impl.ConfigListener
import com.fongmi.android.tv.impl.LiveListener
import com.fongmi.android.tv.impl.SiteListener
import com.fongmi.android.tv.setting.Setting
import com.fongmi.android.tv.ui.dialog.ConfigDialog
import com.fongmi.android.tv.ui.dialog.DohDialog
import com.fongmi.android.tv.ui.dialog.HistoryDialog
import com.fongmi.android.tv.ui.dialog.LiveDialog
import com.fongmi.android.tv.ui.dialog.RestoreDialog
import com.fongmi.android.tv.ui.dialog.SiteDialog
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import com.fongmi.android.tv.ui.stremio.UpdatePrefs
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.live.LiveLogoPrefs
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioLanguageDialog
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingAction
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingScreen
import com.fongmi.android.tv.ui.stremio.nuvio.setting.NuvioSettingValues
import com.fongmi.android.tv.utils.FileUtil
import com.fongmi.android.tv.utils.Notify
import com.fongmi.android.tv.utils.PermissionUtil
import com.github.catvod.bean.Doh
import com.github.catvod.net.OkHttp
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Nuvio 风格设置主页：按数据源 / 界面与展示 / 播放体验 / 网络与隐私 / 数据管理 / 关于
 * 六个功能分组组织，地址、播放器、画面大小、无痕、DNS、备份恢复、缓存等均复用原 SettingActivity 的实现。
 */
class NuvioSettingActivity : FragmentActivity(), ConfigListener, SiteListener, LiveListener, DohDialog.Listener {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioSettingActivity::class.java))
        }
    }

    private var cacheSize by mutableStateOf("")
    private var refreshTick by mutableIntStateOf(0)
    private var languageDialog by mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LiveLogoPrefs.init(this)
        loadCacheSize()
        setContent {
            val values = remember(refreshTick, cacheSize) { buildValues() }
            NuvioSettingScreen(
                values = values,
                onAction = { handleAction(it) },
                onNavigate = { handleNavigate(it) },
                onBack = { finish() }
            )
            if (languageDialog) {
                NuvioLanguageDialog(
                    current = LocalePrefs.current(),
                    onSelect = { language ->
                        languageDialog = false
                        if (language != LocalePrefs.current()) {
                            LocalePrefs.setLanguage(language)
                            restartToHome()
                        }
                    },
                    onDismiss = { languageDialog = false }
                )
            }
        }
    }

    /** 语言切换后清栈重启到首页，保证整栈 Activity 都以新 locale 重建。 */
    private fun restartToHome() {
        startActivity(Intent(this, StremioHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        })
        finish()
    }

    override fun onStart() {
        super.onStart()
        EventBus.getDefault().register(this)
    }

    override fun onStop() {
        EventBus.getDefault().unregister(this)
        super.onStop()
    }

    private fun buildValues(): NuvioSettingValues {
        return NuvioSettingValues(
            vodUrl = VodConfig.getDesc().orEmpty(),
            liveUrl = LiveConfig.getDesc().orEmpty(),
            wallUrl = WallConfig.getDesc().orEmpty(),
            doh = dohName(),
            incognito = Setting.isIncognito(),
            autoCheckUpdate = UpdatePrefs.isAutoCheck(),
            cache = cacheSize,
            liveLogoSummary = LiveLogoPrefs.current().let { cfg ->
                if (cfg.enabled) NuvioStrings.get(R.string.common_enabled, cfg.sources.size) else NuvioStrings.get(R.string.common_off)
            },
            languageLabel = LocalePrefs.current().displayName
        )
    }

    private fun loadCacheSize() {
        FileUtil.getCacheSize(object : Callback() {
            override fun success(result: String) {
                cacheSize = result
            }
        })
    }

    private fun dohList(): List<Doh> = runCatching { VodConfig.get().getDoh().orEmpty() }.getOrDefault(emptyList())

    private fun dohIndex(): Int {
        val selected = runCatching { Doh.objectFrom(Setting.getDoh()) }.getOrNull()
        return dohList().indexOf(selected).coerceAtLeast(0)
    }

    private fun dohName(): String = dohList().getOrNull(dohIndex())?.name.orEmpty().ifBlank { Setting.getDoh().orEmpty() }

    private fun handleAction(action: NuvioSettingAction) {
        when (action) {
            NuvioSettingAction.VOD -> ConfigDialog.create().vod().show(this)
            NuvioSettingAction.VOD_HOME -> SiteDialog.create().action().show(this)
            NuvioSettingAction.VOD_HISTORY -> showHistory(0)
            NuvioSettingAction.LIVE -> ConfigDialog.create().live().show(this)
            NuvioSettingAction.LIVE_HOME -> LiveDialog.create().action().show(this)
            NuvioSettingAction.LIVE_HISTORY -> showHistory(1)
            NuvioSettingAction.WALL -> ConfigDialog.create().wall().show(this)
            NuvioSettingAction.WALL_DEFAULT -> {
                Setting.putWall(if (Setting.getWall() == 4) 1 else Setting.getWall() + 1)
                Setting.putWallType(0)
                ConfigEvent.wall()
                Notify.show(NuvioStrings.get(R.string.set_wallpaper_changed))
            }
            NuvioSettingAction.WALL_REFRESH -> {
                Setting.putWall(0)
                Notify.progress(this)
                WallConfig.get().load(getCallback())
            }
            NuvioSettingAction.TMDB -> NuvioTmdbSettingActivity.start(this)
            NuvioSettingAction.APPEARANCE -> NuvioAppearanceSettingActivity.start(this)
            NuvioSettingAction.LIVE_LOGO -> NuvioLogoSettingActivity.start(this)
            NuvioSettingAction.PLAYER -> NuvioPlayerSettingActivity.start(this)
            NuvioSettingAction.DANMAKU -> NuvioDanmakuSettingActivity.start(this)
            NuvioSettingAction.MODULE -> NuvioModuleActivity.start(this)
            NuvioSettingAction.LANGUAGE -> languageDialog = true
            NuvioSettingAction.INCOGNITO -> {
                Setting.putIncognito(!Setting.isIncognito())
                refreshTick++
            }
            NuvioSettingAction.AUTO_CHECK_UPDATE -> {
                UpdatePrefs.setAutoCheck(!UpdatePrefs.isAutoCheck())
                refreshTick++
            }
            NuvioSettingAction.DOH -> DohDialog.create().index(dohIndex()).show(this)
            NuvioSettingAction.BACKUP -> PermissionUtil.requestFile(this) {
                BackupManager.backup(object : Callback() {
                    override fun success() = Notify.show(R.string.backup_success)
                    override fun error() = Notify.show(R.string.backup_fail)
                })
            }
            NuvioSettingAction.RESTORE -> PermissionUtil.requestFile(this) {
                RestoreDialog.create().callback(object : Callback() {
                    override fun success() {
                        Notify.show(R.string.restore_success)
                        refreshTick++
                        initConfig()
                    }

                    override fun error() = Notify.show(R.string.restore_fail)
                }).show(this@NuvioSettingActivity)
            }
            NuvioSettingAction.CACHE -> FileUtil.clearCache(object : Callback() {
                override fun success() = loadCacheSize()
            })
            NuvioSettingAction.MENU_ORDER -> NuvioMenuOrderActivity.start(this)
            NuvioSettingAction.ABOUT -> NuvioAboutActivity.start(this)
        }
    }

    /** 历史弹窗：与 HistoryDialog 一致，先剔除当前配置；无历史时给出提示，避免点了像没反应。 */
    private fun showHistory(type: Int) {
        val current = when (type) {
            0 -> VodConfig.get().getConfig()
            1 -> LiveConfig.get().getConfig()
            else -> null
        }
        val items = Config.getAll(type).toMutableList().apply { current?.let { remove(it) } }
        if (items.isEmpty()) {
            Notify.show(NuvioStrings.get(R.string.set_no_history))
            return
        }
        when (type) {
            0 -> HistoryDialog.create().vod().show(this)
            1 -> HistoryDialog.create().live().show(this)
        }
    }

    private fun getCallback() = object : Callback() {
        override fun start() = Notify.progress(this@NuvioSettingActivity)

        override fun success() {
            Notify.dismiss()
            loadCacheSize()
            refreshTick++
        }

        override fun error(msg: String) {
            Notify.dismiss()
            Notify.show(msg)
        }
    }

    private fun initConfig() {
        VodConfig.get().init().load(getCallback())
        LiveConfig.get().init().load()
        WallConfig.get().init().load()
    }

    override fun setConfig(config: Config) {
        if (config.url.orEmpty().startsWith("file")) {
            PermissionUtil.requestFile(this) { load(config) }
        } else load(config)
    }

    private fun load(config: Config) {
        // 加载前先落盘地址（胶水层，不改原版 BaseConfig/VodConfig）：
        // 原版只有加载成功才 config.update()，加载失败（spider 超时/网络异常）时新地址
        // 不会被记住，退出后 Config.vod()→findOne(0) 按 time DESC 取回旧地址，表现为「设置被重置」。
        // 这里无条件先 update 一次，保证用户设置的地址立即持久化；加载成功时原版会再 update 一次，无副作用。
        if (!config.url.isNullOrBlank()) config.update()
        when (config.type) {
            0 -> VodConfig.load(config, getCallback())
            1 -> LiveConfig.load(config, getCallback())
            2 -> {
                Setting.putWall(0)
                WallConfig.load(config, getCallback())
            }
        }
    }

    override fun setSite(item: Site) {
        VodConfig.get().setHome(item)
        refreshTick++
    }

    override fun setLive(item: Live) {
        LiveConfig.get().setHome(item)
        refreshTick++
    }

    override fun setDoh(doh: Doh) {
        OkHttp.dns().setDoh(doh)
        Setting.putDoh(doh.toString())
        refreshTick++
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onConfigEvent(event: ConfigEvent) {
        if (event.type() == ConfigEvent.Type.COMMON) refreshTick++
    }

    private fun handleNavigate(route: String) = NuvioNav.handle(this, route)
}
