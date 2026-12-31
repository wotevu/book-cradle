package io.github.wotevu.bookcradle.reader

import androidx.compose.runtime.withFrameNanos
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.page.PageState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Automatic scrolling in one of six modes; the last one shows the book word by word. */
class AutoScroll(
    private val page: PageState,
    private val scope: CoroutineScope,
    private val stopped: () -> Unit,
) {
    var on = false
        private set

    private var paused = false
    private var last = 0L
    private var rest = 0f
    private var mode = 0
    private var word = 0
    /** How long the word shown stays, in milliseconds. */
    private var stay = 0f

    /** Lines per second, from reading pace at 1 to a fast skim at 100. */
    private val pace
        get() = .04f + S.scrollSpeed() * S.scrollSpeed() / 10000f * 1.6f

    fun start() {
        mode = S.scrollMode()
        on = true
        paused = false
        rest = 0f
        last = 0
        stay = 0f
        page.autoRunning = true
        if (mode <= 1) page.blind = 0f
        if (mode == 5) word = page.first
        scope.launch { while (on) withFrameNanos(::frame) }
    }

    /** Pauses or goes on. True if it is paused now. */
    fun toggle(): Boolean {
        paused = !paused
        last = 0
        return paused
    }

    fun stop() {
        if (!on) return
        on = false
        page.autoRunning = false
        page.blind = -1f
        page.word = null
        if (mode == 2) page.glideDone()
        if (mode == 5) page.chapter?.let { page.goLetter(it.index, word) }
        stopped()
    }

    private fun frame(now: Long) {
        if (!on) return
        if (last == 0L || paused || page.waiting || page.page == null) {
            last = now
            return
        }
        val t = ((now - last) / 1e9f).coerceAtMost(.1f)
        last = now
        val dots = t * pace * page.linePitch
        when (mode) {
            0 -> {
                page.blind += dots
                uncover()
            }
            1 ->
                every(page.linePitch, dots) {
                    page.blind += page.linePitch
                    uncover()
                }
            2 -> if (page.glide(dots)) next()
            3 -> every(page.linePitch, dots) { page.line(1) }
            4 -> every(page.room.toFloat(), dots) { page.down() }
            5 -> {
                stay -= t * 1000
                if (stay <= 0) words()
            }
        }
    }

    private fun every(way: Float, dots: Float, what: () -> Unit) {
        rest += dots
        if (rest < way) return
        rest = 0f
        what()
    }

    /** The next page is all uncovered: go on with the one after it. */
    private fun uncover() {
        if (!page.blindEnd()) return
        val before = page.y
        val i = page.index
        page.down(0)
        if (page.y == before && page.index == i && !page.waiting) stop() else page.blind = 0f
    }

    private fun next() {
        val s = page.session ?: return
        if (page.index + 1 < s.count) page.chapterBy(1) else stop()
    }

    private fun words() {
        val t = page.chapter?.text ?: return
        while (word < t.length && t[word].isWhitespace()) word++
        if (word >= t.length) {
            word = 0
            stay = 600f
            next()
            return
        }
        var end = word
        while (end < t.length && !t[end].isWhitespace()) end++
        val w = t.substring(word, end)
        page.word = w
        word = end
        val long = 1 + (w.length - 6).coerceIn(0, 10) * .07f
        val pause =
            when (w.last()) {
                in ".!?…”\"" -> 2.2f
                in ",;:—" -> 1.5f
                else -> 1f
            }
        stay += 60_000f / (120 + S.scrollSpeed() * 7) * long * pause
    }
}
