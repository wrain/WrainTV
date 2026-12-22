package com.fongmi.android.tv.ui.stremio.nuvio.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.bumptech.glide.Glide
import com.fongmi.android.tv.App
import com.fongmi.android.tv.utils.ImgUtil
import com.fongmi.android.tv.utils.ResUtil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/**
 * 直播频道台标多源 fallback + 本地持久化缓存（仅 stremio 源集，不改动 app/src/main）。
 *
 * 加载优先级：
 * 1. 源自带的 tvg-logo（由 ChannelLogo 直接走 ImgUtil.load，零延迟）
 * 2. 本地缓存图片 files/live_logos/{md5(频道名)}.png（离线秒开）
 * 3. 本地持久化的命中 URL（mapping.json，过期后重探测）
 * 4. 按 LiveLogoPrefs.sources 模板展开在线探测（默认 112114 -> 51zmt）
 * 5. 全部未命中 -> 频道名首字徽标
 *
 * 解析结果（命中/未命中）与命中图片均落本地私有存储；TTL、超时、并发、
 * 探测网址模板等全部由 LiveLogoPrefs 配置。
 */
object LiveLogoResolver {

    private const val MAPPING_VERSION = 1
    private const val DIR_NAME = "live_logos"
    private const val MAPPING_NAME = "mapping.json"
    private const val MAX_DOWNLOAD_BYTES = 512 * 1024
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** 默认统一可见高度（dp），实际以 LiveLogoPrefs.current() 为准。 */
    const val BOTTOM_LOGO_HEIGHT_DP = 90
    const val DRAWER_LOGO_HEIGHT_DP = 34

    private const val TAG = "LiveLogo"
    private const val BACKFILL_LIMIT = 80
    private const val BACKFILL_CONCURRENCY = 2
    private const val BACKFILL_DELAY_MS = 2500L

    private data class Entry(val url: String, val at: Long)
    private data class BitmapKey(val name: String, val heightPx: Int, val widthPx: Int)

    private val hits = ConcurrentHashMap<String, Entry>()
    private val bitmapCache = object : LruCache<BitmapKey, Bitmap>(48) {
        override fun sizeOf(key: BitmapKey, value: Bitmap): Int = 1
    }
    private val misses = ConcurrentHashMap<String, Long>()
    private val localFiles = ConcurrentHashMap<String, File>()
    private val inflight = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val preloadStarted = ConcurrentHashMap.newKeySet<String>()
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mappingLock = Any()
    @Volatile
    private var initialized = false
    // 手动清理缓存时递增，避免清理瞬间仍在探测/补落盘的结果把旧记录写回
    @Volatile
    private var cacheEpoch = 0

    /** 在直播页初始化时调用：首次载入本地映射，重进页面时热重载配置。 */
    fun init(context: Context) {
        if (!initialized) {
            initialized = true
            LiveLogoPrefs.init(context)
            loadLocalCache()
            return
        }
        reloadConfig()
    }

    /**
     * 设置页保存后调用：按新配置重载映射。
     * 仅当探测源或开关变化时才删除已落盘 PNG，尺寸/TTL/上限等变化只清内存索引，
     * 避免误删已缓存台标导致重新联网下载。
     */
    fun reloadConfig(previous: LiveLogoPrefs.Config? = null) {
        // 设置页可能先 save() 更新了 cached，此时需显式传入变更前的配置才能正确判断是否要清本地 PNG
        val before = previous ?: LiveLogoPrefs.current()
        val after = LiveLogoPrefs.reload()
        val sourceChanged = before.sources != after.sources || before.enabled != after.enabled
        synchronized(mappingLock) {
            hits.clear()
            misses.clear()
            localFiles.clear()
            bitmapCache.evictAll()
            preloadStarted.clear()
            if (sourceChanged) cacheDir()?.listFiles()?.forEach { runCatching { it.delete() } }
        }
        loadLocalCache(allowBackfill = false)
    }

