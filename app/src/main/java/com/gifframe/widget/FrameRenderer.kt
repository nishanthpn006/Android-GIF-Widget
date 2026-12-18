package com.gifframe.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.GifHeaderParser
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Turns the user's image into the PNG frames the launcher shows.
 *
 * Each frame is already cropped (fill) or fitted (fit) to the widget's shape, with the
 * rounded corners baked into its transparent pixels. That way the result looks identical
 * on Android 10, 11 and 12, where RemoteViews cannot clip views to a rounded outline.
 */
object FrameRenderer {

    /** Most ViewFlipper children a widget gets. Long GIFs are sampled on an even time step. */
    const val MAX_CHILDREN = 100

    /** Fastest frame step; browsers treat shorter GIF delays the same way. */
    private const val MIN_STEP_MS = 20

    /**
     * Pixels shared by all frames of an animation. The launcher holds every frame decoded
     * in its own memory, so this keeps it near 28 MB whatever the GIF is.
     */
    private const val ANIMATION_PIXEL_BUDGET = 7_000_000

    /** A still image gets up to this many pixels. */
    private const val STATIC_PIXEL_BUDGET = 2_400_000

    private const val MAX_FILE_BYTES = 60L * 1024 * 1024

    class Geometry(val outW: Int, val outH: Int, val displayW: Float)

    fun isGif(file: File): Boolean = file.inputStream().use { s ->
        val head = ByteArray(6)
        s.read(head) == 6 && String(head, Charsets.US_ASCII).let { it == "GIF87a" || it == "GIF89a" }
    }

    fun render(
        file: File,
        outDirParent: (String) -> File,
        widthPx: Int,
        heightPx: Int,
        settings: WidgetStore.Settings,
        density: Float,
        signature: String,
    ): WidgetStore.Rendered {
        require(file.length() in 1..MAX_FILE_BYTES) { "File is empty or too large" }
        val token = UUID.randomUUID().toString().replace("-", "")
        val dir = outDirParent(token)
        dir.mkdirs()
        try {
            val radiusPx = settings.radiusDp * density
            if (isGif(file)) {
                val r = renderGif(file, dir, widthPx, heightPx, settings.fill, radiusPx)
                if (r != null) return WidgetStore.Rendered(token, r.first, r.second, signature)
            }
            renderStatic(file, dir, widthPx, heightPx, settings.fill, radiusPx)
            return WidgetStore.Rendered(token, listOf(0), 1000, signature)
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw t
        }
    }

    /** Returns the child → frame list and the flip interval, or null if the GIF has one frame. */
    private fun renderGif(
        file: File, dir: File, wPx: Int, hPx: Int, fill: Boolean, radiusPx: Float,
    ): Pair<List<Int>, Int>? {
        val bytes = file.readBytes()
        val header = GifHeaderParser().setData(bytes).parseHeader()
        if (header.status != GifDecoder.STATUS_OK || header.numFrames < 1 || header.width <= 0) {
            throw IllegalArgumentException("Unreadable GIF (status ${header.status})")
        }
        if (header.numFrames == 1) return null

        // 1. Timeline: when each frame starts, and which frame each flipper child shows.
        val probe = StandardGifDecoder(SimpleBitmapProvider())
        probe.setData(header, bytes)
        val n = probe.frameCount
        val delays = IntArray(n) { max(MIN_STEP_MS, probe.getDelay(it)) }
        probe.clear()
        val starts = IntArray(n)
        var total = 0
        for (i in 0 until n) { starts[i] = total; total += delays[i] }

        // Step = the shortest delay, so evenly timed GIFs play exactly; variable delays become
        // repeats of a frame. Very long GIFs get a coarser step to stay within MAX_CHILDREN.
        val step = max(delays.min(), ceil(total.toDouble() / MAX_CHILDREN).toInt())
        val count = (total.toDouble() / step).roundToInt().coerceIn(1, MAX_CHILDREN)
        val children = ArrayList<Int>(count)
        var f = 0
        for (k in 0 until count) {
            val t = k.toLong() * step
            while (f + 1 < n && starts[f + 1] <= t) f++
            children.add(f)
        }
        val needed = children.toHashSet()

        // 2. Size: every child is a separate bitmap in the launcher, so share the budget.
        val geo = geometry(header.width, header.height, wPx, hPx, fill, ANIMATION_PIXEL_BUDGET / count)
        var sample = 1
        while (header.width / (sample * 2) >= geo.outW && header.height / (sample * 2) >= geo.outH) sample *= 2

        // 3. Decode every frame in order (disposal depends on the previous frame), keep the used ones.
        val decoder = StandardGifDecoder(SimpleBitmapProvider())
        decoder.setDefaultBitmapConfig(Bitmap.Config.ARGB_8888)
        decoder.setData(header, java.nio.ByteBuffer.wrap(bytes), sample)
        try {
            for (i in 0 until n) {
                decoder.advance()
                val frame = decoder.nextFrame ?: throw IllegalStateException("GIF frame $i failed")
                if (i in needed) {
                    val out = compose(frame, geo, fill, radiusPx)
                    writePng(out, File(dir, "$i.png"))
                    out.recycle()
                }
                frame.recycle()
            }
        } finally {
            decoder.clear()
        }
        return children to step
    }

