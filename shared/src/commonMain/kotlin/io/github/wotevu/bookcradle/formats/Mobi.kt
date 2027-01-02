package io.github.wotevu.bookcradle.formats

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import io.github.wotevu.bookcradle.core.BadBook
import io.github.wotevu.bookcradle.core.decode
import io.github.wotevu.bookcradle.core.inflate
import okio.FileHandle

/**
 * Kindle books: MOBI, PRC, AZW and AZW3. The text is split into the same parts as by Grimmory's web
 * reader, which uses foliate-js (MIT license, see docs/credits.md), so a place or a highlight means
 * the same on both sides. That is also where the meaning of the numbers below comes from.
 */
internal class Mobi(file: FileHandle) {
    private val palm = Palm(file)

    /** Books with both kinds of text in one file have the newer one behind this record. */
    private var start = 0
    private var head = Head(palm.record(0))
    /** Pictures are numbered from here, in the whole file. */
    private val pictures = head.pictures

    private inner class Head(val b: ByteArray) {
        val packing = b.u16(0)
        val texts = b.u16(8)
        val locked = b.u16(12) != 0
        private val length = b.u32(20).toInt()
        val encoding = if (b.u32(28) == 1252L) "windows-1252" else "utf-8"
        val version = b.u32(36)
        val title = b.u32(84).toInt() to b.u32(88).toInt()
        val pictures = b.u32(108).toInt()
        val huffman = b.u32(112).toInt()
        val huffmans = b.u32(116).toInt()
        /** What was added to the end of each record of text, and is not part of it. */
        val tails = if (length >= 228) b.u32(240).toInt() else 0
        val index = if (length >= 232) b.u32(244) else NONE
        // Only in the newer kind.
        val flows = b.u32(192)
        val parts = b.u32(248)
        val skeletons = b.u32(252)

        private val notes = HashMap<Int, ArrayList<ByteArray>>()

        init {
            if (b.ascii(16, 4) != "MOBI") throw BadBook("This is a Kindle file without a book")
            val at = 16 + length
            if (b.u32(128) and 0x40 != 0L && b.ascii(at, 4) == "EXTH") {
                var i = at + 12
                repeat(b.u32(at + 8).toInt()) {
                    val size = b.u32(i + 4).toInt()
                    if (size < 8 || i + size > b.size) return@repeat
                    notes.getOrPut(b.u32(i).toInt()) { ArrayList() } +=
                        b.copyOfRange(i + 8, i + size)
                    i += size
                }
            }
        }

        fun texts(kind: Int) = notes[kind].orEmpty().map { plain(text(it)) }.filter { it != "" }

        fun text(kind: Int) = texts(kind).firstOrNull().orEmpty()

        fun number(kind: Int) =
            notes[kind]?.firstOrNull()?.takeIf { it.size >= 4 }?.u32(0)?.takeIf { it != NONE }

        fun text(b: ByteArray) =
            if (encoding == "utf-8") b.decodeToString()
            else decode(b, encoding) ?: b.decodeToString()
    }

    private fun record(i: Int) = palm.record(start + i)

    private fun plain(s: String) = Parser.unescapeEntities(s, false).trim()

    private val pages = ArrayList<Extra>()

    fun book(name: String): MadeBook {
        val both = head.number(121)
        if (head.version < 8 && both != null)
            try {
                head = Head(palm.record(both.toInt()))
                start = both.toInt()
            } catch (_: BadBook) {} // The older text is there too.
        if (head.locked)
            throw BadBook("This book is locked (DRM) and only opens in the shop's own app")
        val raw = text()
        val newer = head.version >= 8
        val (sections, places) = if (newer) Newer(raw).read() else Older(raw).read()
        if (sections.isEmpty()) throw BadBook("This book has no readable chapters")
        val cover = (head.number(201) ?: head.number(202))?.let { picture(it.toInt() + 1) }
        return MadeBook(
            about(name),
            sections,
            places,
            { pages },
            cover,
        )
    }

    fun about(name: String): MadeBook.About {
        val (at, length) = head.title
        val title =
            head.text(503).ifEmpty {
                plain(
                    head.text(
                        head.b.copyOfRange(
                            at.coerceIn(head.b.indices),
                            minOf(at + length, head.b.size),
                        )
                    )
                )
            }
        return MadeBook.About(
            title.ifEmpty { name },
            head.texts(100),
            head.text(524),
            head.text(103),
            head.text(101),
            head.text(106),
            head.text(104),
            head.texts(105),
        )
    }

