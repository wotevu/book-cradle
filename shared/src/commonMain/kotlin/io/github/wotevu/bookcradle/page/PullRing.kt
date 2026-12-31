package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.wotevu.bookcradle.core.S
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.time.TimeSource

/**
 * Shown while a finger keeps pulling at the end of a chapter. Once the ring is closed, letting go
 * opens the next chapter.
 */
internal class PullRing(private val dp: (Float) -> Float) {
    /** How far the finger has pulled: above 0 at the end of the chapter, below at its start. */
    var pull = 0f
        private set

    private var farthest = 0f
    /** The finger went back a good part of the way, so the chapter is to stay. */
    private var cancelled = false
    private var since: TimeSource.Monotonic.ValueTimeMark? = null

    val closed
        get() = !cancelled && abs(pull) >= dp(CLOSED)

    /** The ring is to be seen, and turns. */
    val visible
        get() = !cancelled && abs(pull) > dp(VISIBLE)

    fun reset() {
        pull = 0f
        farthest = 0f
        cancelled = false
        since = null
    }

    /** What was pulled takes up the movement first. Returns what is left for scrolling. */
    fun consume(distance: Float): Float {
        if (pull == 0f) return distance
        val before = pull
        pull += distance
        if (before * pull >= 0) return 0f
        return pull.also { pull = 0f }
    }

    fun add(distance: Float) {
        pull += distance
    }

    fun update() {
        if (pull == 0f) return reset()
        farthest = max(farthest, abs(pull))
        if (abs(pull) < farthest - dp(38f)) cancelled = true
    }

    fun draw(on: DrawScope, width: Int, height: Int, color: Color) {
        if (!visible) return
        val began = since ?: TimeSource.Monotonic.markNow().also { since = it }
        val part = ((abs(pull) - dp(VISIBLE)) / (dp(CLOSED) - dp(VISIBLE))).coerceAtMost(1f)
        val centre = Offset(width / 2f, if (pull < 0) dp(30f) else height - dp(63f))
        val radius = dp(14.5f)
        val angle = if (S.eink()) START else START + began.elapsedNow().inWholeMilliseconds * PER_MS
        on.drawArc(
            color.copy(alpha = .45f),
            angle,
            360f * part,
            false,
            centre - Offset(radius, radius),
            Size(2 * radius, 2 * radius),
            style = Stroke(dp(3f)),
        )
        if (part < 1f) return
        // A small notch where the ends meet: it is time to let go.
        val a = angle * PI / 180
        val way = Offset(cos(a).toFloat(), sin(a).toFloat())
        on.drawLine(
            color,
            centre + way * (radius - dp(2.2f)),
            centre + way * (radius + dp(2.2f)),
            dp(1.2f),
        )
    }

    private companion object {
        /** From this pull on, in dp, the ring is seen, and from that it is closed. */
        const val VISIBLE = 65f
        const val CLOSED = 115f
        const val START = 320f
        const val PER_MS = .17f
    }
}
