package io.github.wotevu.bookcradle.formats

import io.github.wotevu.bookcradle.core.BadBook
import okio.FileHandle

// The container of Kindle books, and how their text is packed. How these files are built was
// learned from foliate-js (MIT license, see docs/credits.md), which reads them in the browser.

/** Numbers and texts at a place in a record; the most important byte comes first. */
internal fun ByteArray.u8(at: Int) = if (at in indices) this[at].toInt() and 0xFF else 0

internal fun ByteArray.u16(at: Int) = u8(at) shl 8 or u8(at + 1)

internal fun ByteArray.u32(at: Int): Long = u16(at).toLong() shl 16 or u16(at + 2).toLong()

internal fun ByteArray.ascii(at: Int, length: Int) = buildString {
    for (i in at until minOf(at + length, this@ascii.size)) append(u8(i).toChar())
}

/** A number that is not there. */
internal const val NONE = 0xFFFFFFFFL

/** A Palm database: a file of numbered records. */
internal class Palm(private val file: FileHandle) {
    /** What the file says it is: "BOOKMOBI" for Kindle books. */
    val kind: String
    val count: Int
    private val starts: LongArray
    private val size = file.size()

    init {
        val head = read(0, 78)
        kind = head.ascii(60, 8)
        count = head.u16(76)
        val list = read(78, count * 8)
        starts = LongArray(count) { list.u32(it * 8) }
    }

    private fun read(at: Long, length: Int): ByteArray {
        val b = ByteArray(length)
        var have = 0
        while (have < length) {
            val n = file.read(at + have, b, have, length - have)
            if (n <= 0) throw BadBook("This book is damaged: it ends too early")
            have += n
        }
        return b
    }

    fun record(i: Int): ByteArray {
        if (i !in starts.indices) throw BadBook("This book is damaged: a part of it is missing")
        val end = if (i + 1 < count) starts[i + 1] else size
        val length = end - starts[i]
        if (length !in 0..MOST) throw BadBook("This book is damaged: its parts are mixed up")
        return read(starts[i], length.toInt())
    }

    private companion object {
        /** No record is this large; a damaged list of records could say so. */
        const val MOST = 64L * 1024 * 1024
    }
}

/** Bytes that are added one after the other. */
internal class Bytes(room: Int = 4096) {
    private var b = ByteArray(room)
    var size = 0
        private set

    private fun room(more: Int) {
        if (size + more > b.size) b = b.copyOf(maxOf(b.size * 2, size + more))
    }

    operator fun plusAssign(x: Int) {
        room(1)
        b[size++] = x.toByte()
    }

    fun add(from: ByteArray, at: Int = 0, end: Int = from.size) {
        room(end - at)
        from.copyInto(b, size, at, end)
        size += end - at
    }

    /** Repeats what stands [back] bytes before the end; the two may overlap. */
    fun again(back: Int, length: Int) {
        if (back !in 1..size) throw BadBook("This book is damaged: its text cannot be unpacked")
        room(length)
        repeat(length) {
            b[size] = b[size - back]
            size++
        }
    }

    fun get() = b.copyOf(size)
}

/** The simple way of packing. */
internal fun unpackPalm(from: ByteArray, end: Int): ByteArray {
    val to = Bytes(end * 2 + 64)
    var i = 0
    while (i < end) {
        val x = from.u8(i++)
        when {
            x == 0 || x in 9..0x7F -> to += x
            x <= 8 -> {
                val stop = minOf(i + x, end)
                to.add(from, i, stop)
                i = stop
            }
            x <= 0xBF -> {
                if (i >= end) break
                val pair = x shl 8 or from.u8(i++)
                to.again(pair and 0x3FFF shr 3, (pair and 7) + 3)
            }
            else -> {
                to += ' '.code
                to += x xor 0x80
            }
        }
    }
    return to.get()
}

/** The other way of packing: a dictionary in records of its own, with codes of varying length. */
internal class Huffman(first: Int, count: Int, record: (Int) -> ByteArray) {
    private val found = BooleanArray(256)
    private val lengths = IntArray(256)
    private val values = LongArray(256)
    private val least = LongArray(33)
    private val most = LongArray(33)
    private val words = ArrayList<ByteArray>()
    /** Words that are packed themselves are unpacked when they are first needed. */
    private val ready = ArrayList<Boolean>()

    init {
        val head = record(first)
        if (head.ascii(0, 4) != "HUFF") throw damaged()
        val one = head.u32(8).toInt()
        val two = head.u32(12).toInt()
        for (i in 0 until 256) {
            val x = head.u32(one + i * 4)
            found[i] = x and 0x80 != 0L
            lengths[i] = (x and 0x1F).toInt()
            values[i] = x ushr 8
        }
        for (i in 1..32) {
            least[i] = head.u32(two + (i - 1) * 8)
            most[i] = head.u32(two + (i - 1) * 8 + 4)
        }
        for (k in 1 until count) {
            val r = record(first + k)
            if (r.ascii(0, 4) != "CDIC") throw damaged()
            val start = r.u32(4).toInt()
            val all = r.u32(8).toInt()
            val bits = r.u32(12).toInt()
            if (bits !in 0..24) throw damaged()
            repeat(minOf(1 shl bits, all - words.size)) { i ->
                val at = start + r.u16(start + i * 2)
                val x = r.u16(at)
                val end = at + 2 + (x and 0x7FFF)
                if (end > r.size) throw damaged()
                words += r.copyOfRange(at + 2, end)
                ready += x and 0x8000 != 0
            }
        }
    }