    private fun text(): ByteArray {
        val huffman =
            if (head.packing == 17480) Huffman(head.huffman, head.huffmans, ::record) else null
        val to = Bytes(head.texts * 4096 + 1)
        for (i in 1..head.texts) {
            val b = record(i)
            val end = end(b)
            when (head.packing) {
                1 -> to.add(b, 0, end)
                2 -> to.add(unpackPalm(b, end))
                17480 -> to.add(huffman!!.unpack(b, end))
                else -> throw BadBook("This Kindle book is packed in a way the app does not know")
            }
        }
        return to.get()
    }

    /** Where the text of a record ends. */
    private fun end(b: ByteArray): Int {
        var end = b.size
        repeat((head.tails ushr 1).countOneBits()) {
            // The length is at the very end; the first of its bytes is marked.
            var x = 0
            for (i in maxOf(0, end - 4) until end) {
                val y = b.u8(i)
                if (y and 0x80 != 0) x = 0
                x = x shl 7 or (y and 0x7F)
            }
            end = (end - x).coerceIn(0, end)
        }
        // A letter cut in two by the end of the record is completed here.
        if (head.tails and 1 != 0 && end > 0) end -= (b.u8(end - 1) and 3) + 1
        return maxOf(0, end)
    }

    fun cover(): ByteArray? =
        (head.number(201) ?: head.number(202))
            ?.let { palm.record(pictures + it.toInt()) }
            ?.takeIf { sniff(it) != null }

    /** The name of a picture or font in the new book, by its number from one; null: not there. */
    private fun picture(n: Int): String? {
        names[n]?.let {
            return it.ifEmpty { null }
        }
        val b =
            try {
                palm.record(pictures + n - 1)
            } catch (_: BadBook) {
                null
            }
        val font = b != null && b.ascii(0, 4) == "FONT"
        val (type, end) = (if (font) "font/otf" to "otf" else b?.let(::sniff)) ?: ("" to "")
        val name = if (type.isEmpty()) "" else "files/${"$n".padStart(4, '0')}.$end"
        names[n] = name
        if (name.isEmpty()) return null
        pages +=
            Extra(name, type) { palm.record(pictures + n - 1).let { if (font) font(it) else it } }
        return name
    }

    private val names = HashMap<Int, String>()

    private fun font(b: ByteArray): ByteArray {
        val flags = b.u32(8)
        val data = b.copyOfRange(b.u32(12).toInt().coerceIn(0, b.size), b.size)
        if (flags and 2 != 0L) {
            val length = b.u32(16).toInt()
            val key = b.copyOfRange(b.u32(20).toInt(), b.u32(20).toInt() + length)
            for (i in 0 until minOf(if (length == 16) 1024 else 1040, data.size)) data[i] =
                (data.u8(i) xor key.u8(i % key.size)).toByte()
        }
        // The first two bytes only say how it is packed.
        return if (flags and 1 != 0L) inflate(data.copyOfRange(2, data.size), b.u32(4).toInt())
        else data
    }

    // ---- The older kind: one long page of HTML, cut where a new page begins

    private inner class Older(private val raw: ByteArray) {
        /** Each byte as a letter, since links count bytes. */
        private val all = CharArray(raw.size) { raw.u8(it).toChar() }.concatToString()
        private val starts = listOf(0) + BREAK.findAll(all).map { it.range.first }
        /** The places links point to. */
        private val marks =
            LINK.findAll(all)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toSet()
                .sorted()
                .toList()

        private fun section(at: Int) = (starts.indexOfLast { it <= at }).coerceAtLeast(0)

        private fun href(at: Int) = "${MadeBook.name(section(at))}#filepos$at"

        fun read(): Pair<List<Section>, List<Place>> =
            starts.indices.map { i -> Section(MadeBook.name(i)) { page(i) } } to places()

        private fun parse(i: Int): Document {
            val end = starts.getOrNull(i + 1) ?: raw.size
            val to = Bytes(end - starts[i] + 64)
            var at = starts[i]
            for (m in marks) if (m in starts[i] until end) {
                to.add(raw, at, m)
                // The number as it stands in the link, which may begin with zeros.
                to.add("<a id=\"filepos$m\"></a>".encodeToByteArray())
                at = m
            }
            to.add(raw, at, end)
            return Ksoup.parse(BREAK.replace(head.text(to.get()), ""))
        }

        private fun page(i: Int): String {
            val doc = parse(i)
            for (x in doc.select("img[recindex]")) x.attr("recindex")
                .toIntOrNull()
                ?.let(::picture)
                ?.let { x.attr("src", it) }
            for (x in doc.select("a[filepos]")) x.attr("filepos").toIntOrNull()?.let {
                x.attr("href", href(it))
            }
            // The only way such books have to move text in.
            doc.head().appendElement("style").text("blockquote { margin: 0 0 0 1em }")
            return doc.xhtml()
        }

        /** The list of contents is a page of the book, to which the guide at the start points. */
        private fun places(): List<Place> {
            val guide = parse(0).select("reference")
            val at =
                guide
                    .firstOrNull { "toc" in it.attr("type").lowercase() }
                    ?.attr("filepos")
                    ?.toIntOrNull()
            val page = at?.let { parse(section(it)) }
            val links = page?.select("a[filepos]").orEmpty().filter { it.text().isNotBlank() }
            val steps = ArrayList<Double>()
            val found = links.mapNotNull { a ->
                val step = indent(a)
                while (steps.isNotEmpty() && steps.last() > step) steps.removeAt(steps.size - 1)
                if (steps.isEmpty() || steps.last() < step) steps += step
                a.attr("filepos").toIntOrNull()?.let { Place(a.text(), href(it), steps.size - 1) }
            }
            return found.ifEmpty { listed() }
        }

        private fun indent(x: Element): Double =
            x.parents().sumOf {
                when (it.tagName()) {
                    "p" -> 1.5
                    "blockquote" -> 2.0
                    else -> 0.0
                }
            }

        /** The same list as the device shows it, if there is no page for it. */
        private fun listed(): List<Place> = index {
            it[1]?.let { at -> MadeBook.name(section(at)) }
        }
    }

