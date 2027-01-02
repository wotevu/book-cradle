package io.github.wotevu.bookcradle.formats

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.CDataNode
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.TextNode
import io.github.wotevu.bookcradle.core.BadBook
import io.github.wotevu.bookcradle.core.readText
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * FictionBook: one XML file with names of its own for the parts of a book. They become HTML in the
 * same way as in Grimmory's web reader, which uses foliate-js (MIT license, see docs/credits.md),
 * so a place or a highlight means the same on both sides.
 */
internal class Fb2(b: ByteArray) {
    private val root =
        Ksoup.parseXml(readText(b), "").selectFirst("FictionBook")
            ?: throw BadBook("This FB2 book is damaged")

    /**
     * What an element becomes. [inside]: what may stand in it; null: only text. Elements that are
     * not listed are left out, with all that is in them.
     */
    private class Rule(
        val name: String,
        val keep: List<String> = emptyList(),
        val inside: (() -> Map<String, Rule>)? = null,
    )

    private val words: Map<String, Rule> by lazy {
        mapOf(
            "strong" to Rule("strong") { words },
            "emphasis" to Rule("em") { words },
            "style" to Rule("span") { words },
            "a" to Rule("a") { words },
            "strikethrough" to Rule("s") { words },
            "sub" to Rule("sub") { words },
            "sup" to Rule("sup") { words },
            "code" to Rule("code") { words },
            "image" to Rule("img"),
        )
    }
    private val cells = listOf("colspan", "rowspan", "align", "valign")
    private val table: Map<String, Rule> by lazy {
        mapOf(
            "tr" to
                Rule("tr", listOf("align")) {
                    mapOf("th" to Rule("th", cells) { words }, "td" to Rule("td", cells) { words })
                }
        )
    }
    private val poem: Map<String, Rule> by lazy {
        mapOf(
            "epigraph" to Rule("blockquote") { part },
            "subtitle" to Rule("h2") { words },
            "text-author" to Rule("p") { words },
            "date" to Rule("p") { words },
            "stanza" to Rule("p") { stanza },
        )
    }
    private val stanza: Map<String, Rule> by lazy {
        mapOf(
            "title" to
                Rule("header") {
                    mapOf("p" to Rule("strong") { words }, "empty-line" to Rule("br"))
                },
            "subtitle" to Rule("p") { words },
        )
    }
    private val heading = { mapOf("p" to Rule("h1") { words }, "empty-line" to Rule("br")) }
    private val part: Map<String, Rule> by lazy {
        mapOf(
            "title" to Rule("header", inside = heading),
            "epigraph" to Rule("blockquote") { part },
            "image" to Rule("img"),
            "annotation" to Rule("aside"),
            "section" to Rule("section") { part },
            "p" to Rule("p") { words },
            "poem" to Rule("blockquote") { poem },
            "subtitle" to Rule("h2") { words },
            "cite" to Rule("blockquote") { part },
            "empty-line" to Rule("br"),
            "table" to Rule("table") { table },
            "text-author" to Rule("p") { words },
        )
    }
    private val body: Map<String, Rule> by lazy {
        mapOf(
            "image" to Rule("img"),
            "title" to Rule("section", inside = heading),
            "epigraph" to Rule("section") { part },
            "section" to Rule("section") { part },
        )
    }

    private val pictures =
        root.children().filter { it.tagName() == "binary" }.associateBy { it.id() }
    /** Which file an id is in, for links. */
    private val homes = HashMap<String, Int>()

    private fun link(x: Element) =
        x.attributes().firstOrNull { it.key == "href" || it.key.endsWith(":href") }?.value.orEmpty()

    private fun picture(x: Element) =
        link(x)
            .substringAfter('#')
            .takeIf { it in pictures }
            ?.let { "files/" + clean(it) }
            .orEmpty()

    fun about(name: String): MadeBook.About {
        val title = root.selectFirst("title-info")
        fun of(s: String) = title?.selectFirst(s)?.let(::words).orEmpty()
        val series = title?.selectFirst("sequence")
        return MadeBook.About(
            of("book-title").ifEmpty { name },
            title?.select("author")?.map(::person)?.filter { it.isNotEmpty() }.orEmpty(),
            of("lang"),
            of("annotation"),
            root.selectFirst("publish-info publisher")?.text().orEmpty(),
            title?.selectFirst("date")?.let { it.attr("value").ifEmpty { it.text() } }.orEmpty(),
            root.selectFirst("publish-info isbn")?.text().orEmpty(),
            title?.select("genre")?.map { it.text().replace('_', ' ') }.orEmpty(),
            series?.attr("name").orEmpty(),
            series?.attr("number").orEmpty(),
        )
    }

    fun cover(): ByteArray? =
        root
            .selectFirst("title-info coverpage image")
            ?.let { pictures[link(it).substringAfter('#')] }
            ?.let(::extra)
            ?.read()

    private fun clean(id: String) =
        id.map { if (it.isLetterOrDigit() && it < '\u0080' || it == '.' || it == '-') it else '_' }
            .joinToString("")

