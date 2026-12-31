package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject

// Reading fields of the server's records: a missing field and one that is null are the same.

fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name, "")

fun JSONObject.number(name: String): Double? =
    if (isNull(name)) null else optDouble(name).takeIf { !it.isNaN() }

fun JSONObject.texts(name: String): List<String> =
    optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()

fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
