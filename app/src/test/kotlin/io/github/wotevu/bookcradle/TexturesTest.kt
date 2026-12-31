package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.wotevu.bookcradle.look.Textures
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Draws every texture tiled to build/pictures, and measures it: no seam, and no blotches where it
 * is meant to be even.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class TexturesTest {
    private val all
        get() = Textures.pages

    private fun tile(id: String) = runBlocking { Textures.tile(id) }!!.asAndroidBitmap()

    private fun tiled(b: Bitmap, w: Int, h: Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            Canvas(it)
                .drawPaint(
                    Paint().apply {
                        shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    }
                )
        }

    /** Brightness of each pixel, row by row. */
    private fun grey(b: Bitmap): Array<DoubleArray> {
        val a = IntArray(b.width * b.height)
        b.getPixels(a, 0, b.width, 0, 0, b.width, b.height)
        return Array(b.height) { y ->
            DoubleArray(b.width) { x ->
                val c = a[y * b.width + x]
                (Color.red(c) + Color.green(c) + Color.blue(c)) / 3.0
            }
        }
    }

    private fun sd(v: List<Double>): Double {
        val m = v.average()
        return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    /** The spread of the means of squares of [size] pixels. */
    private fun blotches(g: Array<DoubleArray>, size: Int) =
        sd(
            (0..g.size - size step size).flatMap { y ->
                (0..g[0].size - size step size).map { x ->
                    (0 until size).sumOf { j -> (0 until size).sumOf { i -> g[y + j][x + i] } } /
                        (size * size)
                }
            }
        )

    @Test
    fun pictures() {
        for (k in all) Made.save(tiled(tile(k.id), 1080, 1200), "tex-${k.id}")
        // The page of the night theme at its real size, with a few lines on it.
        val page = tiled(tile("night-paper"), 1080, 700)
        val ink =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFCCCCCC.toInt()
                textSize = 50f
                typeface = android.graphics.Typeface.SERIF
            }
        listOf(
                "Even so, he resisted.",
                "He wavered. He regretted. He hesitated.",
                "But he would not change his choice.",
                "Do what you believe is right.",
            )
            .forEachIndexed { i, t -> Canvas(page).drawText(t, 130f, 120f + i * 72, ink) }
        Made.save(page, "night-paper-page")
    }

    @Test
    fun seamless() {
        for (k in all) {
            val g = grey(tile(k.id))
            val w = g[0].size
            val h = g.size
            val across =
                DoubleArray(w) { x ->
                    g.indices.sumOf { y -> abs(g[y][x] - g[y][(x + 1) % w]) } / h
                }
            val down =
                DoubleArray(h) { y ->
                    g[0].indices.sumOf { x -> abs(g[y][x] - g[(y + 1) % h][x]) } / w
                }
            for ((name, v) in listOf("left and right" to across, "top and bottom" to down)) {
                val usual = v.dropLast(1).sorted()
                assertTrue(
                    "${k.id}: seam between $name: ${v.last()} against ${usual.last()}",
                    v.last() <= usual.last() * 1.05 + .5,
                )
            }
        }
    }

    @Test
    fun even() {
        // Old paper, parchment and leather are mottled on purpose.
        val mottled = mapOf("night-leather" to 1.6, "day-old" to 2.0, "day-parchment" to 3.0)
        for (k in all) {
            val g = grey(tiled(tile(k.id), 512, 512))
            val spread = blotches(g, 64)
            println(
                "%-14s tile %d x %d  mean %.2f  sd %.2f  blotches 8: %.2f  16: %.2f  32: %.2f  64: %.2f"
                    .format(
                        k.id,
                        tile(k.id).width,
                        tile(k.id).height,
                        g.sumOf { it.average() } / g.size,
                        sd(g.flatMap { it.asList() }),
                        blotches(g, 8),
                        blotches(g, 16),
                        blotches(g, 32),
                        spread,
                    )
            )
            val bound = mottled[k.id] ?: .7
            assertTrue("${k.id}: blotches $spread", spread <= bound)
        }
    }
}
