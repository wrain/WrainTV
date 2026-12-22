package com.fongmi.android.tv.ui.stremio.nuvio.live

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 直播台标配置（仅 stremio 源集）。
 *
 * 优先级：外部 JSON 文件 > SharedPreferences > 默认值。
 * 外部文件位置：{externalFilesDir}/live_logo_config.json（本机即
 * /sdcard/Android/data/com.wrain.tv/files/live_logo_config.json），
 * 可直接 adb push 后重进直播页生效，无需重新打包。
 *
 * 探测网址模板支持占位符：
 * - {name}：URL 编码后的候选频道名（含归一化、去画质、原名、别名）
 * - {raw}：未编码的候选频道名
 * - {pinyin}：频道名匹配的省份/卫视拼音（无匹配时跳过该模板）
 */
object LiveLogoPrefs {

    private const val NAME = "wrain_live_logo"
    private const val CONFIG_FILE = "live_logo_config.json"
    private const val KEY_SOURCES = "sources"

    /** 默认不配置在线探测源，避免盒子无端联网请求；可在设置页一键填入常用源。 */
    val DEFAULT_SOURCES: List<String> = emptyList()

    /** 常用在线台标模板，供设置页快捷填入（非默认）。 */
    val SUGGESTED_SOURCES: List<String> = listOf(
        "https://epg.112114.xyz/logo/{name}.png",
        "http://epg.112114.xyz/logo/{name}.png",
        "http://epg.51zmt.top:8000/tb1/ws/{pinyin}.png"
    )

    data class Config(
        val enabled: Boolean = false,
        val persistLocal: Boolean = true,
        val sources: List<String> = DEFAULT_SOURCES,
        val hitTtlDays: Long = 30,
        val missTtlDays: Long = 7,
        val connectTimeoutMs: Int = 2000,
        val readTimeoutMs: Int = 2000,
        val probeTimeoutMs: Long = 7000,
        val minImageBytes: Long = 200,
        val preloadLimit: Int = 24,
        val preloadConcurrency: Int = 2,
        val preloadDelayMs: Long = 1500,
        val cacheMaxEntries: Int = 400,
        val bottomLogoWidthDp: Int = 180,
        val bottomLogoHeightDp: Int = 90,
        val bottomLogoPaddingDp: Int = 12,
        val drawerLogoWidthDp: Int = 76,
        val drawerLogoHeightDp: Int = 34
    )

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var cached: Config = Config()

    fun init(context: Context) {
        appContext = context.applicationContext
        reload()
    }

    fun current(): Config = cached

    /** 重新读取外部 JSON / SharedPreferences。修改外部配置文件后调用即可热更新。 */
    fun reload(): Config {
        val ctx = appContext ?: return cached
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        var cfg = Config(
            enabled = p.getBoolean("enabled", false),
            persistLocal = p.getBoolean("persist_local", true),
            sources = p.getString(KEY_SOURCES, null)?.let { decodeSources(it) } ?: DEFAULT_SOURCES,
            hitTtlDays = p.getLong("hit_ttl_days", 30),
            missTtlDays = p.getLong("miss_ttl_days", 7),
            connectTimeoutMs = p.getInt("connect_timeout_ms", 2000),
            readTimeoutMs = p.getInt("read_timeout_ms", 2000),
            probeTimeoutMs = p.getLong("probe_timeout_ms", 7000),
            minImageBytes = p.getLong("min_image_bytes", 200),
            preloadLimit = p.getInt("preload_limit", 24),
            preloadConcurrency = p.getInt("preload_concurrency", 2),
            preloadDelayMs = p.getLong("preload_delay_ms", 1500),
            cacheMaxEntries = p.getInt("cache_max_entries", 400),
            bottomLogoWidthDp = p.getInt("bottom_logo_width_dp", 180),
            bottomLogoHeightDp = p.getInt("bottom_logo_height_dp", 90),
            bottomLogoPaddingDp = p.getInt("bottom_logo_padding_dp", 12),
            drawerLogoWidthDp = p.getInt("drawer_logo_width_dp", 76),
            drawerLogoHeightDp = p.getInt("drawer_logo_height_dp", 34)
        )
        val file = externalConfigFile()
        if (file != null && file.isFile) {
            runCatching { cfg = mergeJson(cfg, JSONObject(file.readText(Charsets.UTF_8))) }
        }
        cached = cfg.sanitized()
        return cached
    }

