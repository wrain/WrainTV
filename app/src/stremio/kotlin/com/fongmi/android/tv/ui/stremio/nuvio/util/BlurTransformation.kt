package com.fongmi.android.tv.ui.stremio.nuvio.util

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.min

/**
 * A Coil [Transformation] that applies a smooth frosted-glass blur using a stack blur algorithm.
 * Works on all API levels without RenderScript.
 *
 * The image is shrunk by [downscale] before blurring and returned at that smaller size; the
 * radius shrinks by the same factor, so the blur covers the same share of the picture once the
 * image is scaled back up for display. A blur this strong has no fine detail left to lose, and
 * the work and memory drop by about the square of the factor.
 *
 * @param radius Blur radius in pixels of the source image. Higher = more blur. Clamped to 1..250.
 * @param downscale Factor to shrink the image by before blurring. Use 1 when the source is
 * already small.
 */
class BlurTransformation(
    private val radius: Int = 25,
    private val downscale: Int = DEFAULT_DOWNSCALE
) : Transformation() {

    override val cacheKey: String = "stack_blur_v2_r${radius}_d$downscale"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val factor = downscale.coerceAtLeast(1)
        val w = (input.width / factor).coerceAtLeast(1)
        val h = (input.height / factor).coerceAtLeast(1)

        val scaled = Bitmap.createScaledBitmap(input, w, h, /* filter = */ true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== input) scaled.recycle()

        StackBlur.blur(pixels, w, h, scaledBlurRadius(radius, factor))
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    companion object {
        /** Shrink factor for thumbnails decoded at their display size. */
        const val DEFAULT_DOWNSCALE = 4

        internal fun scaledBlurRadius(radius: Int, downscale: Int): Int {
            val factor = downscale.coerceAtLeast(1)
            return ((radius.coerceIn(1, 250) + factor / 2) / factor).coerceAtLeast(1)
        }
    }
}

/**
 * In-place stack blur — produces smooth Gaussian-like results.
 * Based on the algorithm by Mario Klingemann.
 */
