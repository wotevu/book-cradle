package io.github.wotevu.bookcradle.shelves

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.book.Part
import io.github.wotevu.bookcradle.book.said
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Facet
import io.github.wotevu.bookcradle.core.FacetPage
import io.github.wotevu.bookcradle.core.FacetValue
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.Picks
import io.github.wotevu.bookcradle.core.SignedOut
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.facet
import io.github.wotevu.bookcradle.core.facets
import io.github.wotevu.bookcradle.core.matching
import io.github.wotevu.bookcradle.core.shelfNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * An opened filter. [term]: what is searched in its values; [whole]: shown beyond the first few.
 */
@Immutable
data class Opened(
    val part: Part<FacetPage> = Part.Waiting,
    val term: String = "",
    val whole: Boolean = false,
    val pages: Int = 1,
)

/**
 * [found]: ids of the matching books, null while nothing is chosen or nothing has arrived yet.
 * [names]: names for values that are ids, by filter.
 */
@Immutable
data class FilterState(
    val picks: Map<String, Picks> = emptyMap(),
    val facets: Part<List<Facet>> = Part.Waiting,
    val opened: Map<String, Opened> = emptyMap(),
    val names: Map<String, Map<String, String>> = emptyMap(),
    val found: Set<Long>? = null,
    val asking: Boolean = false,
    val failed: Part.Failed? = null,
) {
    val count
        get() = picks.values.sumOf { it.count }

    val any
        get() = picks.isNotEmpty()

    fun of(key: String) = picks[key] ?: Picks()
}

/**
 * The advanced search of the Library. Everything it offers comes from the server; see
 * `core/Facets.kt`. [changed] is called when other books match.
 */
