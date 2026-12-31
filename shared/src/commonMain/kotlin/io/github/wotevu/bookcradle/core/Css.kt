package io.github.wotevu.bookcradle.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Styling from the book's CSS for a piece of text. Unset values are null and inherit from the
 * parent element.
 */
data class Look(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val raise: Int = 0,
    val size: Float = 1f,
    val color: Int? = null,
    val align: Align? = null,
    val indent: Float? = null,
    val hidden: Boolean = false,
    val pre: Boolean = false,
    val top: Float = 0f,
    val bottom: Float = 0f,
    val left: Float = 0f,
    val link: String? = null,
    val font: String? = null,
)

enum class Align {
    START,
    CENTER,
    END,
    JUSTIFY,
}

/**
 * "Preview with publisher formatting": while on, the book is rendered as a web browser would. Not
 * persisted.
 */
object Preview {
    var on by mutableStateOf(false)
}

/**
 * Which parts of the book's formatting to apply. Indents and margins are always read; the page
 * decides about them. [browser]: also apply browser defaults where the book specifies nothing.
 */
data class Follow(
    val fontStyles: Boolean,
    val fontSizes: Boolean,
    val colors: Boolean,
    val justify: Boolean,
    val align: Boolean,
    val fonts: Boolean,
    val browser: Boolean = false,
) {
    companion object {
        fun now(): Follow =
            if (Preview.on) everything.copy(browser = true)
            else
                Follow(
                    S.keepStyles(),
                    S.keepSizes(),
                    S.keepColours(),
                    justify = false,
                    S.keepAlign(),
                    S.bookFonts(),
                )

        val everything = Follow(true, true, true, true, true, true)
    }
}

class Element(val tag: String, val id: String, val classes: List<String>)

/**
 * The CSS subset novels use: simple and descendant selectors, no media queries. A chapter's styles
 * are a Css layered on the [book]'s.
 */
class Css(private val book: Css? = null) {
    private class Step(val tag: String, val id: String, val classes: List<String>) {
        fun fits(e: Element) =
            (tag.isEmpty() || tag == e.tag) &&
                (id.isEmpty() || id == e.id) &&
                e.classes.containsAll(classes)
    }

    private class Sheet(
        val steps: List<Step>,
        val rank: Int,
        val values: List<Pair<String, String>>,
    )

    private val sheets = ArrayList<Sheet>()

