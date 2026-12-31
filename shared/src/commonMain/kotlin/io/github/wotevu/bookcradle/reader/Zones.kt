package io.github.wotevu.bookcradle.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S

/** Tap zones of the page. */
object Zones {
    enum class Part {
        UP,
        MENU,
        DOWN,
    }

    class Zone(val part: Part, vararg val boxes: Rect)

    private fun r(a: Float, b: Float, c: Float, d: Float) = Rect(a, b, c, d)

    private const val T = 1 / 3f
    /** Page fractions. Later zones are on top of earlier ones. */
    val layouts: List<List<Zone>> =
        listOf(
            listOf(
                Zone(Part.UP, r(0f, 0f, 1f, T)),
                Zone(Part.MENU, r(0f, T, 1f, 2 * T)),
                Zone(Part.DOWN, r(0f, 2 * T, 1f, 1f)),
            ),
            listOf(
                Zone(Part.UP, r(0f, 0f, T, 1f)),
                Zone(Part.MENU, r(T, 0f, 2 * T, 1f)),
                Zone(Part.DOWN, r(2 * T, 0f, 1f, 1f)),
            ),
            listOf(
                Zone(Part.UP, r(0f, 0f, 1f, .31f), r(.7f, .31f, 1f, .69f)),
                Zone(Part.DOWN, r(0f, .69f, 1f, 1f), r(0f, .31f, .3f, .69f)),
                Zone(Part.MENU, r(.3f, .31f, .7f, .69f)),
            ),
            listOf(
                Zone(Part.UP, r(0f, 0f, .5f, 1f)),
                Zone(Part.DOWN, r(.5f, 0f, 1f, 1f)),
                Zone(Part.MENU, r(.25f, T, .75f, 2 * T)),
            ),
            listOf(
                Zone(Part.UP, r(0f, 0f, 1f, T), r(0f, T, .25f, 2 * T)),
                Zone(Part.DOWN, r(0f, 2 * T, 1f, 1f), r(.75f, T, 1f, 2 * T)),
                Zone(Part.MENU, r(.25f, T, .75f, 2 * T)),
            ),
            listOf(
                Zone(Part.UP, r(0f, 0f, .3f, .3f)),
                Zone(Part.DOWN, r(0f, .3f, 1f, 1f), r(.3f, 0f, 1f, .3f)),
                Zone(Part.MENU, r(.3f, .3f, .7f, .7f)),
            ),
            listOf(Zone(Part.DOWN, r(0f, 0f, 1f, 1f)), Zone(Part.MENU, r(0f, 0f, 1f, .2f))),
        )

    fun act(p: Part) =
        when (p) {
            Part.UP -> Act.of(S.tapTop())
            Part.DOWN -> Act.of(S.tapBottom())
            Part.MENU -> Act.MENU
        }

    /** The optional 3x3 grid, one action per cell. An empty middle cell still opens the menu. */
    fun grid(): List<Act>? = S.strings(S.grid).takeIf { it.size == 9 }?.map { Act.of(it) }

    fun at(x: Float, y: Float): Act {
        grid()?.let { g ->
            val a = g[(y * 3).toInt().coerceIn(0, 2) * 3 + (x * 3).toInt().coerceIn(0, 2)]
            return if (a == Act.NONE && x in T..2 * T && y in T..2 * T) Act.MENU else a
        }
        // Right to left: the next page is on the left.
        val from = if (ReadingMode.now == ReadingMode.RIGHT_TO_LEFT) 1 - x else x
        return act(
            layouts[S.tapZones().coerceIn(layouts.indices)]
                .last { z ->
                    z.boxes.any {
                        it.contains(Offset(from.coerceIn(0f, .999f), y.coerceIn(0f, .999f)))
                    }
                }
                .part
        )
    }
}
