package io.github.wotevu.bookcradle.look

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

internal actual fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    // Skia takes bytes: blue, green, red, alpha.
    val bytes = ByteArray(pixels.size * 4)
    for (i in pixels.indices) {
        val c = pixels[i]
        bytes[i * 4] = c.toByte()
        bytes[i * 4 + 1] = (c shr 8).toByte()
        bytes[i * 4 + 2] = (c shr 16).toByte()
        bytes[i * 4 + 3] = (c ushr 24).toByte()
    }
    val b = Bitmap()
    b.allocPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
    b.installPixels(bytes)
    b.setImmutable()
    return b.asComposeImageBitmap()
}

internal actual fun decodePicture(bytes: ByteArray, most: Int): ImageBitmap? {
    val b =
        try {
            Image.makeFromEncoded(bytes).toComposeImageBitmap()
        } catch (_: IllegalArgumentException) {
            return null
        }
    val k = most / maxOf(b.width, b.height).toFloat()
    if (k >= 1) return b
    val w = (b.width * k).roundToInt().coerceAtLeast(1)
    val h = (b.height * k).roundToInt().coerceAtLeast(1)
    val small = ImageBitmap(w, h)
    Canvas(small)
        .drawImageRect(
            b,
            dstSize = IntSize(w, h),
            paint = Paint().apply { filterQuality = FilterQuality.Medium },
        )
    return small
}