    fun add(text: String): Css {
        val s =
            text
                .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("@(import|charset|namespace)[^;]*;"), "")
        var i = 0
        while (true) {
            val open = s.indexOf('{', i)
            if (open < 0) break
            var depth = 1
            var end = open + 1
            while (end < s.length && depth > 0) {
                if (s[end] == '{') depth++ else if (s[end] == '}') depth--
                end++
            }
            val head = s.substring(i, open).trim()
            i = end
            if (head.startsWith("@")) continue
            val values = values(s.substring(open + 1, maxOf(open + 1, end - 1)))
            if (values.isEmpty()) continue
            for (one in head.split(',')) {
                if (
                    one.contains(':') ||
                        one.contains('[') ||
                        one.contains('+') ||
                        one.contains('~') ||
                        one.contains('*')
                )
                    continue
                val steps =
                    one.replace(">", " ")
                        .trim()
                        .split(Regex("\\s+"))
                        .filter { it.isNotEmpty() }
                        .map { step(it) }
                if (steps.isEmpty()) continue
                sheets +=
                    Sheet(
                        steps,
                        steps.sumOf {
                            (if (it.id.isEmpty()) 0 else 100) +
                                it.classes.size * 10 +
                                (if (it.tag.isEmpty()) 0 else 1)
                        },
                        values,
                    )
            }
        }
        return this
    }

    private fun step(s: String): Step {
        val parts = Regex("([.#]?)([^.#]+)").findAll(s).toList()
        return Step(
            parts.firstOrNull { it.groupValues[1].isEmpty() }?.groupValues?.get(2)?.lowercase()
                ?: "",
            parts.firstOrNull { it.groupValues[1] == "#" }?.groupValues?.get(2) ?: "",
            parts.filter { it.groupValues[1] == "." }.map { it.groupValues[2] },
        )
    }

    fun find(stack: List<Element>, own: String): List<Pair<String, String>> {
        val hits =
            ((book?.hits(stack) ?: emptyList()) + hits(stack)).sortedBy {
                it.rank
            } // stable sort: later rules win at equal specificity
        return hits.flatMap { it.values } + if (own.isEmpty()) emptyList() else values(own)
    }

    private fun hits(stack: List<Element>) = sheets.filter { fits(it.steps, stack) }

    private fun fits(steps: List<Step>, stack: List<Element>): Boolean {
        if (stack.isEmpty() || !steps.last().fits(stack.last())) return false
        var k = steps.size - 2
        var i = stack.size - 2
        while (k >= 0 && i >= 0) {
            if (steps[k].fits(stack[i])) k--
            i--
        }
        return k < 0
    }

    companion object {
        fun values(s: String): List<Pair<String, String>> =
            s.split(';').mapNotNull { d ->
                val c = d.indexOf(':')
                if (c < 0) null
                else
                    d.substring(0, c).trim().lowercase() to
                        d.substring(c + 1).replace("!important", "").trim().lowercase()
            }

        /** Converts a length to em. */
        fun em(v: String): Float? =
            when {
                v == "0" -> 0f
                v.endsWith("rem") -> v.removeSuffix("rem").toFloatOrNull()
                v.endsWith("em") -> v.removeSuffix("em").toFloatOrNull()
                v.endsWith("px") -> v.removeSuffix("px").toFloatOrNull()?.div(16)
                v.endsWith("pt") -> v.removeSuffix("pt").toFloatOrNull()?.div(12)
                v.endsWith("%") -> v.removeSuffix("%").toFloatOrNull()?.div(100)
                else -> null
            }

        fun color(v: String): Int? =
            when {
                v.startsWith("#") && v.length == 4 ->
                    v.drop(1)
                        .map { "$it$it" }
                        .joinToString("")
                        .toLongOrNull(16)
                        ?.let { (it or 0xFF000000).toInt() }
                v.startsWith("#") && v.length == 7 ->
                    v.drop(1).toLongOrNull(16)?.let { (it or 0xFF000000).toInt() }
                v.startsWith("rgb") ->
                    Regex("[0-9.]+")
                        .findAll(v)
                        .map { it.value.toFloat().toInt().coerceIn(0, 255) }
                        .toList()
                        .let {
                            if (it.size < 3) null
                            else (0xFF shl 24) or (it[0] shl 16) or (it[1] shl 8) or it[2]
                        }
                else -> names[v]
            }

        private val names =
            mapOf(
                "black" to 0xFF000000.toInt(),
                "white" to -1,
                "red" to 0xFFFF0000.toInt(),
                "green" to 0xFF008000.toInt(),
                "blue" to 0xFF0000FF.toInt(),
                "gray" to 0xFF808080.toInt(),
                "grey" to 0xFF808080.toInt(),
                "silver" to 0xFFC0C0C0.toInt(),
                "maroon" to 0xFF800000.toInt(),
                "purple" to 0xFF800080.toInt(),
                "orange" to 0xFFFFA500.toInt(),
                "gold" to 0xFFFFD700.toInt(),
            )

        fun apply(look: Look, values: List<Pair<String, String>>, f: Follow): Look {
            var l = look
            for ((k, v) in values) l =
                when (k) {
                    "font-style" ->
                        if (f.fontStyles) l.copy(italic = v == "italic" || v == "oblique") else l
                    "font-weight" ->
                        if (f.fontStyles)
                            l.copy(
                                bold = v == "bold" || v == "bolder" || (v.toIntOrNull() ?: 0) >= 600
                            )
                        else l
                    "text-decoration",
                    "text-decoration-line" ->
                        if (f.fontStyles)
                            l.copy(underline = "underline" in v, strike = "line-through" in v)
                        else l
                    "font-size" ->
                        if (f.fontSizes)
                            (em(v) ?: sizes[v])?.let { s ->
                                l.copy(
                                    size =
                                        if (
                                            v.endsWith("rem") ||
                                                v.endsWith("px") ||
                                                v.endsWith("pt") ||
                                                v in sizes
                                        )
                                            s
                                        else l.size * s
                                )
                            } ?: l
                        else l
                    "color" -> if (f.colors) l.copy(color = color(v) ?: l.color) else l
                    "text-align" ->
                        when (v) {
                            "center" -> if (f.align) l.copy(align = Align.CENTER) else l
                            "right",
                            "end" -> if (f.align) l.copy(align = Align.END) else l
                            "left",
                            "start" -> if (f.align) l.copy(align = Align.START) else l
                            "justify" ->
                                l.copy(
                                    align = if (f.justify) Align.JUSTIFY else Align.START
                                ) // never centred, even if justify is off
                            else -> l
                        }
                    "text-indent" -> l.copy(indent = em(v) ?: l.indent)
                    "margin-top",
                    "padding-top" -> l.copy(top = l.top + (em(v) ?: 0f))
                    "margin-bottom",
                    "padding-bottom" -> l.copy(bottom = l.bottom + (em(v) ?: 0f))
                    "margin-left",
                    "padding-left" -> l.copy(left = l.left + (em(v) ?: 0f))
                    "margin" ->
                        v.split(' ')
                            .map { em(it) ?: 0f }
                            .let { m ->
                                l.copy(
                                    top = l.top + m[0],
                                    bottom = l.bottom + m.getOrElse(2) { m[0] },
                                    left = l.left + m.getOrElse(3) { m.getOrElse(1) { m[0] } },
                                )
                            }
                    "vertical-align" ->
                        l.copy(
                            raise =
                                when (v) {
                                    "super" -> 1
                                    "sub" -> -1
                                    else -> l.raise
                                }
                        )
                    "white-space" -> l.copy(pre = v.startsWith("pre"))
                    "font-family" ->
                        if (f.fonts) l.copy(font = v.substringBefore(',').trim('"', '\'', ' '))
                        else l
                    "display",
                    "visibility" -> l.copy(hidden = l.hidden || v == "none" || v == "hidden")
                    else -> l
                }
            return l
        }

        private val sizes =
            mapOf(
                "xx-small" to .6f,
                "x-small" to .75f,
                "small" to .89f,
                "smaller" to .85f,
                "medium" to 1f,
                "large" to 1.2f,
                "larger" to 1.2f,
                "x-large" to 1.5f,
                "xx-large" to 2f,
            )
    }
}
