package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.wotevu.bookcradle.readyToDraw
import java.io.File
import java.util.Random
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

class FlipsTest {
    private val w = 300
    private val h = 420

    init {
        readyToDraw()
    }

    private fun picture(width: Int, height: Int, draw: DrawScope.() -> Unit) =
        ImageBitmap(width, height).also {
            val size = Size(width.toFloat(), height.toFloat())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), size, draw)
        }

    /** A page with lines of text. */
    private fun leaf(back: Color, seed: Long) =
        picture(w, h) {
            drawRect(back)
            val r = Random(seed)
            for (line in 1..12) drawRect(
                Color(0xFF4A3B30),
                Offset(30f, line * 30f),
                Size(150f + r.nextInt(90), 10f),
            )
        }

    private val old = leaf(Color(0xFFF4ECD8), 3)
    private val new = leaf(Color(0xFFBFD3E6), 4)

    private fun pixels(b: ImageBitmap) = IntArray(b.width * b.height).also { b.readPixels(it) }

    /** How many pixels of the two pictures differ by more than rounding. */
    private fun apart(a: ImageBitmap, b: ImageBitmap): Int {
        val x = pixels(a)
        val y = pixels(b)
        return x.indices.count { i ->
            listOf(0, 8, 16).any {
                kotlin.math.abs((x[i] shr it and 0xFF) - (y[i] shr it and 0xFF)) > 2
            }
        }
    }

    private fun drawn(
        kind: Int,
        forward: Boolean,
        at: Float,
        mirror: Boolean,
        top: Boolean = false,
    ) = picture(w, h) { flip(kind, old, new, forward, at, mirror, top = top) }

    @Test
    fun startsWithTheOldPageAndEndsWithTheNew() {
        for (kind in 0..Flips.UP) for (forward in listOf(true, false)) for (mirror in
            listOf(false, true)) {
            val name = "kind $kind, forward $forward, mirror $mirror"
            // An instant turn has no start: it shows the new page at once.
            val start = if (kind == 0) new else old
            for ((at, page) in listOf(0f to start, .5f to null, 1f to new)) {
                val now = drawn(kind, forward, at, mirror)
                if (page != null) assertTrue(apart(now, page) == 0, "$name at $at")
                else if (kind != 0)
                    assertTrue(apart(now, old) > 500 && apart(now, new) > 500, "$name midway")
            }
        }
    }

    /** One row for each effect, then the curl mirrored, backwards and from the upper corner. */
    @Test
    fun contactSheet() {
        val rows: List<(Float) -> ImageBitmap> =
            (0..Flips.UP).map { kind -> { at: Float -> drawn(kind, true, at, false) } } +
                listOf(
                    { at -> drawn(1, true, at, true) },
                    { at -> drawn(1, false, at, false) },
                    { at -> drawn(1, true, at, false, top = true) },
                )
        val cells = rows.map { row -> listOf(.25f, .5f, .75f).map(row) }
        val sheet =
            picture(3 * (w + 10) + 10, rows.size * (h + 10) + 10) {
                drawRect(Color(0xFFCC3366))
                for ((y, row) in cells.withIndex()) for ((x, cell) in row.withIndex()) {
                    translate(10f + x * (w + 10), 10f + y * (h + 10)) { drawImage(cell) }
                }
            }
        val to = File("build/pictures/flips.png").apply { parentFile.mkdirs() }
        ImageIO.write(sheet.toAwtImage(), "png", to)
    }
}
