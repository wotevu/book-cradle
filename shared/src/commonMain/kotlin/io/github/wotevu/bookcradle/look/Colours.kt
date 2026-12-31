package io.github.wotevu.bookcradle.look

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.roundToInt

/** Contrast of two opaque colours after the WCAG rules, from 1 to 21. */
fun contrast(a: Color, b: Color): Double {
    val x = a.luminance() + .05
    val y = b.luminance() + .05
    return if (x > y) x / y else y / x
}

/** Blends sRGB values, which keeps the hue; Compose's lerp shifts it. */
fun mix(a: Color, b: Color, part: Float) =
    Color(
        a.red + (b.red - a.red) * part,
        a.green + (b.green - a.green) * part,
        a.blue + (b.blue - a.blue) * part,
        a.alpha + (b.alpha - a.alpha) * part,
    )

/** Hue in degrees, saturation and brightness from 0 to 1. */
class Hsv(val hue: Float, val saturation: Float, val value: Float)

fun Color.hsv(): Hsv {
    val top = maxOf(red, green, blue)
    val range = top - minOf(red, green, blue)
    return Hsv(hue(top, range), if (top == 0f) 0f else range / top, top)
}

/** Hue in degrees, saturation and lightness from 0 to 1. */
fun Color.hsl(): Hsv {
    val top = maxOf(red, green, blue)
    val low = minOf(red, green, blue)
    val light = (top + low) / 2
    val range = top - low
    return Hsv(
        hue(top, range),
        if (range == 0f) 0f else range / (1 - abs(2 * light - 1)),
        light,
    )
}

private fun Color.hue(top: Float, range: Float): Float {
    if (range == 0f) return 0f
    val h =
        when (top) {
            red -> (green - blue) / range % 6
            green -> (blue - red) / range + 2
            else -> (red - green) / range + 4
        }
    return (h * 60 + 360) % 360
}

/** "#RRGGBB" without the "#". */
fun Color.hex(): String =
    listOf(red, green, blue).joinToString("") {
        (it * 255).roundToInt().toString(16).padStart(2, '0')
    }

/**
 * Random numbers that are the same on every system for the same [seed], so that a drawing always
 * looks the same.
 */
class Dice(seed: Long) {
    private var state = (seed xor 0x5DEECE66DL) and MASK

    private fun next(bits: Int): Int {
        state = (state * 0x5DEECE66DL + 0xBL) and MASK
        return (state ushr (48 - bits)).toInt()
    }

    /** From 0 until [end]. */
    fun nextInt(end: Int): Int {
        if (end and -end == end) return ((end * next(31).toLong()) shr 31).toInt()
        while (true) {
            val bits = next(31)
            val r = bits % end
            if (bits - r + (end - 1) >= 0) return r
        }
    }

    /** From 0 to 1. */
    fun nextFloat() = next(24) / (1 shl 24).toFloat()

    /** From 0 to 1. */
    fun nextDouble() = ((next(26).toLong() shl 27) + next(27)) * (1.0 / (1L shl 53))

    private companion object {
        const val MASK = (1L shl 48) - 1
    }
}
