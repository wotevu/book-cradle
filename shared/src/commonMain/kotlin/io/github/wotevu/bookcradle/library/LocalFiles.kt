package io.github.wotevu.bookcradle.library

import io.github.wotevu.bookcradle.core.FileRow
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.formats.Kind
import io.github.wotevu.bookcradle.res.*
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.StringResource

/** A storage volume: internal or SD card. */
class Storage(val name: String, val root: Path)

/** A folder entry. File system attributes are read once off the main thread and kept here. */
class Entry(val file: Path, val folder: Boolean, val size: Long, val modified: Long) {
    val name: String = file.name
    /** Null if the app cannot open it. */
    private val kind: Kind? =
        if (folder) null else Kind.of(name)?.takeIf { it != Kind.ZIP || Kind.packed(name) }
    /** File type from the extension, e.g. "EPUB"; of a packed book, what is in it. */
    val type: String =
        when {
            folder -> ""
            kind == Kind.ZIP -> Kind.of(name.dropLast(4))?.name ?: Kind.FB2.name
            else -> name.substringAfterLast('.', "").uppercase()
        }
    val readable
        get() = kind != null

    /** Natural sort of numbers in names: volume 2 before volume 10. */
    internal val sortName =
        name.lowercase().replace(Regex("\\d+")) { it.value.trimStart('0').padStart(12, '0') }
}

/** The files of the device as shown in the Library. No UI code here. */
object LocalFiles {
    /** Besides what the app can open, only these book and document types are listed. */
    private val types =
        setOf(
            "PDF",
            "KFX",
            "CBZ",
            "CBR",
            "CB7",
            "DOC",
            "DOCX",
            "ODT",
            "RTF",
            "DJVU",
            "CHM",
        )

    /** Set by each system; the main storage comes first. */
    var storages: () -> List<Storage> = { emptyList() }

    /** Whether the app may read the folders of the device. */
    var allowed: () -> Boolean = { false }

    /** What to say about the access the system will ask for. */
    var asks: StringResource = Res.string.lib_allow_text_old

    private fun folder(f: Path) = disk.metadataOrNull(f)?.isDirectory == true

    /** Initial folder: the last one if it still exists, else Downloads. */
    fun start(last: String): Path? {
        if (last.isNotEmpty())
            last.toPath().let { if (folder(it) && storage(it) != null) return it }
        val root = storages().firstOrNull()?.root ?: return null
        return listOf("Download", "Downloads").map { root / it }.firstOrNull(::folder) ?: root
    }

    fun storage(folder: Path): Storage? =
        storages().firstOrNull { folder == it.root || under(folder, it.root) }

    private fun under(f: Path, folder: Path) =
        f.toString().startsWith(folder.toString().trimEnd('/', '\\') + Path.DIRECTORY_SEPARATOR)

    /** Folders from the storage root to [folder], inclusive. */
    fun path(root: Path, folder: Path): List<Path> =
        generateSequence(folder) { if (it == root) null else it.parent }.toList().reversed()

    /** Whether a folder can be read, or is a folder at all. */
    fun isFolder(f: Path) = folder(f)

    /** Listable entries of a folder, unsorted. Null if the system denies access. */
    fun list(folder: Path): List<Entry>? =
        disk
            .listOrNull(folder)
            ?.filter { !it.name.startsWith(".") }
            ?.mapNotNull { f ->
                disk.metadataOrNull(f)?.let {
                    Entry(f, it.isDirectory, it.size ?: 0, it.lastModifiedAtMillis ?: 0)
                }
            }
            ?.filter { it.folder || it.readable || it.type in types }

    val sorts = listOf("Name", "Size", "Time")

    /**
     * [sort] matches the on-screen choices: twice the index in [sorts], plus one for descending.
     * With [foldersFirst] folders come before files.
     */
    fun sorted(
        l: List<Entry>,
        sort: Int,
        find: String = "",
        foldersFirst: Boolean = true,
    ): List<Entry> {
        val words = find.lowercase().split(' ').filter { it.isNotEmpty() }
        val name = compareBy<Entry>({ it.sortName }, { it.name })
        val by =
            when (sort / 2) {
                0 -> name
                1 -> compareBy { if (it.folder) 0L else it.size }
                else -> compareBy { it.modified }
            }
        return l.filter { e -> e.name.lowercase().let { n -> words.all { it in n } } }
            .sortedWith(
                compareByDescending<Entry> { foldersFirst && it.folder }
                    .then(if (sort % 2 == 0) by else by.reversed())
                    .then(name)
            )
    }

    /** Deletes the file and the app's data for the book. False if deletion failed. */
    fun delete(f: Path): Boolean {
        val book = Files.row(f)?.book
        try {
            disk.delete(f)
        } catch (_: IOException) {
            if (disk.exists(f)) return false
        }
        book?.let { Files.drop(it) }
        return true
    }

    /**
     * Forgets books whose files were deleted elsewhere. A file that is merely not visible (SD card
     * removed, no access) is not gone, so its storage must be present and listable. Call it from
     * [io.github.wotevu.bookcradle.core.Work].
     */
    fun tidy(): List<Long> = Files.tidy { f ->
        copied(f) ||
            allowed() &&
                storages().any { s ->
                    under(f, real(s.root)) && !disk.listOrNull(s.root).isNullOrEmpty()
                }
    }

    /** One name for each file, whatever link it was reached by. */
    fun real(f: Path) =
        try {
            disk.canonicalize(f)
        } catch (_: IOException) {
            f
        }

    /** Listed books whose files exist, as far as the app can tell. */
    fun present(): List<FileRow> =
        Files.flow.value.filter {
            val f = it.path.toPath()
            disk.exists(f) || !copied(f) && !allowed()
        }

    // Files from other apps

    /** Where the app keeps its own copies of files another app handed over. */
    val copies
        get() = Folders.files / "opened"

    /** Whether the file is the app's own copy. */
    fun copied(f: Path) = under(f, copies)

    /** Deletes a copy made by the app, e.g. if it is not a book. Other files are left alone. */
    fun discard(f: Path) {
        if (copied(f)) f.parent?.let { disk.deleteRecursively(it, mustExist = false) }
    }
}
