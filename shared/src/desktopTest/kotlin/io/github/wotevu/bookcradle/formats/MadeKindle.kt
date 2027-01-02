package io.github.wotevu.bookcradle.formats

import java.io.ByteArrayOutputStream

/** Writes small Kindle books: just what a reader needs of them. */
object MadeKindle {
    private class Out {
        val b = ByteArrayOutputStream()
        val size
            get() = b.size()

        fun word(x: Int) = apply { for (s in listOf(8, 0)) b.write(x shr s) }

        fun long(x: Long) = apply { for (s in listOf(24, 16, 8, 0)) b.write((x shr s).toInt()) }

        fun long(x: Int) = long(x.toLong())

        fun text(s: String) = apply { b.write(s.toByteArray()) }

        fun bytes(x: ByteArray) = apply { b.write(x) }

        fun upTo(n: Int) = apply { while (size < n) b.write(0) }

        fun get(): ByteArray = b.toByteArray()
    }

    /** A number of up to four bytes, the last of which is marked. */
    private fun number(x: Int): ByteArray {
        var l = listOf(x and 0x7F or 0x80)
        var rest = x shr 7
        while (rest > 0) {
            l = listOf(rest and 0x7F) + l
            rest = rest shr 7
        }
        return ByteArray(l.size) { l[it].toByte() }
    }

    private fun palm(records: List<ByteArray>): ByteArray {
        val o = Out().text("Made").upTo(60).text("BOOKMOBI").upTo(76).word(records.size)
        var at = 78 + records.size * 8 + 2
        for (r in records) {
            o.long(at).long(0)
            at += r.size
        }
        o.word(0)
        records.forEach(o::bytes)
        return o.get()
    }

    /** Numbers of the header, by where they stand in it. */
    private fun head(
        packing: Int,
        texts: Int,
        title: String,
        about: List<Pair<Int, ByteArray>>,
        numbers: Map<Int, Long>,
        locked: Boolean = false,
    ): ByteArray {
        val length = 264
        val notes = Out()
        for ((kind, x) in about) notes.long(kind).long(x.size + 8).bytes(x)
        val exth = Out().text("EXTH").long(notes.size + 12).long(about.size).bytes(notes.get())
        val all =
            mapOf(
                20 to length.toLong(),
                24 to 2L,
                28 to 65001L,
                36 to 6L,
                84 to 16L + length + exth.size,
                88 to title.toByteArray().size.toLong(),
                128 to 0x40L,
            ) + numbers
        val o = Out().word(packing).word(0).long(0).word(texts).word(4096)
        o.word(if (locked) 2 else 0).word(0).text("MOBI")
        while (o.size < 16 + length) o.long(all[o.size] ?: NONE)
        return o.bytes(exth.get()).text(title).get()
    }

    /** A dictionary for the tighter way of packing: one record of codes, one of words. */
    private class Words(val long: List<String>) {
        /** The words with a code of ten bits; the last one is packed itself. */
        private val packed = pack("${long[0]}!")

        fun records(): List<ByteArray> {
            val codes = Out().text("HUFF").long(24).long(24).long(24 + 1024).long(0).long(0)
            // One byte for one letter; those that begin with a zero go on.
            for (i in 0..255) codes.long(if (i == 0) 9 else (i + i shl 8) or 0x80 or 8)
            for (i in 1..32) when (i) {
                9 -> codes.long(2).long(0)
                10 -> codes.long(0).long(256 + 3)
                else -> codes.long(0).long(0)
            }
            val words = List(256) { byteArrayOf(it.toByte()) } + long.map { it.toByteArray() }
            val all = words.map { it to 0x8000 } + listOf(packed to 0)
            val list = Out()
            val body = Out()
            for ((w, ready) in all) {
                list.word(all.size * 2 + body.size)
                body.word(w.size or ready).bytes(w)
            }
            val dictionary = Out().text("CDIC").long(16).long(all.size).long(9)
            return listOf(codes.get(), dictionary.bytes(list.get()).bytes(body.get()).get())
        }

        /** [last]: the word made of packed words stands at the end. */
        fun pack(s: String, last: Boolean = false): ByteArray {
            val bits = StringBuilder()
            fun add(x: Int, n: Int) = bits.append(x.toString(2).padStart(n, '0'))
            var i = 0
            val t = s.toByteArray()
            while (i < t.size) {
                val w = long.indexOfFirst {
                    String(t, i, t.size - i, Charsets.UTF_8).startsWith(it)
                }
                if (w >= 0) {
                    add(3 - w, 10)
                    i += long[w].toByteArray().size
                } else add(t[i++].toInt() and 0xFF, 8)
            }
            if (last) add(0, 10)
            // What is left of the last byte must not look like a whole code.
            while (bits.length % 8 != 0) bits.append('0')
            return bits.chunked(8).map { it.toInt(2).toByte() }.toByteArray()
        }
    }

    private val some = Words(listOf("lantern", "the ", "<p>"))

    /** What the last word of the dictionary says. */
    const val LAST = "lantern!"

