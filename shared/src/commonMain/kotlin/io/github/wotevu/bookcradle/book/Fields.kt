package io.github.wotevu.bookcradle.book

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import kotlin.math.floor
import kotlinx.datetime.LocalDate

/**
 * Metadata fields as the server stores them: conversion to text and from typed text to the server's
 * format.
 */
object Fields {
    private enum class Kind {
        LONG,
        LIST,
        NUMBER,
        WHOLE,
        DATE,
    }

    /** All fields that are not plain text. */
    private val kinds: Map<String, Kind> =
        listOf(
                Kind.LONG to listOf("description"),
                Kind.LIST to listOf("categories", "moods", "authors", "tags"),
                Kind.NUMBER to
                    listOf(
                        "goodreadsRating",
                        "amazonRating",
                        "hardcoverRating",
                        "ranobedbRating",
                        "doubanRating",
                        "lubimyczytacRating",
                        "seriesNumber",
                    ),
                Kind.WHOLE to
                    listOf(
                        "pageCount",
                        "seriesTotal",
                        "ageRating",
                        "goodreadsReviewCount",
                        "amazonReviewCount",
                        "hardcoverReviewCount",
                    ),
                Kind.DATE to listOf("publishedDate"),
            )
            .flatMap { (kind, keys) -> keys.map { it to kind } }
            .toMap()

    fun text(m: JSONObject, key: String): String =
        m.opt(key).let { v ->
            when (v) {
                null,
                JSONObject.NULL -> ""
                is JSONArray -> List(v.length()) { v.getString(it) }.joinToString(", ")
                is Number ->
                    v.toDouble().let { d ->
                        if (d == floor(d) && !d.isInfinite()) d.toLong().toString()
                        else v.toString()
                    }
                else -> v.toString()
            }
        }

    /** Typed text in the server's format. Null: invalid. */
    fun value(key: String, typed: String): Any? {
        val t = typed.trim()
        return when (kinds[key]) {
            Kind.LIST ->
                JSONArray(
                    t.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                )
            else ->
                if (t.isEmpty()) JSONObject.NULL
                else
                    when (kinds[key]) {
                        Kind.NUMBER -> t.replace(',', '.').toDoubleOrNull()
                        Kind.WHOLE -> t.toIntOrNull()
                        Kind.DATE ->
                            try {
                                LocalDate.parse(t).toString()
                            } catch (_: IllegalArgumentException) {
                                null
                            }
                        else -> t
                    }
        }
    }
}
