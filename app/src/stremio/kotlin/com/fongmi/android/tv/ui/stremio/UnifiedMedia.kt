package com.fongmi.android.tv.ui.stremio

import java.util.Locale

enum class MediaSource {
    SUBSCRIPTION,
    TMDB
}

/**
 * TMDB 补齐状态。界面据此决定显示什么，避免用户先看到订阅源信息、
 * TMDB 返回后再跳成另一套信息：
 * - [PENDING]：还没补 / 正在补 —— 界面宁愿先不显示这块信息；
 * - [READY]：TMDB 补齐成功 —— 显示 TMDB 信息；
 * - [FALLBACK]：确实补不齐 —— 此时才退回显示订阅源信息。
 */
enum class MediaEnrichState {
    PENDING,
    READY,
    FALLBACK
}

/**
 * 菜单与首页共用的统一媒体模型。
 *
 * 订阅源（当前首页站点）提供片单、标题、海报和播放字段；
 * TMDB 只补 poster/logo/backdrop/简介/评分/年份/时长等元数据。
 */
data class UnifiedMedia(
    val id: String,
    val title: String,
    val searchTitle: String,
    val source: MediaSource,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val overview: String = "",
    val year: String = "",
    val rating: Float = 0f,
    /** 订阅源自带的豆瓣评分（从备注「评分：8.7」解析），无数据源时为 0。 */
    val doubanRating: Float = 0f,
    /** TMDB 年龄分级（release_dates / content_ratings），无则为空。 */
    val ageRating: String? = null,
    val mediaLabel: String = "",
    val genreText: String = "",
    val runtimeText: String = "",
    /**
     * 订阅源原始备注（去掉「评分：X.X」后的文本，常含「更新至第N集」「全N集」）。
     * 与 runtimeText 分开：TMDB 补齐会把 runtimeText 覆盖成「2h 11m」，而卡片底部
     * 要显示的「更新至XX集」必须保留订阅源原文，enrich 时不会覆盖本字段。
     */
    val subscriptionRemark: String = "",
    val siteKey: String? = null,
    val vodId: String? = null,
    val vodPic: String? = null,
    /** 部分站点详情需要 playId，原详情页会随 Vod 一起传入，不能在这里丢掉。 */
    val vodPlayId: String? = null,
    /**
     * 订阅源条目的 action（如配置中心的「设置夸克 Cookie」等）。
     * 非空时原版点击走 SiteApi.action() 执行动作，不进详情页、也不进画报。
     */
    val action: String? = null,
    /**
     * 订阅源条目是否为「文件夹/下一级分类入口」（原版 Vod.isFolder()）。
     * 判据：vod_tag == "folder" 或带 cate。命中时原版打开下级分类，不进详情/画报。
     */
    val isFolder: Boolean = false,
    /**
     * 条目所属站点是否为索引站（原版 Site.isIndex()，indexs == 1）。
     * 索引站条目原版点击进 CollectActivity（按片名搜全网资源合集），不进详情/画报。
     */
    val isIndex: Boolean = false
) {
    /**
     * 浏览器动作条目：vod_id 是一段含 actionId/url 的 JSON（本机影库/红白机游戏这类站），
     * 点击后由 spider 解析打开网页，不是影视资源，仅用于画报过滤排除。
     *
     * 用计算属性而非构造字段：旧缓存反序列化的条目没有该字段，若存字段会一律 false，
     * 导致冷启动读缓存后红白机站仍进画报。基于 vodId 实时判断则不依赖缓存版本。
     */
    val isBrowserAction: Boolean
        get() {
            val id = vodId?.trim().orEmpty()
            if (!id.startsWith("{") || !id.endsWith("}")) return false
            return id.contains("\"actionId\"") || id.contains("\"browser\"") || id.contains("\"url\"")
        }

    /**
     * 本地文件站条目：vod_id 是本机绝对路径（如 /storage/emulated/0/DCIM/xxx.mp4）。
     * 本机影库这类站的文件条目 tag=file，isFolder=false，但它们是本地文件浏览入口，
     * 不是影视详情资源：点击由 spider 直接播放本地文件，绝不能进画报、更不能查 TMDB
     * （否则会把 Alarms/Android 这类文件夹名当成电影检索）。
     * 用计算属性基于 vodId 实时判断，不依赖缓存字段版本。
     */
    val isLocalFile: Boolean
        get() {
            val id = vodId?.trim().orEmpty()
            return id.startsWith("/") || id.startsWith("file://")
        }

    val isAction: Boolean get() = !action.isNullOrBlank()
    val ratingText: String
        get() = if (rating > 0f) String.format(Locale.US, "%.1f", rating) else ""

    val doubanRatingText: String
        get() = if (doubanRating > 0f) String.format(Locale.US, "%.1f", doubanRating) else ""

    companion object {
        /** 从订阅源备注里解析「评分：8.7」形式的豆瓣评分，并去掉这串评分文字。 */
        private val DOUBAN_SCORE_REGEX = Regex("评分[：:]\\s*([0-9]+(?:\\.[0-9]+)?)")

        data class RemarksInfo(val score: Float, val clean: String)

        fun parseRemarks(remarks: String?): RemarksInfo {
            if (remarks.isNullOrBlank()) return RemarksInfo(0f, "")
            val match = DOUBAN_SCORE_REGEX.find(remarks)
            val score = match?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f } ?: 0f
            val clean = if (match != null) {
                remarks.replace(match.value, "").replace(Regex("[|｜·•\\s]{2,}"), " ").trim(' ', '|', '｜', '·', '•')
            } else remarks.trim()
            return RemarksInfo(score, clean)
        }
    }

    val isPlayableFromSubscription: Boolean
        get() = !siteKey.isNullOrBlank() && !vodId.isNullOrBlank()
}

data class UnifiedRow(
    val title: String,
    val items: List<UnifiedMedia>
)

/** 订阅站点的一个分类（点播页顶部的分类 tab），用于首页按分类懒加载片单。 */
data class UnifiedCategory(
    val id: String,
    val name: String
)

/** 点播页筛选下拉里的一个选项。 */
data class VodFilterOption(
    val label: String,
    val value: String
)

/** 点播页的一个筛选维度（对应订阅源 filters 里的一个 key，如 type / year / area）。 */
data class VodFilterGroup(
    val key: String,
    val name: String,
    val options: List<VodFilterOption>
)

/** 点播页目录元数据：分类 tab + 每个分类各自的筛选维度。 */
data class VodCatalogMeta(
    val categories: List<UnifiedCategory> = emptyList(),
    val filtersByCategory: Map<String, List<VodFilterGroup>> = emptyMap()
)

data class UnifiedFeed(
    val heroCandidates: List<UnifiedMedia> = emptyList(),
    val rows: List<UnifiedRow> = emptyList(),
    val categories: List<UnifiedCategory> = emptyList(),
    /** 生成这份 feed 的订阅源 siteKey：用于缓存失效与切源后分类缓存重建。 */
    val siteKey: String = ""
) {
    companion object {
        val EMPTY = UnifiedFeed()
    }
}

/**
 * 未配置数据源的错误标记。
 *
 * 首页/详情页配置加载失败时用这个特殊值区分「用户还没配源」与「源地址加载失败」，
 * 界面据此显示「去配置数据源」引导而不是通用的「数据加载失败」。
 */
const val NO_SOURCE = "未配置数据源"

data class UnifiedLoadResult(
    val feed: UnifiedFeed,
    val error: String? = null,
    /** 数据来自本地缓存，调用方应在展示后静默刷新。 */
    val fromCache: Boolean = false
)
