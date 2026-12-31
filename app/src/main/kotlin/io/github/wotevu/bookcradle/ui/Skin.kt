package io.github.wotevu.bookcradle.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.Palette
import kotlin.math.pow
import kotlin.math.roundToInt

/** The colours of a [Palette] for View-based screens, by the part they paint, all opaque. */
class Shades(val from: Palette) {
    private fun Color.solid() = copy(alpha = 1f).toArgb()

    val page = from.bg.solid()
    val card = from.card.solid()
    val edge = from.line.solid()
    val bar = from.bg.solid()
    /** Header of the reader's side drawer. */
    val head = from.card.solid()
    val dialog = from.card.solid()
    /** Popups look raised: a lighter surface in dark themes, plain card colour in light ones. */
    val popup = (if (from.light) from.card else from.card2).solid()
    /** The reader's bars. Opaque, because the page behind may be dark while the app is light. */
    val panel = from.card.solid()
    val text = from.text.solid()
    val soft = from.soft.solid()
    val line = from.line.solid()
    val field = from.card2.solid()
    val red = from.red.solid()
    val skyTop = from.sky2.solid()
    val skyLow = from.sky1.solid()
    val onSky = from.onSky.solid()
    val moon = from.skyAccent.solid()
    val star = from.star.solid()

    /** Selection fill. A custom accent colour is toned down until text on it is readable. */
    val filled: Int
    val accent: Int
    /**
     * Sliders, checkboxes and switches. The white switch knob and the white tick on a cover must
     * stay visible on it.
     */
    val control: Int
    /** Icons on a cover sit on a dark disc in every theme. */
    val ring = if (from.paper) Hue.WHITE else Hue.fit(from.skyAccent.toArgb(), true, 4.5, DISC)

    init {
        var c = Hue.fit(from.accent2.toArgb(), !from.light, 3.0, card)
        while (!from.light && Hue.light(c) > .5) c = Hue.mix(c, Hue.BLACK, .04f)
        control = c
        var f = from.accentBg.toArgb()
        var part = 1f
        while (part > .1f && Hue.contrast(text, f) < 4.5) {
            part -= .1f
            f = Hue.mix(card, from.accentBg.toArgb(), part)
        }
        filled = f
        accent = Hue.fit(from.accent.toArgb(), !from.light, 4.5, card, page, popup, f)
    }

    private companion object {
        const val DISC = 0xFF202020.toInt()
    }
}

/** Colour maths for opaque colours, using the WCAG contrast rules. */
private object Hue {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = -1

    fun light(c: Int): Double {
        fun part(shift: Int): Double {
            val v = (c shr shift and 255) / 255.0
            return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
        }
        return .2126 * part(16) + .7152 * part(8) + .0722 * part(0)
    }

    fun contrast(a: Int, b: Int): Double {
        val x = light(a) + .05
        val y = light(b) + .05
        return if (x > y) x / y else y / x
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun part(shift: Int): Int {
            val v = a shr shift and 255
            return (v + ((b shr shift and 255) - v) * t).roundToInt() shl shift
        }
        return BLACK or part(16) or part(8) or part(0)
    }

    /**
     * [c] if it is readable on all of [on], otherwise lightened or darkened with the same hue.
     * Lightening raises brightness first, then reduces saturation.
     */
    fun fit(c: Int, lighten: Boolean, need: Double, vararg on: Int): Int {
        fun reads(x: Int) = on.all { contrast(x, it) >= need }
        var from = c or BLACK
        if (reads(from)) return from
        var to = BLACK
        if (lighten) {
            val top = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255)
            if (top > 0) {
                fun up(shift: Int) = ((c shr shift and 255) * 255f / top).roundToInt() shl shift
                val bright = BLACK or up(16) or up(8) or up(0)
                for (i in 1..20) mix(from, bright, i / 20f).let { if (reads(it)) return it }
                from = bright
            }
            to = -1
        }
        for (i in 1..50) mix(from, to, i / 50f).let { if (reads(it)) return it }
        return to
    }
}

/**
 * Theme of the View-based screens (everything but the page). All colours come from
 * [AppThemes.palette].
 */
object Skin {
    private var now = Shades(AppThemes.night.palette)
    /** The palette the colours were made from. */
    val palette
        get() = now.from

    /** Applies the palette the settings ask for. */
    fun wear() {
        val p = AppThemes.palette()
        if (p != now.from) now = Shades(p)
    }

    val night
        get() = !now.from.light

    /** E-paper: black on white, no animation. */
    val paper
        get() = now.from.paper

    /** The app's own drawings, too fine for e-paper. */
    val cradle
        get() = !paper

    /** Scales down the corner radii given in the screens. */
    val curve
        get() = if (cradle) .62f else 1f

    val page
        get() = now.page

    val card
        get() = now.card

    val cardEdge
        get() = now.edge

    val bar
        get() = now.bar

    val head
        get() = now.head

    val dialog
        get() = now.dialog

    val popup
        get() = now.popup

    val panel
        get() = now.panel

    val text
        get() = now.text

    val soft
        get() = now.soft

    val line
        get() = now.line

    val accent
        get() = now.accent

    val button
        get() = now.accent

    val filled
        get() = now.filled

    val field
        get() = now.field

    val red
        get() = now.red

    val ring
        get() = now.ring

    val skyTop
        get() = now.skyTop

    val skyLow
        get() = now.skyLow

    val onSky
        get() = now.onSky

    val moon
        get() = now.moon

    val star
        get() = now.star

    /** Sliders, checkboxes and switches. */
    val blue
        get() = now.control
}
