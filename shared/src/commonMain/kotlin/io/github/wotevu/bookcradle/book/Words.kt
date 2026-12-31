package io.github.wotevu.bookcradle.book

import io.github.wotevu.bookcradle.core.unescape

private val markup = Regex("<[a-zA-Z/!]|&#?\\w+;")
private val hidden =
    Regex(
        "<!--.*?-->|<(script|style)\\b.*?</\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
private val breaks = Regex("<(br|tr|dt|dd)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val blocks =
    Regex("</?(p|div|h[1-6]|blockquote|ul|ol|li|dl|table)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val tags = Regex("<[^>]*>")
private val gaps = Regex("[ \\t\\r\\n]+")

/** Descriptions and reviews may be HTML or plain text. */
fun plain(s: String): String =
    if (markup.containsMatchIn(s))
        unescape(
                s.replace(hidden, "")
                    .replace(gaps, " ")
                    .replace(breaks, "\n")
                    .replace(blocks, "\n\n")
                    .replace(tags, "")
            )
            .lines()
            .joinToString("\n") { it.trim(' ') }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    else s.trim()

/**
 * The reverse: plain text with paragraphs as HTML, the form the server's web UI displays.
 * Single-line text is left as is.
 */
fun paragraphs(s: String): String =
    s.trim().let { t ->
        if ('\n' !in t) t
        else
            t.split(Regex("\n\\s*\n")).joinToString("") {
                "<p>" +
                    it.trim()
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                        .replace("\n", "<br>") +
                    "</p>"
            }
    }