    /** 保存配置到 SharedPreferences（供设置页使用；若外部 JSON 存在仍以其为准）。 */
    fun save(config: Config) {
        val ctx = appContext ?: return
        val sanitized = config.sanitized()
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", sanitized.enabled)
            .putBoolean("persist_local", sanitized.persistLocal)
            .putString(KEY_SOURCES, encodeSources(sanitized.sources))
            .putLong("hit_ttl_days", sanitized.hitTtlDays)
            .putLong("miss_ttl_days", sanitized.missTtlDays)
            .putInt("connect_timeout_ms", sanitized.connectTimeoutMs)
            .putInt("read_timeout_ms", sanitized.readTimeoutMs)
            .putLong("probe_timeout_ms", sanitized.probeTimeoutMs)
            .putLong("min_image_bytes", sanitized.minImageBytes)
            .putInt("preload_limit", sanitized.preloadLimit)
            .putInt("preload_concurrency", sanitized.preloadConcurrency)
            .putLong("preload_delay_ms", sanitized.preloadDelayMs)
            .putInt("cache_max_entries", sanitized.cacheMaxEntries)
            .putInt("bottom_logo_width_dp", sanitized.bottomLogoWidthDp)
            .putInt("bottom_logo_height_dp", sanitized.bottomLogoHeightDp)
            .putInt("bottom_logo_padding_dp", sanitized.bottomLogoPaddingDp)
            .putInt("drawer_logo_width_dp", sanitized.drawerLogoWidthDp)
            .putInt("drawer_logo_height_dp", sanitized.drawerLogoHeightDp)
            .apply()
        // 外部 JSON 存在时仍以其为准，保证与 reload() 的优先级一致
        cached = reload()
    }

    /** 外部配置文件路径；不存在时返回预期路径，便于文档说明与 adb push。 */
    fun externalConfigFile(): File? {
        val ctx = appContext ?: return null
        return runCatching { ctx.getExternalFilesDir(null)?.let { File(it, CONFIG_FILE) } }.getOrNull()
    }

    /** 外部配置文件当前是否存在（存在时页内修改被覆盖）。 */
    fun hasExternalConfig(): Boolean = externalConfigFile()?.isFile == true

    /** 删除外部配置文件，使设置页中的修改生效。 */
    fun deleteExternalConfig(): Boolean {
        val file = externalConfigFile() ?: return false
        val deleted = runCatching { if (file.isFile) file.delete() else true }.getOrDefault(false)
        if (deleted) reload()
        return deleted
    }

    private fun mergeJson(base: Config, json: JSONObject): Config = base.copy(
        enabled = json.optBoolean("enabled", base.enabled),
        persistLocal = json.optBoolean("persist_local", base.persistLocal),
        sources = if (json.has(KEY_SOURCES)) json.optJSONArray(KEY_SOURCES)?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it, "").takeIf { s -> s.isNotBlank() } }
        } ?: base.sources else base.sources,
        hitTtlDays = json.optLong("hit_ttl_days", base.hitTtlDays),
        missTtlDays = json.optLong("miss_ttl_days", base.missTtlDays),
        connectTimeoutMs = json.optInt("connect_timeout_ms", base.connectTimeoutMs),
        readTimeoutMs = json.optInt("read_timeout_ms", base.readTimeoutMs),
        probeTimeoutMs = json.optLong("probe_timeout_ms", base.probeTimeoutMs),
        minImageBytes = json.optLong("min_image_bytes", base.minImageBytes),
        preloadLimit = json.optInt("preload_limit", base.preloadLimit),
        preloadConcurrency = json.optInt("preload_concurrency", base.preloadConcurrency),
        preloadDelayMs = json.optLong("preload_delay_ms", base.preloadDelayMs),
        cacheMaxEntries = json.optInt("cache_max_entries", base.cacheMaxEntries),
        bottomLogoWidthDp = json.optInt("bottom_logo_width_dp", base.bottomLogoWidthDp),
        bottomLogoHeightDp = json.optInt("bottom_logo_height_dp", base.bottomLogoHeightDp),
        bottomLogoPaddingDp = json.optInt("bottom_logo_padding_dp", base.bottomLogoPaddingDp),
        drawerLogoWidthDp = json.optInt("drawer_logo_width_dp", base.drawerLogoWidthDp),
        drawerLogoHeightDp = json.optInt("drawer_logo_height_dp", base.drawerLogoHeightDp)
    )

    private fun Config.sanitized(): Config = copy(
        sources = sources.filter { it.isNotBlank() },
        hitTtlDays = hitTtlDays.coerceIn(1, 3650),
        missTtlDays = missTtlDays.coerceIn(1, 3650),
        connectTimeoutMs = connectTimeoutMs.coerceIn(300, 30000),
        readTimeoutMs = readTimeoutMs.coerceIn(300, 30000),
        probeTimeoutMs = probeTimeoutMs.coerceIn(1000, 60000),
        minImageBytes = minImageBytes.coerceIn(0, 1024 * 1024),
        preloadLimit = preloadLimit.coerceIn(0, 500),
        preloadConcurrency = preloadConcurrency.coerceIn(1, 16),
        preloadDelayMs = preloadDelayMs.coerceIn(0, 60000),
        cacheMaxEntries = cacheMaxEntries.coerceIn(10, 5000),
        bottomLogoWidthDp = bottomLogoWidthDp.coerceIn(64, 480),
        bottomLogoHeightDp = bottomLogoHeightDp.coerceIn(32, 200),
        bottomLogoPaddingDp = bottomLogoPaddingDp.coerceIn(0, 32),
        drawerLogoWidthDp = drawerLogoWidthDp.coerceIn(40, 160),
        drawerLogoHeightDp = drawerLogoHeightDp.coerceIn(16, 80)
    )

    private fun encodeSources(sources: List<String>): String = sources.joinToString("\n")
    private fun decodeSources(raw: String): List<String> =
        raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
}
