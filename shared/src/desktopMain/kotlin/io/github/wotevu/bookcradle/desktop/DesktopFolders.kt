package io.github.wotevu.bookcradle.desktop

import com.russhwolf.settings.PropertiesSettings
import com.russhwolf.settings.Settings
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Storage
import java.io.File
import java.util.Properties
import okio.Path.Companion.toOkioPath

/** Where the app keeps its files on a computer: in the place each system has for that. */
object DesktopFolders {
    private val home = File(System.getProperty("user.home"))

    private fun place(cache: Boolean): File {
        val os = System.getProperty("os.name").lowercase()
        fun env(name: String) = System.getenv(name)?.ifEmpty { null }?.let(::File)
        return when {
            "win" in os && "darwin" !in os ->
                File(
                    env(if (cache) "LOCALAPPDATA" else "APPDATA") ?: File(home, "AppData/Roaming"),
                    if (cache) "Book Cradle/Cache" else "Book Cradle",
                )
            "mac" in os ->
                File(home, if (cache) "Library/Caches/Book Cradle" else "$SUPPORT/Book Cradle")
            cache -> File(env("XDG_CACHE_HOME") ?: File(home, ".cache"), "book-cradle")
            else -> File(env("XDG_DATA_HOME") ?: File(home, ".local/share"), "book-cradle")
        }
    }

    /** Uses [files] and [cache], by default the ones of this system. */
    fun open(files: File = place(false), cache: File = place(true)) {
        for (f in listOf(files, cache)) f.mkdirs()
        Folders.files = files.toOkioPath()
        Folders.cache = cache.toOkioPath()
        LocalFiles.storages = { listOf(Storage(home.name, home.toOkioPath())) }
        LocalFiles.allowed = { true }
    }

    /** A store of settings in a file of its own. */
    fun kept(name: String): Settings {
        val f = File(Folders.files.toFile(), "$name.properties")
        val all = Properties()
        if (f.exists()) f.reader().use { all.load(it) }
        return PropertiesSettings(all) { now ->
            val new = File(f.path + ".new")
            new.writer().use { now.store(it, null) }
            new.renameTo(f) || new.copyTo(f, overwrite = true).exists() && new.delete()
        }
    }

    private const val SUPPORT = "Library/Application Support"
}
