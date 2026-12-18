package com.gifframe.widget

import android.content.Context
import java.io.File

/** Per-widget settings, the user's original file, and the frames rendered from it. */
object WidgetStore {

    const val DEFAULT_RADIUS_DP = 22
    const val MAX_RADIUS_DP = 48

    data class Settings(val fill: Boolean, val radiusDp: Int)

    /** The frames currently on the widget: [frames] lists, per ViewFlipper child, which PNG it shows. */
    data class Rendered(
        val token: String,
        val frames: List<Int>,
        val intervalMs: Int,
        val signature: String,
    )

    private fun prefs(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun settings(c: Context, id: Int) = Settings(
        fill = prefs(c).getBoolean("fill_$id", true),
        radiusDp = prefs(c).getInt("radius_$id", DEFAULT_RADIUS_DP),
    )

    fun saveSettings(c: Context, id: Int, s: Settings) {
        prefs(c).edit().putBoolean("fill_$id", s.fill).putInt("radius_$id", s.radiusDp).commit()
    }

    fun sourceFile(c: Context, id: Int) = File(c.filesDir, "sources/$id/source")

    fun hasSource(c: Context, id: Int) = sourceFile(c, id).let { it.isFile && it.length() > 0 }

    fun sourceVersion(c: Context, id: Int) = prefs(c).getLong("srcver_$id", 0)

    /** Moves a freshly picked file in as this widget's image. */
    fun commitSource(c: Context, id: Int, picked: File) {
        val dest = sourceFile(c, id)
        dest.parentFile?.mkdirs()
        dest.delete()
        if (!picked.renameTo(dest)) {
            picked.copyTo(dest, overwrite = true)
            picked.delete()
        }
        prefs(c).edit().putLong("srcver_$id", System.currentTimeMillis()).commit()
    }

    fun deleteSource(c: Context, id: Int) {
        File(c.filesDir, "sources/$id").deleteRecursively()
        prefs(c).edit().putLong("srcver_$id", System.currentTimeMillis()).commit()
    }

    fun framesRoot(c: Context) = File(c.filesDir, "frames")

    fun framesDir(c: Context, id: Int, token: String) = File(framesRoot(c), "$id/$token")

    fun rendered(c: Context, id: Int): Rendered? {
        val p = prefs(c)
        val token = p.getString("token_$id", null) ?: return null
        val frames = p.getString("frames_$id", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        if (frames.isNullOrEmpty()) return null
        return Rendered(token, frames, p.getInt("interval_$id", 100), p.getString("sig_$id", "") ?: "")
    }

    fun saveRendered(c: Context, id: Int, r: Rendered) {
        prefs(c).edit()
            .putString("token_$id", r.token)
            .putString("frames_$id", r.frames.joinToString(","))
            .putInt("interval_$id", r.intervalMs)
            .putString("sig_$id", r.signature)
            .commit()
        // Old renders are no longer referenced by the widget.
        File(framesRoot(c), "$id").listFiles()?.forEach { if (it.name != r.token) it.deleteRecursively() }
    }

    fun clearRendered(c: Context, id: Int) {
        prefs(c).edit().remove("token_$id").remove("frames_$id").remove("interval_$id").remove("sig_$id").commit()
        File(framesRoot(c), "$id").deleteRecursively()
    }

    /** Called when the widget is removed from the Home screen. */
    fun clear(c: Context, id: Int) {
        clearRendered(c, id)
        File(c.filesDir, "sources/$id").deleteRecursively()
        prefs(c).edit().remove("fill_$id").remove("radius_$id").remove("srcver_$id").commit()
    }
}