    /** 同步读取已缓存结果（本地图片优先），用于首帧避免首字徽标闪烁。 */
    fun cached(name: String): String? {
        val cfg = LiveLogoPrefs.current()
        if (!cfg.enabled) return null
        val key = cacheKey(name)
        if (key.isEmpty()) return null
        if (cfg.persistLocal) {
            val file = localFiles[key]
            if (file != null) {
                if (file.isFile && System.currentTimeMillis() - file.lastModified() <= cfg.hitTtlDays * DAY_MS) {
                    return file.toURI().toString()
                }
                localFiles.remove(key)
            }
        }
        val entry = hits[key] ?: return null
        if (System.currentTimeMillis() - entry.at > cfg.hitTtlDays * DAY_MS) {
            hits.remove(key)
            return null
        }
        return entry.url
    }

    /** 把解析结果转成 Glide 可加载的 model：本地文件走 File，远程走 ImgUtil.getUrl。 */
    fun glideModel(resolved: String): Any? {
        if (resolved.startsWith("file://")) {
            return runCatching { File(URI(resolved)) }.getOrNull()
        }
        return ImgUtil.getUrl(resolved)
    }

    /**
     * 同步读取本地已落盘台标并应用统一变换，命中时首帧直接出图，避免 Glide 异步造成的加载过程。
     * 变换结果按「频道名 + 尺寸」做内存缓存，反复呼出信息条/抽屉零解码。
     */
    fun localBitmap(name: String, targetHeightDp: Int, maxWidthDp: Int): Bitmap? {
        val cfg = LiveLogoPrefs.current()
        if (!cfg.enabled || !cfg.persistLocal) return null
        val key = cacheKey(name)
        val file = localFiles[key]?.takeIf { it.isFile } ?: return null
        val heightPx = ResUtil.dp2px(targetHeightDp)
        val widthPx = ResUtil.dp2px(maxWidthDp)
        val cacheKey = BitmapKey(key, heightPx, widthPx)
        bitmapCache.get(cacheKey)?.let { return it }
        val source = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        return try {
            val bitmap = LiveLogoTransformation(heightPx, widthPx)
                .transform(Glide.get(App.get()).bitmapPool, source, source.width, source.height)
            bitmapCache.put(cacheKey, bitmap)
            Log.d(TAG, "local bitmap hit: $name")
            bitmap
        } catch (t: Throwable) {
            null
        } finally {
            source.recycle()
        }
    }

    /** 预热源自带的 tvg-logo 图片缓存。 */
    fun warmUrl(url: String) {
        if (url.isBlank()) return
        preloadScope.launch { warmImage(url) }
    }

    /**
     * 直播列表就绪后后台预热：按配置限制并发与总量，延后启动，不影响播放。
     * 已落本地的频道不会重复探测。
     */
    fun preload(names: Collection<String>) {
        val cfg = LiveLogoPrefs.current()
        if (!cfg.enabled || cfg.preloadLimit <= 0) return
        val unique = LinkedHashSet<String>()
        for (name in names) {
            val key = cacheKey(name)
            if (key.isEmpty() || key in preloadStarted) continue
            if (hits.containsKey(key) || misses.containsKey(key)) continue
            preloadStarted.add(key)
            unique.add(name)
            if (unique.size >= cfg.preloadLimit) break
        }
        if (unique.isEmpty()) return
        val semaphore = Semaphore(cfg.preloadConcurrency)
        preloadScope.launch {
            delay(cfg.preloadDelayMs)
            for (name in unique) {
                semaphore.acquire()
                launch {
                    try {
                        resolve(name)
                    } catch (t: Throwable) {
                        // 单个频道预热失败不影响其余频道
                    } finally {
                        semaphore.release()
                    }
                }
            }
        }
    }

