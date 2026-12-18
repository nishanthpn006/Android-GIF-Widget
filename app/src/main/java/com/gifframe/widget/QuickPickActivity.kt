package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.view.View
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Opened by a tap on the widget: goes straight to the photo picker and puts the chosen photo
 * or GIF on the widget, keeping its fill/fit and corner settings. Shows nothing of its own
 * except a spinner while the frames are prepared.
 */
class QuickPickActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContentView(R.layout.activity_quick_pick)
        // After a process restart the picker result still arrives: don't open a second picker.
        if (savedInstanceState == null) launchPicker()
    }

    private fun launchPicker() {
        // The system photo picker hands back the original file (GIFs stay animated) with a read
        // grant. It exists on Android 13, and on Android 11–12 through Google Play system updates.
        // Elsewhere, the documents picker, which shows recent images and lists Gallery/Photos.
        val intents = buildList {
            if (photoPickerAvailable()) add(Intent(ACTION_PICK_IMAGES).setType("image/*"))
            add(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE))
        }
        for (i in intents) {
            try {
                startActivityForResult(i, REQUEST_PICK)
                return
            } catch (e: ActivityNotFoundException) {
                // try the next picker
            }
        }
        Toast.makeText(this, R.string.no_picker, Toast.LENGTH_LONG).show()
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK || uri == null) { finish(); return }
        findViewById<View>(R.id.progress).visibility = View.VISIBLE
        val app = applicationContext
        val id = widgetId
        thread {
            val file = importPicked(uri)
            if (file == null) {
                runOnUiThread {
                    Toast.makeText(app, R.string.pick_failed, Toast.LENGTH_LONG).show()
                    finish()
                }
                return@thread
            }
            WidgetUpdater.submit {
                WidgetStore.commitSource(app, id, file)
                val error = WidgetUpdater.updateNow(app, id)
                runOnUiThread {
                    if (error != null) Toast.makeText(app, R.string.render_failed, Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }
    }

    /** Copies the original bytes into app storage and checks they decode. Null if not an image. */
    private fun importPicked(uri: Uri): File? {
        val file = File(cacheDir, "pending_${widgetId}_${System.nanoTime()}")
        return try {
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
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / 64))
            }
            file
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    private fun photoPickerAvailable(): Boolean = when {
        Build.VERSION.SDK_INT >= 33 -> true
        Build.VERSION.SDK_INT >= 30 -> SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2
        else -> false
    }

    companion object {
        private const val REQUEST_PICK = 8
        private const val MAX_BYTES = 60L * 1024 * 1024
        private const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
    }
}
