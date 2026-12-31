package io.github.wotevu.bookcradle.core

/** The text of a file in a book: XHTML, CSS or XML, in the encoding it names or shows. */
fun readText(b: ByteArray): String {
    fun first(i: Int) = b.getOrNull(i)?.toInt()?.and(0xFF)
    if (b.size > 2 && first(0) == 0xFF && first(1) == 0xFE) return wide(b, 0)
    if (b.size > 2 && first(0) == 0xFE && first(1) == 0xFF) return wide(b, 1)
    val head = latin(b.copyOf(minOf(200, b.size)))
    return when (val name = encoding.find(head)?.groupValues?.get(1)?.lowercase()) {
        null,
        "utf-8",
        "utf8" -> b.decodeToString()
        "iso-8859-1",
        "latin1" -> latin(b)
        else -> decode(b, name) ?: b.decodeToString()
    }
}

private val encoding = Regex("encoding=[\"']([^\"']+)")

/** ISO 8859-1: every byte is the character with that number. */
internal fun latin(b: ByteArray) =
    CharArray(b.size) { (b[it].toInt() and 0xFF).toChar() }.concatToString()

/** UTF-16, with the low byte at [low] of each pair. */
private fun wide(b: ByteArray, low: Int) =
    CharArray(b.size / 2) {
            val at = it * 2
            ((b[at + low].toInt() and 0xFF) or (b[at + 1 - low].toInt() and 0xFF shl 8)).toChar()
        }
        .concatToString()
