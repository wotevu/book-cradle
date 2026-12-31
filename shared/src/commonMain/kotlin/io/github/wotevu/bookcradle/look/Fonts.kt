package io.github.wotevu.bookcradle.look

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.core.delete
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.res.*
import okio.IOException
import okio.Path
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.FontResource

/** The fonts of the system that can be read with, by the name shown. */
internal expect val systemFonts: Map<String, FontFamily>

/** Whether the system can use this as a font. */
internal expect fun readableFont(font: ByteArray): Boolean

/** The font in this file, which [readableFont] has accepted. */
internal expect fun fileFont(file: Path): FontFamily

/** Reading fonts: three bundled ones, the system fonts and files added by the user. */
object Fonts {
    private class Bundled(
        val upright: FontResource,
        val italic: FontResource? = null,
        /** The weights a variable font has; null for a font with one weight. */
        val weights: IntRange? = null,
    )

    private val bundled by lazy {
        linkedMapOf(
            "Lora" to Bundled(Res.font.lora, Res.font.lora_italic, 400..700),
            "Literata" to Bundled(Res.font.literata, weights = 200..900),
            "Atkinson Hyperlegible" to Bundled(Res.font.atkinson),
        )
    }

    private val kinds = setOf("ttf", "otf", "ttc")

    /** Counts changes to the files, so that text in one of them is drawn again. */
    private var changes by mutableIntStateOf(0)

    private val folder
        get() = Folders.files / "fonts"

    /** The names of the files of one's own. */
    fun own(): List<String> = disk.listOrNull(folder)?.map { it.name }?.sorted() ?: emptyList()

    fun names(): List<String> =
        bundled.keys.toList() + systemFonts.keys + own().map { it.substringBeforeLast('.') }

    /** The file behind a font of one's own; null for every other font. */
    fun removable(name: String): Path? =
        disk.listOrNull(folder)?.firstOrNull { it.name.substringBeforeLast('.') == name }

    /**
     * Stores the font file called [name]. Returns the name of the font, or null if it is no font or
     * cannot be stored.
     */
    fun add(name: String, bytes: ByteArray): String? {
        val file = name.replace('/', '_')
        if (file.substringAfterLast('.', "").lowercase() !in kinds) return null
        if (!readableFont(bytes)) return null
        // Written under another name, so that half a file does not replace a whole one.
        val half = Folders.files / "font-half"
        return try {
            disk.createDirectories(folder)
            disk.write(half) { write(bytes) }
            disk.atomicMove(half, folder / file)
            changes++
            file.substringBeforeLast('.')
        } catch (_: IOException) {
            null
        }
    }

    fun remove(name: String) {
        try {
            removable(name)?.delete()
        } catch (_: IOException) {
            // It stays in the list.
        }
        changes++
    }

    /** Whether the font has italics of its own; other fonts are slanted when drawn. */
    fun hasItalics(name: String) = name == "Lora" || name in systemFonts

    /**
     * The font called [name], for text of this [weight]. The text has to be given the weight too:
     * system fonts and files of one's own take it from there. An unknown name gives the usual font,
     * a damaged file gives serif.
     */
    @OptIn(ExperimentalTextApi::class)
    @Composable
    fun rememberFamily(name: String, weight: Int): FontFamily {
        val font = bundled[name]
        if (font == null)
            return remember(name, changes) {
                systemFonts[name] ?: removable(name)?.let(::ofFile) ?: FontFamily.Default
            }
        val range = font.weights
        val w = if (range == null) FontWeight.Normal else FontWeight(weight.coerceIn(range))

        @Composable
        fun face(file: FontResource, style: FontStyle) =
            if (range == null) Font(file, w, style)
            else Font(file, w, style, FontVariation.Settings(FontVariation.weight(w.weight)))
        val upright = face(font.upright, FontStyle.Normal)
        val italic = font.italic?.let { face(it, FontStyle.Italic) }
        return remember(upright, italic) { FontFamily(listOfNotNull(upright, italic)) }
    }

    private fun ofFile(file: Path): FontFamily =
        try {
            if (readableFont(disk.read(file) { readByteArray() })) fileFont(file)
            else FontFamily.Serif
        } catch (_: IOException) {
            FontFamily.Serif
        }
}
