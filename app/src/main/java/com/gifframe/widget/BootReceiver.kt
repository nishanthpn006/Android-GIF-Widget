package com.gifframe.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-sends the widgets after a reboot or an app update, so they never come back blank. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        WidgetUpdater.submit {
            try { WidgetUpdater.allIds(app).forEach { WidgetUpdater.updateNow(app, it) } } finally { pending.finish() }
        }
    }
}
