package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.StringResource

/** One metadata field stored by the server. [key] is its name there. */
enum class Detail(val key: String, val label: StringResource, val kind: Kind = Kind.TEXT) {
    TITLE("title", Res.string.field_title),
    SUBTITLE("subtitle", Res.string.field_subtitle),
    AUTHORS("authors", Res.string.field_authors, Kind.LIST),
    SERIES("seriesName", Res.string.series),
    NUMBER("seriesNumber", Res.string.field_number, Kind.NUMBER),
    TOTAL("seriesTotal", Res.string.field_total, Kind.NUMBER),
    DESCRIPTION("description", Res.string.field_description, Kind.LONG),
    GENRES("categories", Res.string.field_genres, Kind.LIST),
    MOODS("moods", Res.string.field_moods, Kind.LIST),
    TAGS("tags", Res.string.field_tags, Kind.LIST),
    PUBLISHER("publisher", Res.string.field_publisher),
    PUBLISHED("publishedDate", Res.string.field_published),
    LANGUAGE("language", Res.string.field_language),
    PAGES("pageCount", Res.string.field_pages, Kind.NUMBER),
    AGE("ageRating", Res.string.field_age_short, Kind.NUMBER),
    CONTENT("contentRating", Res.string.field_content),
    ISBN13("isbn13", Res.string.field_isbn13),
    ISBN10("isbn10", Res.string.field_isbn10),
    WEB("externalUrl", Res.string.field_web),
    ID_GOODREADS("goodreadsId", Res.string.site_goodreads),
    ID_ASIN("asin", Res.string.site_asin),
    ID_GOOGLE("googleId", Res.string.site_google),
    ID_OPENLIBRARY("openlibraryId", Res.string.site_openlibrary),
    ID_HARDCOVER("hardcoverId", Res.string.site_hardcover),
    ID_HARDCOVER_BOOK("hardcoverBookId", Res.string.site_hardcover_book),
    ID_RANOBEDB("ranobedbId", Res.string.site_ranobedb),
    ID_DOUBAN("doubanId", Res.string.site_douban),
    ID_LUBIMY("lubimyczytacId", Res.string.site_lubimy),
    ID_COMICVINE("comicvineId", Res.string.site_comicvine),
    ID_AUDIBLE("audibleId", Res.string.site_audible),
    ID_APPLE("applebooksId", Res.string.site_apple),
    R_GOODREADS("goodreadsRating", Res.string.site_goodreads, Kind.NUMBER),
    N_GOODREADS("goodreadsReviewCount", Res.string.site_goodreads_n, Kind.NUMBER),
    R_AMAZON("amazonRating", Res.string.site_amazon, Kind.NUMBER),
    N_AMAZON("amazonReviewCount", Res.string.site_amazon_n, Kind.NUMBER),
    R_HARDCOVER("hardcoverRating", Res.string.site_hardcover, Kind.NUMBER),
    N_HARDCOVER("hardcoverReviewCount", Res.string.site_hardcover_n, Kind.NUMBER),
    R_RANOBEDB("ranobedbRating", Res.string.site_ranobedb, Kind.NUMBER),
    R_DOUBAN("doubanRating", Res.string.site_douban, Kind.NUMBER),
    R_LUBIMY("lubimyczytacRating", Res.string.site_lubimy, Kind.NUMBER);

    enum class Kind {
        TEXT,
        LONG,
        LIST,
        NUMBER,
    }

    companion object {
        val sites = entries.filter { it.name.startsWith("ID_") }
        val scores = entries.filter { it.name.startsWith("R_") || it.name.startsWith("N_") }
    }
}

/**
 * A field's value as displayed and typed: a single text, or a list of entries. Equal content means
 * equal.
 */
@Immutable
data class Held(val all: List<String>) {
    constructor(text: String) : this(listOf(text))

    val text
        get() = all.joinToString(", ")

    val empty
        get() = all.all { it.isBlank() }
}

fun held(m: JSONObject, d: Detail): Held =
    when (d.kind) {
        Detail.Kind.LIST -> Held(m.texts(d.key))
        Detail.Kind.LONG -> Held(plain(m.text(d.key)))
        else -> Held(Fields.text(m, d.key))
    }

/** [h] converted to the server's format. Null: invalid input. */
fun asSent(d: Detail, h: Held): Any? =
    when (d.kind) {
        Detail.Kind.LIST -> JSONArray(h.all.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
        Detail.Kind.LONG -> paragraphs(h.text).let { if (it.isEmpty()) JSONObject.NULL else it }
        else -> Fields.value(d.key, h.text)
    }

/** Sent fields the server did not apply, for example because they are locked. */
fun refused(sent: Map<Detail, Any>, now: Book): List<Detail> {
    val m = now.details
    // The sent value is parsed like a response, so that "2.50" and 2.5 are equal.
    return sent
        .filter { (d, v) ->
            held(JSONObject().put(d.key, v), d).let { h ->
                if (d.kind == Detail.Kind.LIST) h.all.toSet() != held(m, d).all.toSet()
                else h != held(m, d)
            }
        }
        .keys
        .toList()
}

fun locked(m: JSONObject, key: String) = m.optBoolean(key + "Locked")
