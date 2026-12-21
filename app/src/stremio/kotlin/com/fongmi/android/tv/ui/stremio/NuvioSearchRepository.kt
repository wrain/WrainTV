package com.fongmi.android.tv.ui.stremio

import android.net.Uri
import com.fongmi.android.tv.App
import com.fongmi.android.tv.api.SiteApi
import com.fongmi.android.tv.api.config.VodConfig
import com.fongmi.android.tv.bean.Site
import com.fongmi.android.tv.bean.Vod
import com.fongmi.android.tv.bean.Word
import com.fongmi.android.tv.setting.Setting
import com.fongmi.android.tv.utils.ZhuToPin
import com.github.catvod.net.OkHttp
import com.google.common.net.HttpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Nuvio 搜索页数据层：热词/联想词、搜索历史、注音键盘状态、站点搜索。
 * 全部复用 FongMi 原有接口与 Setting 存储，只做协程封装，保证行为与原搜索页一致。
 */
class NuvioSearchRepository {

    private var configReady = false

    /**
     * 搜索页可能是深层入口（推送/语音/桌面直达），不一定经过首页。
     * 用 VodConfig 自带的同步 ensureLoaded()：按用户当前选中的订阅源加载，
     * 不依赖 Activity 生命周期或异步回调，避免站点列表为空。
     */
    private suspend fun ensureVodConfig(): Boolean = withContext(Dispatchers.IO) {
        if (configReady || VodConfig.get().getSites().isNotEmpty()) {
            configReady = true
            return@withContext true
        }
        val ready = runCatching {
            VodConfig.get().init().ensureLoaded()
            VodConfig.get().getSites().isNotEmpty()
        }.getOrDefault(false)
        configReady = ready
        ready
    }

    /** 搜索历史：最新在前，最多 9 条（与原 CollectActivity.saveKeyword 一致）。 */
    fun getHistory(): List<String> = runCatching {
        val raw = Setting.getKeyword()
        if (raw.isEmpty()) emptyList<String>()
        else App.gson().fromJson<List<String>>(raw, HISTORY_TYPE) ?: emptyList<String>()
    }.getOrDefault(emptyList())

    fun saveHistory(keyword: String) {
        runCatching {
            val items = getHistory().toMutableList()
            items.remove(keyword)
            items.add(0, keyword)
            if (items.size > 9) items.removeAt(9)
            Setting.putKeyword(App.gson().toJson(items))
        }
    }

    fun isZhuyin(): Boolean = Setting.isZhuyin()

    fun setZhuyin(value: Boolean) = Setting.putZhuyin(value)

    /** 有输入取联想词，无输入取热词；返回词条标题列表。 */
    suspend fun getWords(text: String): List<String> = withContext(Dispatchers.IO) {
        if (text.isEmpty()) getHot() else getSuggest(text)
    }

    private fun getHot(): List<String> {
        val cached = Setting.getHot()
        val fromCache = if (cached.isEmpty()) emptyList() else Word.objectFrom(cached).data.map { it.title }
        val url = "https://api.web.360kan.com/v1/rank?cat=1"
        val headers = mapOf(HttpHeaders.REFERER to "https://www.360kan.com/rank/general")
        val fresh = runCatching {
            val body = OkHttp.string(url, headers)
            if (body.isNullOrEmpty()) null else {
                Setting.putHot(body)
                Word.objectFrom(body).data.map { it.title }
            }
        }.getOrNull()
        return if (fresh.isNullOrEmpty()) fromCache else fresh
    }

    private fun getSuggest(text: String): List<String> {
        val url = "https://suggest.video.iqiyi.com/?if=mobile&key=" + Uri.encode(ZhuToPin.get(text))
        return runCatching {
            val body = OkHttp.string(url)
            if (body.isNullOrEmpty()) emptyList() else Word.objectFrom(body).data.map { it.title }
        }.getOrDefault(emptyList())
    }

    /** 可搜索的站点列表（保持配置顺序）。 */
    suspend fun searchableSites(): List<Site> = withContext(Dispatchers.IO) {
        if (!ensureVodConfig()) return@withContext emptyList()
        runCatching { VodConfig.get().sites.filter { it.isSearchable } }.getOrDefault(emptyList())
    }

    /** 单站点搜索一页；分页 page 从 "1" 开始，hasMore 来自 pagecount。 */
    suspend fun search(
        site: Site,
        keyword: String,
        page: String = "1"
    ): SearchPage = withContext(Dispatchers.IO) {
        if (!ensureVodConfig()) return@withContext SearchPage(emptyList())
        runCatching {
            // 单站点兜底超时：个别源会长时间不返回，不能让「全部」一直卡在加载态。
            val result = withTimeout(15_000) { SiteApi.searchContent(site, keyword, false, page) }
            SearchPage(
                items = result.list,
                hasMore = page.toIntOrNull()?.let { it < result.pageCount } ?: false,
                nextPage = (page.toIntOrNull() ?: 1) + 1
            )
        }.getOrDefault(SearchPage(emptyList()))
    }

    companion object {
        private val HISTORY_TYPE = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
    }
}

/** 单站点搜索结果分页。 */
data class SearchPage(
    val items: List<Vod> = emptyList(),
    val hasMore: Boolean = false,
    val nextPage: Int = 2
)
