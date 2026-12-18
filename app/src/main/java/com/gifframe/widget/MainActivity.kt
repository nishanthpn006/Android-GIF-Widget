package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

/**
 * The app's own screen: how to add the widget, a button that asks the launcher to add it, and
 * a "Customize widget" button for each placed widget. A tap on the widget opens the picker,
 * and the launcher owns long-press on widgets, so this is where the settings live.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App-icon shortcut "Widget settings": with one widget, open its settings directly.
        if (savedInstanceState == null && intent.action == ACTION_WIDGET_SETTINGS) {
            val ids = WidgetUpdater.allIds(this)
            if (ids.size == 1) {
                openSettings(ids[0])
                finish()
                return
            }
        }
        setContentView(R.layout.activity_main)
        val mgr = AppWidgetManager.getInstance(this)
        val add = findViewById<Button>(R.id.add_widget)
        if (!mgr.isRequestPinAppWidgetSupported) {
            add.visibility = View.GONE
        } else {
            add.setOnClickListener {
                val ok = mgr.requestPinAppWidget(ComponentName(this, PhotoWidgetProvider::class.java), null, null)
                if (!ok) Toast.makeText(this, R.string.pin_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Widgets can be added or removed while we're in the background.
        val list = findViewById<LinearLayout>(R.id.widget_list)
        list.removeAllViews()
        val ids = WidgetUpdater.allIds(this)
        ids.forEachIndexed { i, id ->
            val b = Button(this, null, 0, R.style.SecondaryButton)
            b.text = if (ids.size == 1) getString(R.string.customize_widget) else getString(R.string.customize_widget_n, i + 1)
            b.setOnClickListener { openSettings(id) }
            list.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = if (i == 0) 0 else (10 * resources.displayMetrics.density).toInt() })
        }
    }

    private fun openSettings(id: Int) {
        startActivity(Intent(this, ConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    companion object {
        const val ACTION_WIDGET_SETTINGS = "com.gifframe.widget.WIDGET_SETTINGS"
    }
}
