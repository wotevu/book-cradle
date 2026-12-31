package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jetbrains.compose.resources.StringResource

/** One provider's result. [json] has the shape of [Book.details]. */
@Immutable
class Found(val json: JSONObject, val number: Int) {
    val site = json.text("provider")
    val title = json.text("title")
    val authors = json.texts("authors").joinToString()
    val year = json.text("publishedDate").take(4)
    val cover = json.text("thumbnailUrl").takeIf { it.startsWith("http") }

    fun has(d: Detail) = !held(json, d).empty

    /** How much the result offers. */
    val weight =
        Detail.entries.count { it !in Detail.scores && it !in Detail.sites && has(it) } +
            if (cover != null) 1 else 0
}

/** One comparison row: a single field, or a few that belong together. */
@Immutable
data class Compared(
    val details: List<Detail>,
    val label: StringResource,
    val now: List<Held>,
    val found: List<Held>,
    val locked: Boolean,
) {
    val id
        get() = details[0]

    /** Fields that were found and differ; a value the provider lacks never clears a field. */
    val news
        get() =
            details.indices
                .filter { !found[it].empty && !same(found[it], now[it]) }
                .map { details[it] }

    val same
        get() = news.isEmpty()

    val missing
        get() = now.all { it.empty }

    private fun same(a: Held, b: Held) =
        if (details[0].kind == Detail.Kind.LIST) a.all.toSet() == b.all.toSet() else a == b
}

@Immutable
data class FindState(
    val book: Book?,
    val loaded: Part<Unit>,
    val may: Boolean,
    val saving: Boolean,
    val title: String,
    val author: String,
    val isbn: String,
    /** All providers the server supports, and the selected ones. */
    val sites: List<String>,
    val on: Set<String>,
    /** Providers of the last search. */
    val asked: Set<String>,
    val results: Finding<Found>,
    val only: String?,
    val chosen: Found?,
    val rows: List<Compared>,
    val taken: Set<Detail>,
    val cover: Boolean,
) {
    val silent
        get() = asked.filter { a -> results.found.none { it.site.equals(a, true) } }

    val shown
        get() = results.found.filter { only == null || it.site.equals(only, true) }

    /** The result with the most data among those whose title matches the search. */
    val best
        get() =
            results.found.filter { it.title.equals(title.trim(), true) }.maxByOrNull { it.weight }

    val ticked
        get() = taken.size + if (cover) 1 else 0
}

/**
 * Searches other providers for metadata through the server and lets the user choose what to take.
 * Only the chosen values are saved, all at once.
 */
class FindViewModel(val id: Long, private val shell: ShellViewModel) : ViewModel() {
    private val api: Api?
        get() = if (id > 0) shell.api else null

    private val page =
        MutableStateFlow(
            Books.find(id).let { b ->
                FindState(
                    b,
                    if (api == null) Part.NoServer else Part.Waiting,
                    true,
                    false,
                    b?.title ?: "",
                    b?.authors?.firstOrNull() ?: "",
                    "",
                    emptyList(),
                    emptySet(),
                    emptySet(),
                    Finding(running = false),
                    null,
                    null,
                    emptyList(),
                    emptySet(),
                    false,
                )
            }
        )
    val state: StateFlow<FindState> = page.asStateFlow()
    private var run = 0

    private class Start(val may: Boolean, val book: Book, val sites: List<Provider>)

    init {
        load()
    }

    override fun onCleared() {
        run++
    }

    private fun set(f: (FindState) -> FindState) {
        page.value = f(page.value)
    }

    private fun problem(e: Exception) {
        set { it.copy(saving = false) }
        shell.problem(e)
        if (e is SignedOut) set { it.copy(loaded = Part.NoServer) }
    }

    fun load() {
        val a = api ?: return
        set { it.copy(loaded = Part.Waiting) }
        Work.run(
            {
                val may = a.permissions().mayEditDetails
                Start(may, a.book(id), if (may) a.providers() else emptyList())
            },
            { e ->
                if (e is SignedOut) problem(e) else set { it.copy(loaded = Part.Failed(said(e))) }
            },
        ) { x ->
            val on = x.sites.filter { it.enabled }.map { it.name }.toSet()
            set {
                it.copy(
                    book = x.book,
                    loaded = Part.Here(Unit),
                    may = x.may,
                    title = x.book.title,
                    author = x.book.authors.firstOrNull() ?: "",
                    sites = x.sites.map { s -> s.name },
                    on = on,
                )
            }
            if (x.may && on.isNotEmpty()) search()
        }
    }

    fun title(s: String) = set { it.copy(title = s) }

