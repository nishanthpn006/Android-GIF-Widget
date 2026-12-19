package com.gifframe.widget

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** In-app previews of a widget's original file (not the widget's frames). */
object MediaPreview {

    enum class Kind { GIF, ANIMATED, PHOTO }

    /** Decodes [file] with its longest side at most [maxPx]. GIFs and animated WebPs stay animated. */
    fun decode(file: File, maxPx: Int = 1080): Drawable? = try {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            if (longest > maxPx) {
                val k = maxPx.toFloat() / longest
                decoder.setTargetSize(max(1, (info.size.width * k).roundToInt()), max(1, (info.size.height * k).roundToInt()))
            }
        }
    } catch (e: Exception) {
        null
    }

    fun kind(file: File, d: Drawable?): Kind = when {
        d !is AnimatedImageDrawable -> Kind.PHOTO
        isGif(file) -> Kind.GIF
        else -> Kind.ANIMATED
    }

    fun badge(kind: Kind) = when (kind) {
        Kind.GIF -> R.string.badge_gif
        Kind.ANIMATED -> R.string.badge_animated
        Kind.PHOTO -> R.string.badge_photo
    }

    /** Plays an animated preview forever; no-op for stills. */
    fun play(d: Drawable?) {
        if (d is AnimatedImageDrawable) {
            d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            d.start()
        }
    }

    fun stop(d: Drawable?) = (d as? AnimatedImageDrawable)?.stop()

    private fun isGif(file: File): Boolean = try {
        file.inputStream().use { s -> ByteArray(4).also { s.read(it) }.decodeToString() == "GIF8" }
    } catch (e: Exception) {
        false
    }
}
