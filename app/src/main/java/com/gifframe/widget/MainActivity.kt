package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast

/** The app's own screen: how to add the widget, and a button that asks the launcher to add it. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