    private fun StringBuilder.write(x: Element, rules: Map<String, Rule>, title: String = "") {
        val r = rules[x.tagName()] ?: return
        val safe = MadeBook::safe
        append("<${r.name}")
        // A name is needed for the table of contents, if the book gives none.
        x.id().ifEmpty { title }.let { if (it.isNotEmpty()) append(" id=\"${safe(it)}\"") }
        when (r.name) {
            "img" -> {
                append(" src=\"${safe(picture(x))}\" alt=\"${safe(x.attr("alt"))}\"/>")
                return
            }
            "a" -> {
                val to = link(x)
                val home = homes[to.removePrefix("#")]
                val href = if (to.startsWith("#") && home != null) MadeBook.name(home) + to else to
                append(" href=\"${safe(href)}\"")
                if (x.attr("type") == "note") append(" epub:type=\"noteref\"")
            }
            "br" -> {
                append("/>")
                return
            }
        }
        val note = if (r.name == "a" && x.attr("type") == "note") " note" else ""
        append(" class=\"${x.tagName()}$note\"")
        for (k in r.keep) x.attr(k).let { if (it.isNotEmpty()) append(" $k=\"${safe(it)}\"") }
        append('>')
        val inside = r.inside?.invoke().orEmpty()
        for (n in x.childNodes()) when (n) {
            is CDataNode -> append(safe(n.getWholeText()))
            is TextNode -> append(safe(n.getWholeText()))
            is Element -> write(n, inside)
        }
        // The lines of a poem come after its heading.
        if (x.tagName() == "stanza")
            for (v in x.children()) if (v.tagName() == "v")
                append(safe(v.wholeText())).append("<br/>")
        append("</${r.name}>")
    }

    fun book(name: String): MadeBook {
        val bodies = root.children().filter { it.tagName() == "body" }
        val main = bodies.firstOrNull()?.children()?.filter { it.tagName() in body }.orEmpty()
        if (main.isEmpty()) throw BadBook("This book has no readable chapters")
        val notes = bodies.drop(1)
        fun settle(x: Element, i: Int) {
            for (e in x.select("[id]")) homes.getOrPut(e.id()) { i }
        }
        main.forEachIndexed { i, x -> settle(x, i) }
        notes.forEachIndexed { i, x -> settle(x, main.size + i) }
        val places = ArrayList<Place>()
        main.forEachIndexed { i, x ->
            val first = heading(x)
            if (first.isNotEmpty()) places += Place(first, MadeBook.name(i))
            for ((k, s) in x.children().filter { it.tagName() == "section" }.withIndex()) s
                .children()
                .firstOrNull { it.tagName() == "title" }
                ?.let { places += Place(words(it), "${MadeBook.name(i)}#${titleOf(it, k)}", 1) }
        }
        val sections =
            main.mapIndexed { i, x ->
                Section(MadeBook.name(i)) { page(buildString { chapter(x) }) }
            } +
                notes.mapIndexed { i, x ->
                    Section(MadeBook.name(main.size + i), linear = false) {
                        page(buildString { for (s in x.children()) write(s, body) })
                    }
                }
        val cover = root.selectFirst("title-info coverpage image")?.let(::picture)
        return MadeBook(
            about(name),
            sections,
            places,
            {
                pictures.values.mapNotNull(::extra) +
                    Extra("book.css", "text/css") { STYLE.encodeToByteArray() }
            },
            cover,
        )
    }

    /** The text of a title or the like, which can have several lines. */
    private fun words(x: Element): String =
        x.children()
            .filter { it.tagName() == "p" }
            .ifEmpty { listOf(x) }
            .joinToString(" ") { it.text().trim() }
            .trim()

    private fun titleOf(x: Element, k: Int) = x.id().ifEmpty { "title-$k" }

    private fun StringBuilder.chapter(x: Element) {
        // The titles below get the names the table of contents uses.
        var k = 0
        for (s in x.children()) if (s.tagName() == "section") {
            s.children()
                .firstOrNull { it.tagName() == "title" }
                ?.let { it.attr("id", titleOf(it, k)) }
            k++
        }
        write(x, body)
    }

    private fun page(body: String) =
        MadeBook.page(body, "<link rel=\"stylesheet\" type=\"text/css\" href=\"book.css\"/>")

    /** What a part is called: its title, or how it begins. */
    private fun heading(x: Element): String =
        (if (x.tagName() == "title") words(x)
            else x.selectFirst("title, subtitle, p")?.let(::words).orEmpty())
            .let { if (it.length > 80) it.take(79) + "…" else it }

    private fun person(x: Element): String {
        fun of(s: String) = x.selectFirst(s)?.text()?.trim().orEmpty()
        return listOf("first-name", "middle-name", "last-name")
            .map(::of)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifEmpty { of("nickname") }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun extra(x: Element): Extra? {
        val type = x.attr("content-type").ifEmpty { "image/jpeg" }
        if (!type.startsWith("image/")) return null
        return Extra("files/" + clean(x.id()), type.replace("image/jpg", "image/jpeg")) {
            try {
                Base64.Mime.decode(x.wholeText())
            } catch (_: IllegalArgumentException) {
                ByteArray(0)
            }
        }
    }

    private companion object {
        const val STYLE =
            """.title h1, h2 { text-align: center }
.text-author, .date { text-align: right }
.title p, .poem p { text-indent: 0 }
.note { font-size: .75em; vertical-align: super }
"""
    }
}
