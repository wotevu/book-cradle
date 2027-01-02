package io.github.wotevu.bookcradle.library

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.Os
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import io.github.wotevu.bookcradle.formats.Kind
import io.github.wotevu.bookcradle.res.*
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import okio.Path.Companion.toOkioPath

/** Where [LocalFiles] finds the storage of an Android device, and files of other apps. */
object PhoneFiles {
    fun open(context: Context) {
        val c = context.applicationContext
        LocalFiles.storages = { found(c) }
        LocalFiles.allowed = { may(c) }
        LocalFiles.asks =
            if (Build.VERSION.SDK_INT >= 30) Res.string.lib_allow_text
            else Res.string.lib_allow_text_old
    }

    private fun found(c: Context): List<Storage> {
        @Suppress("DEPRECATION") val inner = Environment.getExternalStorageDirectory()
        val cards =
            if (Build.VERSION.SDK_INT < 30) emptyList()
            else
                c.getSystemService(StorageManager::class.java)
                    .storageVolumes
                    .filter { !it.isPrimary && it.state == Environment.MEDIA_MOUNTED }
                    .mapNotNull { v ->
                        v.directory?.let { Storage(v.getDescription(c), it.toOkioPath()) }
                    }
        return listOf(Storage("Phone storage", inner.toOkioPath())) + cards
    }

    // Android's check throws while no storage is mounted, e.g. right after boot.
    private fun may(c: Context) =
        if (Build.VERSION.SDK_INT >= 30)
            try {
                Environment.isExternalStorageManager()
            } catch (_: IndexOutOfBoundsException) {
                false
            }
        else
            c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED

    fun type(f: File): String = type(f.name)

    fun type(name: String): String =
        Kind.of(name)?.type
            ?: MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    /** Content URI through which another app may read this file. */
    fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)

    /**
     * The file for a URI from another app: the file itself if readable, else a copy in app storage,
     * because the URI permission expires soon. The same content gives the same copy, so reopening
     * keeps the reading position. [type]: what the other app says it is. Call it from
     * [io.github.wotevu.bookcradle.core.Work].
     */
    fun bring(c: Context, u: Uri, type: String? = null): File {
        if (u.scheme == ContentResolver.SCHEME_FILE)
            return File(u.path ?: "").also {
                if (!it.canRead())
                    throw IOException("Book Cradle may not read this file:\n${it.path}")
            }
        val r = c.contentResolver
        direct(r, u)?.let {
            return it
        }
        val half = File.createTempFile("open", null, c.cacheDir)
        try {
            val sum = MessageDigest.getInstance("SHA-256")
            (r.openInputStream(u) ?: throw IOException("The other app did not hand over the file"))
                .use { i -> half.outputStream().use { DigestInputStream(i, sum).copyTo(it) } }
            val home =
                File(
                    LocalFiles.copies.toFile(),
                    sum.digest().take(12).joinToString("") { "%02x".format(it) },
                )
            home
                .listFiles()
                ?.firstOrNull { it.length() == half.length() }
                ?.let {
                    return it
                }
            home.mkdirs()
            return File(home, named(r, u, type)).also {
                if (!half.renameTo(it)) half.copyTo(it, true)
            }
        } finally {
            half.delete()
        }
    }

    /**
     * Most file managers pass a URI backed by a regular file; then use that file, as when opened in
     * My Files.
     */
    private fun direct(r: ContentResolver, u: Uri): File? =
        try {
            r.openFileDescriptor(u, "r")?.use { d ->
                // The link may point to the underlying /data/media path: map it to the /storage
                // path.
                val path =
                    Os.readlink("/proc/self/fd/${d.fd}")
                        .replace(Regex("^/data/media/(\\d+)/"), "/storage/emulated/$1/")
                File(path).takeIf { it.isFile && it.canRead() && it.length() == d.statSize }
            }
        } catch (_: Exception) {
            null
        }

    private fun named(r: ContentResolver, u: Uri, type: String?): String {
        val said =
            try {
                r.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            } catch (_: Exception) {
                null
            }
        return SendFile.safe(
            (said ?: u.lastPathSegment ?: "book").let {
                // What a book is can be seen by its name alone for some kinds.
                if (Kind.of(it) != null) it
                else "$it." + (Kind.typed(r.getType(u) ?: type) ?: Kind.EPUB).ends[0]
            }
        )
    }
}
