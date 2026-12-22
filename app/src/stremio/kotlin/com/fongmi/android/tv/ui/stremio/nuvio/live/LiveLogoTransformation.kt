package com.fongmi.android.tv.ui.stremio.nuvio.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.bumptech.glide.load.Key
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 统一直播台标视觉大小：裁掉 PNG 四周透明留白后，等比缩放到固定可见高度。
 * 不透明底色的台标退化为按统一高度等比缩放，不拉伸变形。
 * 仅用于 stremio 源集，预加载与显示共用同一 transformation 以保证 Glide 缓存命中。
 */
class LiveLogoTransformation(
    private val targetHeightPx: Int,
    private val maxWidthPx: Int = targetHeightPx * 3
) : BitmapTransformation() {

    public override fun transform(pool: BitmapPool, toTransform: Bitmap, outWidth: Int, outHeight: Int): Bitmap {
        val cropped = trimTransparent(toTransform)
        val widthLimit = maxWidthPx.coerceAtLeast(1)
        val scale = min(
            targetHeightPx.toFloat() / cropped.height.toFloat(),
            widthLimit.toFloat() / cropped.width.toFloat()
        )
        val width = max(1, (cropped.width * scale).roundToInt())
        val height = max(1, (cropped.height * scale).roundToInt())
        val out = pool.get(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }
        val canvas = Canvas(out)
        canvas.drawBitmap(cropped, null, Rect(0, 0, width, height), PAINT)
        if (cropped !== toTransform) cropped.recycle()
        return out
    }

    /** 扫描 alpha 找出实际图形边界，留 2% 呼吸边距；透明像素不足或已贴近边缘则不裁。 */
    private fun trimTransparent(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 2 || h <= 2) return source
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((source.getPixel(x, y) ushr 24) > 8) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return source
        val padX = max(1, (w * 0.02f).roundToInt())
        val padY = max(1, (h * 0.02f).roundToInt())
        left = max(0, left - padX)
        top = max(0, top - padY)
        right = min(w - 1, right + padX)
        bottom = min(h - 1, bottom + padY)
        if (left <= 2 && top <= 2 && right >= w - 3 && bottom >= h - 3) return source
        val cw = right - left + 1
        val ch = bottom - top + 1
        return Bitmap.createBitmap(source, left, top, cw, ch)
    }

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update("LiveLogoTransformation:$targetHeightPx:$maxWidthPx".toByteArray(Key.CHARSET))
    }

    override fun equals(other: Any?): Boolean =
        other is LiveLogoTransformation && other.targetHeightPx == targetHeightPx && other.maxWidthPx == maxWidthPx

    override fun hashCode(): Int = 31 * targetHeightPx.hashCode() + maxWidthPx.hashCode()

    private companion object {
        val PAINT = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
}