internal object StackBlur {
    /**
     * Each table is 256*(radius+1)^2 ints — for a large radius that is several MB, and the map is
     * process-wide. Bound it to a small LRU: only a handful of distinct radii are ever used in
     * practice (r25/r64 etc.), so 8 entries keeps every live table while capping worst-case memory.
     * accessOrder + synchronized because blur runs on multiple decoder threads concurrently.
     */
    private const val MAX_MUL_TABLES = 8
    private val mulTables = object : LinkedHashMap<Int, IntArray>(MAX_MUL_TABLES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, IntArray>?): Boolean =
            size > MAX_MUL_TABLES
    }

    /** Lookup table for dividing a channel sum by the kernel weight; it depends only on the radius. */
    internal fun mulTable(radius: Int): IntArray = synchronized(mulTables) {
        mulTables.getOrPut(radius) {
            val div = radius + radius + 1
            val divSum = (div + 1) shr 1
            val divSumSq = divSum * divSum
            IntArray(256 * divSumSq) { it / divSumSq }
        }
    }

    /**
     * Reusable per-thread scratch buffers. Every buffer is fully overwritten at the start of its
     * pass (horizontal fills r/g/b over all w*h, both passes refill stack/vMin), so stale values
     * from a previous image can never leak into the result. Reusing them removes three w*h
     * allocations per blur, which was a major GC pressure source during fast scrolling.
     */
    private class Scratch {
        var vMin = IntArray(0)
        var stack = IntArray(0)
        var r = IntArray(0)
        var g = IntArray(0)
        var b = IntArray(0)

        fun ensure(pixelCount: Int, vMinSize: Int, stackSize: Int) {
            if (r.size < pixelCount) {
                r = IntArray(pixelCount); g = IntArray(pixelCount); b = IntArray(pixelCount)
            }
            if (vMin.size < vMinSize) vMin = IntArray(vMinSize)
            if (stack.size < stackSize) stack = IntArray(stackSize)
        }
    }

    private val scratch = object : ThreadLocal<Scratch>() {
        override fun initialValue(): Scratch = Scratch()
    }

    /** Blurs opaque ARGB [pixels] of a [w] x [h] image in place. The output alpha is always 0xff. */
    fun blur(pixels: IntArray, w: Int, h: Int, radius: Int) {
        require(w > 0 && h > 0 && pixels.size >= w * h) { "Bad image size ${w}x$h" }
        val div = radius + radius + 1
        val mulTable = mulTable(radius)

        val buffers = scratch.get() ?: Scratch().also { scratch.set(it) }
        buffers.ensure(w * h, maxOf(w, h), div)
        val vMin = buffers.vMin
        val stack = buffers.stack
        val r = buffers.r
        val g = buffers.g
        val b = buffers.b

        var rSum: Int
        var gSum: Int
        var bSum: Int
        var rInSum: Int
        var gInSum: Int
        var bInSum: Int
        var rOutSum: Int
        var gOutSum: Int
        var bOutSum: Int

        var stackPointer: Int
        var stackStart: Int
        var p: Int
        var rbs: Int

        // Horizontal pass
        for (y in 0 until h) {
            rSum = 0; gSum = 0; bSum = 0
            rInSum = 0; gInSum = 0; bInSum = 0
            rOutSum = 0; gOutSum = 0; bOutSum = 0

            val yOffset = y * w
            val srcPx = pixels[yOffset]
            val sr = (srcPx ushr 16) and 0xff
            val sg = (srcPx ushr 8) and 0xff
            val sb = srcPx and 0xff

            for (i in 0..radius) {
                stack[i] = srcPx
                rbs = radius + 1 - i
                rSum += sr * rbs
                gSum += sg * rbs
                bSum += sb * rbs
                rOutSum += sr
                gOutSum += sg
                bOutSum += sb
            }

            for (i in 1..radius) {
                val px = pixels[yOffset + min(i, w - 1)]
                stack[i + radius] = px
                val cr = (px ushr 16) and 0xff
                val cg = (px ushr 8) and 0xff
                val cb = px and 0xff
                rbs = radius + 1 - i
                rSum += cr * rbs
                gSum += cg * rbs
                bSum += cb * rbs
                rInSum += cr
                gInSum += cg
                bInSum += cb
            }

            stackPointer = radius

            for (x in 0 until w) {
                r[yOffset + x] = mulTable[rSum.coerceIn(0, mulTable.size - 1)]
                g[yOffset + x] = mulTable[gSum.coerceIn(0, mulTable.size - 1)]
                b[yOffset + x] = mulTable[bSum.coerceIn(0, mulTable.size - 1)]

                rSum -= rOutSum
                gSum -= gOutSum
                bSum -= bOutSum

                stackStart = stackPointer - radius + div
                val si = stackStart % div

                val outPx = stack[si]
                rOutSum -= (outPx ushr 16) and 0xff
                gOutSum -= (outPx ushr 8) and 0xff
                bOutSum -= outPx and 0xff

                if (y == 0) {
                    vMin[x] = min(x + radius + 1, w - 1)
                }
                p = pixels[yOffset + vMin[x]]
                stack[si] = p

                val pr = (p ushr 16) and 0xff
                val pg = (p ushr 8) and 0xff
                val pb = p and 0xff

                rInSum += pr
                gInSum += pg
                bInSum += pb

                rSum += rInSum
                gSum += gInSum
                bSum += bInSum

                stackPointer = (stackPointer + 1) % div

                val stk = stack[stackPointer]
                val str = (stk ushr 16) and 0xff
                val stg = (stk ushr 8) and 0xff
                val stb = stk and 0xff

                rOutSum += str
                gOutSum += stg
                bOutSum += stb

                rInSum -= str
                gInSum -= stg
                bInSum -= stb
            }
        }

        // Vertical pass
        for (x in 0 until w) {
            rSum = 0; gSum = 0; bSum = 0
            rInSum = 0; gInSum = 0; bInSum = 0
            rOutSum = 0; gOutSum = 0; bOutSum = 0

            val sr = r[x]
            val sg = g[x]
            val sb = b[x]

            for (i in 0..radius) {
                stack[i] = (sr shl 16) or (sg shl 8) or sb
                rbs = radius + 1 - i
                rSum += sr * rbs
                gSum += sg * rbs
                bSum += sb * rbs
                rOutSum += sr
                gOutSum += sg
                bOutSum += sb
            }

            for (i in 1..radius) {
                val idx = x + min(i, h - 1) * w
                val cr = r[idx]
                val cg = g[idx]
                val cb = b[idx]
                stack[i + radius] = (cr shl 16) or (cg shl 8) or cb
                rbs = radius + 1 - i
                rSum += cr * rbs
                gSum += cg * rbs
                bSum += cb * rbs
                rInSum += cr
                gInSum += cg
                bInSum += cb
            }

            stackPointer = radius

            for (y in 0 until h) {
                val outR = mulTable[rSum.coerceIn(0, mulTable.size - 1)]
                val outG = mulTable[gSum.coerceIn(0, mulTable.size - 1)]
                val outB = mulTable[bSum.coerceIn(0, mulTable.size - 1)]
                pixels[y * w + x] = (0xff shl 24) or (outR shl 16) or (outG shl 8) or outB

                rSum -= rOutSum
                gSum -= gOutSum
                bSum -= bOutSum

                stackStart = stackPointer - radius + div
                val si = stackStart % div
                val outPx = stack[si]
                rOutSum -= (outPx ushr 16) and 0xff
                gOutSum -= (outPx ushr 8) and 0xff
                bOutSum -= outPx and 0xff

                if (x == 0) {
                    vMin[y] = min(y + radius + 1, h - 1) * w
                }
                val idx = x + vMin[y]
                val pr = r[idx]
                val pg = g[idx]
                val pb = b[idx]
                stack[si] = (pr shl 16) or (pg shl 8) or pb

                rInSum += pr
                gInSum += pg
                bInSum += pb

                rSum += rInSum
                gSum += gInSum
                bSum += bInSum

                stackPointer = (stackPointer + 1) % div

                val stk = stack[stackPointer]
                val str = (stk ushr 16) and 0xff
                val stg = (stk ushr 8) and 0xff
                val stb = stk and 0xff

                rOutSum += str
                gOutSum += stg
                bOutSum += stb

                rInSum -= str
                gInSum -= stg
                bInSum -= stb
            }
        }
    }
}
