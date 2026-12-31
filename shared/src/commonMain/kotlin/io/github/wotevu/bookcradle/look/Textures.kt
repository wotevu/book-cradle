package io.github.wotevu.bookcradle.look

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.core.Lru
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.core.beside
import io.github.wotevu.bookcradle.core.delete
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.res.Res
import io.github.wotevu.bookcradle.time.millis
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.withContext
import okio.IOException
import okio.Path
import org.jetbrains.compose.resources.decodeToImageBitmap

/** The pixels of a picture, ARGB, row by row. */
class Tile(val width: Int, val height: Int, val pixels: IntArray)

/**
 * Page backgrounds. All but the cloth are generated in code. Each is a seamlessly repeating tile.
 */
object Textures {
    class Kind(val id: String, val label: String, val dark: Boolean, val make: suspend () -> Tile)

    /** Tile size in pixels, large enough that the repetition is not noticeable. */
    private const val N = 512
    /** Fibres per paper tile. */
    private const val FIBRES = 520
    /** Half the width of a fibre, in pixels. */
    private const val WIDE = 1.25
    /** The long side of a picture of one's own, at most. */
    private const val MOST = 2400
    private val kept = Lru<String, ImageBitmap>(24_000_000) { it.width * it.height * 4 }

    val pages =
        listOf(
            Kind("night-paper", "Night paper", true) { paper(0xFF24221F.toInt(), 31) },
            Kind("night-weave", "Night weave", true) { cloth(0xFF232323.toInt(), 3.9) },
            Kind("night-slate", "Slate", true) { cloud(0xFF23282C.toInt(), 12, 3, .12) },
            Kind("night-leather", "Dark leather", true) { cloud(0xFF2B2019.toInt(), 16, 4, .2, 6) },
            Kind("night-blue", "Deep blue", true) { cloth(0xFF17202E.toInt(), 3.4) },
            Kind("day-paper", "Paper", false) { cloud(0xFFF6F1E4.toInt(), 5, 6, .1) },
            Kind("day-old", "Old paper", false) { cloud(0xFFE9D9B5.toInt(), 14, 7, .35, 3) },
            Kind("day-parchment", "Parchment", false) { cloud(0xFFE4CFA2.toInt(), 20, 9, .3, 2) },
            Kind("day-weave", "Light weave", false) { cloth(0xFFE7E4DE.toInt(), 3.6) },
            Kind("day-green", "Soft green", false) { cloud(0xFFCFE3C8.toInt(), 7, 11, .1) },
            Kind("day-rose", "Rose paper", false) { cloud(0xFFF1DAD5.toInt(), 7, 12, .1) },
        )

    /** Where pictures of one's own are. */
    val folder: Path
        get() = (Folders.files / "backgrounds").also { disk.createDirectories(it) }

    /** "" is no texture; "file:NAME" is a picture of one's own. */
    suspend fun tile(id: String): ImageBitmap? {
        if (id.isEmpty()) return null
        kept.get(id)?.let {
            return it
        }
        val b =
            withContext(beside) {
                if (id.startsWith("file:")) own(id.substring(5))
                else pixels(id)?.let { imageOf(it.pixels, it.width, it.height) }
            }
        return b?.also { kept.put(id, it) }
    }

    /** The pixels of a generated texture; null for any other id. */
    suspend fun pixels(id: String): Tile? {
        val kind = pages.firstOrNull { it.id == id } ?: return null
        return withContext(beside) { kind.make() }
    }

    private fun own(name: String): ImageBitmap? =
        try {
            decodePicture(disk.read(folder / name) { readByteArray() }, MOST)
        } catch (_: IOException) {
            null
        }

    /**
     * Stores a picture of one's own, as it is. Returns its id and whether it is dark, or null if it
     * is not an image or cannot be stored.
     */
    fun add(bytes: ByteArray): Pair<String, Boolean>? {
        val b = decodePicture(bytes, MOST) ?: return null
        val name = "${millis()}.img"
        try {
            disk.write(folder / name) { write(bytes) }
        } catch (_: IOException) {
            return null
        }
        return "file:$name" to dark(b)
    }

    /** Judged by 16 × 16 points spread over the picture. */
    private fun dark(b: ImageBitmap): Boolean {
        val one = IntArray(1)
        var light = 0f
        for (y in 0 until 16) for (x in 0 until 16) {
            b.readPixels(one, (2 * x + 1) * b.width / 32, (2 * y + 1) * b.height / 32, 1, 1)
            light += Color(one[0]).luminance()
        }
        return light / 256 < .3f
    }

    /** Deletes pictures no theme or page uses any more. */
    fun tidy() {
        val used = Themes.list().map { it.texture } + S.texture()
        disk.list(folder).filter { "file:${it.name}" !in used }.forEach { it.delete() }
    }

    /** A box blur, for the "Blur" slider. */
    fun blur(b: ImageBitmap, radius: Int): ImageBitmap {
        if (radius <= 0) return b
        val w = b.width
        val h = b.height
        var a = IntArray(w * h).also { b.readPixels(it) }
        for (pass in 0..1) for (across in listOf(true, false)) {
            val out = IntArray(w * h)
            val len = if (across) w else h
            val lines = if (across) h else w
            for (l in 0 until lines) {
                fun at(i: Int) = a[if (across) l * w + i.mod(len) else i.mod(len) * w + l]
                var r = 0
                var g = 0
                var u = 0
                for (i in -radius..radius) {
                    val c = at(i)
                    r += red(c)
                    g += green(c)
                    u += blue(c)
                }
                val n = radius * 2 + 1
                for (i in 0 until len) {
                    out[if (across) l * w + i else i * w + l] = rgb(r / n, g / n, u / n)
                    val o = at(i - radius)
                    val c = at(i + radius + 1)
                    r += red(c) - red(o)
                    g += green(c) - green(o)
                    u += blue(c) - blue(o)
                }
            }
            a = out
        }
        return imageOf(a, w, h)
    }