class Filtering(
    private val api: () -> Api?,
    private val signedOut: (Exception) -> Unit,
    private val changed: () -> Unit,
) {
    private val now = MutableStateFlow(FilterState())
    val state: StateFlow<FilterState> = now.asStateFlow()

    /** Answers to an earlier question are dropped. */
    private var run = 0
    private var typing: Work.Later? = null

    /** Asks for the filters; the values of a filter are asked for when it is opened. */
    fun begin() {
        now.value = now.value.copy(opened = emptyMap())
        list()
    }

    private fun list() {
        val a = api() ?: return
        val mine = run
        val picks = now.value.picks
        Work.run(
            { a.facets(picks) },
            { e ->
                if (e is SignedOut) signedOut(e)
                if (mine == run && now.value.facets !is Part.Here)
                    now.value = now.value.copy(facets = Part.Failed(said(e)))
            },
        ) {
            if (mine == run) now.value = now.value.copy(facets = Part.Here(it))
        }
    }

    fun retry() {
        if (now.value.facets !is Part.Here) {
            now.value = now.value.copy(facets = Part.Waiting)
            list()
        }
        if (now.value.any) ask()
        now.value.opened.keys.forEach(::values)
    }

    fun toggle(key: String) {
        val s = now.value
        if (key in s.opened) now.value = s.copy(opened = s.opened - key)
        else {
            now.value = s.copy(opened = s.opened + (key to Opened()))
            values(key)
        }
    }

    private fun change(key: String, by: (Opened) -> Opened): Opened? {
        val o = now.value.opened[key]?.let(by) ?: return null
        now.value = now.value.copy(opened = now.value.opened + (key to o))
        return o
    }

    /** Loads the values of an opened filter again, as many pages as are shown. */
    private fun values(key: String) {
        val a = api() ?: return
        val o = now.value.opened[key] ?: return
        val picks = now.value.picks
        val names = names(key)
        val term = o.term.takeIf { searches(o) } ?: ""
        Work.run(
            {
                var page = a.facet(key, picks, term)
                for (n in 1 until o.pages) if (page.more)
                    page =
                        a.facet(key, picks, term, n).let {
                            it.copy(values = page.values + it.values)
                        }
                page to names(a)
            },
            { e ->
                if (e is SignedOut) signedOut(e)
                change(key) {
                    if (it.part is Part.Here) it else it.copy(part = Part.Failed(said(e)))
                }
            },
        ) { (page, called) ->
            val s = now.value
            if (s.picks != picks || s.opened[key]?.term != o.term) return@run
            change(key) {
                it.copy(part = Part.Here(page.inOrderOf((it.part as? Part.Here)?.value, s.of(key))))
            }
            if (called.isNotEmpty())
                now.value = now.value.copy(names = now.value.names + (key to called))
        }
    }

    /** For filters whose values are ids: how to get their names. */
    private fun names(key: String): suspend (Api) -> Map<String, String> =
        when (key) {
            "shelf" -> { a ->
                a.shelfNames()
            }
            "library" ->
                Library.books
                    .associate { it.json.optString("libraryId") to it.library }
                    .let { l -> { l } }
            else -> { _ ->
                emptyMap()
            }
        }

    /** Whether typing in this filter is a question for the server: there is more than is here. */
    private fun searches(o: Opened) = (o.part as? Part.Here)?.value?.searches == true

    fun search(key: String, term: String) {
        val o = change(key) { it.copy(term = term, pages = 1) } ?: return
        if (!searches(o)) return
        typing?.cancel()
        typing = Work.later(TYPING) { values(key) }
    }

    fun whole(key: String) {
        change(key) { it.copy(whole = true) }
    }

    fun more(key: String) {
        change(key) { it.copy(pages = it.pages + 1) }
        values(key)
    }

    // ---- Choosing

    /** Off, included, left out, and off again. */
    fun turn(key: String, value: String) =
        set(key) { p ->
            when (value) {
                in p.include -> p.copy(include = p.include - value, exclude = p.exclude + value)
                in p.exclude -> p.copy(exclude = p.exclude - value)
                else -> p.copy(include = p.include + value)
            }
        }

    fun drop(key: String, value: String) =
        set(key) { it.copy(include = it.include - value, exclude = it.exclude - value) }

    fun all(key: String, on: Boolean) = set(key) { it.copy(all = on) }

    fun range(key: String, from: Long?, to: Long?) = set(key) { it.copy(from = from, to = to) }

    fun reset() = picks(emptyMap())

    /** Ends the search; nothing is asked any more. */
    fun clear() {
        run++
        now.value = FilterState()
    }

    private fun set(key: String, by: (Picks) -> Picks) {
        val old = now.value
        val p = by(old.of(key))
        if (p != old.of(key)) picks(if (p.any) old.picks + (key to p) else old.picks - key)
    }

    private fun picks(new: Map<String, Picks>) {
        run++
        now.value =
            now.value.copy(
                picks = new,
                found = now.value.found.takeIf { new.isNotEmpty() },
                asking = false,
                failed = null,
            )
        changed()
        if (new.isNotEmpty()) ask()
        list()
        now.value.opened.keys.forEach(::values)
    }

    /** Asks again with the same filters, after the books of the server have changed. */
    fun again() {
        if (now.value.any) ask()
    }

    private fun ask() {
        val a = api() ?: return
        val mine = ++run
        val picks = now.value.picks
        now.value = now.value.copy(asking = true, failed = null)
        Work.run(
            { a.matching(picks) },
            { e ->
                if (e is SignedOut) signedOut(e)
                if (mine == run) {
                    now.value =
                        now.value.copy(asking = false, found = null, failed = Part.Failed(said(e)))
                    changed()
                }
            },
        ) {
            if (mine == run) {
                now.value = now.value.copy(asking = false, found = it)
                changed()
            }
        }
    }

    private companion object {
        const val TYPING = 250L
    }
}

/**
 * Values keep their places when only the counts have changed, so nothing moves under a finger. A
 * chosen value stays even if the server no longer sends it, as when it has just been left out.
 */
private fun FacetPage.inOrderOf(old: FacetPage?, p: Picks): FacetPage {
    if (old == null) return this
    val here = values.map { it.value }.toSet()
    val at = old.values.withIndex().associate { (i, v) -> v.value to i }
    val kept =
        old.values.filter { it.value !in here && (it.value in p.include || it.value in p.exclude) }
    return copy(
        values =
            (values + kept.map { it.copy(count = 0) }).sortedBy { at[it.value] ?: Int.MAX_VALUE }
    )
}

/** The values to show: all that are here, and chosen ones that no book has any more. */
fun FacetPage.with(p: Picks): List<FacetValue> {
    val here = values.map { it.value }.toSet()
    return values.filter { it.count > 0 || it.value in p.include || it.value in p.exclude } +
        (p.include + p.exclude).filter { it !in here }.map { FacetValue(it, 0) }
}
