package com.gifframe.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

class PhotoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context, ids)

    /** Called when the widget is resized: frames are re-rendered for the new shape. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context, intArrayOf(id))

    override fun onDeleted(context: Context, ids: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        WidgetUpdater.submit {
            try { ids.forEach { WidgetStore.clear(app, it) } } finally { pending.finish() }
        }
    }

    private fun refresh(context: Context, ids: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        WidgetUpdater.submit {
            try { ids.forEach { WidgetUpdater.updateNow(app, it) } } finally { pending.finish() }
        }
    }
}
