package io.github.wotevu.bookcradle.formats

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser

/**
 * A web page as a book, with a chapter for each of its headings. [beside] reads a file that lies
 * next to it.
 */
internal class HtmlBook(
    private val doc: Document,
    private val beside: (String) -> ByteArray?,
    private val about: MadeBook.About? = null,
) {
    constructor(
        text: String,
        beside: (String) -> ByteArray?,
        about: MadeBook.About? = null,
    ) : this(Ksoup.parse(text), beside, about)

    private val extras = ArrayList<Extra>()
    private val names = HashMap<String, String>()

    fun book(name: String): MadeBook {
        // Line breaks added for the eye would be letters of the text.
        doc.outputSettings().prettyPrint(false)
        doc.select("script, noscript, iframe, form, nav, template").remove()
        pictures()
        val box = box(doc.body())
        val parts = parts(box)
        val homes = HashMap<String, Int>()
        parts.forEachIndexed { i, p ->
            for (n in p) if (n is Element)
                for (e in listOf(n) + n.select("[id], a[name]")) for (id in
                    listOf(e.id(), e.attr("name"))) if (id.isNotEmpty()) homes.getOrPut(id) { i }
        }
        for (a in doc.select("a[href^=#]")) {
            val id = a.attr("href").drop(1)
            homes[id]?.let { a.attr("href", "${MadeBook.name(it)}#$id") }
        }
        val places = places(parts)
        val styles = styles()
        // The boxes around the text may carry its style.
        val around = box.parents().reversed().filter { it.tagName() !in PAGE }.toMutableList()
        if (box.tagName() !in PAGE) around += listOf(box)
        val body = doc.body().attributes().html()
        val sections = parts.mapIndexed { i, p ->
            Section(MadeBook.name(i)) {
                val open =
                    around.joinToString("") { b ->
                        val more = b.attributes().html()
                        // An id stands once in a book.
                        "<${b.tagName()}${if (i == 0) more else more.replace(ID, "")}>"
                    }
                val close = around.reversed().joinToString("") { "</${it.tagName()}>" }
                val text = p.joinToString("") { it.outerHtml() }
                Ksoup.parse("<html><head>$styles</head><body$body>$open$text$close</body></html>")
                    .xhtml()
            }
        }
        return MadeBook(about ?: about(name), sections, places, { extras }, cover())
    }

    private fun about(name: String): MadeBook.About {
        fun meta(vararg keys: String) =
            keys
                .firstNotNullOfOrNull { k ->
                    doc.select("meta")
                        .firstOrNull {
                            it.attr("name").equals(k, true) || it.attr("property").equals(k, true)
                        }
                        ?.attr("content")
                        ?.trim()
                        ?.ifEmpty { null }
                }
                .orEmpty()
        return MadeBook.About(
            meta("dc.title", "og:title").ifEmpty { doc.title().trim() }.ifEmpty { name },
            doc.select("meta")
                .filter { it.attr("name").lowercase() in listOf("author", "dc.creator") }
                .map { it.attr("content").trim() }
                .filter { it.isNotEmpty() },
            meta("dc.language").ifEmpty { doc.selectFirst("html")?.attr("lang").orEmpty() },
            meta("description", "og:description"),
        )
    }

    /** The innermost box that holds nearly all of the text. */
    private fun box(from: Element): Element {
        var x = from
        while (true) {
            val all = x.text().length
            val next = x.children().firstOrNull { it.text().length > all * 9 / 10 } ?: return x
            if (next.tagName() !in BOXES || next.select(HEADS).size < x.select(HEADS).size) return x
            x = next
        }
    }

    /** The contents of the box, cut before each heading that is a chapter's. */
    private fun parts(box: Element): List<List<Node>> {
        fun count(s: String) = box.children().count { it.`is`(s) || it.selectFirst(s) != null }
        // The largest headings there are more than one of.
        val head = listOf("h1", "h2", "h3").firstOrNull { count(it) > 1 }
        val above =
            head?.let { listOf("h1", "h2", "h3").takeWhile { h -> h != it } }.orEmpty() +
                listOfNotNull(head)
        val starts = { n: Node ->
            n is Element && above.any { n.`is`(it) || n.selectFirst(it) != null }
        }
        val out = ArrayList<ArrayList<Node>>()
        var size = 0
        var heads = false
        for (n in box.childNodes()) {
            val begins = starts(n)
            // Two headings in a row, such as a part and its first chapter, stay together.
            if (out.isEmpty() || begins && !heads && size > 0 || head == null && size > PIECE) {
                out += ArrayList<Node>()
                size = 0
            }
            out.last() += n
            val text =
                (n as? Element)?.text()?.length ?: (n as? TextNode)?.text()?.trim()?.length ?: 0
            if (text > 0 || begins) heads = begins && n is Element && n.tagName() in HEAD
            size += text
        }
        return out.filter { p ->
                p.any { it is Element || it is TextNode && it.text().isNotBlank() }
            }
            .ifEmpty { listOf(box.childNodes()) }
    }

    private fun places(parts: List<List<Node>>): List<Place> {
        val used = parts.flatten().filterIsInstance<Element>().flatMap { it.select(HEADS) }
        val top = used.minOfOrNull { it.tagName()[1] } ?: return emptyList()
        var n = 0
        return parts.flatMapIndexed { i, p ->
            p.filterIsInstance<Element>()
                .flatMap { it.select(HEADS) }
                .mapIndexedNotNull { k, h ->
                    val label = h.text().trim()
                    if (label.isEmpty()) return@mapIndexedNotNull null
                    // The first heading is the chapter itself.
                    val to =
                        if (k == 0) ""
                        else "#" + h.id().ifEmpty { "heading-${n++}".also { h.attr("id", it) } }
                    Place(label.take(200), MadeBook.name(i) + to, h.tagName()[1] - top)
                }
        }
    }

    private fun pictures() {
        for (x in doc.select("img")) {
            val src = x.attr("src").ifEmpty { x.attr("data-src") }
            x.removeAttr("srcset")
            add(src)?.let { x.attr("src", it) }
        }
        for (x in doc.select("image")) for (k in listOf("href", "xlink:href")) if (x.hasAttr(k))
            add(x.attr(k))?.let { x.attr(k, it) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun add(src: String): String? {
        if (src.isEmpty() || src.startsWith("http", true) || src.startsWith("//")) return null
        names[src]?.let {
            return it
        }
        val b =
            if (src.startsWith("data:"))
                try {
                    Base64.Mime.decode(src.substringAfter("base64,", ""))
                } catch (_: IllegalArgumentException) {
                    null
                }
            else
                beside(src.substringBefore('#').substringBefore('?'))
                    ?: beside(io.github.wotevu.bookcradle.core.decodeAddress(src))
        val (type, end) = b?.let(::sniff) ?: return null
        val name = "files/${"${names.size + 1}".padStart(4, '0')}.$end"
        names[src] = name
        extras += Extra(name, type) { b }
        return name
    }

    /** The styles of the page and the sheets that lie beside it, each as a file of its own. */
    private fun styles(): String =
        doc.select("style, link[rel=stylesheet]")
            .mapIndexedNotNull { i, x ->
                val href = x.attr("href")
                val b =
                    when {
                        x.tagName() == "style" -> x.data().encodeToByteArray()
                        href.startsWith("http", true) || href.startsWith("//") -> null
                        else -> beside(href)
                    }
                b?.let {
                    extras += Extra("files/style$i.css", "text/css") { b }
                    "<link rel=\"stylesheet\" type=\"text/css\" href=\"files/style$i.css\"/>"
                }
            }
            .joinToString("")

    private fun cover(): String? =
        doc.select("img")
            .firstOrNull { x -> "cover" in (x.id() + x.className() + x.attr("alt")).lowercase() }
            ?.attr("src")
            ?.takeIf { s -> extras.any { it.name == s } }

    private companion object {
        const val PIECE = 40_000
        const val HEADS = "h1, h2, h3"
        val PAGE = setOf("html", "body")
        val HEAD = setOf("h1", "h2", "h3")
        val BOXES = setOf("div", "section", "article", "main", "center")
        val ID = Regex("\\sid=\"[^\"]*\"")
    }
}

/** A web page in the encoding it names. */
internal fun htmlText(b: ByteArray): String {
    val named = CHARSET.find(b.ascii(0, 4096))?.groupValues?.get(1)?.lowercase()
    return if (named == null || named.startsWith("utf")) Letters.read(b)
    else io.github.wotevu.bookcradle.core.decode(b, named) ?: Letters.read(b)
}

private val CHARSET = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)

/** Markdown becomes a web page first. What stands between "---" at the top is about the book. */
internal fun markdown(text: String, name: String, beside: (String) -> ByteArray?): MadeBook {
    val t = text.replace("\r\n", "\n").removePrefix("\uFEFF")
    val top = TOP.find(t)
    val notes =
        top?.groupValues
            ?.get(1)
            .orEmpty()
            .lines()
            .filter { ':' in it }
            .associate {
                it.substringBefore(':').trim().lowercase() to
                    it.substringAfter(':').trim().trim('"', '\'')
            }
    val body = if (top == null) t else t.substring(top.range.last + 1)
    val kind = GFMFlavourDescriptor()
    val tree = MarkdownParser(kind).buildMarkdownTreeFromString(body)
    val html = HtmlGenerator(body, tree, kind).generateHtml()
    val title =
        notes["title"]?.ifEmpty { null }
            ?: Regex("^#\\s+(.+)", RegexOption.MULTILINE)
                .findAll(body)
                .toList()
                .singleOrNull()
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.trim('#', ' ')
            ?: name
    val page = Ksoup.parse(html)
    // Links inside the text go to headings by their words.
    val used = HashSet<String>()
    for (h in page.select("h1, h2, h3, h4, h5, h6")) {
        val id =
            h.text().lowercase().filter { it.isLetterOrDigit() || it in " -_" }.replace(' ', '-')
        if (id.isNotEmpty() && used.add(id)) h.attr("id", id)
    }
    return HtmlBook(
            page,
            beside,
            MadeBook.About(
                title,
                listOfNotNull(notes["author"]?.ifEmpty { null }),
                notes["lang"] ?: notes["language"] ?: "",
                notes["description"] ?: "",
                date = notes["date"] ?: "",
                series = notes["series"] ?: "",
            ),
        )
        .book(name)
}

private val TOP =
    Regex("^---\\n(.*?)\\n(?:---|\\.\\.\\.)[ \\t]*(?:\\n|$)", RegexOption.DOT_MATCHES_ALL)
