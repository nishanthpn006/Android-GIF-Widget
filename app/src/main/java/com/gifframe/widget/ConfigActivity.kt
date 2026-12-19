package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Opens when the widget is placed and whenever it is tapped: choose, replace or remove the
 * image, fill or fit, and corner roundness. Changes apply on Save.
 */
class ConfigActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pendingSource: File? = null
    private var removeImage = false
    private var fill = true
    private var radiusDp = WidgetStore.DEFAULT_RADIUS_DP
    private var saving = false

    private lateinit var previewBox: FrameLayout
    private lateinit var preview: ImageView
    private lateinit var previewEmpty: View
    private lateinit var previewBadge: TextView
    private lateinit var chooseButton: Button
    private lateinit var removeButton: Button
    private lateinit var saveButton: Button
    private lateinit var progress: ProgressBar
    private lateinit var radiusValue: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContentView(R.layout.activity_config)

        previewBox = findViewById(R.id.preview_box)
        preview = findViewById(R.id.preview)
        previewEmpty = findViewById(R.id.preview_empty)
        previewBadge = findViewById(R.id.preview_badge)
        chooseButton = findViewById(R.id.choose)
        removeButton = findViewById(R.id.remove)
        saveButton = findViewById(R.id.save)
        progress = findViewById(R.id.progress)
        radiusValue = findViewById(R.id.radius_value)

        val s = WidgetStore.settings(this, widgetId)
        fill = savedInstanceState?.getBoolean("fill") ?: s.fill
        radiusDp = savedInstanceState?.getInt("radius") ?: s.radiusDp
        removeImage = savedInstanceState?.getBoolean("remove") ?: false
        pendingSource = savedInstanceState?.getString("pending")?.let(::File)?.takeIf { it.isFile }

        chooseButton.setOnClickListener { pick() }
        removeButton.setOnClickListener {
            discardPending()
            removeImage = true
            showPreview(null, null)
        }
        saveButton.setOnClickListener { save() }

        val mode = findViewById<RadioGroup>(R.id.mode)
        mode.check(if (fill) R.id.mode_fill else R.id.mode_fit)
        mode.setOnCheckedChangeListener { group, checked ->
            fill = checked == R.id.mode_fill
            group.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            layoutPreview()
        }

        val radius = findViewById<SeekBar>(R.id.radius)
        radius.max = WidgetStore.MAX_RADIUS_DP
        radius.progress = radiusDp
        radiusValue.text = getString(R.string.radius_value, radiusDp)
        radius.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                radiusDp = value
                radiusValue.text = getString(R.string.radius_value, value)
                layoutPreview()
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })

        previewBox.post { sizePreviewBox(); loadPreview(currentSource()) }

        // Opened by the launcher (placing the widget, or its long-press "reconfigure"/edit option):
        // go straight to the media picker to choose or change the photo or GIF.
        val fromLauncher = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        if (fromLauncher && savedInstanceState == null) pick()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("fill", fill)
        out.putInt("radius", radiusDp)
        out.putBoolean("remove", removeImage)
        pendingSource?.let { out.putString("pending", it.path) }
    }

    override fun onDestroy() {
        super.onDestroy()
        MediaPreview.stop(preview.drawable)
        if (isFinishing && !saving) discardPending()
    }

    private fun currentSource(): File? = when {
        removeImage -> null
        pendingSource != null -> pendingSource
        WidgetStore.hasSource(this, widgetId) -> WidgetStore.sourceFile(this, widgetId)
        else -> null
    }

    // ---- Picking -------------------------------------------------------------------------

    private fun pick() {
        // GET_CONTENT lists the Gallery, Google Photos and Files. It hands back the original
        // file, so a GIF arrives as a GIF.
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/gif", "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"))
        try {
            startActivityForResult(Intent.createChooser(intent, getString(R.string.choose)), REQUEST_PICK)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_picker, Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        setBusy(true)
        thread {
            // Copy the original bytes into app storage: survives reboots and gallery changes.
            val file = File(cacheDir, "pending_${widgetId}_${System.nanoTime()}")
            val ok = try {
                contentResolver.openInputStream(uri)!!.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) throw IllegalArgumentException("too large")
                            out.write(buf, 0, n)
                        }
                    }
                }
                MediaPreview.decode(file, 256) != null
            } catch (e: Exception) {
                false
            }
            runOnUiThread {
                setBusy(false)
                if (!ok) {
                    file.delete()
                    Toast.makeText(this, R.string.pick_failed, Toast.LENGTH_LONG).show()
                } else {
                    discardPending()
                    pendingSource = file
                    removeImage = false
                    loadPreview(file)
                }
            }
        }
    }

    private fun discardPending() {
        pendingSource?.delete()
        pendingSource = null
    }

    // ---- Preview -------------------------------------------------------------------------

    private fun loadPreview(file: File?) {
        if (file == null) { showPreview(null, null); return }
        thread {
            val d = MediaPreview.decode(file)
            val kind = MediaPreview.kind(file, d)
            runOnUiThread { if (!isDestroyed) showPreview(d, kind) }
        }
    }

    private fun showPreview(d: Drawable?, kind: MediaPreview.Kind?) {
        MediaPreview.stop(preview.drawable)
        preview.setImageDrawable(d)
        MediaPreview.play(d)
        val has = d != null
        if (has) {
            preview.alpha = 0f
            preview.animate().alpha(1f).setDuration(180).start()
        }
        preview.visibility = if (has) View.VISIBLE else View.GONE
        previewEmpty.visibility = if (has) View.GONE else View.VISIBLE
        previewBadge.visibility = if (has && kind != null) View.VISIBLE else View.GONE
        kind?.let { previewBadge.setText(MediaPreview.badge(it)) }
        chooseButton.setText(if (has) R.string.choose_replace else R.string.choose)
        removeButton.isEnabled = has
        removeButton.alpha = if (has) 1f else 0.4f
        layoutPreview()
    }

    /** Gives the preview the widget's own shape, so it shows what the Home screen will. */
    private fun sizePreviewBox() {
        val (wPx, hPx) = WidgetUpdater.widgetSizePx(this, widgetId)
        val maxW = previewBox.width.takeIf { it > 0 } ?: return
        val maxH = (resources.displayMetrics.density * 360).roundToInt()
        var bw = maxW
        var bh = (bw.toFloat() * hPx / wPx).roundToInt()
        if (bh > maxH) { bh = maxH; bw = (bh.toFloat() * wPx / hPx).roundToInt() }
        previewBox.layoutParams = previewBox.layoutParams.apply { width = bw; height = bh }
        previewBox.requestLayout()
        previewBox.post { layoutPreview() }
    }

    private fun layoutPreview() {
        val bw = previewBox.layoutParams.width
        val bh = previewBox.layoutParams.height
        if (bw <= 0 || bh <= 0) return
        val (wPx, _) = WidgetUpdater.widgetSizePx(this, widgetId)
        val radiusPx = radiusDp * resources.displayMetrics.density * bw / wPx

        previewBox.background = GradientDrawable().apply {
            cornerRadius = radiusPx
            setColor(getColor(R.color.fill))
        }

        val d = preview.drawable
        val lp = preview.layoutParams as FrameLayout.LayoutParams
        if (d == null || fill || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) {
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            preview.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            val s = min(bw.toFloat() / d.intrinsicWidth, bh.toFloat() / d.intrinsicHeight)
            lp.width = (d.intrinsicWidth * s).roundToInt()
            lp.height = (d.intrinsicHeight * s).roundToInt()
            preview.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        lp.gravity = Gravity.CENTER
        preview.layoutParams = lp
        preview.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, min(radiusPx, min(view.width, view.height) / 2f))
        }
        preview.clipToOutline = true
        preview.invalidateOutline()
    }

    // ---- Saving --------------------------------------------------------------------------

    private fun save() {
        if (saving) return
        saving = true
        saveButton.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
        setBusy(true)
        val app = applicationContext
        val id = widgetId
        val picked = pendingSource
        val remove = removeImage
        val settings = WidgetStore.Settings(fill, radiusDp)
        WidgetUpdater.submit {
            if (remove) WidgetStore.deleteSource(app, id)
            else if (picked != null) WidgetStore.commitSource(app, id, picked)
            WidgetStore.saveSettings(app, id, settings)
            val error = WidgetUpdater.updateNow(app, id)
            runOnUiThread {
                if (error != null) Toast.makeText(app, R.string.render_failed, Toast.LENGTH_LONG).show()
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                finish()
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        saveButton.isEnabled = !busy
        chooseButton.isEnabled = !busy
    }

    companion object {
        private const val REQUEST_PICK = 7
        private const val MAX_BYTES = 60L * 1024 * 1024
    }
}
