package io.github.wotevu.bookcradle.reader

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Work

/**
 * Whole-book search, starting with the open chapter. Results appear while the rest is still being
 * searched. It outlives the drawer view, so the results can be reopened.
 */
class Finder(private val a: Reading, val s: Session) {
    /** The page that is searched from. */
    interface Reading {
        val index: Int
        /** The first letter shown of that chapter. */
        val first: Int

        fun found(f: Finder, h: Hit)
    }

    /** [bold]: the range of the match within [text]. */
    class Hit(val chapter: Int, val range: IntRange, val text: String, val bold: IntRange) {
        val key = "$chapter:${range.first}"
    }

    var word by mutableStateOf(S.lastSearch())
    var hits by mutableStateOf(emptyList<Hit>())
        private set

    var busy by mutableStateOf(false)
        private set

    /** A search was run, so an empty list means no matches. */
    var asked by mutableStateOf(false)
        private set

    /** The result list's scroll position. */
    val list = LazyListState()
    private var run = 0

    fun stop() {
        run++
        busy = false
    }

    fun open(h: Hit) = a.found(this, h)

    /**
     * Reruns the search after search options change. A word still being typed is not searched yet.
     */
    fun rules() {
        if (asked && word == S.lastSearch()) search()
    }

    fun search(what: String = word) {
        if (what.isBlank()) return
        word = what
        S.lastSearch.set(what)
        S.save(S.searches, (listOf(what) + S.strings(S.searches).filter { it != what }).take(30))
        val p = pattern(what, S.searchCase(), S.searchWord())
        val mine = ++run
        hits = emptyList()
        busy = true
        asked = true
        list.requestScrollToItem(0)
        val here = a.index
        val letter = a.first
        val order =
            when {
                S.searchForward() && !S.searchBack() -> (here until s.count).toList()
                S.searchBack() && !S.searchForward() -> (0..here).toList()
                else -> s.contents.spine.indices.toList()
            }
        // Search the nearest chapters first, but keep results in book order.
        val todo = ArrayDeque(order.sortedBy { kotlin.math.abs(it - here) })
        var open = 0
        fun next() {
            if (mine != run) return
            val i = todo.removeFirstOrNull()
            if (i == null || hits.size >= 2000) {
                if (open == 0) busy = false
                return
            }
            open++
            Work.run(
                { find(i, s.read(i).text.toString(), p) },
                {
                    if (mine == run) {
                        open--
                        next()
                    }
                },
            ) { found ->
                if (mine != run) return@run
                open--
                val fit =
                    if (i != here) found
                    else
                        found.filter {
                            (!S.searchForward() || S.searchBack() || it.range.first >= letter) &&
                                (!S.searchBack() || S.searchForward() || it.range.first <= letter)
                        }
                if (fit.isNotEmpty()) {
                    val at =
                        hits.indexOfFirst { it.chapter > i }.let { if (it < 0) hits.size else it }
                    // At the top, stay there so new rows are visible; otherwise the keyed list
                    // keeps the current row in place.
                    if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0)
                        list.requestScrollToItem(0)
                    hits = hits.subList(0, at) + fit + hits.subList(at, hits.size)
                }
                next()
            }
        }
        repeat(4) { next() }
    }

    companion object {
        fun pattern(word: String, case: Boolean, whole: Boolean): Regex {
            val options = if (case) emptySet() else setOf(RegexOption.IGNORE_CASE)
            fun make(s: String) =
                Regex(
                    if (whole) "(?<![\\p{L}\\p{N}])(?:$s)(?![\\p{L}\\p{N}])" else s,
                    options,
                )
            return try {
                make(word).takeIf { !it.matches("") } ?: make(Regex.escape(word))
            } catch (_: IllegalArgumentException) {
                make(Regex.escape(word))
            }
        }

        fun find(chapter: Int, text: String, p: Regex): List<Hit> =
            p.findAll(text)
                .filter { it.value.isNotEmpty() }
                .take(300)
                .map { m ->
                    val from = m.range.first
                    val to = m.range.last + 1
                    val a = (from - 50).coerceAtLeast(0)
                    val b = (to + 70).coerceAtMost(text.length)
                    val at = from - a + if (a > 0) 1 else 0
                    Hit(
                        chapter,
                        m.range,
                        (if (a > 0) "…" else "") +
                            text.substring(a, b).replace('\n', ' ') +
                            if (b < text.length) "…" else "",
                        at until at + to - from,
                    )
                }
                .toList()
    }
}