    /**
     * The older kind. [packing]: 1 not at all, 2 the simple way, 17480 with a dictionary; then
     * [LAST] is added to the text.
     */
    fun old(
        text: String,
        packing: Int = 1,
        pictures: List<ByteArray> = emptyList(),
        about: List<Pair<Int, ByteArray>> = emptyList(),
        locked: Boolean = false,
    ): ByteArray {
        val b = text.toByteArray()
        val cut = b.toList().chunked(4096).map { it.toByteArray() }
        val texts = cut.mapIndexed { i, x ->
            when (packing) {
                2 -> simple(x)
                17480 -> some.pack(String(x), last = i == cut.size - 1)
                else -> x
            }
        }
        val words = if (packing == 17480) some.records() else emptyList()
        val numbers =
            mapOf(
                108 to 1L + texts.size + words.size,
                112 to 1L + texts.size,
                116 to words.size.toLong(),
                240 to 0L,
            )
        return palm(
            listOf(head(packing, texts.size, "Made", about, numbers, locked)) +
                texts +
                words +
                pictures
        )
    }

    /** Finds repeats and spaces, as the format offers. */
    private fun simple(b: ByteArray): ByteArray {
        val o = Out()
        var i = 0
        while (i < b.size) {
            val from =
                (maxOf(0, i - 2047) until i).firstOrNull { j ->
                    i + 5 <= b.size && (0 until 5).all { b[j + it] == b[i + it] }
                }
            val x = b[i].toInt() and 0xFF
            when {
                from != null -> {
                    o.word(0x8000 or (i - from shl 3) or 2)
                    i += 5
                }
                x == 32 && i + 1 < b.size && b[i + 1] in 0x40..0x7F -> {
                    o.b.write(b[i + 1].toInt() or 0x80)
                    i += 2
                }
                x in 9..0x7F -> {
                    o.b.write(x)
                    i++
                }
                else -> {
                    o.b.write(1)
                    o.b.write(x)
                    i++
                }
            }
        }
        return o.get()
    }

    private class Row(val name: String, vararg val numbers: Int)

    /** A list as the newer kind has several of. [tags]: number and how many values. */
    private fun index(
        tags: List<Pair<Int, Int>>,
        rows: List<Row>,
        names: ByteArray? = null,
    ): List<ByteArray> {
        val head = Out().text("INDX").long(192).upTo(24).long(1).upTo(52)
        head.long(if (names == null) 0 else 1).upTo(192)
        head.text("TAGX").long(12 + 4 * tags.size + 4).long(1)
        tags.forEachIndexed { i, (tag, n) ->
            head.bytes(byteArrayOf(tag.toByte(), n.toByte(), (1 shl i).toByte(), 0))
        }
        head.bytes(byteArrayOf(0, 0, 0, 1))
        val body = Out()
        val starts = ArrayList<Int>()
        for (r in rows) {
            starts += 192 + body.size
            body.b.write(r.name.length)
            body.text(r.name).b.write((1 shl tags.size) - 1)
            r.numbers.forEach { body.bytes(number(it)) }
        }
        val list = Out().text("INDX").upTo(20).long(192 + body.size).long(rows.size).upTo(192)
        list.bytes(body.get()).text("IDXT")
        starts.forEach(list::word)
        return listOfNotNull(head.get(), list.get(), names)
    }

    /**
     * The newer kind. Each page is a frame with a text that is put into it at "|". [places]: the
     * table of contents, as label, page and the words it points to. [sheet]: a style sheet.
     */
    fun new(
        pages: List<Pair<String, String>>,
        places: List<Triple<String, Int, String>>,
        sheet: String,
        pictures: List<ByteArray> = emptyList(),
        about: List<Pair<Int, ByteArray>> = emptyList(),
    ): ByteArray {
        val raw = Out()
        val frames = ArrayList<Row>()
        val parts = ArrayList<Row>()
        pages.forEachIndexed { i, (frame, text) ->
            val at = raw.size
            val into = frame.substringBefore('|').toByteArray().size
            val whole = frame.replace("|", "").toByteArray()
            raw.bytes(whole).text(text)
            frames += Row("SKEL$i", 1, at, whole.size)
            parts += Row("${at + into}".padStart(10, '0'), i, 0, text.toByteArray().size)
        }
        val end = raw.size
        raw.text(sheet)
        val texts = raw.get().toList().chunked(4096).map { it.toByteArray() }
        val labels = Out()
        val rows = places.mapIndexed { i, (label, page, words) ->
            val at = labels.size
            labels.bytes(number(label.toByteArray().size)).text(label)
            val byte = pages[page].second.substringBefore(words).toByteArray().size
            Row("$i", at, 0, page, byte)
        }
        val skeletons = index(listOf(1 to 1, 6 to 2), frames)
        val fragments = index(listOf(4 to 1, 6 to 2), parts)
        val contents = index(listOf(3 to 1, 4 to 1, 6 to 2), rows, labels.get())
        val flows = Out().text("FDST").long(12).long(2).long(0).long(end).long(end).long(raw.size)
        val a = 1L + texts.size
        val b = a + skeletons.size
        val c = b + fragments.size
        val d = c + contents.size
        val numbers =
            mapOf(
                36 to 8L,
                108 to d + 1,
                192 to d,
                196 to 2L,
                240 to 0L,
                244 to c,
                248 to b,
                252 to a,
            )
        return palm(
            listOf(head(1, texts.size, "Made", about, numbers)) +
                texts +
                skeletons +
                fragments +
                contents +
                flows.get() +
                pictures
        )
    }
}
