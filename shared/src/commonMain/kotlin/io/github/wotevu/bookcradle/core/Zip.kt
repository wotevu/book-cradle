package io.github.wotevu.bookcradle.core

import okio.Buffer
import okio.FileHandle
import okio.FileSystem
import okio.IOException
import okio.Path

/** The file is not a zip, or is too damaged to read. */
class BadZip(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * A zip file. Opening reads only its list of files. Several threads may read at once; a [close]
 * takes effect once they are done.
 */
class Zip(files: FileSystem, path: Path) {
    private class Entry(val at: Long, val packed: Long, val size: Long, val method: Int)

    private val handle: FileHandle = files.openReadOnly(path)
    private val entries = LinkedHashMap<String, Entry>()

    init {
        try {
            list()
        } catch (e: Exception) {
            handle.close()
            throw if (e is IOException && e !is okio.EOFException) e
            else BadZip("This is not a zip file, or it is damaged", e)
        }
    }

    /** Names and unpacked sizes in the order of the file, without folders. */
    val sizes: Map<String, Long>
        get() = entries.mapValues { it.value.size }

    /** The list of files is at the end, before a comment of any length up to 64 KB. */
    private fun list() {
        val all = handle.size()
        val length = minOf(all, 22L + 0xFFFF).toInt()
        val tail = bytes(all - length, length)
        var p = length - 22
        while (p >= 0 && tail.int(p) != END) p--
        if (p < 0) throw BadZip("This is not a zip file")
        val far = p >= 20 && tail.int(p - 20) == FAR_END
        val end = if (far) bytes(tail.long(p - 20 + 8), 56) else null
        val size = end?.long(40) ?: tail.long32(p + 12)
        val said = end?.long(48) ?: tail.long32(p + 16)
        // Something may have been put in front of the file; then all places in it are off by that.
        val from = if (end == null) all - length + p - size else said
        val shift = from - said
        if (from < 0 || size > Int.MAX_VALUE) throw BadZip("The list of files is damaged")
        val l = bytes(from, size.toInt())
        var i = 0
        while (i + 46 <= l.size && l.int(i) == LISTED) {
            val name = l.short(i + 28)
            val extra = l.short(i + 30)
            var packed = l.long32(i + 20)
            var unpacked = l.long32(i + 24)
            var at = l.long32(i + 42)
            // Large files have their real numbers in an extra field.
            var x = i + 46 + name
            val stop = x + extra
            while (x + 4 <= stop) {
                val n = l.short(x + 2)
                if (l.short(x) == 1) {
                    var y = x + 4
                    fun next(old: Long) =
                        if (old == 0xFFFFFFFFL && y + 8 <= stop) l.long(y).also { y += 8 } else old
                    unpacked = next(unpacked)
                    packed = next(packed)
                    at = next(at)
                }
                x += 4 + n
            }
            val called = named(l.copyOfRange(i + 46, i + 46 + name))
            if (!called.endsWith('/'))
                entries[called] = Entry(at + shift, packed, unpacked, l.short(i + 10))
            i = stop + l.short(i + 32)
        }
    }

    /** Some old zips have names that are not in UTF-8. */
    private fun named(b: ByteArray) =
        try {
            b.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            latin(b)
        }

    /** Null if there is no such file. */
    fun read(name: String): ByteArray? {
        val e = entries[name] ?: return null
        if (e.packed > Int.MAX_VALUE || e.size > Int.MAX_VALUE) throw BadZip("Too large: $name")
        try {
            val head = bytes(e.at, 30)
            if (head.int(0) != FILE) throw BadZip("Damaged: $name")
            val data = bytes(e.at + 30 + head.short(26) + head.short(28), e.packed.toInt())
            return when (e.method) {
                0 -> data
                8 -> inflate(data, e.size.toInt())
                else -> throw BadZip("Packed in a way this app does not know: $name")
            }
        } catch (x: okio.EOFException) {
            throw BadZip("Damaged: $name", x)
        }
    }

    fun close() = handle.close()

    private fun bytes(at: Long, n: Int): ByteArray {
        if (at < 0) throw BadZip("The list of files is damaged")
        val b = Buffer()
        var have = 0L
        while (have < n) {
            val got = handle.read(at + have, b, n - have)
            if (got < 0) throw okio.EOFException()
            have += got
        }
        return b.readByteArray()
    }

    private companion object {
        const val END = 0x06054b50
        const val FAR_END = 0x07064b50
        const val LISTED = 0x02014b50
        const val FILE = 0x04034b50

        fun ByteArray.short(i: Int) =
            (this[i].toInt() and 0xFF) or (this[i + 1].toInt() and 0xFF shl 8)

        fun ByteArray.int(i: Int) = short(i) or (short(i + 2) shl 16)

        fun ByteArray.long32(i: Int) = int(i).toLong() and 0xFFFFFFFFL

        fun ByteArray.long(i: Int) = long32(i) or (long32(i + 4) shl 32)
    }
}