    private fun red(c: Int) = c shr 16 and 0xFF

    private fun green(c: Int) = c shr 8 and 0xFF

    private fun blue(c: Int) = c and 0xFF

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun shade(c: Int, d: Double): Int {
        val k = d.roundToInt()
        return rgb(
            (red(c) + k).coerceIn(0, 255),
            (green(c) + k).coerceIn(0, 255),
            (blue(c) + k).coerceIn(0, 255),
        )
    }

    private inline fun paint(w: Int = N, h: Int = N, at: (Int, Int) -> Int): Tile {
        val a = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) a[y * w + x] = at(x, y)
        return Tile(w, h, a)
    }

    /** Smooth noise that repeats after [N]; its features are [cw] wide and [ch] high. */
    private fun noise(cw: Int, ch: Int, seed: Int): DoubleArray {
        val r = Dice(seed.toLong())
        val nx = N / cw
        val ny = N / ch
        val g = Array(ny) { DoubleArray(nx) { r.nextDouble() * 2 - 1 } }
        fun s(t: Double) = t * t * (3 - 2 * t)
        val out = DoubleArray(N * N)
        for (y in 0 until N) {
            val iy = y / ch
            val ty = s((y % ch).toDouble() / ch)
            val top = g[iy]
            val low = g[(iy + 1) % ny]
            for (x in 0 until N) {
                val ix = x / cw
                val tx = s((x % cw).toDouble() / cw)
                val jx = (ix + 1) % nx
                out[y * N + x] =
                    (top[ix] * (1 - tx) + top[jx] * tx) * (1 - ty) +
                        (low[ix] * (1 - tx) + low[jx] * tx) * ty
            }
        }
        return out
    }

    /**
     * Linen: a grey photo tile of real cloth tinted with [base]; [strength] is how much the threads
     * stand out.
     */
    private suspend fun cloth(base: Int, strength: Double): Tile {
        val b = Res.readBytes("files/pages/cloth.webp").decodeToImageBitmap()
        val w = b.width
        val a = IntArray(w * b.height).also { b.readPixels(it) }
        // The tile is normalized: mean 128, and a typical thread differs from it by 32.
        return paint(w, b.height) { x, y ->
            shade(base, (green(a[y * w + x]) - 128) / 32.0 * strength)
        }
    }

    /** Paper and stone. [mottle]: strength of the large patches, [rough]: strength of the grain. */
    private fun cloud(base: Int, deep: Int, seed: Int, mottle: Double, rough: Int = 0): Tile {
        val r = Dice(seed.toLong())
        val wide = noise(64, 64, seed)
        val middle = noise(32, 32, seed + 3)
        val small = noise(16, 16, seed + 1)
        val grain = noise(4, 4, seed + 2)
        return paint { x, y ->
            val i = y * N + x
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

    /**
     * Handmade paper, the app's default page: soft unevenness and scattered fine fibres in all
     * directions, most slightly lighter than the sheet, some darker. Each fibre tapers at its ends
     * and bends slightly.
     */
    private fun paper(base: Int, seed: Int): Tile {
        val r = Dice(seed.toLong())
        val soft = noise(32, 32, seed + 1)
        val fine = noise(4, 4, seed + 2)
        val light = DoubleArray(N * N)
        val dark = DoubleArray(N * N)
        repeat(FIBRES) {
            val shadow = r.nextInt(4) == 0
            val into = if (shadow) dark else light
            val most = if (shadow) 3.5 + r.nextDouble() * 3.5 else 5.0 + r.nextDouble() * 7
            var x = r.nextDouble() * N
            var y = r.nextDouble() * N
            var way = r.nextDouble() * 2 * PI
            val bend = (r.nextDouble() - .5) * .07
            val steps = (10 + r.nextInt(36)) * 2
            for (s in 0..steps) {
                val v = most * sin(PI * s / steps)
                val x0 = floor(x).toInt()
                val y0 = floor(y).toInt()
                // A fibre is a bit wider than a pixel: nearby pixels get less the farther they are.
                for (dy in -1..1) for (dx in -1..1) {
                    val d =
                        sqrt(
                            (x0 + dx + .5 - x) * (x0 + dx + .5 - x) +
                                (y0 + dy + .5 - y) * (y0 + dy + .5 - y)
                        )
                    if (d >= WIDE) continue
                    val i = (y0 + dy).mod(N) * N + (x0 + dx).mod(N)
                    into[i] = maxOf(into[i], v * (1 - d / WIDE))
                }
                x += cos(way) * .5
                y += sin(way) * .5
                way += bend * .5
            }
        }
        return paint { x, y ->
            val i = y * N + x
            shade(
                base,
                soft[i] * 2.6 + fine[i] * 2.0 + (r.nextDouble() - .5) * 2.2 + light[i] - dark[i],
            )
        }
    }
}
