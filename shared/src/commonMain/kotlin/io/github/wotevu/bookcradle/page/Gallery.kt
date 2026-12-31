package io.github.wotevu.bookcradle.page

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import io.github.wotevu.bookcradle.core.Lru
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.beside
import io.github.wotevu.bookcradle.look.decodePicture
import io.github.wotevu.bookcradle.look.imageOf
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pictures of an open book. [ready] is called when one that was asked for has come. */
class Gallery(
    private val session: Session,
    private val scope: CoroutineScope,
    private val ready: () -> Unit,
) {
    private val kept = Lru<String, ImageBitmap>(48_000_000) { it.width * it.height * 4 }
    private val asked = HashSet<String>()

    /** The size of a picture in its own pixels; null if it cannot be shown. */
    suspend fun size(href: String): IntSize? = attempt {
        val b = session.picture(href)
        imageSize(b) ?: decodePicture(b, Int.MAX_VALUE)?.let { IntSize(it.width, it.height) }
    }

    /** The picture, if it is here; otherwise it is asked for. */
    fun get(href: String, most: Int): ImageBitmap? {
        kept.get(href)?.let {
            return it
        }
        if (asked.add(href))
            scope.launch {
                val b = load(href, most)
                // One that did not come is asked for again, but not each time the page is drawn.
                if (b == null) delay(AGAIN)
                else {
                    kept.put(href, b)
                    ready()
                }
                asked -= href
            }
        return null
    }

    /** The picture with neither side longer than [most]. */
    suspend fun load(href: String, most: Int): ImageBitmap? = attempt {
        decodePicture(session.picture(href), most)?.let(::cleared)
    }

    private suspend fun <T> attempt(work: suspend () -> T?): T? =
        withContext(beside) {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
}

/** Milliseconds until a picture that did not come is asked for again. */
private const val AGAIN = 5000L

/**
 * The picture, with white and nearly white made transparent if the settings say so, for drawings on
 * a dark page.
 */
internal fun cleared(b: ImageBitmap): ImageBitmap {
    if (!S.imageClear()) return b
    val p = IntArray(b.width * b.height)
    b.readPixels(p)
    for (i in p.indices) {
        val c = p[i]
        val low = minOf(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
        if (low > 215) p[i] = c and 0xFFFFFF or ((255 - low) * (c ushr 24) / 40 shl 24)
    }
    return imageOf(p, b.width, b.height)
}

/** Reads the size from the first bytes of a PNG, JPEG, GIF or WebP file. */
internal fun imageSize(b: ByteArray): IntSize? {
    fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else 0
    fun big(i: Int) = at(i) shl 8 or at(i + 1)
    fun small(i: Int) = at(i + 1) shl 8 or at(i)
    fun has(i: Int, s: String) = s.indices.all { at(i + it) == s[it].code }
    val size =
        when {
            has(1, "PNG") -> IntSize(big(16) shl 16 or big(18), big(20) shl 16 or big(22))
            has(0, "GIF8") -> IntSize(small(6), small(8))
            has(0, "RIFF") && has(12, "VP8 ") -> IntSize(small(26) and 0x3FFF, small(28) and 0x3FFF)
            has(0, "RIFF") && has(12, "VP8L") -> {
                val v = small(21) or (small(23) shl 16)
                IntSize((v and 0x3FFF) + 1, (v shr 14 and 0x3FFF) + 1)
            }
            has(0, "RIFF") && has(12, "VP8X") ->
                IntSize((small(24) or (at(26) shl 16)) + 1, (small(27) or (at(29) shl 16)) + 1)
            big(0) == 0xFFD8 -> {
                var i = 2
                // The segments before the one with the size: skip them.
                while (i < b.size && at(i) == 0xFF && at(i + 1) !in FRAMES) i += 2 + big(i + 2)
                IntSize(big(i + 7), big(i + 5))
            }
            else -> return null
        }
    return size.takeIf { it.width > 0 && it.height > 0 }
}

/** The kinds of JPEG segments that hold the size. */
private val FRAMES = (0xC0..0xCF) - listOf(0xC4, 0xC8, 0xCC)
