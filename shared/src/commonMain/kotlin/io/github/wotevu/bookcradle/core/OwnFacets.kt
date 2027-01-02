package io.github.wotevu.bookcradle.core

/**
 * The advanced search for books of the device. It knows the same filters as the server, by the same
 * names, as far as a book says something about them, and combines them by the same rules.
 */
class OwnFacets(private val books: suspend () -> List<Book>) : Facets {
    override suspend fun facets(filters: Map<String, Picks>): List<Facet> {
        val all = books()
        return (words.keys + numbers.keys)
            .filter { key -> among(all, filters, key).any { has(it, key) } }
            .map { Facet(it, it) }
    }

    override suspend fun values(
        key: String,
        filters: Map<String, Picks>,
        search: String,
        page: Int,
    ): FacetPage {
        val here = among(books(), filters, key)
        val n = numbers[key]?.let { here.mapNotNull(it) }.orEmpty()
        val term = search.trim()
        val all =
            words[key]
                ?.let { of -> here.flatMap { of(it).distinctBy(String::lowercase) } }
                .orEmpty()
                .filter { it.contains(term, true) }
                .groupBy { it.lowercase() }
                .map { (_, same) -> FacetValue(same[0], same.size) }
                .sortedWith(compareByDescending<FacetValue> { it.count }.thenBy { it.value })
        return FacetPage(
            all.drop(page * VALUES).take(VALUES),
            n.minOrNull()?.toDouble(),
            n.maxOrNull()?.toDouble(),
            searches = all.size > VALUES || term.isNotEmpty(),
            more = all.size > (page + 1) * VALUES,
        )
    }

    override suspend fun matching(filters: Map<String, Picks>) =
        books().filter { fits(it, filters, null) }.mapTo(HashSet()) { it.id }

    /** For the values of a filter its own choice does not count, or only chosen ones were left. */
    private fun among(all: List<Book>, filters: Map<String, Picks>, key: String) = all.filter {
        fits(it, filters, key)
    }

    private fun has(b: Book, key: String) =
        words[key]?.invoke(b)?.isNotEmpty() == true || numbers[key]?.invoke(b) != null

    private fun fits(b: Book, filters: Map<String, Picks>, open: String?) =
        filters.all { (key, p) ->
            val mine = words[key]?.invoke(b).orEmpty()
            fun on(value: String) = mine.any { it.equals(value, true) }
            val n = numbers[key]?.invoke(b)
            p.exclude.none(::on) &&
                (if (p.all) p.include.all(::on)
                else key == open || p.include.isEmpty() || p.include.any(::on)) &&
                (key == open || !p.ranged || n != null && n >= (p.from ?: n) && n <= (p.to ?: n))
        }

    private companion object {
        fun some(s: String) = listOf(s.trim()).filter { it.isNotEmpty() }

        /** The filters with words; [Facet] names them. */
        val words: Map<String, (Book) -> List<String>> =
            linkedMapOf(
                "read_status" to { b -> listOf(status(b)) },
                "genre" to { b -> b.genres },
                "tag" to { b -> b.tags },
                "library" to { b -> some(b.library) },
                "shelf" to { b -> b.shelves },
                "author" to { b -> b.authors },
                "series" to { b -> some(b.series) },
                "publisher" to { b -> some(b.details.text("publisher")) },
                "file_type" to { b -> some(b.fileType) },
                // "en-US" is English too.
                "language" to
                    { b ->
                        some(b.details.text("language").lowercase().substringBefore('-'))
                    },
                "mood" to { b -> b.moods },
                "personal_rating" to
                    { b ->
                        if (b.rating > 0) listOf("${b.rating}") else emptyList()
                    },
            )

        /** The filters with a range of numbers. */
        val numbers: Map<String, (Book) -> Long?> =
            linkedMapOf(
                "published_year" to
                    { b ->
                        YEAR.find(b.details.text("publishedDate"))?.value?.toLong()
                    },
                "page_count" to
                    { b ->
                        b.details.number("pageCount")?.toLong()?.takeIf { it > 0 }
                    },
                "file_size" to { b -> b.fileKb.takeIf { it > 0 } },
            )

        val YEAR = Regex("\\b(1[5-9]|20)\\d\\d\\b")

        /** A book without the server has no status of its own: it follows from the place. */
        fun status(b: Book) =
            when {
                b.id > 0 || b.status != "UNSET" -> b.status
                b.finished -> "READ"
                b.percent > 0f -> "READING"
                else -> "UNREAD"
            }
    }
}