    suspend fun resolve(name: String): String? {
        val cfg = LiveLogoPrefs.current()
        if (!cfg.enabled) return null
        val key = cacheKey(name)
        if (key.isEmpty()) return null
        cached(name)?.let { return it }
        val missAt = misses[key]
        if (missAt != null && System.currentTimeMillis() - missAt <= cfg.missTtlDays * DAY_MS) return null
        inflight[key]?.let { return it.await() }

        val deferred = CompletableDeferred<String?>()
        if (inflight.putIfAbsent(key, deferred) != null) return inflight[key]!!.await()
        val epoch = cacheEpoch
        try {
            val result = withContext(Dispatchers.IO) {
                try {
                    withTimeout(cfg.probeTimeoutMs) { probeCandidates(name, cfg) }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    null
                }
            }
            if (epoch != cacheEpoch) {
                deferred.complete(null)
                return null
            }
            val now = System.currentTimeMillis()
            val finalResult = if (result != null) {
                hits[key] = Entry(result, now)
                misses.remove(key)
                val localUri = if (cfg.persistLocal) saveImage(key, result, cfg) else null
                writeMapping(cfg)
                warmImage(localUri ?: result)
                localUri ?: result
            } else {
                misses[key] = now
                writeMapping(cfg)
                null
            }
            deferred.complete(finalResult)
            return finalResult
        } finally {
            inflight.remove(key)
        }
    }

    /** 清空在线探测缓存（在线 URL 命中 / 未命中记录），保留已落盘 PNG 与本地索引。 */
    fun clearOnlineCache() {
        synchronized(mappingLock) {
            cacheEpoch++
            hits.clear()
            misses.clear()
            preloadStarted.clear()
            bitmapCache.evictAll()
            val cfg = LiveLogoPrefs.current()
            val now = System.currentTimeMillis()
            val entries = JSONObject()
            for ((key, file) in localFiles) {
                if (!file.isFile) continue
                if (now - file.lastModified() > cfg.hitTtlDays * DAY_MS) continue
                entries.put(key, JSONObject().put("l", true).put("t", file.lastModified()))
            }
            writeMappingJson(JSONObject().put("v", MAPPING_VERSION).put("e", entries))
        }
    }

