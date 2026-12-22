package com.fongmi.android.tv.ui.stremio.nuvio.detail

import com.fongmi.android.tv.ui.stremio.TmdbCredits
import com.fongmi.android.tv.ui.stremio.UnifiedMedia

/**
 * 详情页的一次加载结果。
 *
 * 数据源分工（与首页保持一致）：
 * - [media]：来自首页/订阅源 + TMDB 补齐，提供 logo / backdrop / 评分 / 年份 / 类型等视觉元数据；
 * - [detail]：订阅源 detailContent 返回的详情，提供简介 / 导演 / 演员 / 分集（线路）；
 * - [credits]：TMDB /credits 返回的演职员，提供带真实头像的演员与导演；
 * - 三者都可能有缺值，界面按 Nuvio 的「缺值自动跳过」规则渲染。
 */
data class NuvioDetailData(
    val media: UnifiedMedia,
    val detail: SubscriptionDetail? = null,
    val credits: TmdbCredits? = null,
    val error: String? = null,
    /**
     * 线路详情是否已尝试加载完成（成功或失败都算完成）。
     * 必须与 detail/error 分开：detail=null 既可能是「正在加载」也可能是「加载完没线路」，
     * 单看 detail==null&&error==null 会让后者永远停在「正在加载播放线路…」转圈。
     */
    val detailLoaded: Boolean = false
) {
    // 加载态只看线路详情：演员（credits）独立异步补齐，不能让它提前结束线路的加载态。
    val isLoading: Boolean get() = !detailLoaded && error == null

    /**
     * 简介：优先 TMDB 概述（稳定，换源/换线不随之变化），缺失时才退回订阅源详情。
     * 订阅源简介每个源都不同，换源时会跟着变，体验上不合理，故降为兜底。
     */
    val description: String
        get() = media.overview.takeIf { it.isNotBlank() } ?: detail?.content.orEmpty()

    /**
     * 演职员展示列表，对齐 Nuvio：导演/编剧（leading）排在最前，其后是演员。
     * TMDB credits 优先（有真实头像），缺失时退回订阅源字段：
     * - 导演用订阅源 director 字符串生成一个无头像的 leading 项；
     * - 演员用订阅源 actor 字符串解析。
     */
    val cast: List<DetailCast>
        get() {
            if (credits != null && (credits.cast.isNotEmpty() || credits.leading.isNotEmpty())) {
                val leading = credits.leading.map { DetailCast(it.name, it.avatarUrl, it.character, isLead = true) }
                val actors = credits.cast.map { DetailCast(it.name, it.avatarUrl, it.character) }
                return leading + actors
            }
            val leading = director.takeIf { it.isNotBlank() }
                ?.let { listOf(DetailCast(it, character = "导演", isLead = true)) }
                .orEmpty()
            val actors = parseActorString(detail?.actor.orEmpty()).map { DetailCast(name = it) }
            return leading + actors
        }

    /** 导演：订阅源详情优先，其次 TMDB crew（逗号分隔）。 */
    val director: String
        get() = detail?.director?.takeIf { it.isNotBlank() }
            ?: credits?.directors?.joinToString(" · ").orEmpty()

    val area: String get() = detail?.area.orEmpty()
    val year: String get() = detail?.year?.takeIf { it.isNotBlank() } ?: media.year

    /** 订阅源备注（如「更新至第24集」）：优先详情接口，缺失时回退列表条目；与卡片同样剥离评分文本。 */
    val remarkText: String
        get() = UnifiedMedia.parseRemarks(
            detail?.remark?.takeIf { it.isNotBlank() } ?: media.subscriptionRemark
        ).clean
    val typeName: String get() = detail?.typeName.orEmpty()

    /** 所有线路的分集；UI 默认展示第一条线路。 */
    val episodes: List<DetailEpisode>
        get() = flags.firstOrNull()?.episodes.orEmpty()

    val flagNames: List<String>
        get() = flags.map { it.name }

    /** 含分集的线路列表，供详情页线路切换使用。 */
    val flags: List<DetailFlag>
        get() = detail?.flags?.filter { it.episodes.isNotEmpty() }.orEmpty()

    val isSeriesLike: Boolean get() = episodes.size > 1

    companion object {
        /** 订阅源 actor 字段通常是「张三 / 李四, 王五」，按常见分隔符拆成名单。 */
        private fun parseActorString(actor: String): List<String> {
            if (actor.isBlank()) return emptyList()
            return actor
                .split("，", ",", "/", "、", "　")
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.length <= 20 }
                .distinct()
                .take(20)
        }
    }
}