    /** The list of contents that is kept apart from the text. [href] finds the place of a line. */
    private fun index(href: (Index.Row) -> String?): List<Place> {
        if (head.index == NONE) return emptyList()
        return try {
            val list = Index(head.index.toInt(), head::text, ::record)
            val rows = list.rows
            val out = ArrayList<Place>()
            fun add(i: Int, level: Int) {
                val r = rows[i]
                val label = plain(r[3]?.let(list.texts::get).orEmpty())
                href(r)?.let { if (label.isNotEmpty()) out += Place(label, it, level) }
                if (r[22] != null && level < 8)
                    for (k in rows.indices) if (k != i && rows[k][21] == i) add(k, level + 1)
            }
            for (i in rows.indices) if ((rows[i][4] ?: 0) == 0) add(i, 0)
            out
        } catch (_: BadBook) {
            emptyList()
        }
    }

    // ---- The newer kind: an EPUB taken apart, each page cut into a frame and what goes into it

    private inner class Newer(private val raw: ByteArray) {
        private inner class Part(val into: Int, val number: Int, val at: Int, val length: Int)

        private inner class Frame(val at: Int, val length: Int, val parts: List<Part>)

        private val frames: List<Frame>
        /** Which frame a part belongs to, by the number of the part. */
        private val homes = HashMap<Int, Int>()
        private val flows: List<Pair<Int, Int>>

        init {
            flows =
                if (head.flows == NONE) emptyList()
                else
                    record(head.flows.toInt()).let { b ->
                        if (b.ascii(0, 4) != "FDST") emptyList()
                        else
                            List(b.u32(8).toInt()) {
                                b.u32(12 + it * 8).toInt() to b.u32(16 + it * 8).toInt()
                            }
                    }
            val parts =
                if (head.parts == NONE) emptyList()
                else
                    Index(head.parts.toInt(), head::text, ::record).rows.map {
                        Part(
                            it.name.trim().toIntOrNull() ?: 0,
                            it[4] ?: 0,
                            it[6] ?: 0,
                            it[6, 1] ?: 0,
                        )
                    }
            var used = 0
            frames =
                Index(head.skeletons.toInt(), head::text, ::record).rows.mapIndexed { i, r ->
                    val mine = parts.drop(used).take(r[1] ?: 0)
                    used += mine.size
                    for (p in mine) homes[p.number] = i
                    Frame(r[6] ?: 0, r[6, 1] ?: 0, mine)
                }
        }

        /** The same text that is asked for by several pages, such as a style sheet. */
        private val sheets = HashMap<Int, String>()
        /** Elements links point to that have no name of their own, by the number they do have. */
        private val named = HashSet<String>()

        fun read(): Pair<List<Section>, List<Place>> {
            // All links first: the page they lead to may need a name for the place.
            val places = index { r -> r[6]?.let { place(it, r[6, 1] ?: 0) } }
            val texts = frames.map { head.text(join(it)) }
            val linked = texts.map { PLACE.replace(it) { m -> link(m) } }
            return linked.mapIndexed { i, t ->
                Section(MadeBook.name(i), frames[i].parts.isNotEmpty()) { finish(t) }
            } to places
        }

        private fun join(f: Frame): ByteArray {
            val to = Bytes(f.length + f.parts.sumOf { it.length })
            var page =
                raw.copyOfRange(f.at.coerceIn(0, raw.size), (f.at + f.length).coerceIn(0, raw.size))
            for (p in f.parts) {
                val from = (f.at + f.length + p.at).coerceIn(0, raw.size)
                val cut = (p.into - f.at).coerceIn(0, page.size)
                val b = Bytes(page.size + p.length)
                b.add(page, 0, cut)
                b.add(raw, from, minOf(from + p.length, raw.size))
                b.add(page, cut)
                page = b.get()
            }
            to.add(page)
            return to.get()
        }

        private fun link(m: MatchResult) =
            MadeBook.safe(place(m.groupValues[1].toInt(32), m.groupValues[2].toInt(32)) ?: "")

        /** The address of the element at or after this byte of a part. */
        private fun place(part: Int, byte: Int): String? {
            val home = homes[part] ?: return null
            val f = frames[home]
            val p = f.parts.first { it.number == part }
            val from = (f.at + f.length + p.at + byte).coerceIn(0, raw.size)
            val rest =
                raw.copyOfRange(
                    from,
                    minOf(from + 4096, f.at + f.length + p.at + p.length).coerceIn(from, raw.size),
                )
            val name = NAMED.find(head.text(rest)) ?: return MadeBook.name(home)
            val (kind, value) = name.destructured
            if (!kind.equals("aid", true)) return "${MadeBook.name(home)}#$value"
            named += value
            return "${MadeBook.name(home)}#aid-$value"
        }

        /** Puts in the addresses of pictures and style sheets, and the names links need. */
        private fun finish(text: String): String {
            var t =
                DRAWING.replace(text) { m ->
                    // A drawing around a picture has to be part of the page, or it stays empty.
                    flow(m.groupValues[1].toInt(32)).substringAfter("?>").trim()
                }
            if (named.isNotEmpty())
                t =
                    AID.replace(t) { m ->
                        val n = m.groupValues[1]
                        if (n in named) " id=\"aid-$n\"${m.value}" else m.value
                    }
            return files(t, "")
        }

        private fun flow(n: Int) =
            sheets.getOrPut(n) {
                flows.getOrNull(n)?.let { (a, b) ->
                    head.text(
                        raw.copyOfRange(
                            a.coerceIn(0, raw.size),
                            b.coerceIn(a.coerceIn(0, raw.size), raw.size),
                        )
                    )
                } ?: ""
            }

        /** [up]: the way from the file with this text to the top of the book. */
        private fun files(text: String, up: String): String =
            FILE.replace(text) { m ->
                val n = m.groupValues[2].toInt(32)
                val type = m.groupValues[3]
                if (m.groupValues[1] == "embed") picture(n)?.let { up + it } ?: ""
                else {
                    val css = "css" in type
                    val name = "files/flow$n." + if (css) "css" else "svg"
                    if (pages.none { it.name == name }) {
                        val t =
                            files(flow(n), "")
                                // It lies beside the pictures.
                                .replace("files/", "")
                        pages +=
                            Extra(name, if (css) "text/css" else "image/svg+xml") {
                                t.encodeToByteArray()
                            }
                    }
                    up + name
                }
            }
    }

