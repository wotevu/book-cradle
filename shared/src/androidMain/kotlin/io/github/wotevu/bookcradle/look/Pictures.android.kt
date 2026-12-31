package io.github.wotevu.bookcradle.look

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

internal actual fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap =
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

internal actual fun decodePicture(bytes: ByteArray, most: Int): ImageBitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    val long = maxOf(size.outWidth, size.outHeight)
    if (long <= 0) return null
    // A large photo is already made smaller while it is read, which saves memory.
    var less = 1
    while (long / (less * 2) >= most) less *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = less }
    val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    val k = most / maxOf(b.width, b.height).toFloat()
    if (k >= 1) return b.asImageBitmap()
    val w = (b.width * k).roundToInt().coerceAtLeast(1)
    val h = (b.height * k).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(b, w, h, true).asImageBitmap()
}
