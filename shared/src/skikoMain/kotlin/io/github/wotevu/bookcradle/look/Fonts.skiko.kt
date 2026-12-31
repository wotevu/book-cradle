package io.github.wotevu.bookcradle.look

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import io.github.wotevu.bookcradle.core.disk
import okio.Path
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr

private fun bytes(file: Path) = disk.read(file) { readByteArray() }

internal actual fun readableFont(font: ByteArray): Boolean =
    try {
        FontMgr.default.makeFromData(Data.makeFromBytes(font)) != null
    } catch (_: IllegalArgumentException) {
        false
    }

internal actual fun fileFont(file: Path): FontFamily {
    val data = bytes(file)
    // The name under which the font is kept in memory: another file is another font.
    return FontFamily(Font("$file:${data.contentHashCode()}", data))
}