    private companion object {
        val BREAK = Regex("<\\s*(?:mbp:)?pagebreak[^>]*>", RegexOption.IGNORE_CASE)
        val LINK = Regex("<[^<>]+filepos=['\"]?(\\d+)[^<>]*>", RegexOption.IGNORE_CASE)
        val PLACE = Regex("kindle:pos:fid:(\\w+):off:(\\w+)")
        val FILE = Regex("kindle:(flow|embed):(\\w+)(?:\\?mime=(\\w+/[-+.\\w]+))?")
        val DRAWING =
            Regex("<img\\b[^>]*\\bsrc=\"kindle:flow:(\\w+)\\?mime=image/svg\\+xml\"[^>]*/?>")
        val NAMED = Regex("\\s(id|name|aid)\\s*=\\s*['\"]([^'\"]*)['\"]", RegexOption.IGNORE_CASE)
        val AID = Regex("\\said=\"([^\"]*)\"")
    }
}

/** The page as XHTML, with every letter where the reader of a browser would have it. */
internal fun Document.xhtml(): String {
    outputSettings().syntax(Document.OutputSettings.Syntax.xml).prettyPrint(false)
    selectFirst("html")?.attr("xmlns", "http://www.w3.org/1999/xhtml")
    return "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
        (selectFirst("html") ?: this).outerHtml()
}
