package io.github.wotevu.bookcradle.page

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Cfi
import io.github.wotevu.bookcradle.core.Chapter
import io.github.wotevu.bookcradle.core.Format
import io.github.wotevu.bookcradle.core.Lru
import io.github.wotevu.bookcradle.core.Mark
import io.github.wotevu.bookcradle.core.Preview
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.beside
import io.github.wotevu.bookcradle.core.text
import io.github.wotevu.bookcradle.time.millis
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * What the page of an open book shows and how it moves. It shows one chapter at a time, scrolled or
 * page by page; in endless scrolling the neighbors follow above and below. [ReadingPage] draws it
 * and passes on what fingers, mouse and keys do.
 */
@Stable
class PageState(
    private val scope: CoroutineScope,
    fonts: FontFamily.Resolver,
    var host: Host = object : Host {},
) {
    /** What the page tells the screen around it. Places on the screen are in pixels. */
    interface Host {
        fun act(a: Act) {}

        fun link(href: String) {}

        fun picture(href: String) {}

        fun mark(m: Mark, box: Rect) {}

        /** Text was selected at [box]; null when nothing is selected any more. */
        fun selected(box: Rect?) {}

        fun moved() {}

        fun chapterShown() {}

        fun failed(e: Exception) {}

        fun touched() {}

        /** Gestures during read aloud and automatic scrolling. True if this one was used. */
        fun special(gesture: Gesture): Boolean = false

        /** Whether lifting the finger now would end them. */
        fun leaving(on: Boolean) {}

        fun brightness(change: Float) {}

        fun fontSize(change: Float) {}

        fun fontSizeDone() {}

        /** Two fingers move up ([steps] above 0) or down while the text moves by itself. */
        fun faster(steps: Int) {}

        fun fasterDone() {}

        /**
         * During read aloud, a touch on the text picks the sentence to read; [done] when the finger
         * lifts. True if this was used.
         */
        fun pointed(letter: Int, done: Boolean): Boolean = false

        /** The top right corner was tapped. */
        fun corner() {}

        /** A page moves at [speed] pages per second; [turned] is called when it stops. */
        fun turning(speed: Float) {}

        fun turned() {}

        /** Another page is shown, however it was turned. */
        fun paged() {}

        /** How full the battery is, in percent; null without one. */
        fun battery(): Int? = null
    }

    enum class Gesture {
        TAP,
        UP,
        DOWN,
        LEFT,
        RIGHT,
    }

    /** Sizes of text are in pixels here, so the density is 1. */
    private val measurer = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, 0)
    /** For the few short texts at the edge of the page, which hardly change. */
    internal val small = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, 16)

    var session: Session? = null
        private set

    internal var paper by mutableStateOf<Paper?>(null)
    /** The line where automatic scrolling uncovers the next page. */
    internal var edge = Color.Unspecified

    var style by mutableStateOf<PageStyle?>(null)
        private set

    private var hyphens: Hyphens? = null
    internal var gallery: Gallery? = null
        private set

    /** Changes when something came that the page can now show. */
    internal var news by mutableIntStateOf(0)

    var page by mutableStateOf<Laid?>(null)
        private set

    /** How far the chapter is scrolled, in pixels. */
    var y by mutableIntStateOf(0)
        private set

    /** The page starts with a whole line, so its last line is not to be cut either. */
    internal var settled by mutableStateOf(true)
        private set

    var waiting by mutableStateOf(false)
        private set

    // Marks on the text, as letters of the chapter shown.
    var spoken by mutableStateOf<IntRange?>(null)
    var found by mutableStateOf<IntRange?>(null)
    var selection by mutableStateOf<IntRange?>(null)
        internal set

    /** Automatic scrolling that uncovers the next page from the top; below 0 it is off. */
    var blind by mutableFloatStateOf(-1f)
    /** A single word instead of the page, for reading word by word. */
    var word by mutableStateOf<String?>(null)
    var rulerY by mutableFloatStateOf(-1f)
    /** Read aloud or automatic scrolling is on, and gestures are for them. */
    var autoRunning = false

    private val laid = Lru<Int, Laid>(8)

    /** A place to go to, see [show]. */
    private class Way(val chapter: Int, val there: () -> Unit, val place: (Laid) -> Int)

    private var pending: Way? = null
    private var ticket = 0

    val chapter
        get() = page?.chapter

    val index
        get() = page?.chapter?.index ?: pending?.chapter ?: 0

    fun open(s: Session) {
        session = s
        gallery = Gallery(s, scope) { news++ }
        s.marks.changed = {
            marksHere.clear()
            news++
        }
        marksHere.clear()
        laid.clear()
        page = null
        y = 0
    }

    // ---- Sizes

    var size by mutableStateOf(IntSize.Zero)
        private set

    var top0 by mutableIntStateOf(0)
        private set

    var bottom0 by mutableIntStateOf(0)
        private set

    val width
        get() = size.width

    val height
        get() = size.height

    /** The page has another size, or other parts of it are covered by the system. */
    fun place(size: IntSize, top: Int, bottom: Int) {
        if (size == this.size && top == top0 && bottom == bottom0) return
        this.size = size
        top0 = top
        bottom0 = bottom
        relay()
    }

    /**
     * Settings of what is around the text changed, so the text may have more or less room. Pages
     * begin with a whole line, unlike a text that was scrolled.
     */
    internal fun resettle() {
        if (page?.let(::right) == false || !flows && !settled) renew()
    }

    internal fun dp(n: Float) = n * (style?.density ?: 1f)

    internal fun dp(n: Int) = dp(n.toFloat()).whole()

    internal val columns
        get() = if (S.dualPage() && (!S.dualLandscapeOnly() || width > height)) 2 else 1

    internal val left
        get() = dp(S.marginLeft())

    internal val gap
        get() = if (columns == 2) dp(32) else 0

    val columnWidth
        get() = ((width - dp(S.marginRight()) - left - gap) / columns).coerceAtLeast(1)

    internal val statusRow
        get() = dp(17)

    internal val bar
        get() = S.miniBar() && !plain

    internal val timeRow
        get() = S.timeLeft() && !S.timeLeftBarOnly() && !plain

    /** The publisher's style shows nothing but the text. */
    private val plain
        get() = Preview.on

    internal val statusHeight
        get() = (if (timeRow) statusRow else 0) + (if (bar) statusRow + dp(S.barMargin()) else 0)

    /** The name of the chapter can be at the other edge than the status line. */
    private fun nameRow(top: Boolean) =
        if (bar && S.barChapter() && S.barChapterTop() == top && S.barOnTop() != top)
            statusRow + dp(S.barChapterMargin())
        else 0

    internal val areaTop
        get() =
            top0 + dp(S.marginTop()) + (if (S.barOnTop()) statusHeight else dp(2)) + nameRow(true)

    internal val areaBottom
        get() =
            height -
                bottom0 -
                dp(S.marginBottom()) -
                (if (S.barOnTop()) dp(4) else statusHeight + dp(3)) -
                nameRow(false)

    val room
        get() = (areaBottom - areaTop).coerceAtLeast(1)

    /** Space between two chapters in endless scrolling. */
    internal val seam
        get() = dp(44)

    // ---- Laying out

    /** With two columns there is nothing to scroll, so pages are turned instead. */
    internal val reading: ReadingMode
        get() =
            ReadingMode.now.let {
                if (it == ReadingMode.SCROLL && columns > 1) ReadingMode.LEFT_TO_RIGHT else it
            }

    /** The text scrolls; with [endless] from one chapter into the next. */
    internal val flows
        get() = !reading.pages

    internal val endless
        get() = flows && S.endless()

    private val turnKind
        get() = if (flows) 0 else ReadingMode.flip

    /** The layout of a chapter, if it is here and still right. */
    internal fun here(i: Int): Laid? {
        val s = session ?: return null
        if (i !in s.contents.spine.indices) return null
        return laid.get(i)?.takeIf { it.chapter === s.ready(i) && right(it) }
    }

    private fun right(l: Laid) =
        l.style === style && l.width == columnWidth && l.room == room && l.columns == columns

    private suspend fun lay(i: Int, hurry: Boolean): Laid {
        val s = session!!
        val c = withContext(beside) { s.load(i) }
        while (true) {
            laid.get(i)?.let { if (it.chapter === c && right(it)) return it }
            val st = style!!
            if (S.hyphenate() && hyphens == null)
                hyphens = Hyphens.of(s.book.details.text("language"))
            var at = TimeSource.Monotonic.markNow()
            val l =
                st.lay(
                    c,
                    columnWidth,
                    room,
                    columns,
                    measurer,
                    if (S.hyphenate()) hyphens else null,
                    gallery!!::size,
                ) {
                    // A few milliseconds at a time, so that the screen keeps moving.
                    if (at.elapsedNow().inWholeMilliseconds >= 5) {
                        yield()
                        while (!hurry && turn != null) delay(16)
                        at = TimeSource.Monotonic.markNow()
                    }
                }
            if (right(l)) {
                laid.put(i, l)
                return l
            }
        }
    }

    /**
     * Goes to chapter [i]; [place] finds the place in it. The old page stays until the chapter is
     * laid out. [there] is called when the new one has taken its place.
     */
    fun show(
        i: Int,
        turn: Int = 0,
        kind: Int = turnKind,
        there: () -> Unit = {},
        place: (Laid) -> Int,
    ) {
        val s = session ?: return
        if (i !in s.contents.spine.indices) return
        val mine = ++ticket
        if (size == IntSize.Zero || style == null) {
            pending = Way(i, there, place)
            return
        }
        val now = here(i)
        if (now != null) {
            waiting = false
            put(now, place(now), turn, kind, there)
            return
        }
        waiting = true
        pending = Way(i, there, place)
        scope.launch {
            try {
                val l = lay(i, true)
                if (mine != ticket) return@launch
                waiting = false
                pending = null
                put(l, place(l), turn, kind, there)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (mine == ticket) {
                    waiting = false
                    host.failed(e)
                }
            }
        }
    }

    private fun put(l: Laid, at: Int, turn: Int, kind: Int, there: () -> Unit) {
        val from = page
        val fromY = y
        val old = if (turn != 0 && kind != 0 && !S.eink() && from != null) snap() else null
        land(l, at)
        there()
        if (old != null) play(Turn(turn > 0, from!!, fromY, l, y, old, shot(), kind))
    }

    private fun land(l: Laid, at: Int) {
        val fresh = page?.chapter !== l.chapter
        page = l
        pending = null
        y = at.coerceIn(0, max(0, l.height - 1))
        settled = true
        blind = -1f
        if (fresh) {
            selection = null
            found = null
            spoken = null
            host.selected(null)
            arrived()
        }
        moved()
    }

    private fun arrived() {
        host.chapterShown()
        session?.ahead(index)
        layAhead(index)
    }

    /** Lays out the neighbors, so that turning a page or scrolling on does not have to wait. */
    private fun layAhead(i: Int) {
        val s = session ?: return
        for (n in listOf(i + 1, i - 1, i + 2)) if (n in s.contents.spine.indices && here(n) == null)
            scope.launch {
                try {
                    lay(n, false)
                    news++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {}
            }
    }

    private var again = false
    private var restyling: Job? = null

    /** The settings changed. The text at the top of the page stays there. */
    fun restyle(new: PageStyle) {
        if (new === style) return
        val first = style == null
        style = new
        if (first) relay() else renew()
    }

    /** The text itself changed, by other replacements for one. */
    fun rebuild() {
        val p = page ?: return
        val place = p.chapter.toBook(p.firstLetter(y))
        session?.forget()
        show(index, 0, 0) { it.top(it.chapter.toPage(place.first, place.second)) }
    }

    private fun relay() {
        if (size == IntSize.Zero || style == null) return
        val p = pending
        if (p != null) show(p.chapter, 0, 0, p.there, p.place) else renew()
    }

    /**
     * Lays the chapter out anew. While a slider is moved this is asked for all the time: then the
     * next one begins when the last one is on the screen.
     */
    private fun renew() {
        if (page == null) return
        again = true
        if (restyling?.isActive == true) return
        restyling = scope.launch {
            while (again) {
                again = false
                val p = page ?: return@launch
                val mine = ticket
                val l =
                    try {
                        lay(p.chapter.index, true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        host.failed(e)
                        return@launch
                    }
                if (mine != ticket || page !== p) return@launch
                stopTurn()
                // Asked only now, because the page may have been turned meanwhile.
                val place = p.chapter.toBook(p.firstLetter(y))
                land(l, l.top(l.chapter.toPage(place.first, place.second)))
                layAhead(index)
            }
        }
    }

    // ---- Moving

    fun goLetter(i: Int, letter: Int, turn: Int = 0) = show(i, turn) { it.top(letter) }

    /** Turns a page, or scrolls one page on. */
    fun down(kind: Int = turnKind) {
        val p = page ?: return
        stop()
        val next = after(p)
        if (next == null) chapterBy(1, kind) else turnTo(next, true, kind)
    }

    fun up(kind: Int = turnKind) {
        val p = page ?: return
        stop()
        if (y <= 0) {
            if (index > 0) show(index - 1, -1, kind) { it.end }
            return
        }
        turnTo(ahead(p), false, kind)
    }

    private fun further(p: Laid, from: Int): Int {
        var to = from
        repeat(columns) { to = p.next(to) }
        return to
    }

    /** Where the next page starts; null at the end of the chapter. */
    private fun after(p: Laid): Int? {
        var next = further(p, y)
        if (next >= p.height) return null
        if (S.keepLine()) next = p.lineTop(max(0, p.lineAt(next) - 1)).coerceAtLeast(y + 1)
        if (S.trimTop()) {
            var l = p.lineAt(next)
            while (l < p.last && p.blank(l)) l++
            next = p.lineTop(l)
        }
        return next
    }

    private fun ahead(p: Laid): Int = if (y > p.height) p.pages.last() else p.before(y)

    /**
     * The first letter of the next (1) or previous (-1) page; null if that is in another chapter.
     */
    fun pageStart(n: Int): Int? {
        val p = page ?: return null
        val top =
            when {
                n > 0 -> further(p, y).takeIf { it < p.height } ?: return null
                y <= 0 -> return null
                else -> ahead(p)
            }
        return p.lineStart(p.lineAt(top))
    }

    /** The first letter of the last page of a chapter that is laid out. */
    fun lastPageStart(i: Int): Int? = here(i)?.let { it.lineStart(it.lineAt(it.pages.last())) }

    /** The first letters of all pages of the chapter. */
    fun pageLetters(): IntArray =
        page?.let { p -> IntArray(p.pages.size) { p.lineStart(p.lineAt(p.pages[it])) } }
            ?: IntArray(0)

    fun chapterBy(n: Int, kind: Int = turnKind) {
        val i = index + n
        if (i in (session ?: return).contents.spine.indices) show(i, n, kind) { 0 }
    }

    fun line(n: Int) {
        val p = page ?: return
        stop()
        val l = p.lineAt(y) + n
        if (l < 0) up()
        else if (l > p.last) down()
        else {
            y = p.lineTop(l)
            settled = true
            moved()
        }
    }

    private fun turnTo(to: Int, forward: Boolean, kind: Int) {
        val p = page ?: return
        val from = y
        val old = if (kind != 0 && !S.eink()) snap() else null
        if (to != y) host.paged()
        y = to
        settled = true
        blind = -1f
        if (old != null) play(Turn(forward, p, from, p, to, old, shot(), kind))
        moved()
    }

    /** Turns the page if these letters are not all on it, for read aloud and search results. */
    fun reveal(range: IntRange, turn: Boolean = true) {
        val p = page ?: return
        val top = p.top(range.first)
        if ((top < y || p.top(range.last) >= further(p, y)) && top != y)
            turnTo(top, top > y, if (turn) turnKind else 0)
    }

    /** The first letter on the page. */
    var first = 0
        private set

    private var lastMove = 0L

    /** Call when the page has come to rest. */
    internal fun moved() {
        val p = page ?: return
        val s = session ?: return
        val letter = p.firstLetter(y)
        val now = millis()
        val read = letter - first
        if (lastMove > 0 && now - lastMove in 1500..300_000 && read in 1..8000)
            s.read((now - lastMove) / 1000, read.toLong(), percent())
        first = letter
        lastMove = now
        s.moved(p.chapter, letter, percent())
        host.moved()
    }

    fun percent(): Float = page?.let { percent(it, y) } ?: session?.book?.percent ?: 0f

    /** The same for a page that is only being turned to. */
    internal fun percent(p: Laid, y: Int): Float {
        val s = session ?: return 0f
        val i = p.chapter.index
        val end = if (flows) atEnd(p, y) else i == s.count - 1 && p.pageAt(y) == p.pages.size - 1
        return if (end) 100f else s.percent(i, y / p.height.toFloat())
    }

    /** The last line of the book is in view; its last chapter may be a short one further down. */
    private fun atEnd(p: Laid, y: Int): Boolean {
        var below = p.height - y
        var i = p.chapter.index
        val last = session!!.count - 1
        while (endless && i < last && below < room) below +=
            seam + (here(++i) ?: return false).height
        return i == last && below <= room + p.style.lineExtra
    }

    /** The page this is in the whole book, and how many there are: a good guess. */
    internal fun totalPages(p: Laid, y: Int): Pair<Int, Int> {
        val s = session!!
        val per = (p.chapter.text.length / p.pages.size.toFloat()).coerceAtLeast(200f)
        var all = 0
        var before = 0
        for (i in 0 until s.count) {
            val here = i == p.chapter.index
            val n = if (here) p.pages.size else max(1, ceil(s.lettersIn(i) / per).toInt())
            if (i < p.chapter.index) before += n
            all += n
        }
        return before + p.pageAt(y) + 1 to all
    }

    /** A minute has passed, which the clock at the edge of the page shows. */
    fun minute() {
        news++
    }

    // ---- Turning a page

    /** A page being turned: from where to where, a picture of both, and how far it is. */
    internal class Turn(
        val next: Boolean,
        val from: Laid,
        val fromY: Int,
        val to: Laid,
        val toY: Int,
        val old: ImageBitmap,
        val new: ImageBitmap,
        val kind: Int,
    ) {
        /** From 0, not turned, to 1. */
        var t by mutableFloatStateOf(0f)
        /**
         * How far the held corner is lifted, as a part of the height; below 0 if it is not held.
         */
        var lift by mutableFloatStateOf(-1f)
        var top = false
        val lifted
            get() = if (lift < 0) Flips.lift(t) else lift
    }

    internal var turn by mutableStateOf<Turn?>(null)
        private set

    /** Moves the page while no finger holds it, towards [goal]. */
    private var running: Job? = null
    private var goal = 1f

    private fun snap(): ImageBitmap {
        stopTurn()
        return shot()
    }

    private fun shot(): ImageBitmap = pictureOf(this)

    private fun stopTurn() {
        running?.cancel()
        running = null
        turn = null
    }

    private fun play(u: Turn) {
        turn = u
        run(u, 1f, Flips.time(u.kind))
    }

    private fun run(u: Turn, to: Float, time: Long) {
        val from = u.t
        val lift = u.lift
        goal = to
        running = scope.launch {
            var before = from
            var at = TimeSource.Monotonic.markNow()
            animate(0f, 1f, animationSpec = tween(time.toInt(), easing = slowing)) { s, _ ->
                u.t = from + (to - from) * s
                // The corner sinks back to its edge, but the page stays curled until the end.
                if (lift >= 0) u.lift = max(lift * (1 - s), Flips.lift(u.t) * .4f)
                val ms = at.elapsedNow().inWholeMilliseconds
                if (ms > 0) {
                    if (reading.pages) host.turning((u.t - before) * 1000 / ms)
                    before = u.t
                    at = TimeSource.Monotonic.markNow()
                }
            }
            running = null
            turn = null
            if (reading.pages) host.turned()
        }
    }

    // A finger on the page

    /** The page on the other side; null at the ends of the book or if it is not here yet. */
    private fun beside(next: Boolean): Pair<Laid, Int>? {
        val p = page ?: return null
        return if (next) after(p)?.let { p to it } ?: here(index + 1)?.let { it to 0 }
        else if (y > 0) p to ahead(p) else here(index - 1)?.let { it to it.end }
    }

    private fun goTo(l: Laid, at: Int) {
        if (l !== page) land(l, at)
        else if (y != at) {
            host.paged()
            y = at
            settled = true
            moved()
        }
    }

    /**
     * How far the page was when the finger caught it: above 0 towards the next page, below towards
     * the previous one.
     */
    private var heldAt = 0f
    private var heldLift = 0f
    private var caught = false
    private var heldSince = TimeSource.Monotonic.markNow()

    /** A finger came down. If a page is on its way, the finger takes hold of it. */
    internal fun catches(): Boolean {
        caught = false
        heldAt = 0f
        heldLift = 0f
        heldSince = TimeSource.Monotonic.markNow()
        val u = turn ?: return false
        if (flows || running == null || (if (goal == 1f) u.t else 1 - u.t) > .6f) return false
        running?.cancel()
        running = null
        heldAt = if (u.next) u.t else -u.t
        heldLift = u.lifted
        caught = true
        return true
    }

    /** The page follows the finger from [down], moved by [along] pixels towards the next page. */
    internal fun hold(down: Offset, at: Offset, along: Float) {
        val kind = turnKind
        if (kind == 0 || S.eink()) return
        val far = heldAt + along / width
        val next = far > 0
        var u = turn
        if (u == null || u.next != next) {
            if (u != null) {
                if (abs(far) * width < dp(2)) {
                    u.t = 0f
                    return
                }
                goTo(u.from, u.fromY)
            }
            val (l, to) =
                beside(next)
                    ?: run {
                        turn = null
                        return
                    }
            val p = page!!
            u =
                Turn(next, p, y, l, to, u?.old ?: pictureOf(this), pictureOf(this, l, to), kind)
                    .also { it.top = down.y < height * .33f }
            turn = u
            if (!caught) heldLift = 0f
        }
        val before = u.t
        u.t = abs(far).coerceAtMost(1f)
        val up = (down.y - at.y) / height * (if (u.top) -1 else 1)
        // A finger that only moves sideways still lifts the corner a little.
        u.lift = (heldLift + up * 1.25f + min(u.t * .5f, .07f) * (1 - u.t)).coerceIn(0f, .6f)
        val ms = heldSince.elapsedNow().inWholeMilliseconds
        if (ms > 0) {
            host.turning((u.t - before) * 1000 / ms)
            heldSince = TimeSource.Monotonic.markNow()
        }
    }

    /**
     * The finger let go: the page goes on or back. [along] and [speed] are towards the next page,
     * in pixels and pixels per second.
     */
    internal fun letGo(along: Float, speed: Float, cancelled: Boolean = false) {
        val u = turn
        if (u == null) {
            if (!cancelled && abs(along) > dp(40)) if (along > 0) down() else up()
            return
        }
        val fast = dp(250)
        val push = if (u.next) speed else -speed
        val on =
            if (cancelled) page === u.to && y == u.toY
            else push > -fast && (push > fast || u.t > .3f)
        if (on) goTo(u.to, u.toY) else goTo(u.from, u.fromY)
        val rest = if (on) 1 - u.t else u.t
        val time =
            min(
                Flips.time(u.kind) * (.35f + rest * .65f),
                rest * width / max(abs(speed), 1f) * 2200,
            )
        run(u, if (on) 1f else 0f, time.toLong().coerceIn(110, 460))
    }

    /** A tap on a page that was nearly there: it is there at once. True if there was one. */
    internal fun finish(): Boolean {
        if (!caught) return false
        if (goal == 1f) turn?.let { goTo(it.to, it.toY) }
        stopTurn()
        return true
    }

    // ---- Scrolling

    private var flowRest = 0f
    private var flinging: Job? = null
    internal val ring = PullRing { dp(it) }
    /** Changes when the ring does. */
    internal var pulled by mutableIntStateOf(0)

    val gliding
        get() = flinging?.isActive == true

    /** Stops everything that moves by itself. */
    fun stop() {
        flinging?.cancel()
        flinging = null
        stopTurn()
    }

    /** Scrolls by [d] pixels. False if there is nothing more in that direction. */
    internal fun flow(d: Float): Boolean {
        val p = page ?: return false
        settled = false
        flowRest += d
        val n = flowRest.toInt()
        flowRest -= n
        return n == 0 || place(p, y + n)
    }

    /**
     * Scrolls with the finger. At the end of a chapter that is scrolled on its own the text stops,
     * and pulling on closes a ring.
     */
    internal fun drag(d: Float) {
        if (endless) {
            flow(d)
            return
        }
        val rest = ring.consume(d)
        if (rest != 0f) {
            val from = y + flowRest
            flow(rest)
            val over = from + rest - (y + flowRest)
            if (abs(over) >= 1f) ring.add(over)
        }
        ring.update()
        pulled++
    }

    /** The finger let go while scrolling at [speed] pixels per second. */
    internal fun fling(speed: Float) {
        val go = if (ring.closed) (if (ring.pull > 0) 1 else -1) else 0
        val edge = ring.pull != 0f
        ring.reset()
        pulled++
        when {
            go > 0 -> chapterBy(1, Flips.UP)
            go < 0 && index > 0 -> show(index - 1, -1, Flips.UP) { it.end }
            !edge && abs(speed) > dp(120) -> {
                flinging = scope.launch {
                    var last = 0f
                    AnimationState(0f, speed).animateDecay(
                        splineBasedDecay(Density(style?.density ?: 1f))
                    ) {
                        val d = value - last
                        last = value
                        if (!flow(d)) cancelAnimation()
                    }
                    moved()
                }
            }
            else -> moved()
        }
    }

    /** Scrolls so that [at] of chapter [l] is at the top; it may lie outside of that chapter. */
    private fun place(l: Laid, at: Int): Boolean {
        var q = l
        var h = at
        var free = true
        fun beside(n: Int) = if (endless) here(q.chapter.index + n) else null
        fun back() {
            while (h < 0) {
                val b = beside(-1)
                if (b == null) {
                    h = 0
                    free = false
                } else {
                    h += b.height + seam
                    first += b.chapter.text.length
                    q = b
                }
            }
        }
        back()
        while (h >= q.height + seam) {
            val b = beside(1) ?: break
            h -= q.height + seam
            first -= q.chapter.text.length
            q = b
        }
        var below = q.height - h
        var n = 0
        while (below < room) {
            val b = beside(++n) ?: break
            below += seam + b.height
        }
        if (below < room) {
            h -= room - below
            free = false
            if (h < 0) back()
            // The next chapter may still be on its way: what is in view never jumps back for that.
            if (q === page && h < y && at >= y) h = y
        }
        if (q !== page) {
            page = q
            found = null
            spoken = null
            arrived()
        } else if (!free) layAhead(q.chapter.index)
        y = h
        return free
    }

    /**
     * A finger came down on a chapter further down: it becomes the current one, so that selection,
     * links and notes belong to it. Nothing moves.
     */
    internal fun stand(at: Float) {
        if (!endless || blind >= 0) return
        while (true) {
            val p = page ?: return
            val low = areaTop - y + p.height + seam
            if (at < low) return
            val q = here(p.chapter.index + 1) ?: return
            first -= p.chapter.text.length
            page = q
            y = areaTop - low
        }
    }

    /** After that, the chapter at the top is the current one again. */
    internal fun tidy() {
        val p = page ?: return
        if (flows && y < 0 && selection == null) place(p, y)
    }

    // ---- Automatic scrolling

    private var glideRest = 0f

    /** Scrolls by [d] pixels. True at the end of the chapter. */
    fun glide(d: Float): Boolean {
        if (flows) return !flow(d)
        val p = page ?: return false
        settled = false
        glideRest += d
        val n = glideRest.toInt()
        glideRest -= n
        y += n
        return y >= p.height - room / 3
    }

    fun glideDone() = moved()

    val linePitch
        get() = style?.pitch ?: 1f

    /** The next page is all uncovered. */
    fun blindEnd(): Boolean {
        val p = page ?: return true
        return blind >= min(room, p.next(y) - y)
    }

    // ---- Highlights and selection

    private val marksHere = HashMap<Chapter, List<Pair<Mark, IntRange>>>()

    internal fun marksOf(c: Chapter): List<Pair<Mark, IntRange>> =
        marksHere.getOrPut(c) {
            session
                ?.marks
                ?.marks
                .orEmpty()
                .filter { session?.contents?.chapter(it.cfi) == c.index }
                .mapNotNull { m ->
                    val (a, b) = Cfi.ends(m.cfi, c.paragraphs) ?: return@mapNotNull null
                    val from = c.toPage(a.first, a.second)
                    val to = c.toPage(b.first, b.second)
                    if (to > from) m to (from until to) else null
                }
        }

    /** A place on the screen as one in the text: pixels from the left of the text and its top. */
    private fun inText(p: Laid, at: Offset): Pair<Float, Int> {
        val second = columns == 2 && at.x > left + columnWidth + gap / 2
        val from = if (second) p.next(y) else y
        val x = at.x - left - if (second) columnWidth + gap else 0
        return x to (at.y - areaTop + from).toInt()
    }

    /** The letter nearest to a place on the screen; null outside of the text area. */
    fun letterAt(at: Offset): Int? {
        val p = page ?: return null
        if (at.y < areaTop || at.y > areaBottom) return null
        val (x, y1) = inText(p, at)
        return if (y1 in 0..<p.height) p.letterAt(x, y1) else null
    }

    /** The letter at this place; null beside the text. */
    internal fun letterUnder(at: Offset): Int? {
        val p = page ?: return null
        if (at.y < areaTop || at.y > areaBottom) return null
        val (x, y1) = inText(p, at)
        return p.letterUnder(x, y1)
    }

    /**
     * A link of only a few letters close to this place, such as the mark of a footnote: it is too
     * small for a finger to hit.
     */
    internal fun linkNear(at: Offset): String? {
        val near = dp(12f)
        return page
            ?.chapter
            ?.text
            ?.spans
            .orEmpty()
            .filter { it.format is Format.Link && it.to - it.from in 1..4 }
            .mapNotNull { l -> box(l.from..<l.to)?.let { l.format as Format.Link to it } }
            .filter { it.second.inflate(near).contains(at) }
            .minByOrNull { (it.second.center - at).getDistance() }
            ?.first
            ?.href
    }

    fun selectWord(at: Offset): Boolean {
        val p = page ?: return false
        // On a space or a comma the word beside it is meant.
        val word =
            listOf(0f, -8f, 8f, -16f, 16f).firstNotNullOfOrNull { x ->
                letterAt(at + Offset(dp(x), 0f))
                    ?.let { p.wordAt(it) }
                    ?.takeIf { r -> r.any { p.chapter.text[it].isLetterOrDigit() } }
            } ?: letterAt(at)?.let { p.wordAt(it) } ?: return false
        select(word)
        return true
    }

    fun select(r: IntRange?) {
        selection = r
        host.selected(r?.let { box(it) })
    }

    /** Where these letters are on the screen now. */
    fun box(r: IntRange): Rect? {
        val p = page ?: return null
        val b =
            p.bands(r, y, y + room).ifEmpty {
                return null
            }
        return Rect(
            b.minOf { it.left } + left,
            b.first().top - y + areaTop,
            b.maxOf { it.right } + left,
            b.last().bottom - y + areaTop,
        )
    }

    /** Where the handle at the start or the [end] of the selection points to. */
    internal fun handle(p: Laid, letter: Int, end: Boolean): Offset {
        val l = p.lineOf(if (end) max(0, letter - 1) else letter)
        val next = if (columns == 2) p.next(y) else Int.MAX_VALUE
        val second = p.lineTop(l) >= next
        return Offset(
            p.x(letter, end) + left + if (second) columnWidth + gap else 0,
            p.baseline(l) + p.style.size * .34f - (if (second) next else y) + areaTop,
        )
    }

    private companion object {
        val slowing = Easing { 1 - (1 - it).pow(2.8f) }
    }
}
