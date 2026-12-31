package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What happens to a field of several books. [ADD] is only for lists. */
enum class How {
    ADD,
    SET,
    EMPTY,
}

/** The change wanted for one field. */
@Immutable
data class Wish(val held: Held, val how: How) {
    val any
        get() = how == How.EMPTY || !held.empty
}

/** Editing the same fields in several books, and what the server needs for it. */
object Many {
    /**
     * The server's names for a field: of the value, of the flag that empties it, and for a list of
     * the flag that adds to it.
     */
    private class Names(val value: String, val clear: String, val add: String? = null)

    private val names =
        linkedMapOf(
            Detail.AUTHORS to Names("authors", "clearAuthors", "mergeCategories"),
            Detail.SERIES to Names("seriesName", "clearSeriesName"),
            Detail.TOTAL to Names("seriesTotal", "clearSeriesTotal"),
            Detail.GENRES to Names("genres", "clearGenres", "mergeCategories"),
            Detail.TAGS to Names("tags", "clearTags", "mergeTags"),
            Detail.MOODS to Names("moods", "clearMoods", "mergeMoods"),
            Detail.PUBLISHER to Names("publisher", "clearPublisher"),
            Detail.PUBLISHED to Names("publishedDate", "clearPublishedDate"),
            Detail.LANGUAGE to Names("language", "clearLanguage"),
        )

    /** The fields that can be changed in several books. */
    val details = names.keys.toList()

    /** Before anything is entered: genres and the like are added, authors replaced. */
    fun start(d: Detail) =
        if (d.kind == Detail.Kind.LIST)
            Wish(Held(emptyList()), if (d == Detail.AUTHORS) How.SET else How.ADD)
        else Wish(Held(""), How.SET)

    /** The entries, or the text, that all these books have. Null: they differ. */
    fun common(books: List<Book>, d: Detail): Held? {
        val all = books.map { held(it.details, d) }.distinct()
        if (all.size == 1) return all[0]
        if (d.kind != Detail.Kind.LIST || all.isEmpty()) return null
        return Held(all[0].all.filter { x -> all.all { x in it.all } }).takeIf {
            it.all.isNotEmpty()
        }
    }

    /**
     * The request bodies for these changes, without the books. The server has one flag for adding
     * authors and genres, so authors get a request of their own.
     */
    fun requests(wishes: Map<Detail, Wish>): List<JSONObject> {
        val all = wishes.filterValues { it.any }
        return listOf(all - Detail.AUTHORS, all.filterKeys { it == Detail.AUTHORS })
            .filter { it.isNotEmpty() }
            .map { part ->
                JSONObject().apply {
                    for ((d, w) in part) names.getValue(d).let { n ->
                        if (w.how == How.EMPTY) put(n.clear, true)
                        else {
                            put(n.value, asSent(d, w.held))
                            if (n.add != null) put(n.add, w.how == How.ADD)
                        }
                    }
                }
            }
    }

    /** Whether the book now has what was asked for. */
    fun has(b: Book, wishes: Map<Detail, Wish>) =
        wishes
            // The server's book list leaves this one out.
            .filter { (d, w) -> w.any && d != Detail.TOTAL }
            .all { (d, w) ->
                val now = held(b.details, d).all.small()
                val asked = w.held.all.small()
                when (w.how) {
                    How.EMPTY -> now.isEmpty()
                    How.ADD -> now.containsAll(asked)
                    How.SET -> now == asked
                }
            }

    private fun List<String>.small() = map {
        it.trim().lowercase()
    }
        .filter { it.isNotEmpty() }
        .toSet()

    /** In portions, because the server may also write every book's file. */
    const val PORTION = 10
}

@Immutable
data class ManyState(
    val books: List<Book>,
    val loaded: Part<Unit>,
    val may: Boolean = true,
    val saving: Boolean = false,
    val wishes: Map<Detail, Wish> = Many.details.associateWith { Many.start(it) },
    val wrong: Detail? = null,
) {
    val changes
        get() = Many.details.filter { wishes.getValue(it).any }
}

/** Editing the same fields in several books. Nothing is sent until saved. */
class ManyViewModel(private val ids: List<Long>, private val shell: ShellViewModel) : ViewModel() {
    private val page =
        MutableStateFlow(
            ManyState(
                ids.mapNotNull { Library.find(it) },
                if (shell.api == null) Part.NoServer else Part.Waiting,
            )
        )
    val state: StateFlow<ManyState> = page.asStateFlow()

    init {
        load()
    }

    /** Asks whether the user may do this. */
    fun load() {
        val a = shell.api ?: return
        page.value = page.value.copy(loaded = Part.Waiting)
        Work.run({ a.permissions().mayEditMany }, ::failed) {
            page.value = page.value.copy(may = it, loaded = Part.Here(Unit))
        }
    }

    private fun failed(e: Exception) {
        page.value =
            page.value.copy(loaded = if (e is SignedOut) Part.NoServer else Part.Failed(said(e)))
        if (e is SignedOut) shell.problem(e)
    }

    fun wish(d: Detail, w: Wish) {
        val s = page.value
        page.value =
            s.copy(wishes = s.wishes + (d to w), wrong = if (s.wrong == d) null else s.wrong)
    }

    /** Whether everything typed can be sent. If not, marks the field and says so. */
    fun fits(): Boolean {
        val s = page.value
        val wrong =
            s.changes.firstOrNull {
                val w = s.wishes.getValue(it)
                w.how != How.EMPTY && asSent(it, w.held) == null
            } ?: return true
        page.value = s.copy(wrong = wrong)
        shell.tell(Message(Res.string.edit_wrong))
        return false
    }

    /** [done] is called once the server has answered and the library is up to date. */
    fun save(done: () -> Unit) {
        val a = shell.api ?: return
        val s = page.value
        if (s.saving || s.changes.isEmpty() || !fits()) return
        page.value = s.copy(saving = true)
        fun over(e: Exception) {
            page.value = page.value.copy(saving = false)
            shell.problem(e)
        }
        Work.run(
            {
                ManyUndo.remember(a, s.books, s.wishes)
                for (part in ids.chunked(Many.PORTION)) for (r in Many.requests(s.wishes)) a
                    .editMany(
                        part,
                        r,
                    )
            },
            {
                over(it)
                // Some of the books may have been changed.
                if (it !is SignedOut) shell.refresh()
            },
        ) {
            // The server does not report books it could not change.
            Library.refresh(a, ::over) {
                val books = ids.mapNotNull { Library.find(it) }
                val changed = books.count { Many.has(it, s.wishes) }
                page.value = page.value.copy(saving = false, books = books)
                shell.tell(
                    Message(
                        Res.string.many_partly,
                        with = arrayOf(changed, books.size),
                        action = Res.string.undo,
                    ) {
                        ManyUndo.run(shell)
                    }
                )
                shell.chosen.value = null
                done()
            }
        }
    }
}
