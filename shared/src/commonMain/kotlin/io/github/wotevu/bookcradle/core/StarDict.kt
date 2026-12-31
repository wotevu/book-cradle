package io.github.wotevu.bookcradle.core

import okio.Buffer
import okio.Path
import okio.buffer
import okio.use

/** The file is not a dictionary in the StarDict format, or is too damaged to read. */
class BadDictionary(cause: Throwable? = null) : okio.IOException("Not a StarDict dictionary", cause)

/**
 * Reads dictionaries in the StarDict format: an .ifo, an .idx and a .dict file, together in a .zip
 * or .tar.gz, as they are offered for download.
 */
internal object StarDict {
    /** Turns [data] into a [Dictionary] in the file [to]; [name] is what to call it otherwise. */
    fun convert(data: ByteArray, name: String, to: Path): String {
        try {
            val files = unpacked(data)
            fun file(end: String) =
                files.entries.firstOrNull { it.key.endsWith(end) }?.value
                    ?: files.entries
                        .firstOrNull { it.key.endsWith("$end.gz") }
                        ?.value
                        ?.let(::gunzip)
            val info =
                (file(".ifo") ?: throw BadDictionary())
                    .decodeToString()
                    .lines()
                    .filter { '=' in it }
                    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            val index = file(".idx") ?: throw BadDictionary()
            val text =
                file(".dict")
                    ?: files.entries
                        .firstOrNull { it.key.endsWith(".dict.dz") }
                        ?.value
                        ?.let(::gunzip)
                    ?: throw BadDictionary()
            val called = info["bookname"]?.ifEmpty { null } ?: name
            val words = words(index, info["idxoffsetbits"] == "64")
            if (words.isEmpty()) throw BadDictionary()
            val other = file(".syn")?.let { others(it, words) }.orEmpty()
            write(to, called, words, other, text, info["sametypesequence"].orEmpty())
            return called
        } catch (e: IndexOutOfBoundsException) {
            throw BadDictionary(e)
        } catch (e: BadZip) {
            throw BadDictionary(e)
        }
    }

    private class Word(val word: String, val at: Int, val size: Int)

    private fun words(b: ByteArray, long: Boolean): List<Word> {
        val out = ArrayList<Word>()
        var i = 0
        while (i < b.size) {
            val end = zero(b, i)
            val at = end + if (long) 5 else 1
            out += Word(b.decodeToString(i, end), b.int(at), b.int(at + 4))
            i = at + 8
        }
        return out
    }

    /** Other ways to write a word, each with the word it stands for. */
    private fun others(b: ByteArray, words: List<Word>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var i = 0
        while (i < b.size) {
            val end = zero(b, i)
            words.getOrNull(b.int(end + 1))?.let { out += b.decodeToString(i, end) to it.word }
            i = end + 5
        }
        return out
    }

    private fun write(
        to: Path,
        name: String,
        words: List<Word>,
        others: List<Pair<String, String>>,
        text: ByteArray,
        kinds: String,
    ) =
        disk.sink(to).buffer().use { out ->
            val zip = ZipOut(out)
            zip.put(Dictionaries.NAME, name.encodeToByteArray())
            val forms = others.groupBy { Dictionary.file(it.first) }
            val files = words.groupBy { Dictionary.file(it.word) }
            for (f in files.keys + forms.keys) {
                val lines = StringBuilder()
                for (w in files[f].orEmpty()) {
                    val said = meaning(text, w, kinds).ifEmpty { continue }
                    lines.append('=').append(line(w.word)).append('\n')
                    for (l in said) lines.append("-\t").append(l).append('\n')
                }
                for ((form, word) in forms[f].orEmpty()) lines.append(
                    ">${line(form)}\t${line(word)}\t-\n"
                )
                zip.put(f, lines.toString().encodeToByteArray())
            }
            zip.finish()
        }

    private fun line(s: String) = s.replace(gaps, " ").trim()

    private val gaps = Regex("[\\s\\u00A0]+")

