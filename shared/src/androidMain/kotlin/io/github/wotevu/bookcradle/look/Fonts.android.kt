package io.github.wotevu.bookcradle.look

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import java.nio.ByteBuffer
import okio.IOException
import okio.Path

/** A family the phone knows by [name], in every weight, upright and italic. */
@OptIn(ExperimentalTextApi::class)
private fun named(name: String) =
    FontFamily(
        (100..900 step 100).flatMap { w ->
            listOf(FontStyle.Normal, FontStyle.Italic).map { slant ->
                Font(DeviceFontFamilyName(name), FontWeight(w), slant)
            }
        }
    )

internal actual val systemFonts: Map<String, FontFamily> by lazy {
    linkedMapOf(
        "Default" to named("sans-serif"),
        "Serif" to named("serif"),
        "Condensed" to named("sans-serif-condensed"),
        "Light" to named("sans-serif-light"),
        "Monospace" to named("monospace"),
        "Serif Monospace" to named("serif-monospace"),
        "Casual" to named("casual"),
        "Cursive" to named("cursive"),
    )
}

internal actual fun readableFont(font: ByteArray): Boolean =
    try {
        // Android wants it outside of Java's own memory.
        val b = ByteBuffer.allocateDirect(font.size).put(font)
        b.flip()
        android.graphics.fonts.Font.Builder(b).build()
        true
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }

internal actual fun fileFont(file: Path): FontFamily = FontFamily(Font(File(file.toString())))