    private fun renderStatic(file: File, dir: File, wPx: Int, hPx: Int, fill: Boolean, radiusPx: Float) {
        // ImageDecoder handles JPEG, PNG, WebP, HEIF and EXIF rotation.
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val sw = info.size.width.toFloat()
            val sh = info.size.height.toFloat()
            // Decode no larger than needed to cover the widget (keeps big camera photos cheap).
            val cover = max(wPx / sw, hPx / sh)
            if (cover < 1f) {
                decoder.setTargetSize(max(1, (sw * cover).roundToInt()), max(1, (sh * cover).roundToInt()))
            }
        }
        val geo = geometry(bmp.width, bmp.height, wPx, hPx, fill, STATIC_PIXEL_BUDGET)
        val out = compose(bmp, geo, fill, radiusPx)
        writePng(out, File(dir, "0.png"))
        out.recycle()
        bmp.recycle()
    }

    /** Output size: fill = the widget's shape; fit = the image's own shape inside the widget. */
    fun geometry(sw: Int, sh: Int, wPx: Int, hPx: Int, fill: Boolean, maxPixels: Int): Geometry {
        val dispW: Float
        val dispH: Float
        if (fill) {
            dispW = wPx.toFloat(); dispH = hPx.toFloat()
        } else {
            val s = min(wPx.toFloat() / sw, hPx.toFloat() / sh)
            dispW = sw * s; dispH = sh * s
        }
        val k = min(1f, sqrt(maxPixels / (dispW * dispH)))
        return Geometry(max(1, (dispW * k).roundToInt()), max(1, (dispH * k).roundToInt()), dispW)
    }

    fun compose(src: Bitmap, geo: Geometry, fill: Boolean, radiusPx: Float): Bitmap {
        val out = Bitmap.createBitmap(geo.outW, geo.outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = min(radiusPx * geo.outW / geo.displayW, min(geo.outW, geo.outH) / 2f)
        val dst = RectF(0f, 0f, geo.outW.toFloat(), geo.outH.toFloat())
        canvas.drawRoundRect(dst, r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        paint.isFilterBitmap = true
        val srcRect = if (fill) centerCrop(src.width, src.height, geo.outW, geo.outH)
        else Rect(0, 0, src.width, src.height)
        canvas.drawBitmap(src, srcRect, dst, paint)
        return out
    }

    private fun centerCrop(sw: Int, sh: Int, ow: Int, oh: Int): Rect {
        val target = ow.toFloat() / oh
        return if (sw.toFloat() / sh > target) {
            val w = (sh * target).roundToInt().coerceIn(1, sw)
            val x = (sw - w) / 2
            Rect(x, 0, x + w, sh)
        } else {
            val h = (sw / target).roundToInt().coerceIn(1, sh)
            val y = (sh - h) / 2
            Rect(0, y, sw, y + h)
        }
    }

    private fun writePng(bmp: Bitmap, file: File) {
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class SimpleBitmapProvider : GifDecoder.BitmapProvider {
        override fun obtain(width: Int, height: Int, config: Bitmap.Config): Bitmap =
            Bitmap.createBitmap(width, height, config)
        override fun release(bitmap: Bitmap) = bitmap.recycle()
        override fun obtainByteArray(size: Int) = ByteArray(size)
        override fun release(bytes: ByteArray) {}
        override fun obtainIntArray(size: Int) = IntArray(size)
        override fun release(array: IntArray) {}
    }
}
