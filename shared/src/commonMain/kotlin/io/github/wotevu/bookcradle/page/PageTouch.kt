package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Format
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.page.PageState.Gesture
import io.github.wotevu.bookcradle.reader.Zones
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How far two fingers move for one step of the speed, in dp. */
private const val STEP = 22

/** What fingers and the mouse do to the page. [buzz] is felt when a long press begins. */
internal class PageTouch(
    private val s: PageState,
    private val scope: CoroutineScope,
    private val slop: Float,
    private val buzz: () -> Unit,
) {
    private enum class Mode {
        NONE,
        /** Down, and not yet clear what it will be. */
        WAIT,
        SCROLL,
        /** A swipe that does something of its own. */
        SIDE,
        SELECT,
        START,
        END,
        BRIGHTNESS,
        TEXT_SIZE,
        /** Two fingers, for the text size. */
        PINCH,
        /** Two fingers while the text moves by itself, for the speed. */
        SPEED,
        RULER,
        DEAD,
        SPECIAL,
        PAGE,
    }

    private var mode = Mode.NONE
    private var down = Offset.Zero
    private var last = Offset.Zero
    private var speed = VelocityTracker()
    private var anchor = 0..0
    private var apart = 0f
    /** The height of two fingers at the last step of the speed. */
    private var twoY = 0f
    /** The text was still gliding: this touch only stops it. */
    private var busy = false
    private var mouse = false
    private var long: Job? = null

    /** The letter pointed at last, while read aloud goes on. */
    private var aim: Int? = null

    suspend fun AwaitPointerEventScope.watch() {
        try {
            while (true) event(awaitPointerEvent())
        } finally {
            cancel()
        }
    }

    private fun event(e: PointerEvent) {
        if (s.page == null) return
        if (e.type == PointerEventType.Scroll) {
            wheel(e.changes.first())
            return
        }
        val on = e.changes.filter { it.pressed }
        val new = e.changes.filter { it.pressed && !it.previousPressed }
        val gone = e.changes.any { !it.pressed && it.previousPressed }
        when {
            new.isNotEmpty() && on.size == new.size && mode == Mode.NONE -> {
                val c = on.first()
                mouse = c.type == PointerType.Mouse
                if (!mouse || e.buttons.isPrimaryPressed) press(c)
            }
            new.isNotEmpty() && on.size == 2 && mode in setOf(Mode.WAIT, Mode.SCROLL) -> {
                long?.cancel()
                mode = if (s.autoRunning) Mode.SPEED else Mode.PINCH
                apart = distance(on)
                twoY = middle(on)
            }
            gone && on.isEmpty() && mode != Mode.NONE -> {
                val c = e.changes.first { !it.pressed && it.previousPressed }
                // The system took the touch away, for a gesture of its own or because of a palm.
                if (c.isConsumed) cancel()
                else {
                    long?.cancel()
                    speed.addPointerInputChange(c)
                    lift(c.position)
                    mode = Mode.NONE
                    s.tidy()
                }
            }
            on.isNotEmpty() && mode != Mode.NONE -> {
                speed.addPointerInputChange(on[0])
                move(on)
            }
        }
        e.changes.forEach { it.consume() }
    }

    private fun distance(l: List<PointerInputChange>) =
        (l[0].position - l[1].position).getDistance()

    private fun middle(l: List<PointerInputChange>) = (l[0].position.y + l[1].position.y) / 2

    private fun cancel() {
        long?.cancel()
        if (mode == Mode.PAGE) s.letGo(0f, 0f, cancelled = true)
        if (mode == Mode.SCROLL) s.moved()
        if (mode == Mode.SPECIAL) s.host.leaving(false)
        mode = Mode.NONE
        s.ring.reset()
        s.pulled++
        s.tidy()
    }

    private fun press(c: PointerInputChange) {
        val at = c.position
        aim = null
        s.host.touched()
        down = at
        last = at
        speed = VelocityTracker().apply { addPointerInputChange(c) }
        s.ring.reset()
        busy = s.gliding
        if (s.catches()) {
            mode = Mode.PAGE
            return
        }
        s.stop()
        if (s.selection == null) s.stand(at.y)
        mode =
            when {
                S.deadEdge() && !mouse && inDeadEdge(at) -> Mode.DEAD
                s.selection != null -> grabbed(at)
                else -> Mode.WAIT
            }
        if (mode == Mode.WAIT)
            long = scope.launch {
                delay((S.longTapTime() * 1000).toLong())
                held()
            }
    }

    private fun inDeadEdge(at: Offset) =
        at.x < s.width * S.deadLeft() / 100f ||
            at.x > s.width * (100 - S.deadRight()) / 100f ||
            at.y < s.height * S.deadTop() / 100f ||
            at.y > s.height * (100 - S.deadBottom()) / 100f

    /** On one of the handles of the selection, or beside them. */
    private fun grabbed(at: Offset): Mode {
        val r = s.selection!!
        val p = s.page!!
        val low = Offset(0f, s.dp(17f))
        val a = (at - s.handle(p, r.first, false) - low).getDistance()
        val b = (at - s.handle(p, r.last + 1, true) - low).getDistance()
        return if (min(a, b) < s.dp(30f)) (if (a < b) Mode.START else Mode.END) else Mode.WAIT
    }

    /** A long press. */
    private fun held() {
        if (mode != Mode.WAIT) return
        val picture = s.letterUnder(down)?.let { s.chapter!!.text.at<Format.Picture>(it) }
        if (picture != null && S.imageFull()) {
            mode = Mode.DEAD
            s.host.picture(picture.href)
            return
        }
        val a = onBar(down, true) ?: Act.of(S.longTap())
        if (a == Act.SELECT) {
            mode = Mode.DEAD
            if (!s.selectWord(down)) return
            buzz()
            // It is gone again if the word was looked up at once.
            anchor = s.selection ?: return
            mode = Mode.SELECT
            return
        }
        mode = Mode.DEAD
        if (a != Act.NONE) {
            buzz()
            s.host.act(a)
        }
    }

    private fun move(on: List<PointerInputChange>) {
        val at = on[0].position
        when (mode) {
            Mode.WAIT ->
                if ((at - down).getDistance() > slop) {
                    long?.cancel()
                    mode = begin(at)
                    last = at
                }
            Mode.SCROLL -> {
                s.drag(last.y - at.y)
                last = at
            }
            Mode.PAGE -> s.hold(down, at, towards(at.x - last.x))
            Mode.SELECT ->
                s.letterAt(at - Offset(0f, if (mouse) 0f else s.dp(6f)))?.let { l ->
                    val r = min(anchor.first, l)..max(anchor.last, l - 1)
                    s.selection = if (mouse) r else wordEnds(r)
                }
            Mode.START ->
                s.letterAt(at - Offset(0f, s.dp(30f)))?.let { l ->
                    val end = s.selection!!.last
                    s.selection = min(l, end)..end
                }
            Mode.END ->
                s.letterAt(at - Offset(0f, s.dp(30f)))?.let { l ->
                    val first = s.selection!!.first
                    s.selection = first..max(l - 1, first)
                }
            Mode.BRIGHTNESS -> {
                s.host.brightness((last.y - at.y) / s.height)
                last = at
            }
            Mode.TEXT_SIZE ->
                if (abs(last.y - at.y) > s.dp(24)) {
                    s.host.fontSize(if (last.y > at.y) .5f else -.5f)
                    last = at
                }
            Mode.RULER -> {
                s.rulerY += at.y - last.y
                last = at
            }
            Mode.SPECIAL ->
                leaves(at).let { out ->
                    s.host.leaving(out)
                    if (!out && abs(at.y - down.y) >= abs(at.x - down.x))
                        s.letterAt(at)?.let { if (s.host.pointed(it, false)) aim = it }
                }
            Mode.PINCH ->
                if (on.size >= 2 && S.pinchFont()) {
                    val d = distance(on)
                    if (abs(d - apart) > s.dp(18)) {
                        s.host.fontSize(if (d > apart) .5f else -.5f)
                        apart = d
                    }
                }
            Mode.SPEED ->
                if (on.size >= 2) {
                    val steps = ((twoY - middle(on)) / s.dp(STEP)).toInt()
                    if (steps != 0) {
                        s.host.faster(steps)
                        twoY -= steps * s.dp(STEP)
                    }
                }
            else -> {}
        }
    }

    /** What a movement that begins now is going to be. */
    private fun begin(at: Offset): Mode {
        val upright = abs(at.y - down.y) > abs(at.x - down.x)
        val left = down.x < s.dp(28)
        val right = down.x > s.width - s.dp(28)
        fun free(vararg l: String) = l.all { Act.of(it) == Act.NONE }
        if (mouse && !s.autoRunning) return drawSelection()
        return when {
            s.selection != null -> Mode.DEAD
            upright && S.edgeBright() && (if (S.edgeBrightRight()) right else left) ->
                Mode.BRIGHTNESS
            upright && S.edgeFont() && (if (S.edgeFontLeft()) left else right) -> Mode.TEXT_SIZE
            upright && S.ruler() && onRuler() -> Mode.RULER
            s.autoRunning -> Mode.SPECIAL
            // A swipe that was given something to do comes first.
            !upright && !s.flows && free(S.swipeLeft(), S.swipeRight()) -> Mode.PAGE
            upright && s.flows && free(S.swipeUp(), S.swipeDown()) -> Mode.SCROLL
            else -> Mode.SIDE
        }
    }

    /**
     * A swipe to the side ends read aloud and automatic scrolling. It has to be a long one and
     * clearly to the side, since a finger that points at the text never moves quite upright.
     */
    private fun leaves(at: Offset): Boolean {
        val d = at - down
        return abs(d.x) > s.width / 4f && abs(d.x) > 2 * abs(d.y)
    }

    private fun onRuler(): Boolean {
        val high = s.style!!.size
        if (s.rulerY < 0) s.rulerY = s.areaTop + s.room / 3f
        return down.y in s.rulerY - high..s.rulerY + high * (S.rulerSize() * 1.6f + 1)
    }

    /** The mouse selects from the letter it was pressed on. */
    private fun drawSelection(): Mode {
        val l = s.letterAt(down) ?: return Mode.DEAD
        s.select(null)
        // Nothing yet: the letter the mouse is on decides on which side the selection grows.
        anchor = l..<l
        return Mode.SELECT
    }

    /** Movement to the side as a way towards the next page. */
    private fun towards(dx: Float) = if (s.reading == ReadingMode.RIGHT_TO_LEFT) dx else -dx

    private fun wordEnds(r: IntRange): IntRange {
        val t = s.chapter!!.text
        var a = r.first
        var b = r.last
        while (a > 0 && t[a - 1].isLetterOrDigit() && t[a].isLetterOrDigit()) a--
        while (b + 1 < t.length && t[b + 1].isLetterOrDigit() && t[b].isLetterOrDigit()) b++
        return a..b
    }

    private fun lift(at: Offset) {
        val d = at - down
        val v = speed.calculateVelocity()
        when (mode) {
            Mode.WAIT -> tap(at)
            Mode.SCROLL -> s.fling(-v.y)
            Mode.PAGE ->
                if (d.getDistance() < slop && s.finish()) tap(at)
                else s.letGo(towards(at.x - last.x), towards(v.x))
            Mode.SIDE -> {
                val flat = abs(d.x) > abs(d.y)
                if (max(abs(d.x), abs(d.y)) < s.dp(40)) return
                val a =
                    Act.of(
                        if (flat) (if (d.x < 0) S.swipeLeft() else S.swipeRight())
                        else if (d.y < 0) S.swipeUp() else S.swipeDown()
                    )
                if (a != Act.NONE) s.host.act(a)
            }
            Mode.SPECIAL -> {
                s.host.leaving(false)
                if (leaves(at)) s.host.special(if (d.x < 0) Gesture.LEFT else Gesture.RIGHT)
                // Too short to end anything: what was pointed at before still counts.
                else if (abs(d.x) > abs(d.y)) aim?.let { s.host.pointed(it, true) }
                else if (s.letterAt(at)?.let { s.host.pointed(it, true) } != true)
                    s.host.special(if (d.y < 0) Gesture.UP else Gesture.DOWN)
            }
            Mode.PINCH -> if (S.pinchFont()) s.host.fontSizeDone()
            Mode.SPEED -> s.host.fasterDone()
            Mode.SELECT,
            Mode.START,
            Mode.END -> s.select(s.selection?.takeIf { !it.isEmpty() })
            Mode.TEXT_SIZE -> s.host.fontSizeDone()
            else -> {}
        }
    }

    private fun tap(at: Offset) {
        if (s.selection != null) {
            s.select(null)
            return
        }
        if (busy && !s.autoRunning) {
            s.moved()
            return
        }
        if (s.host.special(Gesture.TAP)) return
        val chapter = s.chapter!!
        s.letterUnder(at)?.let { l ->
            chapter.text.at<Format.Link>(l)?.let {
                s.host.link(it.href)
                return
            }
            s.marksOf(chapter)
                .lastOrNull { l in it.second }
                ?.let { (m, r) ->
                    s.box(r)?.let { s.host.mark(m, it) }
                    return
                }
        }
        s.linkNear(at)?.let {
            s.host.link(it)
            return
        }
        onBar(at, false)?.let {
            s.host.act(it)
            return
        }
        if (S.tapBookmark() && at.x > s.width - s.dp(48) && at.y < s.top0 + s.dp(48)) {
            s.host.corner()
            return
        }
        s.host.act(
            // There are no pages to turn in a text that scrolls.
            if (s.flows && Zones.grid() == null) Act.MENU
            else Zones.at(at.x / s.width, at.y / s.height)
        )
    }

    /** What a tap on the status line does; null beside it or if it does nothing. */
    private fun onBar(at: Offset, long: Boolean): Act? {
        if (s.statusHeight == 0) return null
        val inside =
            if (S.barOnTop()) at.y < s.top0 + s.statusHeight
            else at.y > s.height - s.bottom0 - s.statusHeight
        if (!inside) return null
        val acts =
            if (long) listOf(S.barLongLeft, S.barLongMiddle, S.barLongRight)
            else listOf(S.barLeft, S.barMiddle, S.barRight)
        val k = (at.x * 3 / s.width).toInt().coerceIn(0, 2)
        return Act.of(acts[k]()).takeIf { it != Act.NONE }
    }

    // ---- The wheel

    private var turned = 0f
    private var turnedAt = TimeSource.Monotonic.markNow()
    private var rest: Job? = null

    /** The wheel scrolls, or turns pages: one for each notch, or for a swipe on a touchpad. */
    private fun wheel(c: PointerInputChange) {
        val d = c.scrollDelta.y + c.scrollDelta.x
        c.consume()
        s.host.touched()
        if (s.flows) {
            s.flow(d * s.linePitch * 2)
            rest?.cancel()
            rest = scope.launch {
                delay(300)
                s.moved()
            }
            return
        }
        val quiet = turnedAt.elapsedNow().inWholeMilliseconds
        if (quiet > 300) turned = 0f
        turned += d
        if (abs(turned) < 1f || quiet < 160) return
        turnedAt = TimeSource.Monotonic.markNow()
        if (turned > 0) s.down() else s.up()
        turned = 0f
    }
}
