package io.github.wotevu.bookcradle.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wotevu.bookcradle.core.Aloud
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Books
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Fetcher
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.Places
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.Reports
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.ServerError
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.SignedOut
import io.github.wotevu.bookcradle.core.Stops
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.text
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.time.elapsed
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

/**
 * A transient snackbar message. [said] is the server's own message and takes precedence over
 * [text]. With an [action] it stays longer, and a tap on that runs [go].
 */
class Message(
    val text: StringResource,
    val said: String? = null,
    vararg val with: Any,
    val action: StringResource? = null,
    val go: () -> Unit = {},
)

/** A shelf row in the "add to shelves" sheet. */
data class ShelfTick(val id: Long, val name: String, val on: Boolean)

/** The bottom sheet open over a screen. */
sealed interface Sheet {
    /** [shelf]: the shelf on which the book was long-pressed, if any. */
    data class Hold(val book: BookItem, val shelf: String? = null) : Sheet

    data class More(val book: BookItem, val shelf: String? = null) : Sheet

    data class Forget(val book: BookItem) : Sheet

    /** [shelves] is null while loading. */
    data class Shelves(val book: BookItem, val shelves: List<ShelfTick>?) : Sheet

    /** [book]: the book to put on the new shelf, if any. */
    data class NewShelf(val book: BookItem?) : Sheet

    data object OnPhone : Sheet

    /** Confirmation before a local book is removed from the list, or its [file] deleted. */
    data class Remove(val book: BookItem, val file: Boolean) : Sheet
}

/**
 * Shell state and actions, shared by its screens and kept across configuration changes. Navigation
 * to other screens is up to [Doors].
 */
class ShellViewModel : ViewModel() {
    private var asking = false
    private var away = false
    /** When the list was last requested, in elapsed realtime; null to force a request. */
    private var asked: Long? = null
    private var signedIn = Keep.signedIn

    val api
        get() = if (signedIn && Keep.signedIn) Api(Keep.server) else null

    private val homeState = MutableStateFlow(HomeState.now(signedIn, asking, away))
    val home: StateFlow<HomeState> = homeState.asStateFlow()
    private val open = MutableStateFlow<Sheet?>(null)
    val sheet: StateFlow<Sheet?> = open.asStateFlow()
    private val said = Channel<Message>(Channel.BUFFERED)
    val messages = said.receiveAsFlow()

    /**
     * Called when the reader is left, with the book still open, so the position is recorded now.
     */
    private val changed: () -> Unit = {
        Stops.note()
        again()
    }
    private val set: (Pref<*>) -> Unit = { p ->
        if (p === S.pinned || p === S.lastBook || p === S.favorite || p === S.noServer) again()
    }

    init {
        Library.listeners += changed
        S.listeners += set
        viewModelScope.launch { Copies.flow.drop(1).collect { again() } }
    }

    override fun onCleared() {
        Library.listeners -= changed
        S.listeners -= set
    }

    /** Re-reads the stores. Unchanged content is not recomposed. */
    private fun again() {
        homeState.value = HomeState.now(signedIn, asking, away)
    }

    /** Another screen changed something that Home shows. */
    fun look() = again()

    /** The screen is shown again: from another one, or after a long time in the background. */
    fun shown() {
        val before = signedIn
        signedIn = Keep.signedIn
        io.github.wotevu.bookcradle.notes.Notebook.look()
        again()
        if (signedIn != before) asked = null
        if (asked.let { it == null || elapsed() - it > 20_000 }) refresh()
    }

    /** Sends unsent positions and fetches the book list. */
    fun refresh() {
        val a = api ?: return
        asked = elapsed()
        asking = true
        again()
        Work.run({
            for ((id, p) in Places.unsent()) {
                val b = Library.find(id) ?: continue
                // Whoever read on elsewhere since then keeps that place.
                if (a.book(id).lastRead <= p.time) a.savePlace(b, p.cfi, p.href, p.percent)
                if (Places.of(id) == p) Places.keep(id, p.copy(sent = true))
            }
        })
        Work.run({ Reports.send(a) })
        Library.refresh(
            a,
            { e ->
                asking = false
                asked = null
                away = e !is SignedOut
                // An unreachable server is shown on the screen itself.
                if (e is ServerError || e is SignedOut) problem(e)
                again()
            },
        ) {
            val back = away
            asking = false
            away = false
            again()
            if (back) tell(Message(Res.string.server_online))
            Work.run({ Fetcher.resume() })
            io.github.wotevu.bookcradle.notes.Notebook.ask(a)
        }
    }