/** 详情页演职员卡片：头像来自 TMDB，缺失时 UI 回退首字母圆形占位。 */
data class DetailCast(
    val name: String,
    val avatarUrl: String? = null,
    val character: String = "",
    /** 导演/编剧：Nuvio 里排在演员横滑最前，并用竖线与演员分隔。 */
    val isLead: Boolean = false
)

/** 订阅源详情映射结果（从 Vod 提取的、详情页需要的字段）。 */
data class SubscriptionDetail(
    val content: String = "",
    val director: String = "",
    val actor: String = "",
    val area: String = "",
    val year: String = "",
    val typeName: String = "",
    val remark: String = "",
    val flags: List<DetailFlag> = emptyList()
)

data class DetailFlag(
    val name: String,
    val episodes: List<DetailEpisode>,
    /** 源站原始 flag 值（未去括号），供 playerContent(key, flag, url) 解析播放地址用。 */
    val rawFlag: String = "",
    /** 原版 Flag 对象引用：点线路时直接交给 VodPlaybackController.selectFlag，行为与原版一致。 */
    val source: com.fongmi.android.tv.bean.Flag? = null
)

data class DetailEpisode(
    /** 展示名，如「第01集」或线路自定义名。 */
    val name: String,
    /** 该集在 VideoActivity 里的 playId（url$ 后半段），可能为空。 */
    val playId: String,
    val index: Int,
    /** 原版 Episode 对象引用：点集时直接交给 VodPlaybackController.selectEpisode。 */
    val source: com.fongmi.android.tv.bean.Episode? = null
)

/**
 * seamless 无缝换线：按「集名」在当前线路里找到与历史播放集对应的那一集。
 * 移植 FongMi/TV 的 Util.getNumber + Episode.getScore：
 * - 不同线路的 url 不同（无法用 playId 精确匹配），但集名基本稳定（第N集 / 第N话 / 上 / 下）；
 * - 先去画质/年份/括号标记提取集数，集数相同即视为同一集，能兼容「第1集」「01」「EP01」等写法。
 */

/** 从集名提取集数；失败返回 -1。对齐上游 Util.getNumber。 */
private val episodeNumRegex = Regex("(?:第|ep)?\\s*(\\d+)\\s*(?:集|话)?", RegexOption.IGNORE_CASE)

fun episodeNumber(text: String): Int {
    val cleaned = text
        .replace(Regex("\\[.*?\\]|（.*?）|\\(.*?\\)"), "")
        .replace(Regex("\\b(19|20)\\d{2}\\b"), "")
        .replace(Regex("2160p|1080p|720p|480p|4k|h26[45]|x26[45]|mp4", RegexOption.IGNORE_CASE), "")
    val match = episodeNumRegex.find(cleaned)
    if (match != null) return match.groupValues[1].toIntOrNull() ?: -1
    val digits = cleaned.replace(Regex("\\D+"), "")
    return digits.toIntOrNull()?.takeIf { it > 0 } ?: -1
}

/** 候选集名与目标集名的匹配打分，对齐上游 Episode.getScore（>=60 视为命中）。 */
private fun episodeScore(candidate: String, target: String): Int {
    if (candidate.equals(target, ignoreCase = true)) return 100
    val targetNumber = episodeNumber(target)
    if (targetNumber != -1 && episodeNumber(candidate) == targetNumber) return 80
    if (targetNumber == -1 && target.length >= 2 && candidate.contains(target, ignoreCase = true)) return 70
    if (targetNumber == -1 && candidate.length >= 2 && target.contains(candidate, ignoreCase = true)) return 60
    return 0
}

/** 在 episodes 里按集名找与 [targetName] 对应的一集；单集线路直接返回唯一集。 */
fun findEpisodeByName(episodes: List<DetailEpisode>, targetName: String?): DetailEpisode? {
    if (episodes.isEmpty() || targetName.isNullOrBlank()) return null
    if (episodes.size == 1) return episodes.first()
    var best: DetailEpisode? = null
    var bestScore = 0
    for (episode in episodes) {
        val score = episodeScore(episode.name, targetName)
        if (score > bestScore) {
            best = episode
            bestScore = score
        }
    }
    return best?.takeIf { bestScore >= 60 }
}
