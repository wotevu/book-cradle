package io.github.wotevu.bookcradle.notes

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.book.Part
import io.github.wotevu.bookcradle.book.said
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.millis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.IOException
import okio.Path

/**
 * [NOTE] is a highlight with a note; [ABOUT] is a note about a whole book, which only the server
 * has.
 */
enum class Kind {
    HIGHLIGHT,
    NOTE,
    BOOKMARK,
    ABOUT,
}

/**
 * A notebook entry. [text] is the highlighted text, the bookmark name, or the book note; [note] is
 * the note on a highlight. [cfi] is the position in the book; the server's list omits it, so it is
 * null until requested. [title] is the book's.
 */
@Immutable
data class Entry(
    val kind: Kind,
    val id: Long,
    val book: Long,
    val title: String,
    val text: String,
    val note: String,
    /** Null if there is none. */
    val color: Int?,
    val chapter: String,
    /** Local date and time of creation. */
    val time: String,
    val cfi: String? = null,
    /** Heading that some book notes have. */
    val head: String? = null,
) {
    /** Stored only on this device, because the book is local. */
    val own
        get() = book < 0

    val key
        get() = "$kind $book $id"
}

/** The server says the entry no longer exists or belongs to another user. */
class NotFound : IOException()

/**
 * All highlights, notes and bookmarks of all books. Server books' entries come from the server, and
 * its last response is cached in a file for offline use; local books' entries are always available.
 * Signed out, the server is not contacted and none of its entries are shown.
 */
object Notebook {
    /** [marks] and [about] come from the server; [own] is local. */
    @Immutable
    data class Pages(
        val marks: Part<List<Entry>>,
        val about: Part<List<Entry>>,
        val own: List<Entry>,
        /** A request is in progress. */
        val asking: Boolean = false,
    ) {
        val all: List<Entry>
            get() =
                ((marks as? Part.Here)?.value.orEmpty() +
                        (about as? Part.Here)?.value.orEmpty() +
                        own)
                    .sortedByDescending { it.time }
    }

    private val state = MutableStateFlow(Pages(Part.NoServer, Part.NoServer, emptyList()))
    val flow: StateFlow<Pages> = state.asStateFlow()

    private const val HOURS = 3_600_000L
    private var file: Path? = null
    private var owner = ""
    /** Book notes by book, and when each book was last fetched. */
    private val about = HashMap<Long, List<Entry>>()
    private val askedAbout = HashMap<Long, Long>()
    /** Responses to superseded requests are ignored. */
    private var round = 0

    private fun me() = "${Keep.user}@${Keep.server}"

    fun open() {
        file = Folders.files / "notebook.json"
        owner = ""
        about.clear()
        askedAbout.clear()
        round++
        state.value = Pages(Part.NoServer, Part.NoServer, emptyList())
    }

    /**
     * Loads local data: own entries, and the cached server response if it belongs to this sign-in.
     */
    fun look() {
        if (!Keep.known) {
            round++
            about.clear()
            askedAbout.clear()
            owner = ""
            file?.let { disk.delete(it) }
            state.value = Pages(Part.NoServer, Part.NoServer, own())
            return
        }
        if (owner != me()) {
            round++
            about.clear()
            askedAbout.clear()
            owner = me()
            val kept =
                try {
                    file
                        ?.takeIf { disk.exists(it) }
                        ?.let { f -> JSONObject(disk.read(f) { readUtf8() }) }
                        ?.takeIf { it.text("owner") == owner }
                } catch (e: Exception) {
                    log("The kept notes cannot be read", e)
                    null
                }
            val marks = kept?.optJSONArray("marks")?.objects()?.map(::read)
            kept
                ?.optJSONArray("about")
                ?.objects()
                ?.map(::read)
                ?.groupBy { it.book }
                ?.let { about += it }
            state.value =
                Pages(
                    if (marks == null) Part.Waiting else Part.Here(marks),
                    if (kept == null) Part.Waiting else Part.Here(about.values.flatten()),
                    own(),
                )
        } else state.value = state.value.copy(own = own())
    }

    private fun own(): List<Entry> =
        Marks.ofPhone().mapNotNull { (book, m) ->
            val title = Books.find(book)?.title ?: return@mapNotNull null
            when (m) {
                is Bookmark ->
                    Entry(Kind.BOOKMARK, m.id, book, title, m.title, "", null, "", m.time, m.cfi)
                is Mark ->
                    Entry(
                        if (m.note.isEmpty()) Kind.HIGHLIGHT else Kind.NOTE,
                        m.id,
                        book,
                        title,
                        m.text,
                        m.note,
                        m.color,
                        m.chapter,
                        m.time,
                        m.cfi,
                    )
                else -> null
            }
        }