    /** 清空本地台标缓存与内存映射；配置变更或手动清理时调用。 */
    fun clearCache() {
        synchronized(mappingLock) {
            cacheEpoch++
            hits.clear()
            misses.clear()
            localFiles.clear()
            bitmapCache.evictAll()
            preloadStarted.clear()
            cacheDir()?.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private fun cacheKey(name: String): String = name.trim().lowercase()

    private fun cacheDir(): File? = runCatching { File(App.get().filesDir, DIR_NAME).apply { mkdirs() } }.getOrNull()

    private fun fileForKey(key: String): File? = cacheDir()?.let { File(it, "${md5(key)}.png") }

    /** 同步载入本地映射与图片索引，过滤过期条目并清理孤儿文件。 */
    private fun loadLocalCache(allowBackfill: Boolean = true) {
        val cfg = LiveLogoPrefs.current()
        val dir = cacheDir() ?: return
        val now = System.currentTimeMillis()
        val mapping = File(dir, MAPPING_NAME)
        runCatching {
            if (mapping.isFile) {
                val json = JSONObject(mapping.readText(Charsets.UTF_8))
                if (json.optInt("v") == MAPPING_VERSION) {
                    val entries = json.optJSONObject("e")
                    entries?.keys()?.forEach { key ->
                        val obj = entries.optJSONObject(key) ?: return@forEach
                        // 只保留本地 PNG 的索引条目（清空在线探测缓存后写回），不恢复在线 URL
                        if (obj.optBoolean("l", false)) {
                            val at = obj.optLong("t", 0L)
                            if (at > 0L && now - at <= cfg.hitTtlDays * DAY_MS) {
                                val file = fileForKey(key)
                                if (cfg.persistLocal && file?.isFile == true) localFiles[key] = file
                            }
                            return@forEach
                        }
                        val url = obj.optString("u", "")
                        val at = obj.optLong("t", 0L)
                        if (url.isBlank() || at <= 0L) return@forEach
                        if (obj.optBoolean("h", true)) {
                            if (now - at <= cfg.hitTtlDays * DAY_MS) {
                                hits[key] = Entry(url, at)
                                val file = fileForKey(key)
                                if (cfg.persistLocal && file?.isFile == true) localFiles[key] = file
                            } else {
                                fileForKey(key)?.let { runCatching { it.delete() } }
                            }
                        } else if (now - at <= cfg.missTtlDays * DAY_MS) {
                            misses[key] = at
                        }
                    }
                }
            }
        }
        // 清理未被引用的残留文件（上次异常中断或 mapping 版本变化）
        val valid = localFiles.values.mapTo(HashSet()) { it.absolutePath }
        dir.listFiles()?.forEach { file ->
            if (file.name != MAPPING_NAME && file.absolutePath !in valid) runCatching { file.delete() }
        }
        if (allowBackfill) backfillMissingImages(cfg)
    }

    /** 对已命中但图片未落盘的频道后台补下载，避免每次打开都走网络。 */
    private fun backfillMissingImages(cfg: LiveLogoPrefs.Config) {
        if (!cfg.enabled || !cfg.persistLocal) return
        val now = System.currentTimeMillis()
        val pending = hits.entries
            .filter { (key, entry) ->
                val file = fileForKey(key)
                (file == null || !file.isFile) && now - entry.at <= cfg.hitTtlDays * DAY_MS
            }
            .take(BACKFILL_LIMIT)
            .map { it.key to it.value.url }
        if (pending.isEmpty()) return
        val epoch = cacheEpoch
        val semaphore = Semaphore(BACKFILL_CONCURRENCY)
        preloadScope.launch {
            delay(BACKFILL_DELAY_MS)
            for ((key, url) in pending) {
                semaphore.acquire()
                launch {
                    try {
                        if (epoch == cacheEpoch && !localFiles.containsKey(key) && saveImage(key, url, cfg) != null) {
                            Log.d(TAG, "backfilled $key")
                        }
                    } catch (t: Throwable) {
                        // 单张补落盘失败由正式加载时再重试
                    } finally {
                        semaphore.release()
                    }
                }
            }
        }
    }

    /** 原子写入映射表；命中与未命中都记录，避免重启后重复探测。 */
    private fun writeMapping(cfg: LiveLogoPrefs.Config) {
        synchronized(mappingLock) {
            val dir = cacheDir() ?: return
            val now = System.currentTimeMillis()
            val entries = JSONObject()
            for ((key, entry) in hits) {
                if (now - entry.at > cfg.hitTtlDays * DAY_MS) continue
                entries.put(key, JSONObject().put("u", entry.url).put("t", entry.at).put("h", true))
            }
            for ((key, at) in misses) {
                if (now - at > cfg.missTtlDays * DAY_MS) continue
                entries.put(key, JSONObject().put("u", "").put("t", at).put("h", false))
            }
            writeMappingJson(JSONObject().put("v", MAPPING_VERSION).put("e", entries))
        }
    }

    /** 原子写映射表，避免异常中断留下半截 JSON。 */
    private fun writeMappingJson(root: JSONObject) {
        val dir = cacheDir() ?: return
        val tmp = File(dir, "$MAPPING_NAME.tmp")
        val final = File(dir, MAPPING_NAME)
        runCatching {
            FileOutputStream(tmp).use { it.write(root.toString().toByteArray(Charsets.UTF_8)) }
            if (final.exists()) final.delete()
            tmp.renameTo(final)
        }
    }

    /** 下载命中图片到私有目录；失败时保留 URL 映射，仍可走网络加载。 */
    private fun saveImage(key: String, url: String, cfg: LiveLogoPrefs.Config): String? {
        val target = fileForKey(key) ?: return null
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            // 盒子实测台标 GET 常需 2~5s，探测超时可短，下载超时必须放宽，否则只落 URL 不落图片
            conn.connectTimeout = maxOf(cfg.connectTimeoutMs, 4000)
            conn.readTimeout = maxOf(cfg.readTimeoutMs, 8000)
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val type = conn.contentType.orEmpty().lowercase()
            if (!type.startsWith("image/") && type != "application/octet-stream") return null
            val length = conn.contentLengthLong
            if (length > MAX_DOWNLOAD_BYTES) return null
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (out.size() + n > MAX_DOWNLOAD_BYTES) return@use ByteArray(0)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            if (bytes.size < cfg.minImageBytes || bytes.size > MAX_DOWNLOAD_BYTES) return null
            val tmp = File(target.parentFile, "${target.name}.tmp")
            FileOutputStream(tmp).use { it.write(bytes) }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) return null
            localFiles[key] = target
            trimLocalFiles(cfg)
            Log.d(TAG, "saved local image for $key (${bytes.size} bytes)")
            return target.toURI().toString()
        } catch (t: Throwable) {
            return null
        } finally {
            conn?.disconnect()
        }
    }

