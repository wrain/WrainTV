package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.ui.dialog.LocalConnectDialog
import com.fongmi.android.tv.ui.dialog.SiteDialog
import com.fongmi.android.tv.ui.stremio.NuvioSearchRepository
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.search.NuvioSearchScreen

/**
 * Nuvio 风格搜索输入页：语音 + 搜索框 + 自定义键盘 + 历史 + 热词/联想词，
 * 左侧复用公共侧栏。功能与原 SearchActivity 一致，仅风格改为 Nuvio。
 */
class NuvioSearchActivity : FragmentActivity() {

    companion object {
        private const val EXTRA_KEYWORD = "keyword"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, NuvioSearchActivity::class.java))
        }

        @JvmStatic
        fun start(context: Context, keyword: String) {
            context.startActivity(
                Intent(context, NuvioSearchActivity::class.java).putExtra(EXTRA_KEYWORD, keyword)
            )
        }
    }

    private lateinit var repository: NuvioSearchRepository

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = NuvioSearchRepository()
        val initialKeyword = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        setContent {
            NuvioSearchScreen(
                repository = repository,
                initialKeyword = initialKeyword,
                onSearch = { keyword -> NuvioCollectActivity.start(this@NuvioSearchActivity, keyword) },
                onShowSiteDialog = { SiteDialog.create().search().show(this@NuvioSearchActivity) },
                onRemote = { LocalConnectDialog.show(this@NuvioSearchActivity, "search") },
                onNavigate = { route -> handleNavigate(route) },
                onBack = { finish() }
            )
        }
    }

    private fun handleNavigate(route: String) = NuvioNav.handle(this, route)
}
