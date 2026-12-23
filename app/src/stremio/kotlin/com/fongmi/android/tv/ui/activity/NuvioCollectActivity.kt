package com.fongmi.android.tv.ui.activity

import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.fongmi.android.tv.bean.Result
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.ui.stremio.NuvioSearchRepository
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.search.NuvioCollectScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Nuvio 风格搜索结果页：站点 tab + 海报网格 + 分页，点击复用原播放/详情入口。
 */
class NuvioCollectActivity : FragmentActivity() {

    companion object {
        private const val EXTRA_KEYWORD = "keyword"

        fun start(context: Context, keyword: String) {
            context.startActivity(
                Intent(context, NuvioCollectActivity::class.java).putExtra(EXTRA_KEYWORD, keyword)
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
        StremioImageLoader.install()
        repository = NuvioSearchRepository()
        val keyword = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        setContent {
            NuvioCollectScreen(
                repository = repository,
                keyword = keyword,
                onPlay = { vod -> playVod(vod) },
                onNavigate = { route -> handleNavigate(route) },
                onBack = { finish() }
            )
        }
    }

    private fun playVod(vod: Vod) {
        if (vod.isAction) {
            // action 类型：取站点 action 结果后复用原 WebActivity 处理（与原 CollectFragment 一致）。
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { com.fongmi.android.tv.api.SiteApi.action(vod.siteKey, vod.action) }
                    .getOrNull()?.let { result ->
                        withContext(Dispatchers.Main) {
                            com.fongmi.android.tv.ui.activity.WebActivity.handleAction(
                                this@NuvioCollectActivity, result
                            )
                        }
                    }
            }
            return
        }
        if (vod.isFolder) {
            VodActivity.start(this, vod.siteKey, Result.folder(vod))
        } else {
            // 普通视频进入新版 Nuvio 详情页（原为老版 VideoActivity.collect）。
            // 带上 playId，部分站点详情需要该播放标识。
            NuvioDetailActivity.start(
                this,
                vod.siteKey,
                vod.id,
                vod.name,
                vod.pic,
                vod.playId
            )
        }
    }

    private fun handleNavigate(route: String) = NuvioNav.handle(this, route)
}