    /** 按文件数量上限淘汰最旧的本地台标。 */
    private fun trimLocalFiles(cfg: LiveLogoPrefs.Config) {
        if (localFiles.size <= cfg.cacheMaxEntries) return
        val sorted = localFiles.entries.sortedBy { it.value.lastModified() }
        val removeCount = localFiles.size - cfg.cacheMaxEntries
        for (i in 0 until removeCount) {
            val entry = sorted[i]
            runCatching { entry.value.delete() }
            localFiles.remove(entry.key)
            hits.remove(entry.key)
            misses.remove(entry.key)
        }
    }

    /** 用与显示一致的 transformation 预热 Glide 缓存，保证呼出抽屉/信息条时首帧命中。 */
    private fun warmImage(url: String) {
        val model = glideModel(url) ?: return
        val cfg = LiveLogoPrefs.current()
        preloadScope.launch {
            try {
                Glide.with(App.get()).asBitmap().load(model)
                    .transform(
                        LiveLogoTransformation(
                            ResUtil.dp2px((cfg.bottomLogoHeightDp - cfg.bottomLogoPaddingDp * 2).coerceAtLeast(16)),
                            ResUtil.dp2px((cfg.bottomLogoWidthDp - cfg.bottomLogoPaddingDp * 2).coerceAtLeast(32))
                        )
                    )
                    .submit()
            } catch (t: Throwable) {
                // 预热失败由正式加载时再尝试
            }
        }
    }

    private fun probeCandidates(name: String, cfg: LiveLogoPrefs.Config): String? {
        val normalized = normalize(name)
        val stripped = stripQuality(name)
        val alias = aliasTarget(name)
        val names = LinkedHashSet<String>()
        if (normalized.isNotBlank()) names.add(normalized)
        if (stripped.isNotBlank()) names.add(stripped)
        if (name.trim().isNotBlank()) names.add(name.trim())
        if (!alias.isNullOrBlank()) names.add(alias)
        val pinyin = provincePinyin(name)

        for (template in cfg.sources) {
            if (template.contains("{pinyin}") && pinyin.isNullOrBlank()) continue
            val usesName = template.contains("{name}") || template.contains("{raw}")
            val variants = if (usesName) names else listOf("")
            for (variant in variants) {
                val url = template
                    .replace("{name}", encode(variant))
                    .replace("{raw}", variant)
                    .replace("{pinyin}", pinyin.orEmpty())
                if (isImage(url, cfg)) return url
            }
        }
        return null
    }