    /**
     * The server's types are HIGHLIGHT, NOTE and BOOKMARK; a highlight with a note counts as a
     * note, as in the reader.
     */
    private fun ofServer(o: JSONObject): Entry {
        val t = o.text("type").uppercase()
        val note = o.text("note")
        val kind =
            if ("BOOKMARK" in t) Kind.BOOKMARK
            else if ("NOTE" in t || note.isNotEmpty()) Kind.NOTE else Kind.HIGHLIGHT
        return Entry(
            kind,
            o.getLong("id"),
            o.getLong("bookId"),
            o.text("bookTitle"),
            o.text("text"),
            note,
            if (kind == Kind.BOOKMARK) null else Mark.color(o.text("color").ifEmpty { "-" }),
            o.text("chapterTitle"),
            o.text("createdAt"),
        )
    }

    private fun ofBook(n: BookNote, book: Long) =
        Entry(
            Kind.ABOUT,
            n.id ?: 0,
            book,
            Library.find(book)?.title ?: "",
            n.content,
            "",
            null,
            "",
            n.updatedAt ?: n.createdAt ?: "",
            head = n.title?.ifBlank { null },
        )

    private fun write(e: Entry) =
        JSONObject()
            .put("kind", e.kind.name)
            .put("id", e.id)
            .put("book", e.book)
            .put("title", e.title)
            .put("text", e.text)
            .put("note", e.note)
            .putOpt("color", e.color)
            .put("chapter", e.chapter)
            .put("time", e.time)
            .putOpt("head", e.head)

    private fun read(o: JSONObject) =
        Entry(
            Kind.valueOf(o.getString("kind")),
            o.getLong("id"),
            o.getLong("book"),
            o.text("title"),
            o.text("text"),
            o.text("note"),
            if (o.isNull("color")) null else o.optInt("color"),
            o.text("chapter"),
            o.text("time"),
            head = o.text("head").ifEmpty { null },
        )

    private fun keep() {
        val marks = (state.value.marks as? Part.Here)?.value ?: return
        val notes = about.values.flatten()
        val to = file ?: return
        val who = owner
        val mine = round
        Work.run({
            val text =
                JSONObject()
                    .put("owner", who)
                    .put("marks", JSONArray(marks.map(::write)))
                    .put("about", JSONArray(notes.map(::write)))
                    .toString()
            if (mine == round) disk.write(to) { writeUtf8(text) }
        })
    }

    // ---- Loading

    /** Existing data stays while it is reloaded, and if the reload fails. */
    private fun <T> failed(p: Part<T>, e: Exception): Part<T> =
        if (p is Part.Here) p.copy(old = true) else Part.Failed(said(e))

    /**
     * Fetches everything. Book notes can only be fetched per book: only started or marked books,
     * and at most every few hours. [problem] receives an ended sign-in; other errors are shown on
     * the screen.
     */
    fun ask(api: Api?, problem: (Exception) -> Unit = {}) {
        look()
        val a = api ?: return
        val mine = ++round
        state.value = state.value.copy(asking = true)
        if (state.value.marks !is Part.Here) state.value = state.value.copy(marks = Part.Waiting)
        if (state.value.about !is Part.Here) state.value = state.value.copy(about = Part.Waiting)
        Work.run(
            { a.notebook().map(::ofServer).sortedByDescending { it.time } },
            { e ->
                if (mine == round) {
                    state.value = state.value.copy(marks = failed(state.value.marks, e))
                    if (e is SignedOut) {
                        problem(e)
                        look()
                    } else askAbout(a, emptySet(), mine, problem)
                }
            },
        ) { l ->
            if (mine == round) {
                state.value = state.value.copy(marks = Part.Here(l))
                keep()
                askAbout(a, l.mapTo(HashSet()) { it.book }, mine, problem)
            }
        }
    }

    private fun askAbout(
        a: Api,
        marked: Set<Long>,
        mine: Int,
        problem: (Exception) -> Unit,
    ) {
        val old = millis() - 6 * HOURS
        val books =
            Library.books
                .filter {
                    (it.lastRead > 0 ||
                        it.percent > 0f ||
                        it.finished ||
                        it.rating > 0 ||
                        it.id in marked ||
                        it.id in about) && (askedAbout[it.id] ?: 0) < old
                }
                .map { it.id }
        fun took(l: Map<Long, List<Entry>>) {
            for ((b, n) in l) {
                askedAbout[b] = millis()
                if (n.isEmpty()) about.remove(b) else about[b] = n
            }
        }
        val got = LinkedHashMap<Long, List<Entry>>()
        Work.run(
            { for (b in books) got[b] = notes(a, b) },
            { e ->
                if (mine == round) {
                    took(got)
                    state.value =
                        state.value.copy(
                            about =
                                failed(
                                    if (about.isEmpty()) state.value.about
                                    else Part.Here(about.values.flatten()),
                                    e,
                                ),
                            asking = false,
                        )
                    if (e is SignedOut) {
                        problem(e)
                        look()
                    }
                }
            },
        ) {
            if (mine == round) {
                took(got)
                state.value =
                    state.value.copy(about = Part.Here(about.values.flatten()), asking = false)
                keep()
            }
        }
    }

