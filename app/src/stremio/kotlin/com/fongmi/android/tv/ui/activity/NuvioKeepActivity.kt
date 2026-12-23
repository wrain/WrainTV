package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Config
import com.fongmi.android.tv.bean.Keep
import com.fongmi.android.tv.event.RefreshEvent
import com.fongmi.android.tv.impl.Callback
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.TmdbPrefs
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.keep.NuvioKeepScreen
import com.fongmi.android.tv.utils.Notify
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Nuvio 风格收藏页：复用原 KeepActivity 的数据、删除模式与播放入口。
 */
class NuvioKeepActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioKeepActivity::class.java))
        }
    }

    private var refreshKeep: (() -> Unit)? = null
    private var toggleDelete: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null
    private var longPressFired = false

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StremioImageLoader.install()
        TmdbPrefs.init(this)
        AppearancePrefs.init(this)
        setContent {
            NuvioKeepScreen(
                onPlay = { play(it) },
                onNavigate = { route -> handleNavigate(route) },
                onBack = { finish() },
                onRegisterRefresh = { callback -> refreshKeep = callback },
                onRegisterDeleteToggle = { callback -> toggleDelete = callback }
            )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // 与原 KeepActivity 的长按删除一致：菜单键或长按 OK 进入/退出删除模式。
        // Compose 的 clickable 不会把长按 OK 传上来，所以在 Activity 层做长按判定。
        if (event.keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_UP) {
            toggleDelete?.invoke()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (longPressRunnable == null) {
                    longPressFired = false
                    longPressRunnable = Runnable {
                        longPressFired = true
                        toggleDelete?.invoke()
                    }.also { handler.postDelayed(it, 600) }
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                longPressRunnable?.let { handler.removeCallbacks(it) }
                longPressRunnable = null
                if (longPressFired) {
                    longPressFired = false
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        EventBus.getDefault().register(this)
    }

    override fun onStop() {
        EventBus.getDefault().unregister(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshKeep?.invoke()
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onRefreshEvent(event: RefreshEvent) {
        if (event.type == RefreshEvent.Type.KEEP) refreshKeep?.invoke()
    }

    private fun play(item: Keep) {
        val config = Config.find(item.cid)
        if (config == null) {
            NuvioCollectActivity.start(this, item.vodName)
            return
        }
        if (item.cid != VodConfig.getCid()) {
            VodConfig.load(config, object : Callback() {
                override fun success() {
                    NuvioDetailActivity.start(
                        this@NuvioKeepActivity,
                        item.siteKey,
                        item.vodId,
                        item.vodName,
                        item.vodPic
                    )
                }

                override fun error(msg: String) = Notify.show(msg)
            })
        } else {
            NuvioDetailActivity.start(this, item.siteKey, item.vodId, item.vodName, item.vodPic)
        }
    }

    private fun handleNavigate(route: String) = NuvioNav.handle(this, route)
}