    /** Asked now and then while the server is away and the app is looked at. */
    fun knock() {
        val a = api ?: return
        if (away && !asking) Work.run({ a.answers() }) { if (it && away && !asking) refresh() }
    }

    fun problem(e: Exception) {
        if (e is SignedOut) {
            signedOut()
            tell(Message(Res.string.sign_in_again))
        } else
            tell(
                if (e is ServerError) Message(Res.string.did_not_work, e.message?.ifEmpty { null })
                else Message(Res.string.away_title)
            )
    }

    fun tell(m: Message) {
        said.trySend(m)
    }

    private fun signedOut() {
        Keep.forget()
        signedIn = false
        open.value = null
        chosen.value = null
        again()
    }

    /**
     * Signs out of the server. Local books and downloaded server books remain readable; pending
     * downloads wait for the next sign-in.
     */
    fun signOut() {
        val a = api ?: return
        val access = Keep.access
        val refresh = Keep.refresh
        Keep.forget()
        signedIn = false
        away = false
        chosen.value = null
        Work.run({
            Fetcher.pause()
            a.signOut(access, refresh)
        })
        // Otherwise text-to-speech would keep requesting chapters from the server.
        if ((Session.open?.book?.id ?: 0) > 0) {
            Aloud.stop()
            Session.open = null
        }
        Library.clear()
        if (Books.find(S.lastBook()) == null) S.lastBook.set(0L)
        S.readerOpen.set(false)
        again()
    }

    // ---- Book actions

    fun show(s: Sheet?) {
        open.value = s
    }

    fun close() = show(null)

    fun finish(b: BookItem) = change {
        it.setStatus(listOf(b.id), if (b.finished) "UNREAD" else "READ")
    }

    fun pin(b: BookItem) = Shelf.pin(b.book, !b.pinned)

    fun forget(b: BookItem) {
        val a = api ?: return
        Work.run({ a.forgetPlace(b.id) }, ::problem) {
            Places.drop(b.id)
            if (S.lastBook() == b.id) S.lastBook.set(0L)
            refresh()
        }
    }

    /** Removes a local file from the list; the file itself stays. */
    fun forgetFile(b: BookItem) {
        closed(b)
        Files.drop(b.id)
    }

    /** Removes a downloaded server book. While signed in, an open one continues from the server. */
    fun dropCopy(b: BookItem) {
        if (api == null) closed(b.id)
        Work.run({ Copies.drop(b.id) }, ::problem) { again() }
    }

    /** A removed book must be closed, or its next page turn would add it again. */
    fun closed(b: BookItem) = closed(b.id)

    fun closed(book: Long) {
        if (Session.open?.book?.id == book) {
            Aloud.stop()
            Session.open = null
        }
        if (S.lastBook() == book) S.lastBook.set(0L)
    }

    /** Selected books in Library multi-select; null when inactive. */
    val chosen = MutableStateFlow<Set<Long>?>(null)

    fun select(b: BookItem) {
        chosen.value = setOf(b.id)
    }

    fun offShelf(b: BookItem, shelf: String) = change { a ->
        a.shelves()
            .firstOrNull { it.text("name") == shelf }
            ?.let { a.putOnShelves(listOf(b.id), emptyList(), listOf(it.getLong("id"))) }
    }

    fun shelves(b: BookItem) {
        val a = api ?: return
        open.value = Sheet.Shelves(b, null)
        Work.run(
            {
                a.shelves().map {
                    ShelfTick(it.getLong("id"), it.text("name"), it.text("name") in b.book.shelves)
                }
            },
            { e ->
                if (open.value is Sheet.Shelves) close()
                problem(e)
            },
        ) { l ->
            // The sheet may have been closed during the request.
            if (open.value == Sheet.Shelves(b, null)) open.value = Sheet.Shelves(b, l)
        }
    }

    fun putOnShelves(b: BookItem, before: List<ShelfTick>, now: List<ShelfTick>) {
        val add = now.filter { it.on && it !in before }.map { it.id }
        val drop = now.filter { !it.on && it !in before }.map { it.id }
        if (add.isNotEmpty() || drop.isNotEmpty())
            change { it.putOnShelves(listOf(b.id), add, drop) }
    }

    fun newShelf(name: String, b: BookItem?) = change { a ->
        val o = a.addShelf(name.trim())
        if (b != null) a.putOnShelves(listOf(b.id), listOf(o.getLong("id")), emptyList())
    }

    /**
     * A server change, followed by reloading the list, because only the server knows everything
     * that changed.
     */
    private fun change(work: suspend (Api) -> Unit) {
        val a = api ?: return
        Work.run({ work(a) }, ::problem) { refresh() }
    }
}
