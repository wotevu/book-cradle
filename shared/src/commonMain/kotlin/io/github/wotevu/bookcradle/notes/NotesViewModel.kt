package io.github.wotevu.bookcradle.notes

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wotevu.bookcradle.book.Part
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.time.elapsed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Bottom sheets of the notebook. */
sealed interface NoteSheet {
    data class Menu(val entry: Entry) : NoteSheet

    data class Write(val entry: Entry) : NoteSheet

    /** A new book note. */
    data class New(val book: Long) : NoteSheet

    /** Delete confirmation. */
    data class Drop(val entry: Entry) : NoteSheet

    data object More : NoteSheet
}

/**
 * Notebook screen state. [total]: count before filtering and search; [counts] per type respect the
 * search and colour filter. [colors]: colours in use. [shown]: the filtered entries, newest first.
 */
@Immutable
data class NotesState(
    val signedIn: Boolean,
    val asking: Boolean,
    val marks: Part<Unit>,
    val about: Part<Unit>,
    val total: Int,
    val counts: Map<Kind, Int>,
    val colors: List<Int>,
    val find: String,
    val kind: Kind?,
    val color: Int?,
    val shown: List<Entry>,
    /** Null if the book is not in the app's list. */
    val item: BookItem?,
    val title: String,
    val saving: Boolean,
) {
    val filtered
        get() = find.isNotBlank() || kind != null || color != null
}

/** Notes of one [book]. */
class NotesViewModel(val book: Long, private val shell: ShellViewModel) : ViewModel() {
    private var find = ""
    private var kind: Kind? = null
    private var color: Int? = null
    private var saving = false
    private var asked: Long? = null

    private val page = MutableStateFlow(make())
    val state: StateFlow<NotesState> = page.asStateFlow()
    private val open = MutableStateFlow<NoteSheet?>(null)
    val sheet: StateFlow<NoteSheet?> = open.asStateFlow()
    /** Unsaved text. It outlives the bottom sheet, which the app lock closes. */
    var draft = ""
    private var draftOf: String? = null

    private val changed: () -> Unit = { again() }

    init {
        Library.listeners += changed
        viewModelScope.launch { Notebook.flow.drop(1).collect { again() } }
        viewModelScope.launch {
            shell.home.map { it.signedIn }.distinctUntilChanged().drop(1).collect { refresh() }
        }
    }

    override fun onCleared() {
        Library.listeners -= changed
    }

    private fun <T> Part<T>.bare(): Part<Unit> =
        when (this) {
            is Part.Here -> Part.Here(Unit, old)
            is Part.Failed -> this
            Part.Waiting -> Part.Waiting
            Part.NoServer -> Part.NoServer
        }

    private fun make(): NotesState {
        val pages = Notebook.flow.value
        val all = pages.all.filter { it.book == book }
        val here = Copies.flow.value.filter { it.complete }.mapTo(HashSet()) { it.book }
        val pins = S.strings(S.pinned).toSet()
        val colors =
            all.mapNotNull { it.color }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .map { it.key }
        // Reset the colour filter if no entry has that colour any more.
        if (color !in colors) color = null
        val word = find.trim()
        fun fits(e: Entry) =
            word.isEmpty() ||
                listOf(e.title, e.text, e.note, e.chapter, e.head ?: "").any {
                    it.contains(word, true)
                }
        val some = all.filter { fits(it) && (color == null || it.color == color) }
        val shown = some.filter { kind == null || it.kind == kind }
        val own = Books.find(book)?.let { BookItem.of(it, here, pins) }
        return NotesState(
            Keep.known,
            pages.asking,
            pages.marks.bare(),
            pages.about.bare(),
            all.size,
            some.groupingBy { it.kind }.eachCount(),
            colors,
            find,
            kind,
            color,
            shown,
            own,
            own?.title ?: all.firstOrNull()?.title ?: "",
            saving,
        )
    }

    private fun again() {
        page.value = make()
    }

    fun shown() {
        if (asked.let { it == null || elapsed() - it > 20_000 }) refresh()
        else {
            Notebook.look()
            again()
        }
    }

    fun refresh() {
        asked = elapsed()
        val a = shell.api
        Notebook.ask(a, shell::problem)
        Notebook.askAbout(a, book) { if (it is SignedOut) shell.problem(it) }
        again()
    }

    // ---- Filtering

    fun find(text: String) {
        find = text
        again()
    }

    /** Tapping the selected type again clears the filter. */
    fun kind(k: Kind?) {
        kind = if (k == kind) null else k
        again()
    }

    fun color(c: Int?) {
        color = if (c == color) null else c
        again()
    }

    fun all() {
        find = ""
        kind = null
        color = null
        again()
    }

    // ---- Single entry

    fun show(s: NoteSheet?) {
        val of =
            when (s) {
                is NoteSheet.Write -> s.entry.key
                is NoteSheet.New -> "new ${s.book}"
                else -> null
            }
        if (of != null && (of != draftOf || draft.isEmpty())) {
            draft = if (s is NoteSheet.Write) words(s.entry) else ""
            draftOf = of
        }
        open.value = s
    }

    fun close() {
        open.value = null
    }

    fun giveUp() {
        draft = ""
        close()
    }

    /** Opens the book at [e]. The server's list has no positions, so it is requested first. */
    fun place(e: Entry, read: (Long, String) -> Unit) {
        close()
        if (Books.find(e.book) == null) return shell.tell(Message(Res.string.notes_not_here))
        Work.run({ Notebook.place(shell.api, e) }, ::trouble) { read(e.book, it) }
    }

    fun write(e: Entry, text: String) =
        work({ Notebook.change(shell.api, e, text) }) {
            val t = text.trim()
            draft = ""
            close()
            Notebook.changed(
                e,
                when (e.kind) {
                    Kind.BOOKMARK -> e.copy(text = t.take(255))
                    Kind.ABOUT -> e.copy(text = t)
                    else -> e.copy(note = t, kind = if (t.isEmpty()) Kind.HIGHLIGHT else Kind.NOTE)
                },
            )
        }

    fun new(book: Long, text: String) {
        val a = shell.api ?: return
        if (text.isNotBlank())
            work({ a.saveBookNote(book, text.trim()) }) {
                draft = ""
                close()
                Notebook.askAbout(a, book, shell::problem)
            }
    }

    fun drop(e: Entry) {
        close()
        work({ Notebook.drop(shell.api, e) }) { Notebook.changed(e, null) }
    }

    private fun <T> work(what: suspend () -> T, done: () -> Unit) {
        if (saving) return
        saving = true
        again()
        Work.run(
            { what() },
            {
                saving = false
                again()
                trouble(it)
            },
        ) {
            saving = false
            done()
            again()
        }
    }

    private fun trouble(e: Exception) =
        if (e is NotFound) shell.tell(Message(Res.string.notes_not_found)) else shell.problem(e)

    companion object {
        /** The editable text of an entry. */
        fun words(e: Entry): String =
            when (e.kind) {
                Kind.BOOKMARK -> e.text
                Kind.ABOUT -> io.github.wotevu.bookcradle.book.plain(e.text)
                else -> e.note
            }
    }
}
