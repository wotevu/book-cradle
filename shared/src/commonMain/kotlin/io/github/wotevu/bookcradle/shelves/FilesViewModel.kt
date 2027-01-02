package io.github.wotevu.bookcradle.shelves

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.FileRow
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.core.toBook
import io.github.wotevu.bookcradle.library.Entry
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Storage
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okio.Path

/** One step of a folder path. */
@Immutable data class Step(val name: String, val folder: Path)

/**
 * The current folder. [entries] is null until first read, and if Android denies access ([refused]).
 */
@Immutable
data class FilesState(
    val allowed: Boolean,
    val refused: Boolean = false,
    val folder: Path? = null,
    val way: List<Step> = emptyList(),
    val storages: List<Storage> = emptyList(),
    val entries: List<Entry>? = null,
    /** Item count per folder; loaded a moment later. */
    val inside: Map<Path, Int> = emptyMap(),
    /**
     * Previously opened books among these files, and all previously opened local books, most
     * recently read first.
     */
    val known: Map<Path, FileRow> = emptyMap(),
    val before: List<BookItem> = emptyList(),
    val chosen: Set<Path>? = null,
    val opening: String? = null,
)

/** Browses local folders. [LocalFiles] decides what is shown and what deleting means. */
class FilesViewModel(
    private val shell: ShellViewModel,
    private val shelves: ShelvesViewModel,
) : ViewModel() {
    private val here = MutableStateFlow(FilesState(LocalFiles.allowed()))
    val state: StateFlow<FilesState> = here.asStateFlow()
    private var target: Path? = null
    /** Incremented for every folder load; only the latest result is applied. */
    private var asked = 0

    /** Reloads the folder, which may have changed. */
    fun load() {
        val turn = ++asked
        val may = LocalFiles.allowed()
        val f =
            if (may) target?.takeIf { LocalFiles.isFolder(it) } ?: LocalFiles.start(S.filesFolder())
            else null
        target = f
        Work.run({ look(f) }) { new ->
            if (turn != asked) return@run
            here.update { old ->
                new.copy(
                    // A search also finds files in the folders below.
                    chosen = old.chosen?.filterTo(HashSet()) { disk.exists(it) },
                    opening = old.opening,
                    inside = if (old.folder == new.folder) old.inside else emptyMap(),
                )
            }
            val folders = new.entries.orEmpty().filter { it.folder }.map { it.file }
            if (folders.isNotEmpty())
                Work.run({ folders.associateWith { LocalFiles.list(it)?.size ?: 0 } }) { n ->
                    if (turn == asked) here.update { it.copy(inside = n) }
                }
        }
    }

    private fun look(f: Path?): FilesState {
        val rows = LocalFiles.present()
        val known = rows.associateBy { it.path }
        val stored = Copies.flow.value.filter { it.complete }.mapTo(HashSet()) { it.book }
        val before =
            rows
                .sortedByDescending { maxOf(it.lastRead, it.added) }
                .take(24)
                .map { BookItem.of(it.toBook(), stored, emptySet()) }
        if (f == null) return FilesState(false, before = before)
        val l = LocalFiles.list(f)
        val store = LocalFiles.storage(f) ?: Storage(f.name, f)
        val way =
            LocalFiles.path(store.root, f).mapIndexed { i, step ->
                Step(if (i == 0) store.name else step.name, step)
            }
        return FilesState(
            true,
            l == null,
            f,
            way,
            LocalFiles.storages(),
            l,
            known =
                l.orEmpty()
                    .filter { it.readable }
                    .mapNotNull { e ->
                        known[LocalFiles.real(e.file).toString()]?.let { e.file to it }
                    }
                    .toMap(),
            before = before,
        )
    }

    fun go(f: Path) {
        if (f == here.value.folder) return
        target = f
        S.filesFolder.set(f.toString())
        // A search applies only to its folder.
        shelves.endSearch()
        load()
    }

    /** The book for a file. The first open reads the file, which takes a moment. */
    fun book(f: Path, done: (BookItem) -> Unit) {
        if (here.value.opening != null) return
        here.update { it.copy(opening = f.name) }
        Work.run(
            { Files.book(f) },
            { e ->
                here.update { it.copy(opening = null) }
                shelves.show(Over.Broken(e.message))
                load()
            },
        ) { b ->
            here.update { it.copy(opening = null) }
            done(BookItem.of(b, emptySet(), emptySet()))
        }
    }

    // ---- Multi-select

    fun choose(first: Path? = null) {
        here.update { it.copy(chosen = setOfNotNull(first)) }
    }

    fun stop() {
        here.update { it.copy(chosen = null) }
    }

    fun toggle(f: Path) {
        here.update { s -> s.copy(chosen = s.chosen?.let { if (f in it) it - f else it + f }) }
    }

    fun toggleAll(l: List<Path>) {
        here.update { s ->
            s.copy(chosen = s.chosen?.let { if (it.containsAll(l)) it - l.toSet() else it + l })
        }
    }

    fun picked(): List<Path>? {
        val l = here.value.chosen.orEmpty().toList()
        if (l.isEmpty()) shell.tell(Message(Res.string.lib_choose_files_first))
        return l.ifEmpty { null }
    }

    // ---- Removal

    /** Removes from the app's list; the file stays. */
    fun forget(book: Long) {
        shell.closed(book)
        Files.drop(book)
        load()
    }

    fun delete(l: List<Path>, says: (gone: Int, stayed: Int) -> String) {
        l.mapNotNull { Files.row(it)?.book }.forEach { shell.closed(it) }
        Work.run(
            { l.count { f -> LocalFiles.delete(f).also { if (it) LocalFiles.discard(f) } } },
            { e ->
                shell.problem(e)
                load()
            },
        ) { gone ->
            stop()
            shell.tell(Message(Res.string.lib_menu, says(gone, l.size - gone)))
            load()
        }
    }
}
