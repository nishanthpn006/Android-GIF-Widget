package com.gifframe.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** The phone's Photos/Gallery app, opened normally (browse only) by a tap on the widget. */
object PhotosApp {

    /**
     * The Photos/Gallery app's own launch intent: OnePlus Gallery (the "Photos" app on a
     * OnePlus 7T) or another known gallery first, else whichever app is the system's gallery.
     * Null if the phone has no gallery app at all.
     */
    fun launchIntent(c: Context): Intent? {
        val pm = c.packageManager
        for (pkg in QuickPickActivity.PREFERRED_GALLERIES) {
            pm.getLaunchIntentForPackage(pkg)?.let { return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        if (pm.queryIntentActivities(probe, 0).isEmpty()) return null
        return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Widget tap target. Launches the gallery directly, without passing through this app. */
    fun pendingIntent(c: Context, widgetId: Int): PendingIntent {
        val i = launchIntent(c) ?: Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(c, REQUEST_BASE + widgetId, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private const val REQUEST_BASE = 100_000
}
