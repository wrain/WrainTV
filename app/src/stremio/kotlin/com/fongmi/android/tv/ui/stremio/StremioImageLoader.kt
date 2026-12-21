package com.fongmi.android.tv.ui.stremio

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Coil 全局图片加载器。
 *
 * FongMi 订阅源的图床常在 URL 后拼接 @Referer / @User-Agent 参数（例如豆瓣海报），
 * Coil 默认按普通 URL 请求会返回 418，导致只有 TMDB 图片能显示。
 * 这里和安装时复用 ImgUtil.getUrl() 的规则：按第一个 @ 拆出请求头，再请求真实图片地址。
 */
internal object StremioImageLoader {

    @Volatile
    private var cached: ImageLoader? = null

    /**
     * 返回同一个带 FongMi 请求头解析的 ImageLoader 实例。
     *
     * coil3 3.x 会通过 ServiceLoader 自动注册一个使用默认 OkHttpClient 的 fetcher，
     * 和 components{add(...)} 手动注册的 fetcher 并存时，无法保证自定义 client 一定生效
     * （实测点播页图片走了默认 client，豆瓣图全部 418）。因此在点播页显式把该实例传给
     * 每个 AsyncImage，绕开 SingletonImageLoader 的 fetcher 选择，确保请求头一定被解析。
     */
    fun get(context: Context): ImageLoader = cached ?: synchronized(this) {
        cached ?: build(context.applicationContext).also { cached = it }
    }

    /** 安装为全局 loader，供首页等直接使用 SingletonImageLoader 的组件复用。 */
    fun install() {
        SingletonImageLoader.setSafe { context -> get(context) }
    }

    private fun build(context: Context): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor(FongMiImageHeaderInterceptor())
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .build()
    }

    private class FongMiImageHeaderInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            // OkHttp 可能把 @ 编码为 %40，先还原再判断是否携带 FongMi 参数。
            val rawUrl = request.url.toString().replace("%40", "@", ignoreCase = true)
            val marker = rawUrl.indexOf('@')
            if (marker <= 0) return chain.proceed(request)

            val suffix = rawUrl.substring(marker + 1)
            val headerNames = listOf("Headers=", "Cookie=", "Referer=", "User-Agent=")
            if (headerNames.none { suffix.startsWith(it, ignoreCase = true) }) {
                return chain.proceed(request)
            }

            val headers = mutableMapOf<String, String>()
            ("@" + suffix).split('@').filter { it.isNotBlank() }.forEach { part ->
                val separator = part.indexOf('=')
                if (separator <= 0) return@forEach
                val name = part.substring(0, separator)
                val value = part.substring(separator + 1)
                when (name.lowercase()) {
                    "referer" -> headers["Referer"] = value
                    "user-agent" -> headers["User-Agent"] = value
                    "cookie" -> headers["Cookie"] = value
                }
            }
            if (headers.isEmpty()) return chain.proceed(request)

            val builder = request.newBuilder().url(rawUrl.substring(0, marker))
            headers.forEach { (name, value) -> builder.header(name, value) }
            return chain.proceed(builder.build())
        }
    }
}
