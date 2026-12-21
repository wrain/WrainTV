package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import com.fongmi.android.tv.App
import com.fongmi.android.tv.api.config.VodConfig

/**
 * TMDB 影片 → 上次成功播放的真实源（siteKey + vodId）映射。
 *
 * 背景：Nuvio 详情页从首页拿到的是 TMDB 代理 id，原先每次都要全站 fallback 搜索才能
 * 找到能播的源；fallback 成功后 prepareSource 只改内存 currentMedia，没回写首页数据源，
 * 所以下次进同一部片又从头搜索。这里把「成功播放时命中的真实源」持久化，下次进详情
 * 直接用它覆盖 media 的 siteKey/vodId，让 controller.detailContent 命中原版恢复链路
 * （线路/集数/进度/片头跳过全部由 History 自动恢复），不再全站搜索。
 *
 * 只记入口 id，不碰播放信息；源失效时 detailContent 拿不到会自然走原版 fallback 重搜，
 * 成功后覆盖本映射，自恢复。cid 变化时映射失效（配置源不同，旧源不可用）。
 */
object NuvioSourceMapping {

    private const val NAME = "wraintv_nuvio_source_map"
    private const val SEP = "|"

    private val prefs: SharedPreferences by lazy {
        App.get().applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    }

    /**
     * 归一化映射 key：进详情时是代理 id（sub-豆瓣-msearch:xxx / msearch:xxx），
     * fallback 成功后 prepareSource 会把 currentMedia.id 换成 sub-真实站-msearch:xxx。
     * 两者都带同一段 msearch:xxx，剥掉站点前缀取这段做 key，才能读写命中同一个。
     */
    private fun key(mediaId: String): String {
        val body = mediaId.substringAfterLast("sub-", mediaId)
        val core = body.substringAfter("msearch:", body)
        val stable = if (body.contains("msearch:")) "msearch:$core" else body
        return "src_$stable"
    }

    /** 读取上次成功的真实源；cid 与当前配置不一致时视为失效返回 null。 */
    fun load(mediaId: String): Pair<String, String>? {
        if (mediaId.isBlank()) return null
        val raw = prefs.getString(key(mediaId), null) ?: return null
        val parts = raw.split(SEP)
        if (parts.size != 3) return null
        val siteKey = parts[0]
        val vodId = parts[1]
        val cid = parts[2].toIntOrNull() ?: return null
        if (siteKey.isBlank() || vodId.isBlank() || cid != VodConfig.getCid()) return null
        return siteKey to vodId
    }

    /** 起播成功后写入（此时 media 已是真实命中的源）。 */
    fun save(mediaId: String, siteKey: String, vodId: String) {
        if (mediaId.isBlank() || siteKey.isBlank() || vodId.isBlank()) return
        prefs.edit().putString(key(mediaId), listOf(siteKey, vodId, VodConfig.getCid().toString()).joinToString(SEP)).apply()
    }
}