    fun author(s: String) = set { it.copy(author = s) }

    fun isbn(s: String) = set { it.copy(isbn = s) }

    fun only(site: String?) = set { it.copy(only = site) }

    fun site(name: String, on: Boolean) = set {
        it.copy(on = if (on) it.on + name else it.on - name)
    }

    fun search() {
        val a = api ?: return
        val s = page.value
        if (s.on.isEmpty()) return
        val mine = ++run
        // Providers in the server's order.
        val ask =
            JSONObject()
                .put("bookId", id)
                .put("providers", JSONArray(s.sites.filter { it in s.on }))
                .put("title", s.title.trim())
                .put("author", s.author.trim())
                .put("isbn", s.isbn.filter { it.isLetterOrDigit() })
        set { it.copy(results = Finding(), only = null, asked = s.on) }
        fun told(f: (Finding<Found>) -> Finding<Found>) {
            if (mine == run) set { it.copy(results = f(it.results)) }
        }
        Work.run(
            {
                a.stream("/api/v1/books/$id/metadata/prospective", ask) { o ->
                    Work.toScreen { told { it.copy(found = it.found + Found(o, it.found.size)) } }
                    mine == run
                }
            },
            { e ->
                told { it.copy(running = false, failed = Part.Failed(said(e))) }
                if (e is SignedOut) problem(e)
            },
        ) {
            told { it.copy(running = false) }
        }
    }

    // ---- Comparison

    fun choose(f: Found) {
        val b = page.value.book ?: return
        val m = b.details
        val rows =
            lines
                .map { l ->
                    Compared(
                        l,
                        l[0].label,
                        l.map { held(m, it) },
                        l.map { held(f.json, it) },
                        l.any { locked(m, it.key) },
                    )
                }
                .filter { r -> r.found.any { !it.empty } }
        set { it.copy(chosen = f, rows = rows, cover = false) }
        takeMissing()
    }

    /** Takes only fields the book lacks. Locked fields are taken only when ticked individually. */
    fun takeMissing() = set { s ->
        s.copy(
            taken = s.rows.filter { !it.same && it.missing && !it.locked }.map { it.id }.toSet(),
            cover = false,
        )
    }

    fun takeAll() = set { s ->
        s.copy(
            taken = s.rows.filter { !it.same && !it.locked }.map { it.id }.toSet(),
            cover =
                s.chosen?.cover != null &&
                    s.book?.details?.let { !locked(it, EditViewModel.COVER) } == true,
        )
    }

    fun take(r: Compared) = set {
        it.copy(taken = if (r.id in it.taken) it.taken - r.id else it.taken + r.id)
    }

    fun takeCover() = set { it.copy(cover = !it.cover) }

    /** [done] is called once the server has the selected values. */
    fun save(done: () -> Unit) {
        val a = api ?: return
        val s = page.value
        val f = s.chosen ?: return
        if (s.saving || s.ticked == 0) return
        val change = LinkedHashMap<Detail, Any>()
        for (r in s.rows) if (r.id in s.taken) for (d in r.news) change[d] = f.json.get(d.key)
        set { it.copy(saving = true) }
        Work.run(
            {
                if (change.isNotEmpty()) a.saveDetails(id, change.mapKeys { it.key.key })
                // The details are already saved here, so a failed cover download must not look like
                // nothing was saved.
                val trouble =
                    if (s.cover)
                        try {
                            a.coverFromUrl(id, f.cover!!)
                            null
                        } catch (e: SignedOut) {
                            throw e
                        } catch (e: Exception) {
                            if (change.isEmpty()) throw e else e
                        }
                    else null
                a.book(id) to trouble
            },
            ::problem,
        ) { (b, trouble) ->
            s.book?.let(Covers::forget)
            Covers.forget(b)
            Library.replace(b.withOwnPlace())
            set { it.copy(saving = false, book = b) }
            val left = refused(change, b)
            shell.tell(
                if (trouble != null) Message(Res.string.compare_no_cover)
                else if (left.isNotEmpty())
                    Message(Res.string.edit_not_taken, with = arrayOf(left.size))
                else Message(Res.string.edit_saved)
            )
            done()
        }
    }

    private companion object {
        /** Title, series and description first; other sites' IDs last. */
        val lines: List<List<Detail>> =
            listOf(
                listOf(Detail.TITLE),
                listOf(Detail.SUBTITLE),
                listOf(Detail.AUTHORS),
                listOf(Detail.SERIES, Detail.NUMBER, Detail.TOTAL),
            ) + Detail.entries.filter { it > Detail.TOTAL }.map { listOf(it) }
    }
}