    private fun damaged() = BadBook("This book is damaged: its text cannot be unpacked")

    /** The 32 bits from this bit on; zeros after the end. */
    private fun bits(b: ByteArray, from: Int): Long {
        val at = from shr 3
        var x = 0L
        for (i in at..at + 4) x = x shl 8 or b.u8(i).toLong()
        return x ushr 8 - (from and 7) and 0xFFFFFFFFL
    }

    fun unpack(b: ByteArray, end: Int = b.size, depth: Int = 0): ByteArray {
        if (depth > 32) throw damaged()
        val to = Bytes(end * 3 + 64)
        val last = end * 8
        var i = 0
        while (i < last) {
            val x = bits(b, i)
            val top = (x ushr 24).toInt()
            var length = lengths[top]
            var value = values[top]
            if (!found[top]) {
                while (length <= 32 && x ushr 32 - length < least[length]) length++
                if (length > 32) throw damaged()
                value = most[length]
            }
            if (length == 0) throw damaged()
            i += length
            if (i > last) break
            val n = (value - (x ushr 32 - length)).toInt()
            if (n !in words.indices) throw damaged()
            if (!ready[n]) {
                // A word that needs itself would never end.
                ready[n] = true
                words[n] = unpack(words[n], depth = depth + 1)
            }
            to.add(words[n])
        }
        return to.get()
    }
}

/** A table in a Kindle book: names with numbers, which are sorted by what they mean. */
internal class Index(first: Int, text: (ByteArray) -> String, record: (Int) -> ByteArray) {
    class Row(val name: String, private val tags: Map<Int, List<Int>>) {
        operator fun get(tag: Int, n: Int = 0): Int? = tags[tag]?.getOrNull(n)
    }

    val rows = ArrayList<Row>()
    /** Texts the rows point to. */
    val texts = HashMap<Int, String>()

    private class Tag(val tag: Int, val values: Int, val mask: Int, val end: Boolean)

    init {
        val head = record(first)
        check(head, "INDX")
        val at = head.u32(4).toInt()
        val records = head.u32(24).toInt()
        val lists = head.u32(52).toInt()
        if (head.ascii(at, 4) != "TAGX") throw damaged()
        val length = head.u32(at + 4).toInt()
        val controls = head.u32(at + 8).toInt()
        val kinds =
            (at + 12 until at + length step 4).map {
                Tag(head.u8(it), head.u8(it + 1), head.u8(it + 2), head.u8(it + 3) and 1 == 1)
            }
        for (k in 0 until lists) {
            val r = record(first + records + k + 1)
            var i = 0
            while (i < r.size) {
                val start = i
                val (size, used) = number(r, i)
                i += used
                // The record is filled up with zeros.
                if (size > 0)
                    texts[k * 0x10000 + start] =
                        text(r.copyOfRange(minOf(i, r.size), minOf(i + size, r.size)))
                i += size
            }
        }
        for (k in 0 until records) {
            val r = record(first + 1 + k)
            check(r, "INDX")
            val list = r.u32(20).toInt()
            for (j in 0 until r.u32(24).toInt()) {
                val row = r.u16(list + 4 + 2 * j)
                val name = r.u8(row)
                rows += Row(r.ascii(row + 1, name), tags(r, row + 1 + name, kinds, controls))
            }
        }
    }

    private fun tags(
        r: ByteArray,
        start: Int,
        kinds: List<Tag>,
        controls: Int,
    ): Map<Int, List<Int>> {
        var control = start
        var at = start + controls
        // How many numbers each tag has, or how many bytes they take (then negative).
        val counts = ArrayList<Pair<Tag, Int>>()
        for (t in kinds) {
            if (t.end) {
                control++
                continue
            }
            val x = r.u8(control) and t.mask
            if (x == t.mask && t.mask.countOneBits() > 1) {
                val (bytes, used) = number(r, at)
                at += used
                counts += t to -bytes
            } else
                counts +=
                    t to
                        if (x == t.mask) t.values
                        else (x shr t.mask.countTrailingZeroBits()) * t.values
        }
        return counts.associate { (t, count) ->
            val l = ArrayList<Int>()
            val from = at
            while (if (count >= 0) l.size < count else at - from < -count) {
                if (at >= r.size) throw damaged()
                val (x, used) = number(r, at)
                l += x
                at += used
            }
            t.tag to l
        }
    }

    private fun check(r: ByteArray, name: String) {
        if (r.ascii(0, 4) != name) throw damaged()
    }

    private fun damaged() = BadBook("This book is damaged: a list in it cannot be read")

    companion object {
        /** A number of one to four bytes, the last of which is marked; and how many they were. */
        fun number(b: ByteArray, at: Int): Pair<Int, Int> {
            var x = 0
            for (i in 0 until 4) {
                val y = b.u8(at + i)
                x = x shl 7 or (y and 0x7F)
                if (y and 0x80 != 0) return x to i + 1
            }
            return x to 4
        }
    }
}