    /**
     * The lines of an entry. [kinds]: which pieces each entry has; empty if each says it itself.
     */
    private fun meaning(b: ByteArray, w: Word, kinds: String): List<String> {
        val out = ArrayList<String>()
        var i = w.at
        val end = w.at + w.size
        var n = 0
        while (i < end) {
            val kind =
                if (kinds.isEmpty()) b[i++].toInt().toChar() else kinds.getOrNull(n++) ?: break
            // A letter in capitals: sound or pictures, with their size in front.
            val last = kinds.isNotEmpty() && n == kinds.length
            if (kind.isUpperCase()) {
                i += if (last) end - i else 4 + b.int(i)
                continue
            }
            val stop = if (last) end else minOf(zero(b, i), end)
            val said = b.decodeToString(i, stop)
            i = stop + 1
            when (kind) {
                'm',
                'l',
                'y' -> out += said.lines()
                't' -> out += "/$said/"
                'h',
                'g',
                'x' -> out += said.replace(breaks, "\n").lines().map(::plainLine)
            }
        }
        return out.map(::line).filter { it.isNotEmpty() }
    }

    /** Where a line ends in HTML and in the two formats of other dictionary programs. */
    private val breaks =
        Regex(
            "</?(br|p|div|li|ul|ol|tr|dt|dd|h[1-6]|hr|def|k|blockquote)\\b[^>]*>",
            RegexOption.IGNORE_CASE,
        )

    private fun zero(b: ByteArray, from: Int): Int {
        var i = from
        while (i < b.size && b[i] != 0.toByte()) i++
        return i
    }

    private fun ByteArray.int(i: Int) =
        (this[i].toInt() shl 24) or
            (this[i + 1].toInt() and 0xFF shl 16) or
            (this[i + 2].toInt() and 0xFF shl 8) or
            (this[i + 3].toInt() and 0xFF)

    // ---- What the files come in

    /** Larger ones do not fit in the memory of a phone. */
    private const val MOST = 400_000_000

    private fun unpacked(data: ByteArray): Map<String, ByteArray> =
        when {
            data.size > 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte() -> {
                val file = Folders.cache / "stardict.zip"
                disk.createDirectories(Folders.cache)
                disk.write(file) { write(data) }
                val zip = Zip(disk, file)
                try {
                    zip.sizes.keys.associate { it.lowercase() to zip.read(it)!! }
                } finally {
                    zip.close()
                    file.delete()
                }
            }
            data.size > 18 && data[0] == 0x1F.toByte() && data[1] == 0x8B.toByte() ->
                tar(gunzip(data))
            else -> tar(data)
        }

    private fun tar(b: ByteArray): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        var i = 0
        while (i + 512 <= b.size && b[i] != 0.toByte()) {
            val name = b.decodeToString(i, minOf(zero(b, i), i + 100))
            val size =
                b.decodeToString(i + 124, i + 136)
                    .trim { it == '\u0000' || it == ' ' }
                    .toIntOrNull(8) ?: throw BadDictionary()
            if (i + 512 + size > b.size) throw BadDictionary()
            out[name.lowercase()] = b.copyOfRange(i + 512, i + 512 + size)
            i += 512 + (size + 511) / 512 * 512
        }
        return out
    }

    /** Also for .dz files, which are the same with a list of places in front. */
    private fun gunzip(b: ByteArray): ByteArray {
        val from = Buffer().write(b)
        from.skip(3)
        val flags = from.readByte().toInt()
        from.skip(6)
        if (flags and 4 != 0) from.skip(from.readShortLe().toLong() and 0xFFFF)
        for (f in listOf(8, 16)) if (flags and f != 0) while (from.readByte() != 0.toByte()) {}
        if (flags and 2 != 0) from.skip(2)
        val size = Buffer().write(b, b.size - 4, 4).readIntLe()
        if (size !in 0..MOST) throw BadDictionary()
        return inflate(from.readByteArray(), size)
    }
}
