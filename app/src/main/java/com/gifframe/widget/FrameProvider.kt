package com.gifframe.widget

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Lets the launcher load frames with ImageView.setImageURI. Frames are passed by URI, not as
 * bitmaps inside RemoteViews: 100 bitmaps would far exceed the 1 MB binder limit.
 *
 * Exported without a permission on purpose: URI grants to the launcher are lost on reboot,
 * which would leave the widget blank. Access is read-only, limited to the frames folder,
 * and each path holds a random 128-bit token that only the launcher is given.
 */
class FrameProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read-only")
        val ctx = context ?: throw FileNotFoundException()
        val root = WidgetStore.framesRoot(ctx).canonicalFile
        val path = uri.path ?: throw FileNotFoundException()
        val file = File(root, path).canonicalFile
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile || !file.name.endsWith(".png")) {
            throw FileNotFoundException(path)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
}
