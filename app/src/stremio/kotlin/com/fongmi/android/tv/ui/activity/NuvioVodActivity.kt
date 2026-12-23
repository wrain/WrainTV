package com.fongmi.android.tv.ui.activity
import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import com.fongmi.android.tv.ui.stremio.nuvio.core.util.withAppLocale
import com.fongmi.android.tv.ui.stremio.LocalePrefs
import android.content.Context

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fongmi.android.tv.ui.stremio.AppearancePrefs
import com.fongmi.android.tv.ui.stremio.StremioImageLoader
import com.fongmi.android.tv.ui.stremio.TmdbPrefs
import com.fongmi.android.tv.ui.stremio.UnifiedMedia
import com.fongmi.android.tv.ui.stremio.UnifiedMediaRepository
import com.fongmi.android.tv.ui.stremio.VodCatalogMeta
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav
import com.fongmi.android.tv.ui.stremio.nuvio.vod.VodCatalogScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Nuvio 风格点播页：分类 + 筛选下拉 + 海报网格 + 右侧详情面板。
 * 数据来自订阅源，播放/搜索复用 FongMi 原页面。
 */
class NuvioVodActivity : FragmentActivity() {

    companion object {
        fun start(activity: FragmentActivity) {
            activity.startActivity(android.content.Intent(activity, NuvioVodActivity::class.java))
        }
    }

    private lateinit var repository: UnifiedMediaRepository

    override fun attachBaseContext(newBase: Context) {
        LocalePrefs.init(newBase)
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 保证 coil3 全局 imageLoader（含订阅源 @Referer/@UA 解析）已安装。
        StremioImageLoader.install()
        // TMDB / 外观配置与首页一致初始化；否则详情 enrich 调 TMDB 时 TmdbPrefs 未初始化会抛异常崩溃。
        TmdbPrefs.init(this)
        AppearancePrefs.init(this)
        repository = UnifiedMediaRepository(this)
        setContent {
            var catalog by remember { mutableStateOf(VodCatalogMeta()) }
            var loading by remember { mutableStateOf(true) }
            var error by remember { mutableStateOf<String?>(null) }
            // 外观画报设置与首页同源；返回页面时刷新，秒数/开关即时生效。
            var appearance by remember { mutableStateOf(AppearancePrefs.current()) }
            // 页面是否在前台：离开（进播放/后台）时暂停画报闲置计时并退出画报。
            var vodResumed by remember { mutableStateOf(true) }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                vodResumed = true
                appearance = AppearancePrefs.current()
            }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
                vodResumed = false
            }

            LaunchedEffect(Unit) {
                val meta = repository.loadCatalogMeta()
                catalog = meta
                error = if (meta.categories.isEmpty()) NuvioStrings.get(R.string.vod_category_unavailable) else null
                loading = false
            }

            VodCatalogScreen(
                meta = catalog,
                loading = loading,
                error = error,
                cinematicEnabled = appearance.cinematicEnabled,
                cinematicIdleSeconds = appearance.cinematicIdleSeconds,
                cinematicSlideSeconds = appearance.cinematicSlideSeconds,
                resumed = vodResumed,
                onLoadCategory = { id, page, extend ->
                    withContext(Dispatchers.IO) { repository.loadCategory(id, page, extend) }
                },
                onEnrich = { media: UnifiedMedia -> withContext(Dispatchers.IO) { repository.enrich(media) } },
                onEnrichState = { media: UnifiedMedia -> repository.enrichState(media) },
                onResolveMedia = { media: UnifiedMedia -> repository.resolved(media) },
                onPlay = { media ->
                    if (media.isPlayableFromSubscription) {
                        // 进入新版 Nuvio 详情页（原为老版 VideoActivity）。media 已带 playId，
                        // 直接透传，保留部分站点详情所需的播放标识。
                        NuvioDetailActivity.start(this@NuvioVodActivity, media)
                    } else {
                        NuvioSearchActivity.start(this@NuvioVodActivity, media.searchTitle)
                    }
                },
                onNavigate = { route -> handleNavigate(route) },
                onBack = { finish() }
            )
        }
    }

    private fun handleNavigate(route: String) = NuvioNav.handle(this, route)
}
