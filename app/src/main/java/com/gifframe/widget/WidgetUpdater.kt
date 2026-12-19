package com.gifframe.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Renders frames when needed and pushes the widget's RemoteViews. All work runs on one thread. */
object WidgetUpdater {

    private const val TAG = "GifFrame"
    private val executor = Executors.newSingleThreadExecutor()

    fun submit(task: () -> Unit) = executor.execute {
        try { task() } catch (t: Throwable) { Log.e(TAG, "Widget task failed", t) }
    }

    fun allIds(c: Context): IntArray =
        AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, PhotoWidgetProvider::class.java))

    /** The widget's size in pixels as the launcher reports it (portrait: min width × max height). */
    fun widgetSizePx(c: Context, id: Int): Pair<Int, Int> {
        val o = AppWidgetManager.getInstance(c).getAppWidgetOptions(id)
        val portrait = c.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        var wDp = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        var hDp = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        if (wDp <= 0 || hDp <= 0) { wDp = 170; hDp = 170 }
        val d = c.resources.displayMetrics.density
        return (wDp * d).roundToInt() to (hDp * d).roundToInt()
    }

    /**
     * Brings widget [id] up to date. Re-renders only when the image, size, fit mode or corner
     * radius changed, or the frames are missing. Returns an error message, or null on success.
     * Must run on the executor.
     */
    fun updateNow(c: Context, id: Int, forceRender: Boolean = false): String? {
        val mgr = AppWidgetManager.getInstance(c)
        if (!WidgetStore.hasSource(c, id)) {
            WidgetStore.clearRendered(c, id)
            mgr.updateAppWidget(id, emptyViews(c, id, c.getString(R.string.widget_empty)))
            return null
        }
        val (w, h) = widgetSizePx(c, id)
        val s = WidgetStore.settings(c, id)
        val signature = "${WidgetStore.sourceVersion(c, id)}|${w}x$h|${s.fill}|${s.radiusDp}"
        var r = WidgetStore.rendered(c, id)
        if (forceRender || r == null || r.signature != signature || !framesExist(c, id, r)) {
            try {
                r = FrameRenderer.render(
                    WidgetStore.sourceFile(c, id),
                    { token -> WidgetStore.framesDir(c, id, token) },
                    w, h, s, c.resources.displayMetrics.density, signature,
                )
                WidgetStore.saveRendered(c, id, r)
            } catch (t: Throwable) {
                Log.e(TAG, "Render failed for widget $id", t)
                if (r == null || !framesExist(c, id, r)) {
                    mgr.updateAppWidget(id, emptyViews(c, id, c.getString(R.string.widget_error)))
                }
                return t.message ?: t.javaClass.simpleName
            }
        }
        mgr.updateAppWidget(id, frameViews(c, id, r))
        return null
    }

    private fun framesExist(c: Context, id: Int, r: WidgetStore.Rendered): Boolean {
        val dir = WidgetStore.framesDir(c, id, r.token)
        return r.frames.toSet().all { File(dir, "$it.png").isFile }
    }

    private fun frameViews(c: Context, id: Int, r: WidgetStore.Rendered): RemoteViews {
        val rv = RemoteViews(c.packageName, R.layout.widget_photo)
        rv.removeAllViews(R.id.flipper)
        for (frame in r.frames) {
            val child = RemoteViews(c.packageName, R.layout.widget_frame)
            child.setImageViewUri(R.id.frame, frameUri(c, id, r.token, frame))
            rv.addView(R.id.flipper, child)
        }
        rv.setInt(R.id.flipper, "setFlipInterval", r.intervalMs)
        rv.setViewVisibility(R.id.flipper, View.VISIBLE)
        rv.setViewVisibility(R.id.empty, View.GONE)
        // A tap only opens the Photos app. Changing the image is a separate action (see PhotosApp).
        rv.setOnClickPendingIntent(R.id.root, PhotosApp.pendingIntent(c, id))
        return rv
    }

    private fun emptyViews(c: Context, id: Int, text: String): RemoteViews {
        val rv = RemoteViews(c.packageName, R.layout.widget_photo)
        rv.removeAllViews(R.id.flipper)
        rv.setViewVisibility(R.id.flipper, View.GONE)
        rv.setViewVisibility(R.id.empty, View.VISIBLE)
        rv.setTextViewText(R.id.empty_text, text)
        // Nothing to show yet (or the image failed): a tap adds a photo or GIF.
        rv.setOnClickPendingIntent(R.id.root, pickIntent(c, id))
        return rv
    }

    fun frameUri(c: Context, id: Int, token: String, frame: Int): Uri = Uri.Builder()
        .scheme("content")
        .authority("${c.packageName}.frames")
        .path("$id/$token/$frame.png")
        .build()

    private fun pickIntent(c: Context, id: Int): PendingIntent {
        val i = Intent(c, QuickPickActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .setData(Uri.parse("gifframe://widget/$id"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
