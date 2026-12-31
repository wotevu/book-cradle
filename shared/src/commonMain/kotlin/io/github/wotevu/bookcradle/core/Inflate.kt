package io.github.wotevu.bookcradle.core

/**
 * Unpacks "deflate" data (RFC 1951), the way files in a zip are packed. For systems without one of
 * their own.
 */
internal class Inflate(private val data: ByteArray, size: Int) {
    private var out = ByteArray(maxOf(size, 16))
    private var length = 0
    private var at = 0
    private var bits = 0
    private var held = 0

    private class Codes(lengths: IntArray) {
        /** How many codes there are of each length, and the symbols in the order of their codes. */
        val count = IntArray(16)
        val symbols = IntArray(lengths.size)

        init {
            for (l in lengths) count[l]++
            count[0] = 0
            val next = IntArray(16)
            for (i in 1..15) next[i] = next[i - 1] + count[i - 1]
            for ((s, l) in lengths.withIndex()) if (l > 0) symbols[next[l]++] = s
        }
    }

    private fun bits(n: Int): Int {
        while (held < n) {
            if (at >= data.size) throw BadZip("The packed data ends too early")
            bits = bits or ((data[at++].toInt() and 0xFF) shl held)
            held += 8
        }
        val r = bits and ((1 shl n) - 1)
        bits = bits ushr n
        held -= n
        return r
    }

    private fun symbol(c: Codes): Int {
        var code = 0
        var first = 0
        var index = 0
        for (l in 1..15) {
            code = code or bits(1)
            val n = c.count[l]
            if (code - n < first) return c.symbols[index + code - first]
            index += n
            first = (first + n) shl 1
            code = code shl 1
        }
        throw BadZip("The packed data is damaged")
    }

    private fun room(n: Int) {
        if (length + n > out.size) out = out.copyOf(maxOf(out.size * 2, length + n))
    }

    fun all(): ByteArray {
        do {
            val last = bits(1) == 1
            when (bits(2)) {
                0 -> stored()
                1 -> block(fixedLetters, fixedWays)
                2 -> own()
                else -> throw BadZip("The packed data is damaged")
            }
        } while (!last)
        return if (length == out.size) out else out.copyOf(length)
    }

    private fun stored() {
        bits = 0
        held = 0
        if (at + 4 > data.size) throw BadZip("The packed data ends too early")
        val n = (data[at].toInt() and 0xFF) or (data[at + 1].toInt() and 0xFF shl 8)
        at += 4
        if (at + n > data.size) throw BadZip("The packed data ends too early")
        room(n)
        data.copyInto(out, length, at, at + n)
        at += n
        length += n
    }

    /** A block that begins with its own codes. */
    private fun own() {
        val letters = bits(5) + 257
        val ways = bits(5) + 1
        val n = bits(4) + 4
        val lengths = IntArray(19)
        for (i in 0 until n) lengths[order[i]] = bits(3)
        val codes = Codes(lengths)
        val all = IntArray(letters + ways)
        var i = 0
        while (i < all.size) {
            val s = symbol(codes)
            if (s < 16) all[i++] = s
            else {
                val (value, times) =
                    when (s) {
                        16 -> all.getOrElse(i - 1) { 0 } to 3 + bits(2)
                        17 -> 0 to 3 + bits(3)
                        else -> 0 to 11 + bits(7)
                    }
                if (i + times > all.size) throw BadZip("The packed data is damaged")
                repeat(times) { all[i++] = value }
            }
        }
        block(Codes(all.copyOf(letters)), Codes(all.copyOfRange(letters, all.size)))
    }

    private fun block(letters: Codes, ways: Codes) {
        while (true) {
            val s = symbol(letters)
            if (s == 256) return
            if (s < 256) {
                room(1)
                out[length++] = s.toByte()
                continue
            }
            val k = s - 257
            if (k > 28) throw BadZip("The packed data is damaged")
            val n = lengthFrom[k] + bits(lengthBits[k])
            val d = symbol(ways)
            if (d > 29) throw BadZip("The packed data is damaged")
            val back = wayFrom[d] + bits(wayBits[d])
            if (back > length) throw BadZip("The packed data is damaged")
            room(n)
            // One by one: the source may reach into what is being written.
            repeat(n) {
                out[length] = out[length - back]
                length++
            }
        }
    }

    private companion object {
        val order = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val lengthBits = IntArray(29) { if (it < 8 || it == 28) 0 else (it - 4) / 4 }
        val lengthFrom =
            IntArray(29).also { a ->
                var n = 3
                for (i in 0 until 28) {
                    a[i] = n
                    n += 1 shl lengthBits[i]
                }
                a[28] = 258
            }
        val wayBits = IntArray(30) { if (it < 4) 0 else (it - 2) / 2 }
        val wayFrom =
            IntArray(30).also { a ->
                var n = 1
                for (i in 0 until 30) {
                    a[i] = n
                    n += 1 shl wayBits[i]
                }
            }
        val fixedLetters =
            Codes(
                IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 }
            )
        val fixedWays = Codes(IntArray(30) { 5 })
    }
}
