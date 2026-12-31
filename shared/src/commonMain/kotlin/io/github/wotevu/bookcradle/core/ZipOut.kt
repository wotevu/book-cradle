package io.github.wotevu.bookcradle.core

import okio.BufferedSink

/** Writes a zip file, one entry after the other. */
internal class ZipOut(private val to: BufferedSink) {
    private class Entry(
        val name: ByteArray,
        val at: Int,
        val sum: Int,
        val packed: Int,
        val size: Int,
        val method: Int,
    )

    private val entries = ArrayList<Entry>()
    private var at = 0

    fun put(name: String, data: ByteArray) {
        val small = deflate(data)?.takeIf { it.size < data.size }
        val e =
            Entry(
                name.encodeToByteArray(),
                at,
                sum(data),
                (small ?: data).size,
                data.size,
                if (small == null) 0 else 8,
            )
        entries += e
        to.writeIntLe(0x04034b50)
        about(e)
        to.write(e.name)
        to.write(small ?: data)
        at += 30 + e.name.size + e.packed
    }

    /** What stands both in front of the data and in the list at the end. */
    private fun about(e: Entry) {
        to.writeShortLe(20)
        // The name is in UTF-8.
        to.writeShortLe(0x0800)
        to.writeShortLe(e.method)
        // The first day a zip can say, 1980-01-01.
        to.writeShortLe(0)
        to.writeShortLe(0x21)
        to.writeIntLe(e.sum)
        to.writeIntLe(e.packed)
        to.writeIntLe(e.size)
        to.writeShortLe(e.name.size)
        to.writeShortLe(0)
    }

    /** Writes the list of entries. The sink is left open. */
    fun finish() {
        var size = 0
        for (e in entries) {
            to.writeIntLe(0x02014b50)
            to.writeShortLe(20)
            about(e)
            repeat(3) { to.writeShortLe(0) }
            to.writeIntLe(0)
            to.writeIntLe(e.at)
            to.write(e.name)
            size += 46 + e.name.size
        }
        to.writeIntLe(0x06054b50)
        to.writeIntLe(0)
        // More files than this number can say are counted by the reader itself.
        repeat(2) { to.writeShortLe(minOf(entries.size, 0xFFFF)) }
        to.writeIntLe(size)
        to.writeIntLe(at)
        to.writeShortLe(0)
    }

    private companion object {
        val table =
            IntArray(256) { n ->
                var c = n
                repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
                c
            }

        fun sum(b: ByteArray): Int {
            var c = -1
            for (x in b) c = table[(c xor x.toInt()) and 0xFF] xor (c ushr 8)
            return c.inv()
        }
    }
}
