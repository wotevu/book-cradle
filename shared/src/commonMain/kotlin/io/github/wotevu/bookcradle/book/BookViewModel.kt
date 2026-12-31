package io.github.wotevu.bookcradle.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.Sheet
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.time.elapsed
import io.github.wotevu.bookcradle.time.millis
import io.github.wotevu.bookcradle.time.now
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import org.jetbrains.compose.resources.StringResource

/** A position that is unsent, or newer than the server's last read time, wins over the server's. */
internal fun Book.withOwnPlace() = apply {
    Places.of(id)?.let { p ->
        if (!p.sent && p.time >= lastRead) {
            percent = p.percent
            lastRead = p.time
        }
    }
}

/**
 * View model of the book screen. Local data is available at once; each other part is loaded
 * separately, so one failure does not affect the rest. Changes go to the server first, then the
 * screen shows the server's version of the book. Signed out, and for local files, the server is not
 * contacted.
 */
class BookViewModel(
    val id: Long,
    private val shell: ShellViewModel,
    private val now: () -> LocalDateTime = ::now,
) : ViewModel() {
    private val api: Api?
        get() = if (id > 0) shell.api else null

    /** The server's last full response; the list may hold less about the same book. */
    private var full: Book? = null
    private var asked: Long? = null
    /** Responses to superseded requests are ignored. */
    private var round = 0
    private var saving = false

    private var book: Part<Unit> = Part.Waiting
    private var may: Part<Permissions> = Part.Waiting
    private var sessions: Part<List<ReadingSession>> = Part.Waiting
    private var waiting: List<ReportRow> = emptyList()
    private var marks: Part<List<MarkLine>> = Part.Waiting
    private var notes: Part<List<BookNote>> = Part.Waiting
    private var reviews: Part<List<Review>> = Part.Waiting
    private var similar: Part<List<Book>?> = Part.Waiting

    private val page = MutableStateFlow(make())
    val state: StateFlow<BookPageState> = page.asStateFlow()
    private val open = MutableStateFlow<BookSheet?>(null)
    val sheet: StateFlow<BookSheet?> = open.asStateFlow()
    /** Unsent note text. It outlives the bottom sheet, which the app lock closes. */
    var draft = ""
    private var draftOf: Long? = null

    private val changed: () -> Unit = { again() }
    private val set: (Pref<*>) -> Unit = { if (it === S.pinned) again() }

    init {
        Library.listeners += changed
        S.listeners += set
        // Download progress is reported per chunk; a few UI updates per second are enough.
        viewModelScope.launch {
            combine(Copies.flow, Copies.fetching) { _, _ -> }
                .conflate()
                .drop(1)
                .collect {
                    again()
                    delay(250)
                }
        }
    }

    override fun onCleared() {
        round++
        Library.listeners -= changed
        S.listeners -= set
    }

    private fun again() {
        page.value = make()
    }

    private fun make(): BookPageState {
        val b = Books.find(id) ?: full
        val signedIn = id > 0 && Keep.known
        val here = Copies.flow.value.filter { it.complete }.mapTo(HashSet()) { it.book }
        val pins = S.strings(S.pinned).toSet()
        val item = b?.let { BookItem.of(it, if (id < 0) setOf(id) else here, pins) }
        val row = Copies.flow.value.firstOrNull { it.book == id }
        val coming = Copies.fetching.value[id]
        val copy =
            Copy(
                when {
                    row == null -> Copy.State.NONE
                    row.complete -> if (row.kept) Copy.State.KEPT else Copy.State.CACHED
                    row.kept -> Copy.State.WAITING
                    else -> Copy.State.NONE
                },
                coming?.takeIf { row?.kept == true }?.let { (it * 100).toInt().coerceIn(0, 100) },
            )
        return BookPageState(
            item,
            id > 0,
            signedIn,
            signedIn && book is Part.Waiting,
            (book as? Part.Failed)
                ?: (book as? Part.Here)?.takeIf { it.old }?.let { Part.Failed(reason) },
            saving,
            may.value ?: Permissions(),
            b?.let { (it.rating + 1) / 2 } ?: 0,
            b?.status ?: "UNSET",
            copy,
            listOfNotNull(b, full).map { it.files }.maxByOrNull { it.size }.orEmpty(),
            Files.row(id)?.let { OwnFile(it.path, it.size, it.modified) },
            b?.let { SeriesPageState.of(it.series, it) },
            Reading.of(
                id,
                sessions.value,
                waiting,
                b?.percent ?: 0f,
                b?.let(::finishedOn),
                b?.finished == true,
                item?.minutesLeft,
                now(),
            ),
            sessions.map {},
            marks,
            notes,
            reviews,
            similar.map { l ->
                l?.mapNotNull { s ->
                        (Library.find(s.id) ?: s.takeIf { it.readable })?.takeIf { it.id != id }
                    }
                    ?.map { BookItem.of(it, here, pins) }
            },
        )
    }

    /** Why the last reload failed, while earlier data is still shown. */
    private var reason: String? = null

    private fun <T, R> Part<T>.map(f: (T) -> R): Part<R> =
        when (this) {
            is Part.Here -> Part.Here(f(value), old)
            is Part.Failed -> this
            Part.Waiting -> Part.Waiting
            Part.NoServer -> Part.NoServer
        }

    // ---- Loading

    /**
     * The screen is shown again: back from the reader or the edit screen, or after a long time in
     * the background.
     */
    fun shown() {
        if (asked.let { it == null || elapsed() - it > 5_000 }) refresh() else again()
    }

    fun refresh() {
        round++
        asked = elapsed()
        if (Keep.known) out = false
        if (book !is Part.Here) book = Part.Waiting
        askBook()
        part({ may }, { may = it }) { it.permissions() }
        askSessions()
        askMarks()
        askNotes()
        askReviews()
        askSimilar()
        again()
    }

    /** Existing data stays while it is reloaded, and if the reload fails. */
    private fun <T> part(
        get: () -> Part<T>,
        put: (Part<T>) -> Unit,
        failed: (Exception) -> Unit = {},
        work: suspend (Api) -> T,
    ) {
        val a =
            api
                ?: run {
                    put(Part.NoServer)
                    return
                }
        if (get() !is Part.Here) {
            put(Part.Waiting)
            again()
        }
        val mine = round
        Work.run(
            { work(a) },
            { e ->
                if (mine == round) {
                    failed(e)
                    put(
                        get().let {
                            if (it is Part.Here) it.copy(old = true) else Part.Failed(said(e))
                        }
                    )
                    if (e is SignedOut) signedOut(e) else again()
                }
            },
        ) {
            if (mine == round) {
                put(Part.Here(it))
                again()
            }
        }
    }

    /** An ended sign-in fails every request; report it once. */
    private var out = false

    private fun signedOut(e: SignedOut) {
        if (!out) {
            out = true
            shell.problem(e)
        }
        refresh()
    }

    private fun askBook() =
        part({ book }, { book = it }, { reason = said(it) }) { a ->
            val b = a.book(id)
            Work.toScreen { took(b) }
        }

    private fun took(b: Book) {
        full = b.withOwnPlace()
        if (api != null) Library.replace(b)
    }

    fun askSessions() {
        val mine = round
        if (id > 0 && api == null)
            Work.run({ Reports.waiting() }) {
                if (mine == round) {
                    waiting = it
                    again()
                }
            }
        part({ sessions }, { sessions = it }) { a ->
            // Unsent progress is sent first so that the response includes it; what cannot be sent
            // is shown as pending.
            try {
                Reports.send(a)
            } catch (_: Exception) {}
            val left = Reports.waiting().filter { it.book == id }
            Work.toScreen { waiting = left }
            a.allSessions(id)
        }
    }

    fun askMarks() {
        if (id > 0 && api == null) {
            marks = Part.NoServer
            return
        }
        if (marks !is Part.Here) marks = Part.Waiting
        val mine = round
        val m = Marks(id, api, here = id < 0)
        m.changed = {
            if (mine == round) {
                marks =
                    Part.Here(
                        (m.marks.map {
                                MarkLine(
                                    it.id,
                                    it.cfi,
                                    it.text,
                                    it.note,
                                    it.color,
                                    it.chapter,
                                    it.time,
                                )
                            } +
                                m.bookmarks.map {
                                    MarkLine(it.id, it.cfi, it.title, "", null, "", it.time)
                                })
                            .sortedByDescending { it.time }
                    )
                again()
            }
        }
        m.load { e ->
            if (mine == round) {
                marks = marks.let {
                    if (it is Part.Here) it.copy(old = true) else Part.Failed(said(e))
                }
                if (e is SignedOut) signedOut(e) else again()
            }
        }
    }

    fun askNotes() = part({ notes }, { notes = it }) { it.bookNotes(id) }

    fun askReviews() = part({ reviews }, { reviews = it }) { it.reviews(id) }

    fun askSimilar() =
        part({ similar }, { similar = it }) { a ->
            // Not every user may read the settings; then the result of the list request decides.
            val on =
                try {
                    a.similarOn()
                } catch (e: ServerError) {
                    if (!e.final) throw e
                    true
                }
            if (on) a.similar(id) else null
        }

    // ---- Changes

    /**
     * Applies the change on the server, then reloads the book. If the server refuses, nothing
     * changes locally.
     */
    private fun change(
        done: StringResource? = null,
        after: () -> Unit = {},
        work: suspend (Api) -> Unit,
    ) {
        val a = api ?: return
        if (saving) return
        saving = true
        again()
        Work.run(
            { work(a) },
            { e ->
                saving = false
                if (e is SignedOut) signedOut(e)
                else {
                    shell.problem(e)
                    again()
                }
            },
        ) {
            saving = false
            done?.let { shell.tell(Message(it)) }
            after()
            askBook()
            again()
        }
    }

    fun rate(stars: Int) = change { it.setRating(id, stars * 2) }

    fun status(status: String) {
        close()
        if (status != state.value.status) change { it.setStatus(listOf(id), status) }
    }

    /** Noon, so the date stays the same for a server a few time zones away. */
    fun finishedOn(day: LocalDate) {
        close()
        change {
            it.setFinishedOn(
                id,
                day.atTime(12, 0).millis(),
            )
        }
    }

    fun fetchDetails() {
        close()
        change(Res.string.book_looking_up) { it.fetchDetails(listOf(id)) }
    }

    fun refreshReviews() {
        val a = api ?: return
        val mine = round
        val before = reviews
        reviews = Part.Waiting
        again()
        Work.run(
            { a.refreshReviews(id) },
            { e ->
                if (mine == round) reviews = before
                if (e is SignedOut) signedOut(e)
                else {
                    shell.problem(e)
                    again()
                }
            },
        ) {
            if (mine == round) {
                reviews = Part.Here(it)
                again()
            }
        }
    }

    fun saveNote(text: String, note: BookNote?) {
        if (text.isNotBlank())
            change(
                after = {
                    draft = ""
                    close()
                    askNotes()
                }
            ) {
                it.saveBookNote(id, text.trim(), note?.title, note?.id)
            }
    }

    fun dropNote(note: BookNote) {
        val n = note.id ?: return
        close()
        change(after = ::askNotes) { it.dropBookNote(n) }
    }

    /**
     * Whether a book is kept permanently, temporarily or not at all is a setting of this device
     * only.
     */
    fun keep() = Work.run({ Copies.keep(id) }, shell::problem)

    fun remove() = Work.run({ Copies.drop(id) }, shell::problem)

    // Handled by the shell, as in the book menu; the resulting list change is picked up here.
    fun shelves() {
        state.value.item?.let(shell::shelves)
    }

    fun pin() {
        close()
        state.value.item?.let(shell::pin)
    }

    fun forgetPlace() {
        close()
        state.value.item?.let { shell.show(Sheet.Forget(it)) }
    }

    fun show(s: BookSheet?) {
        if (s is BookSheet.Note && (s.note?.id != draftOf || s.note != null && draft.isEmpty())) {
            draft = s.note?.content ?: ""
            draftOf = s.note?.id
        }
        open.value = s
    }

    /** Closes the bottom sheet and discards the typed text. */
    fun giveUp() {
        draft = ""
        close()
    }

    fun close() {
        open.value = null
    }
}
