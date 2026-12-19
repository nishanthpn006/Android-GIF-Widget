package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * The app's own screen: a large preview of what the widget shows, Replace (opens Photos, like a
 * tap on the widget) and Customize, and how to add the widget. A tap on the widget opens Photos
 * and the launcher owns long-press on widgets, so this screen and the app-icon shortcut are where
 * the settings live.
 */
class MainActivity : Activity() {

    private var selectedId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var loadGeneration = 0

    private lateinit var heroImage: ImageView
    private lateinit var heroBadge: TextView
    private lateinit var heroEmpty: View
    private lateinit var heroActions: View
    private lateinit var tabs: RadioGroup
    private lateinit var addButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App-icon shortcuts. With one widget they act on it directly; with several, this screen opens.
        if (savedInstanceState == null && intent.action in setOf(ACTION_WIDGET_SETTINGS, ACTION_CHANGE_MEDIA)) {
            val ids = WidgetUpdater.allIds(this)
            if (ids.size == 1) {
                if (intent.action == ACTION_CHANGE_MEDIA) changeMedia(ids[0]) else openSettings(ids[0])
                finish()
                return
            }
        }
        setContentView(R.layout.activity_main)
        selectedId = savedInstanceState?.getInt("selected") ?: AppWidgetManager.INVALID_APPWIDGET_ID

        heroImage = findViewById(R.id.hero_image)
        heroBadge = findViewById(R.id.hero_badge)
        heroEmpty = findViewById(R.id.hero_empty)
        heroActions = findViewById(R.id.hero_actions)
        tabs = findViewById(R.id.widget_tabs)
        addButton = findViewById(R.id.add_widget)
        findViewById<View>(R.id.hero).clipToOutline = true

        findViewById<Button>(R.id.replace).setOnClickListener { changeMedia(selectedId) }
        findViewById<Button>(R.id.customize).setOnClickListener { openSettings(selectedId) }

        val mgr = AppWidgetManager.getInstance(this)
        if (!mgr.isRequestPinAppWidgetSupported) {
            addButton.visibility = View.GONE
        } else {
            addButton.setOnClickListener {
                val ok = mgr.requestPinAppWidget(ComponentName(this, PhotoWidgetProvider::class.java), null, null)
                if (!ok) Toast.makeText(this, R.string.pin_failed, Toast.LENGTH_LONG).show()
            }
        }

        row(R.id.row_tap, R.drawable.ic_tap, R.string.how_tap_title, R.string.how_tap_body)
        row(R.id.row_settings, R.drawable.ic_photo_large, R.string.how_settings_title, R.string.how_settings_body)
        row(R.id.row_hold, R.drawable.ic_hold, R.string.how_hold_title, R.string.how_hold_body)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("selected", selectedId)
    }

    override fun onResume() {
        super.onResume()
        // Widgets can be added, removed or changed (tap → Photos) while we're in the background.
        val ids = WidgetUpdater.allIds(this).toList()
        if (selectedId !in ids) selectedId = ids.firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        buildTabs(ids)
        addButton.setText(if (ids.isEmpty()) R.string.add_widget else R.string.add_another)
        addButton.setBackgroundResource(if (ids.isEmpty()) R.drawable.button_primary else R.drawable.button_secondary)
        addButton.setTextColor(getColor(if (ids.isEmpty()) R.color.on_primary else R.color.text))
        showSelected()
    }

    override fun onStop() {
        super.onStop()
        MediaPreview.stop(heroImage.drawable)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::heroImage.isInitialized) MediaPreview.stop(heroImage.drawable)
    }

    private fun buildTabs(ids: List<Int>) {
        tabs.setOnCheckedChangeListener(null)
        tabs.removeAllViews()
        tabs.visibility = if (ids.size > 1) View.VISIBLE else View.GONE
        if (ids.size <= 1) return
        ids.forEachIndexed { i, id ->
            val b = RadioButton(this, null, 0, R.style.Segment)
            b.id = View.generateViewId()
            b.tag = id
            b.text = getString(R.string.widget_tab, i + 1)
            tabs.addView(b, RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            if (id == selectedId) b.isChecked = true
        }
        tabs.setOnCheckedChangeListener { group, checkedId ->
            selectedId = group.findViewById<View>(checkedId)?.tag as? Int ?: return@setOnCheckedChangeListener
            group.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            showSelected()
        }
    }

    private fun showSelected() {
        val id = selectedId
        val gen = ++loadGeneration
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            showHero(null, null, R.string.empty_no_widget_title, R.string.empty_no_widget_body)
            heroActions.visibility = View.GONE
            return
        }
        heroActions.visibility = View.VISIBLE
        val has = WidgetStore.hasSource(this, id)
        findViewById<Button>(R.id.replace).setText(if (has) R.string.replace else R.string.choose_short)
        if (!has) {
            showHero(null, null, R.string.empty_no_media_title, R.string.empty_no_media_body)
            return
        }
        val file = WidgetStore.sourceFile(this, id)
        val fill = WidgetStore.settings(this, id).fill
        thread {
            val d = MediaPreview.decode(file)
            val kind = MediaPreview.kind(file, d)
            runOnUiThread {
                if (isDestroyed || gen != loadGeneration) return@runOnUiThread
                heroImage.scaleType = if (fill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                showHero(d, kind, R.string.empty_no_media_title, R.string.empty_no_media_body)
            }
        }
    }

    private fun showHero(d: Drawable?, kind: MediaPreview.Kind?, emptyTitle: Int, emptyBody: Int) {
        val changed = heroImage.drawable !== d
        MediaPreview.stop(heroImage.drawable)
        heroImage.setImageDrawable(d)
        MediaPreview.play(d)
        val has = d != null
        if (has && changed) {
            heroImage.alpha = 0f
            heroImage.animate().alpha(1f).setDuration(220).start()
        }
        heroImage.visibility = if (has) View.VISIBLE else View.GONE
        heroEmpty.visibility = if (has) View.GONE else View.VISIBLE
        heroBadge.visibility = if (has && kind != null) View.VISIBLE else View.GONE
        kind?.let { heroBadge.setText(MediaPreview.badge(it)) }
        findViewById<TextView>(R.id.hero_empty_title).setText(emptyTitle)
        findViewById<TextView>(R.id.hero_empty_body).setText(emptyBody)
    }

    private fun row(rowId: Int, icon: Int, title: Int, body: Int) {
        val row = findViewById<View>(rowId)
        row.findViewById<ImageView>(R.id.row_icon).setImageResource(icon)
        row.findViewById<TextView>(R.id.row_title).setText(title)
        row.findViewById<TextView>(R.id.row_body).setText(body)
    }

    /** Media picker (Photos in pick mode); the choice replaces the widget's photo or GIF. */
    private fun changeMedia(id: Int) {
        startActivity(Intent(this, QuickPickActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    private fun openSettings(id: Int) {
        startActivity(Intent(this, ConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    companion object {
        const val ACTION_WIDGET_SETTINGS = "com.gifframe.widget.WIDGET_SETTINGS"
        const val ACTION_CHANGE_MEDIA = "com.gifframe.widget.CHANGE_MEDIA"
    }
}