    /** A book the server no longer has must not block the others. */
    private suspend fun notes(a: Api, book: Long) =
        try {
            a.bookNotes(book).map { ofBook(it, book) }
        } catch (e: ServerError) {
            if (!e.final) throw e
            emptyList()
        }

    /** Fetches one book's notes only, which is fast. */
    fun askAbout(api: Api?, book: Long, problem: (Exception) -> Unit = {}) {
        val a = api ?: return
        if (book < 0) return
        val who = me()
        Work.run({ notes(a, book) }, problem) { l ->
            if (Keep.known && who == me()) {
                askedAbout[book] = millis()
                if (l.isEmpty()) about.remove(book) else about[book] = l
                state.value = state.value.copy(about = Part.Here(about.values.flatten()))
                keep()
            }
        }
    }

    // ---- Single entry

    /**
     * The server's record of a mark. IDs in the list are not unique across mark types, so the text
     * must match too.
     */
    private suspend fun find(a: Api, e: Entry): JSONObject =
        (if (e.kind == Kind.BOOKMARK) a.bookmarks(e.book).firstOrNull { it.getLong("id") == e.id }
        else a.marks(e.book).firstOrNull { it.getLong("id") == e.id && it.text("text") == e.text })
            ?: throw NotFound()

    /** Position in the book; "" for a note about the whole book. Asks the server. */
    suspend fun place(a: Api?, e: Entry): String =
        e.cfi ?: if (e.kind == Kind.ABOUT) "" else find(a ?: throw SignedOut(), e).text("cfi")

    /**
     * Changes an entry's text: a highlight's note, a bookmark's name or a book note. Asks the
     * server.
     */
    suspend fun change(a: Api?, e: Entry, words: String) {
        val t = words.trim()
        if (e.own) {
            val o =
                if (e.kind == Kind.BOOKMARK) JSONObject().put("title", t.take(255))
                else JSONObject().put("note", t)
            LocalMarks.change(e.id, o)
            return
        }
        val s = a ?: throw SignedOut()
        when (e.kind) {
            Kind.BOOKMARK -> {
                find(s, e)
                s.changeBookmark(e.id, JSONObject().put("title", t.take(255)))
            }
            Kind.ABOUT -> s.saveBookNote(e.book, t, e.head, e.id)
            // Colour and style are sent unchanged, as the reader does.
            else ->
                find(s, e).let { m ->
                    s.changeMark(
                        e.id,
                        JSONObject()
                            .put("color", m.text("color"))
                            .put("style", m.text("style").ifEmpty { Mark.FILLED })
                            .put("note", t),
                    )
                }
        }
    }

    suspend fun drop(a: Api?, e: Entry) {
        if (e.own) {
            LocalMarks.drop(e.id)
            return
        }
        val s = a ?: throw SignedOut()
        when (e.kind) {
            Kind.BOOKMARK -> {
                find(s, e)
                s.dropBookmark(e.id)
            }
            Kind.ABOUT -> s.dropBookNote(e.id)
            else -> {
                find(s, e)
                s.dropMark(e.id)
            }
        }
    }

    /**
     * After a successful change, replaces [e] with [now], or removes it. The open book is updated
     * too if affected.
     */
    fun changed(e: Entry, now: Entry?) {
        fun Part<List<Entry>>.with() =
            if (this is Part.Here)
                copy(value = value.mapNotNull { if (it.key == e.key) now else it })
            else this
        if (e.kind == Kind.ABOUT)
            about[e.book]?.let { l ->
                about[e.book] = l.mapNotNull { if (it.key == e.key) now else it }
            }
        state.value =
            state.value.copy(
                marks = state.value.marks.with(),
                about = state.value.about.with(),
                own = own(),
            )
        if (!e.own) keep()
        Session.open?.takeIf { it.book.id == e.book }?.marks?.load()
    }

    /** All entries as plain text, grouped by book. */
    fun text(l: List<Entry>): String = buildString {
        for ((_, b) in l.groupBy { it.book }) {
            append(b[0].title).append("\n\n")
            for (i in b) {
                if (i.chapter.isNotEmpty()) append(i.chapter).append('\n')
                i.head?.let { append(it).append('\n') }
                append(if (i.kind == Kind.BOOKMARK) "▪ " else "")
                    .append(
                        if (i.kind == Kind.ABOUT) io.github.wotevu.bookcradle.book.plain(i.text)
                        else i.text
                    )
                    .append('\n')
                if (i.note.isNotEmpty()) append("Note: ").append(i.note).append('\n')
                append('\n')
            }
        }
    }
}
