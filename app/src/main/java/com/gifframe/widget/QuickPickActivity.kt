package com.gifframe.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * "Change photo or GIF": opens the phone's Photos/Gallery app in pick mode and puts the chosen
 * photo or GIF on the widget, keeping its fill/fit and corner settings. Started by the app-icon
 * shortcut, the app's Replace button, and a tap on an empty widget (a tap on a widget with an
 * image only opens Photos). Shows nothing of its own except a spinner while frames are prepared.
 */
class QuickPickActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    /** A picked file we couldn't read yet: waiting for the photo permission. */
    private var awaitingPermission: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContentView(R.layout.activity_quick_pick)
        awaitingPermission = savedInstanceState?.getParcelable("awaiting")
        // After a process restart the picker result still arrives: don't open a second picker.
        if (savedInstanceState == null) launchPicker()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        awaitingPermission?.let { out.putParcelable("awaiting", it) }
    }

    private fun launchPicker() {
        // First choice: the phone's own Photos/Gallery app (OnePlus Gallery on a OnePlus 7T), in
        // its pick mode. It reads the original file through MediaStore, so a GIF stays a GIF.
        // If no gallery app answers ACTION_PICK, the system photo picker (Android 13, or 11–12
        // through Google Play system updates), then the documents picker.
        val intents = buildList {
            galleryPickIntent()?.let(::add)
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

    /**
     * ACTION_PICK aimed at one gallery app: the user's default if they set one, else a known
     * Photos/Gallery app, else the only one installed. With several and no default, Android asks
     * once ("Always" / "Just once"). Null when no gallery app answers ACTION_PICK.
     */
    private fun galleryPickIntent(): Intent? {
        val pick = Intent(Intent.ACTION_PICK).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
        val handlers = packageManager.queryIntentActivities(pick, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }
            .filter { it.exported && it.packageName !in NOT_GALLERIES }
        if (handlers.isEmpty()) return null
        val default = packageManager.resolveActivity(pick, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        val chosen: ActivityInfo = handlers.firstOrNull { it.packageName == default?.packageName && it.name == default.name }
            ?: PREFERRED_GALLERIES.firstNotNullOfOrNull { pkg -> handlers.firstOrNull { it.packageName == pkg } }
            ?: handlers.singleOrNull()
            ?: return pick
        return pick.setClassName(chosen.packageName, chosen.name)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK || uri == null) { finish(); return }
        importAndApply(uri, mayAskPermission = true)
    }

    private fun importAndApply(uri: Uri, mayAskPermission: Boolean) {
        findViewById<View>(R.id.progress).visibility = View.VISIBLE
        val app = applicationContext
        val id = widgetId
        thread {
            val file = try {
                importPicked(uri)
            } catch (e: SecurityException) {
                // Some gallery apps return a MediaStore URI without a read grant. Reading it then
                // needs the photo permission: ask once, then read the same file again.
                runOnUiThread {
                    if (mayAskPermission && checkSelfPermission(READ_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                        awaitingPermission = uri
                        findViewById<View>(R.id.progress).visibility = View.GONE
                        requestPermissions(arrayOf(READ_PERMISSION), REQUEST_PERMISSION)
                    } else {
                        Toast.makeText(app, R.string.pick_no_access, Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
                return@thread
            }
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        val uri = awaitingPermission
        awaitingPermission = null
        if (requestCode != REQUEST_PERMISSION || uri == null) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            importAndApply(uri, mayAskPermission = false)
        } else {
            Toast.makeText(this, R.string.pick_no_access, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    /**
     * Copies the original bytes into app storage and checks they decode. Null if not an image.
     * Throws SecurityException when the picked URI came without a read grant.
     */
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
        } catch (e: SecurityException) {
            file.delete()
            throw e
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
        private const val REQUEST_PERMISSION = 9
        private val READ_PERMISSION =
            if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES" else "android.permission.READ_EXTERNAL_STORAGE"

        /** Photos/Gallery apps, in order of preference, when the user hasn't set a default. */
        val PREFERRED_GALLERIES = listOf(
            "com.oneplus.gallery",            // OnePlus Gallery (OxygenOS 10–11, OnePlus 7T)
            "com.oplus.gallery",              // OnePlus/OPPO Gallery (OxygenOS 12+)
            "com.coloros.gallery3d",          // OPPO/ColorOS Gallery
            "com.google.android.apps.photos", // Google Photos
            "com.sec.android.gallery3d",
            "com.miui.gallery",
            "com.android.gallery3d",
        )

        /** Pickers that answer ACTION_PICK but aren't a Photos app: they're the fallbacks below it. */
        private val NOT_GALLERIES = setOf(
            "com.android.documentsui", "com.google.android.documentsui",
            "com.android.providers.media.module", "com.google.android.providers.media.module",
            "com.android.providers.media",
        )
        private const val MAX_BYTES = 60L * 1024 * 1024
        private const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
    }
}
