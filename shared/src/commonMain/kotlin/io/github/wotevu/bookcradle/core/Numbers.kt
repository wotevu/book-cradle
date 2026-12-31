package io.github.wotevu.bookcradle.core

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** With exactly [places] digits after the point, on every system: 3.14159 as "3.1". */
fun Number.fixed(places: Int): String {
    val d = toDouble()
    val scale = 10.0.pow(places)
    val n = abs(d * scale).roundToLong()
    val whole = "${n / scale.toLong()}"
    val sign = if (d < 0 && n != 0L) "-" else ""
    return if (places == 0) sign + whole
    else sign + whole + "." + "${n % scale.toLong()}".padStart(places, '0')
}

/** With a comma after every three digits: "12,345". */
fun Number.grouped(): String {
    val n = toLong()
    val s = abs(n).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (n < 0) "-$s" else s
}

/** In hexadecimal, capital letters, at least [digits] long. */
fun Int.hex(digits: Int): String = toUInt().toString(16).uppercase().padStart(digits, '0')

/** The colour in "#RRGGBB" or "#AARRGGBB"; null if it is something else. */
fun readColor(s: String): Int? =
    s.takeIf { it.startsWith('#') && (it.length == 7 || it.length == 9) }
        ?.drop(1)
        ?.toLongOrNull(16)
        ?.let { (if (s.length == 7) it or 0xFF000000 else it).toInt() }

/** "1.2 MB": a size with few digits, in thousands. */
fun fileSize(bytes: Long): String {
    var n = bytes.toDouble()
    var unit = 0
    while (n > 900 && unit < 4) {
        n /= 1000
        unit++
    }
    val digits = if (unit == 0 || n >= 10) 0 else if (n < 1) 2 else 1
    return n.fixed(digits) + " " + listOf("B", "kB", "MB", "GB", "TB")[unit]
}
