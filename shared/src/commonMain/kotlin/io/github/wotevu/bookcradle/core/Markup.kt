package io.github.wotevu.bookcradle.core

/**
 * Maps text to the book's file: offset [at] in the paragraph is character [letter] of the text node
 * at [path] (counted as in EPUB CFI).
 */
class Run(val at: Int, val path: String, val letter: Int)

class Paragraph(
    val text: Styled,
    val runs: List<Run>,
    val look: Look,
    val heading: Int,
    val ids: List<Pair<String, Int>>,
    val picture: Boolean,
) {
    val blank
        get() = !picture && text.isBlank()
}

/** Parses one chapter file (XHTML, also malformed) into paragraphs. */
class Markup(
    private val html: String,
    private val file: String,
    book: Css,
    private val follow: Follow,
    private val footnotes: Boolean = true,
) {
    private class Open(
        val element: Element,
        val path: String,
        val look: Look,
        val block: Boolean,
        val from: Int,
    ) {
        var elements = 0
        var letters = 0
        var inText = false
        var item = 0
    }

    private val css = Css(book)
    private val out = ArrayList<Paragraph>()
    private val stack = ArrayList<Open>()
    private var text = Styling()
    private var runs = ArrayList<Run>()
    private var ids = ArrayList<Pair<String, Int>>()
    private var look = Look()
    private var paraLook: Look? = null
    private var heading = 0
    private var picture = false
    private var hardSpace = false
    private var marker = false
    private var pendingSpace = false
    private var breaks = 0
    var title = ""
        private set

    fun read(): List<Paragraph> {
        var i = 0
        val n = html.length
        while (i < n) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                letters(html.substring(i))
                break
            }
            if (lt > i) letters(html.substring(i, lt))
            i =
                when {
                    html.startsWith("<!--", lt) ->
                        html.indexOf("-->", lt + 4).let { if (it < 0) n else it + 3 }
                    html.startsWith("<![CDATA[", lt) ->
                        html.indexOf("]]>", lt).let { e ->
                            letters(html.substring(lt + 9, if (e < 0) n else e), false)
                            if (e < 0) n else e + 3
                        }
                    html.startsWith("<!", lt) || html.startsWith("<?", lt) ->
                        html.indexOf('>', lt).let { if (it < 0) n else it + 1 }
                    lt + 1 < n && (html[lt + 1].isLetter() || html[lt + 1] == '/') -> tag(lt)
                    else -> {
                        letters("<", false)
                        lt + 1
                    }
                }
        }
        flush()
        while (out.isNotEmpty() && out.last().blank) out.removeAt(out.size - 1)
        return out
    }

    private fun tag(lt: Int): Int {
        var i = lt + 1
        val closing = html[i] == '/'
        if (closing) i++
        val start = i
        while (i < html.length && !html[i].isWhitespace() && html[i] != '>' && html[i] != '/') i++
        val name = html.substring(start, i).lowercase().substringAfter(':')
        val attrs = HashMap<String, String>()
        var self = false
        while (i < html.length && html[i] != '>') {
            if (html[i] == '/') {
                self = true
                i++
                continue
            }
            if (html[i].isWhitespace()) {
                i++
                continue
            }
            self = false
            val a = i
            while (
                i < html.length &&
                    html[i] != '=' &&
                    html[i] != '>' &&
                    html[i] != '/' &&
                    !html[i].isWhitespace()
            ) i++
            val key = html.substring(a, i).lowercase()
            while (i < html.length && html[i].isWhitespace()) i++
            if (i < html.length && html[i] == '=') {
                i++
                while (i < html.length && html[i].isWhitespace()) i++
                if (i >= html.length) break
                val q = html[i]
                if (q == '"' || q == '\'') {
                    val e = html.indexOf(q, i + 1).let { if (it < 0) html.length else it }
                    attrs[key] = unescape(html.substring(i + 1, e))
                    i = minOf(html.length, e + 1)
                } else {
                    val b = i
                    while (i < html.length && html[i] != '>' && !html[i].isWhitespace()) i++
                    attrs[key] = unescape(html.substring(b, i))
                }
            } else if (key.isEmpty()) i++ else attrs[key] = ""
        }
        i++
        if (closing) close(name)
        else {
            open(name, attrs)
            if (self || name in empty) close(name)
            else if (name == "script" || name == "style") {
                i = minOf(i, html.length)
                val end = html.indexOf("</$name", i, true).let { if (it < 0) html.length else it }
                if (name == "style") css.add(html.substring(i, end))
                i = end
            }
        }
        return i
    }

    private fun open(name: String, a: Map<String, String>) {
        if (name == "p" || name in headings)
            while (stack.isNotEmpty() && stack.last().element.tag == "p") close(
                "p"
            ) // <p> without </p>
        if (name == "li")
            stack
                .indexOfLast {
                    it.element.tag == "li" || it.element.tag == "ul" || it.element.tag == "ol"
                }
                .let { if (it >= 0 && stack[it].element.tag == "li") close("li") }
        val up = stack.lastOrNull()
        val path =
            if (up == null) ""
            else {
                up.elements++
                up.letters = 0
                up.inText = false
                up.path + "/" + up.elements * 2
            }
        val e =
            Element(
                name,
                a["id"] ?: "",
                (a["class"] ?: "").split(' ', '\n', '\t').filter { it.isNotEmpty() },
            )
        val inside = stack.map { it.element } + e
        var l = look.copy(top = 0f, bottom = 0f)
        when (name) {
            "b",
            "strong",
            "th" -> l = l.copy(bold = true)
            "i",
            "em",
            "cite",
            "dfn",
            "var" -> l = l.copy(italic = true)
            "u",
            "ins" -> l = l.copy(underline = true)
            "s",
            "strike",
            "del" -> l = l.copy(strike = true)
            "sup",
            "rt" -> l = l.copy(raise = 1, size = l.size * .7f)
            "sub" -> l = l.copy(raise = -1, size = l.size * .7f)
            "small" -> l = l.copy(size = l.size * .85f)
            "big" -> l = l.copy(size = l.size * 1.2f)
            "pre" -> l = l.copy(pre = true)
            "center" -> l = l.copy(align = Align.CENTER)
            "blockquote",
            "dd",
            "ul",
            "ol" -> l = l.copy(left = l.left + 1.5f)
            "head",
            "rp",
            "title",
            "template",
            "audio",
            "video",
            "iframe",
            "object" -> l = l.copy(hidden = true)
            in headings ->
                l =
                    l.copy(
                        bold = true,
                        size =
                            l.size *
                                (if (follow.browser) browserSizes else headingSizes)[name[1] - '1'],
                        align = l.align,
                    )
            "a" -> a["href"]?.let { l = l.copy(link = it) }
        }
        when (a["align"]) {
            "center" -> l = l.copy(align = Align.CENTER)
            "right" -> l = l.copy(align = Align.END)
        }
        val type = a["epub:type"] ?: ""
        if (
            !footnotes && (type == "footnote" || type == "rearnote" || type == "endnote") ||
                "hidden" in a
        )
            l = l.copy(hidden = true)
        l = Css.apply(l, css.find(inside, a["style"] ?: ""), follow)
        val block = name in blocks
        if (block) {
            if (marker) paraLook = null else flush()
        } // the list marker stays with the first block in the item
        val o = Open(e, path, l, block, text.length)
        stack += o
        look = l
        if (e.id.isNotEmpty()) ids += e.id to text.length
        a["name"]?.let { if (name == "a") ids += it to text.length }
        if ("pagebreak" in type || a["role"] == "doc-pagebreak")
            (a["title"] ?: a["aria-label"] ?: "")
                .replace(Regex("(?i)page|[.\\s]"), "")
                .take(6)
                .let { if (it.isNotEmpty()) ids += "page:$it" to text.length }
        when (name) {
            "br" -> {
                if (text.length == 0 && !picture) {
                    breaks++
                    if (breaks > 1) blank()
                } else {
                    flush()
                    breaks = 1
                }
            }
            "hr" -> {
                flush()
                runs += Run(0, path, 0)
                put("＊　＊　＊")
                paraLook = look.copy(align = Align.CENTER, indent = 0f)
                flush()
            }
            "img",
            "image" -> if (!l.hidden) (a["src"] ?: a["xlink:href"] ?: a["href"])?.let { image(it) }
            "li" -> {
                val list = stack.lastOrNull { it.element.tag == "ol" || it.element.tag == "ul" }
                list?.let {
                    it.item++
                    put(if (it.element.tag == "ol") "${it.item}. " else "• ")
                    marker = true
                }
            }
            "td",
            "th" -> if (text.length > 0) put("   ")
        }
        if (name in headings) heading = name[1] - '0'
    }

    private fun close(name: String) {
        val k = stack.indexOfLast { it.element.tag == name }
        if (k < 0) return
        while (stack.size > k) {
            val o = stack.removeAt(stack.size - 1)
            if (o.block) flush()
            if (o.element.tag in headings) heading = 0
            look = stack.lastOrNull()?.look ?: Look()
            stack.lastOrNull()?.let {
                it.letters = 0
                it.inText = false
            }
        }
    }

    private fun image(href: String) {
        pendingSpace = false
        val at = text.length
        text.add('\uFFFC')
        text.format(at, Format.Picture(resolve(file, href)))
        runs += Run(at, stack.lastOrNull()?.path ?: "", 0)
        picture = true
        if (paraLook == null) paraLook = look
    }

    private fun letters(raw: String, encoded: Boolean = true) {
        val o = stack.lastOrNull() ?: return
        val s = if (encoded) unescape(raw) else raw
        if (o.element.tag == "title") {
            title = s.trim()
            return
        }
        val from = o.letters
        o.letters += s.length
        if (look.hidden || o.element.tag == "html") return
        val path = o.path + "/" + (o.elements * 2 + 1)
        if (look.pre) {
            var at = from
            s.split('\n').forEachIndexed { k, line ->
                if (k > 0) flush()
                if (line.isNotEmpty()) piece(line, path, at)
                at += line.length + 1
            }
            return
        }
        val b = StringBuilder()
        var first = -1
        var spaced = pendingSpace
        var last = -1
        for (k in s.indices) {
            val c = s[k]
            if (c == ' ' || c == '\n' || c == '\t' || c == '\r' || c == '\u200B' || c == '\uFEFF') {
                if (c != '\u200B' && c != '\uFEFF') spaced = true
                continue
            }
            // Skipped characters would shift all later offsets, so start a new run.
            if (b.isNotEmpty() && k - last > (if (spaced) 2 else 1)) {
                piece(b.toString(), path, from + first)
                b.clear()
                first = -1
            }
            if (first < 0) first = k
            if (c == '\u00A0') hardSpace = true
            // A leading space may belong to the previous text node, so it gets no position of its
            // own.
            if (spaced) {
                if (b.isNotEmpty()) b.append(' ') else if (text.length > 0) text.add(' ')
                spaced = false
            }
            b.append(c)
            last = k
        }
        pendingSpace = spaced
        if (b.isNotEmpty()) piece(b.toString(), path, from + first)
    }

    private fun piece(s: String, path: String, letter: Int) {
        runs += Run(text.length, path, letter)
        put(s)
    }

    private fun put(s: String) {
        val at = text.length
        marker = false
        text.add(s)
        if (paraLook == null) paraLook = look
        fun span(x: Format) = text.format(at, x)
        val l = look
        if (l.bold || l.italic) span(Format.Face(l.bold, l.italic))
        if (l.underline) span(Format.Underline)
        if (l.strike) span(Format.Strike)
        if (l.raise != 0) span(Format.Raise(l.raise > 0))
        if (l.size != 1f) span(Format.Size(l.size.coerceIn(.5f, 3f)))
        l.color?.let { span(Format.Ink(it)) }
        l.link?.let { h ->
            span(
                Format.Link(
                    if (h.contains("://") || h.startsWith("mailto:")) h else resolve(file, h)
                )
            )
        }
    }

    private fun blank() {
        out += Paragraph(Styled(""), emptyList(), Look(), 0, emptyList(), false)
    }

    private fun flush() {
        pendingSpace = false
        marker = false
        val end = text.length
        if (end > 0) {
            // A block's margins apply to its first and last paragraph only; using the nearest block
            // is close enough.
            out += Paragraph(text.done(), runs, paraLook ?: look, heading, ids, picture)
            breaks = 0
        } else if (hardSpace) blank()
        if (end > 0) {
            ids = ArrayList()
        }
        text = Styling()
        runs = ArrayList()
        paraLook = null
        picture = false
        hardSpace = false
        ids = ids.mapTo(ArrayList()) { it.first to 0 }
    }

    companion object {
        private val blocks =
            setOf(
                "address",
                "article",
                "aside",
                "blockquote",
                "body",
                "center",
                "dd",
                "div",
                "dl",
                "dt",
                "fieldset",
                "figcaption",
                "figure",
                "footer",
                "form",
                "h1",
                "h2",
                "h3",
                "h4",
                "h5",
                "h6",
                "header",
                "hr",
                "li",
                "main",
                "nav",
                "ol",
                "p",
                "pre",
                "section",
                "table",
                "tr",
                "ul",
                "html",
            )
        private val headings = setOf("h1", "h2", "h3", "h4", "h5", "h6")
        private val headingSizes = floatArrayOf(1.4f, 1.3f, 1.2f, 1.1f, 1.05f, 1f)
        private val browserSizes = floatArrayOf(2f, 1.5f, 1.17f, 1f, .83f, .67f)
        private val empty =
            setOf(
                "br",
                "hr",
                "img",
                "image",
                "meta",
                "link",
                "input",
                "col",
                "base",
                "wbr",
                "area",
                "source",
                "embed",
            )
        private val links = Regex("<link\\s[^>]*>", RegexOption.IGNORE_CASE)
        private val href = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

        /** Stylesheets linked in the chapter. */
        fun styles(html: String, file: String): List<String> =
            links
                .findAll(html.take(8000))
                .map { it.value }
                .filter { it.contains("stylesheet", true) || it.contains(".css", true) }
                .mapNotNull { href.find(it)?.groupValues?.get(1) }
                .map { resolve(file, it) }
                .toList()
    }
}
