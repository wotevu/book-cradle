package io.github.wotevu.bookcradle.look

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.readyToDraw
import java.io.File
import java.nio.file.Files
import java.util.Random
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath

class TexturesTest {
    private val n = 512

    init {
        readyToDraw()
    }

    /** Smooth repeating noise, with the random numbers of Java. */
    private fun noise(cw: Int, seed: Int): DoubleArray {
        val r = Random(seed.toLong())
        val side = n / cw
        val g = Array(side) { DoubleArray(side) { r.nextDouble() * 2 - 1 } }
        fun s(t: Double) = t * t * (3 - 2 * t)
        return DoubleArray(n * n) { i ->
            val x = i % n
            val y = i / n
            val ty = s((y % cw).toDouble() / cw)
            val tx = s((x % cw).toDouble() / cw)
            val top = g[y / cw]
            val low = g[(y / cw + 1) % side]
            val ix = x / cw
            val jx = (ix + 1) % side
            (top[ix] * (1 - tx) + top[jx] * tx) * (1 - ty) +
                (low[ix] * (1 - tx) + low[jx] * tx) * ty
        }
    }

    private fun shade(c: Int, d: Double): Int {
        val k = d.roundToInt()
        fun part(shift: Int) = ((c shr shift and 0xFF) + k).coerceIn(0, 255) shl shift
        return (0xFF shl 24) or part(16) or part(8) or part(0)
    }

    private fun cloud(base: Int, deep: Int, seed: Int, mottle: Double, rough: Int): IntArray {
        val r = Random(seed.toLong())
        val wide = noise(64, seed)
        val middle = noise(32, seed + 3)
        val small = noise(16, seed + 1)
        val grain = noise(4, seed + 2)
        return IntArray(n * n) { i ->
            shade(
                base,
                deep *
                    (wide[i] * mottle +
                        middle[i] * mottle * .6 +
                        small[i] * .25 +
                        grain[i] * (.18 + rough * .06) +
                        (r.nextDouble() - .5) * .25),
            )
        }
    }

    private fun paper(base: Int, seed: Int): IntArray {
        val r = Random(seed.toLong())
        val soft = noise(32, seed + 1)
        val fine = noise(4, seed + 2)
        val light = DoubleArray(n * n)
        val dark = DoubleArray(n * n)
        repeat(520) {
            val shadow = r.nextInt(4) == 0
            val into = if (shadow) dark else light
            val most = if (shadow) 3.5 + r.nextDouble() * 3.5 else 5.0 + r.nextDouble() * 7
            var x = r.nextDouble() * n
            var y = r.nextDouble() * n
            var way = r.nextDouble() * 2 * PI
            val bend = (r.nextDouble() - .5) * .07
            val steps = (10 + r.nextInt(36)) * 2
            for (s in 0..steps) {
                val v = most * sin(PI * s / steps)
                val x0 = floor(x).toInt()
                val y0 = floor(y).toInt()
                for (dy in -1..1) for (dx in -1..1) {
                    val ax = x0 + dx + .5 - x
                    val ay = y0 + dy + .5 - y
                    val d = sqrt(ax * ax + ay * ay)
                    if (d >= 1.25) continue
                    val i = Math.floorMod(y0 + dy, n) * n + Math.floorMod(x0 + dx, n)
                    into[i] = maxOf(into[i], v * (1 - d / 1.25))
                }
                x += cos(way) * .5
                y += sin(way) * .5
                way += bend * .5
            }
        }
        return IntArray(n * n) { i ->
            shade(
                base,
                soft[i] * 2.6 + fine[i] * 2.0 + (r.nextDouble() - .5) * 2.2 + light[i] - dark[i],
            )
        }
    }

    @Test
    fun sameAsWithTheRandomNumbersOfJava() = runBlocking {
        for ((id, old) in
            listOf(
                "night-paper" to paper(0xFF24221F.toInt(), 31),
                "night-leather" to cloud(0xFF2B2019.toInt(), 16, 4, .2, 6),
            )) {
            val new = Textures.pixels(id)!!
            assertEquals(n to n, new.width to new.height)
            assertContentEquals(old, new.pixels, id)
        }
    }

    @Test
    fun everyTextureIsDrawnAndShown() = runBlocking {
        val w = 640
        val h = 560
        val sheet = ImageBitmap(w * 4, h * 3)
        val canvas = Canvas(sheet)
        for ((i, kind) in Textures.pages.withIndex()) {
            val tile = assertNotNull(Textures.tile(kind.id), kind.id)
            val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
            canvas.save()
            canvas.translate((i % 4 * w).toFloat(), (i / 4 * h).toFloat())
            CanvasDrawScope().draw(
                Density(1f),
                LayoutDirection.Ltr,
                canvas,
                Size(w - 8f, h - 8f),
            ) {
                drawRect(brush)
            }
            canvas.restore()
        }
        val to = File("build/pictures/textures.png").apply { parentFile.mkdirs() }
        ImageIO.write(sheet.toAwtImage(), "png", to)
        assertNull(Textures.tile(""))
        assertNull(Textures.pixels("file:none"))
    }

    @Test
    fun aPictureOfOnesOwnIsKeptAsItIsAndShownSmaller() = runBlocking {
        Folders.files = Files.createTempDirectory("art").toString().toPath()
        val big = imageOf(IntArray(3000 * 100) { 0xFF101010.toInt() }, 3000, 100)
        val bytes =
            java.io
                .ByteArrayOutputStream()
                .also { ImageIO.write(big.toAwtImage(), "png", it) }
                .toByteArray()
        assertNull(Textures.add("no picture".encodeToByteArray()))
        val (id, dark) = assertNotNull(Textures.add(bytes))
        assertTrue(dark)
        assertContentEquals(bytes, File("${Textures.folder}/${id.substring(5)}").readBytes())
        val shown = assertNotNull(Textures.tile(id))
        assertEquals(2400 to 80, shown.width to shown.height)
        val soft = Textures.blur(shown, 3)
        val one = IntArray(1)
        soft.readPixels(one, 1200, 40, 1, 1)
        assertEquals(0xFF101010.toInt(), one[0])
    }
}
