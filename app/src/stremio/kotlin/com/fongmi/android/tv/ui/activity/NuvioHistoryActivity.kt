package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.history.NuvioHistoryScreen

/**
 * Nuvio 风格观看历史页：复用原版 History 数据源，点击进详情续播、长按删除单条。
 */
class NuvioHistoryActivity : FragmentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioHistoryActivity::class.java))
        }
    }

    private var refreshHistory: (() -> Unit)? = null

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StremioImageLoader.install()
        AppearancePrefs.init(this)
        setContent {
            NuvioHistoryScreen(
                onPlay = { history ->
                    NuvioDetailActivity.start(
                        this@NuvioHistoryActivity,
                        history.siteKey,
                        history.vodId,
                        history.vodName,
                        history.vodPic
                    )
                },
                onNavigate = { route -> NuvioNav.handle(this@NuvioHistoryActivity, route) },
                onBack = { finish() },
                onRegisterRefresh = { callback -> refreshHistory = callback }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHistory?.invoke()
    }
}
