package io.github.wotevu.bookcradle.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Shares a file (book or image) with another app. Only files added by [put] or [add] can be read,
 * and only by the chosen app.
 */
class SendFile : ContentProvider() {
    companion object {
        private fun folder(c: Context) = File(c.cacheDir, "send")

        /** Sanitizes an external name for use as a file name. */
        fun safe(name: String) =
            name
                .replace(Regex("[/\\\\\\u0000-\\u001f]"), "_")
                .trimStart('.')
                .takeLast(120)
                .ifEmpty { "book.epub" }

        fun put(c: Context, name: String, data: ByteArray): Uri {
            clear(c)
            return add(c, name, data)
        }

        /** Adds a file, keeping existing ones. */
        fun add(c: Context, name: String, data: ByteArray): Uri {
            folder(c).mkdirs()
            val safe = safe(name)
            File(folder(c), safe).writeBytes(data)
            return Uri.Builder()
                .scheme("content")
                .authority(c.packageName + ".send")
                .appendPath(safe)
                .build()
        }

        fun clear(c: Context) {
            folder(c).deleteRecursively()
        }
    }

    private fun file(u: Uri): File {
        val n = u.lastPathSegment ?: throw FileNotFoundException()
        val f = File(folder(context!!), n)
        if (
            f.parentFile?.canonicalPath != folder(context!!).canonicalPath ||
                f.canonicalFile.parentFile != folder(context!!).canonicalFile ||
                !f.isFile
        )
            throw FileNotFoundException()
        return f
    }

    override fun onCreate() = true

    override fun getType(u: Uri) =
        if (u.lastPathSegment?.endsWith(".png") == true) "image/png" else "application/epub+zip"

    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        u: Uri,
        columns: Array<out String>?,
        where: String?,
        args: Array<out String>?,
        order: String?,
    ) =
        file(u).let { f ->
            val names = columns ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            MatrixCursor(names).apply {
                addRow(
                    names.map {
                        when (it) {
                            OpenableColumns.DISPLAY_NAME -> f.name
                            OpenableColumns.SIZE -> f.length()
                            else -> null
                        }
                    }
                )
            }
        }

    override fun insert(u: Uri, v: ContentValues?): Uri? = null

    override fun update(u: Uri, v: ContentValues?, w: String?, a: Array<out String>?) = 0

    override fun delete(u: Uri, w: String?, a: Array<out String>?) = 0
}