    private fun isImage(url: String, cfg: LiveLogoPrefs.Config): Boolean {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = cfg.connectTimeoutMs
            conn.readTimeout = cfg.readTimeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return false
            val type = conn.contentType.orEmpty().lowercase()
            if (!type.startsWith("image/") && type != "application/octet-stream") return false
            val length = conn.contentLengthLong
            return length == -1L || length >= cfg.minImageBytes
        } catch (t: Throwable) {
            return false
        } finally {
            conn?.disconnect()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun md5(value: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** 去掉画质/后缀并统一分隔符，如「CCTV-13 新闻高清」->「CCTV13」，「东方卫视高清」->「东方卫视」。 */
    private fun normalize(name: String): String {
        var s = name.trim()
        s = s.replace(Regex("[（(][^）)]*[）)]"), "")
        s = s.replace(Regex("(?i)([\\s\\-_·.|/]*(超清|蓝光|高清|标清|4K|8K|HD|SD|UHD|1280|720|1080|P60)[\\s\\-_·.|/]*)"), "")
        s = s.replace(Regex("(?i)([\\s\\-_·.]*(频道|综合|新闻|娱乐|国际|纪录|科教|财经|体育|电影|电视剧|少儿|生活|法治|军事|农业|音乐|旅游|健康|汽车|时尚|游戏|动漫|写真|剧场|一套|二套|三套)[\\s\\-_·.]*)$"), "")
        s = s.replace(Regex("(?i)[\\s\\-_·.|/]+"), "")
        return s
    }

    /** 仅去画质后缀、保留分隔符，适配 112114 上以「CCTV-13.png」命名的台标。 */
    private fun stripQuality(name: String): String {
        var s = name.trim()
        s = s.replace(Regex("[（(][^）)]*[）)]"), "")
        s = s.replace(Regex("(?i)([\\s\\-_·.|/]*(超清|蓝光|高清|标清|4K|8K|HD|SD|UHD)[\\s\\-_·.|/]*)"), "")
        return s.trim()
    }

    private val aliasMap = mapOf(
        "中央一台" to "CCTV1", "中央一套" to "CCTV1", "央视一套" to "CCTV1", "央视综合" to "CCTV1",
        "中央二台" to "CCTV2", "中央二套" to "CCTV2", "央视二套" to "CCTV2",
        "中央三台" to "CCTV3", "中央三套" to "CCTV3", "央视三套" to "CCTV3",
        "中央四台" to "CCTV4", "中央四套" to "CCTV4", "央视四套" to "CCTV4",
        "中央五台" to "CCTV5", "中央五套" to "CCTV5", "央视五套" to "CCTV5",
        "中央六台" to "CCTV6", "中央六套" to "CCTV6", "央视六套" to "CCTV6",
        "中央七台" to "CCTV7", "中央七套" to "CCTV7", "央视七套" to "CCTV7",
        "中央八台" to "CCTV8", "中央八套" to "CCTV8", "央视八套" to "CCTV8",
        "中央九台" to "CCTV9", "中央九套" to "CCTV9", "央视九套" to "CCTV9",
        "中央十台" to "CCTV10", "中央十套" to "CCTV10", "央视十套" to "CCTV10",
        "中央十一台" to "CCTV11", "中央十二台" to "CCTV12", "中央十三台" to "CCTV13",
        "中央十四台" to "CCTV14", "中央十五台" to "CCTV15", "中央十六台" to "CCTV16",
        "中央十七台" to "CCTV17", "CCTV-13" to "CCTV13", "CCTV13新闻" to "CCTV13"
    )

    private fun aliasTarget(name: String): String? {
        val key = normalize(name)
        return aliasMap[key] ?: aliasMap[name.trim()]
    }

    private val provincePinyin = mapOf(
        "北京" to "beijing", "上海" to "shanghai", "天津" to "tianjin", "重庆" to "chongqing",
        "湖南" to "hunan", "浙江" to "zhejiang", "江苏" to "jiangsu", "山东" to "shandong",
        "湖北" to "hubei", "广东" to "guangdong", "广西" to "guangxi", "四川" to "sichuan",
        "河南" to "henan", "河北" to "hebei", "山西" to "shanxi", "陕西" to "shaanxi",
        "安徽" to "anhui", "江西" to "jiangxi", "福建" to "fujian", "辽宁" to "liaoning",
        "吉林" to "jilin", "黑龙江" to "heilongjiang", "云南" to "yunnan", "贵州" to "guizhou",
        "海南" to "hainan", "甘肃" to "gansu", "青海" to "qinghai", "宁夏" to "ningxia",
        "新疆" to "xinjiang", "西藏" to "xizang", "内蒙古" to "neimenggu",
        "东方" to "dongfang", "深圳" to "shenzhen", "凤凰" to "fenghuang"
    )

    private fun provincePinyin(name: String): String? {
        val s = name.trim()
        provincePinyin.forEach { (cn, py) ->
            if (s.contains(cn)) return py
        }
        return null
    }
}
