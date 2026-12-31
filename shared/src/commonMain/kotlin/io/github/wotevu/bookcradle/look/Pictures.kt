package io.github.wotevu.bookcradle.look

import androidx.compose.ui.graphics.ImageBitmap

/** A picture of these ARGB pixels, row by row. */
internal expect fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap

/**
 * The picture in [bytes], scaled down so that neither side is longer than [most]; null if it is not
 * a picture.
 */
internal expect fun decodePicture(bytes: ByteArray, most: Int): ImageBitmap?
