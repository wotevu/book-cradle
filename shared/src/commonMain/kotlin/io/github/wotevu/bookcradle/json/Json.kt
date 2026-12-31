package io.github.wotevu.bookcradle.json

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// JSON that can be read and changed in place. The server's records are kept whole and only a few
// fields of each are used, so there are no classes for them. The names and the lenient conversions
// between numbers and texts are those of Android's own org.json.

class JSONException(message: String) : RuntimeException(message)

class JSONObject() {
    private val map = LinkedHashMap<String, Any>()

    constructor(text: String) : this() {
        val read =
            parse(text) as? JsonObject ?: throw JSONException("Not an object: ${text.take(80)}")
        for ((k, v) in read) map[k] = value(v)
    }

    constructor(from: Map<*, *>) : this() {
        for ((k, v) in from) map[k as String] = wrap(v)
    }

    fun put(name: String, value: Any?): JSONObject {
        if (value == null) map.remove(name) else map[name] = checked(value)
        return this
    }

    fun putOpt(name: String?, value: Any?): JSONObject {
        if (name != null && value != null) put(name, value)
        return this
    }

    fun has(name: String) = name in map

    fun isNull(name: String) = map[name].let { it == null || it === NULL }

    fun opt(name: String): Any? = map[name]

    fun remove(name: String): Any? = map.remove(name)

    fun keys(): Iterator<String> = map.keys.toList().iterator()

    fun length() = map.size

    operator fun get(name: String): Any = map[name] ?: throw JSONException("No value for $name")

    fun getString(name: String): String = text(get(name))

    fun getInt(name: String): Int = int(get(name)) ?: wrong(name, "a number")

    fun getLong(name: String): Long = long(get(name)) ?: wrong(name, "a number")

    fun getDouble(name: String): Double = double(get(name)) ?: wrong(name, "a number")

    fun getBoolean(name: String): Boolean = boolean(get(name)) ?: wrong(name, "true or false")

    fun getJSONObject(name: String): JSONObject =
        get(name) as? JSONObject ?: wrong(name, "an object")

    fun getJSONArray(name: String): JSONArray = get(name) as? JSONArray ?: wrong(name, "a list")

    fun optString(name: String, other: String = ""): String = map[name]?.let(::text) ?: other

    fun optInt(name: String, other: Int = 0): Int = int(map[name]) ?: other

    fun optLong(name: String, other: Long = 0): Long = long(map[name]) ?: other

    fun optDouble(name: String, other: Double = Double.NaN): Double = double(map[name]) ?: other

    fun optBoolean(name: String, other: Boolean = false): Boolean = boolean(map[name]) ?: other

    fun optJSONObject(name: String): JSONObject? = map[name] as? JSONObject

    fun optJSONArray(name: String): JSONArray? = map[name] as? JSONArray

    override fun toString() = StringBuilder().also { write(it, this, 0, 0) }.toString()

    fun toString(indent: Int) = StringBuilder().also { write(it, this, indent, 0) }.toString()

    internal fun entries() = map.entries

    private fun wrong(name: String, what: String): Nothing =
        throw JSONException("${map[name]} at $name is not $what")

    companion object {
        /** A value that is present and null. */
        val NULL: Any =
            object {
                override fun toString() = "null"
            }
    }
}

class JSONArray() {
    private val list = ArrayList<Any>()

    constructor(text: String) : this() {
        val read = parse(text) as? JsonArray ?: throw JSONException("Not a list: ${text.take(80)}")
        for (v in read) list += value(v)
    }

    constructor(from: Collection<*>) : this() {
        for (v in from) list += wrap(v)
    }

    fun put(value: Any?): JSONArray {
        list += if (value == null) JSONObject.NULL else checked(value)
        return this
    }

    fun put(at: Int, value: Any?): JSONArray {
        while (list.size <= at) list += JSONObject.NULL
        list[at] = if (value == null) JSONObject.NULL else checked(value)
        return this
    }

    fun length() = list.size

    fun opt(at: Int): Any? = list.getOrNull(at)

    fun isNull(at: Int) = opt(at).let { it == null || it === JSONObject.NULL }

    fun remove(at: Int): Any? = if (at in list.indices) list.removeAt(at) else null

    operator fun get(at: Int): Any =
        opt(at) ?: throw JSONException("No value at $at of ${list.size}")

    fun getString(at: Int): String = text(get(at))

    fun getInt(at: Int): Int = int(get(at)) ?: wrong(at, "a number")

    fun getLong(at: Int): Long = long(get(at)) ?: wrong(at, "a number")

    fun getDouble(at: Int): Double = double(get(at)) ?: wrong(at, "a number")

    fun getBoolean(at: Int): Boolean = boolean(get(at)) ?: wrong(at, "true or false")

    fun getJSONObject(at: Int): JSONObject = get(at) as? JSONObject ?: wrong(at, "an object")

    fun getJSONArray(at: Int): JSONArray = get(at) as? JSONArray ?: wrong(at, "a list")

    fun optString(at: Int, other: String = ""): String = opt(at)?.let(::text) ?: other

    fun optInt(at: Int, other: Int = 0): Int = int(opt(at)) ?: other

    fun optLong(at: Int, other: Long = 0): Long = long(opt(at)) ?: other

    fun optDouble(at: Int, other: Double = Double.NaN): Double = double(opt(at)) ?: other

    fun optJSONObject(at: Int): JSONObject? = opt(at) as? JSONObject

    fun optJSONArray(at: Int): JSONArray? = opt(at) as? JSONArray

    override fun toString() = StringBuilder().also { write(it, this, 0, 0) }.toString()

    fun toString(indent: Int) = StringBuilder().also { write(it, this, indent, 0) }.toString()

    internal fun values(): List<Any> = list

    private fun wrong(at: Int, what: String): Nothing =
        throw JSONException("${list[at]} at $at is not $what")
}

private fun parse(text: String): JsonElement =
    try {
        // Editors on Windows put an invisible mark before the first character.
        Json.parseToJsonElement(text.removePrefix("\uFEFF"))
    } catch (e: SerializationException) {
        throw JSONException(e.message ?: "Not JSON")
    }

private fun value(e: JsonElement): Any =
    when (e) {
        is JsonNull -> JSONObject.NULL
        is JsonObject -> JSONObject().also { o -> for ((k, v) in e) o.put(k, value(v)) }
        is JsonArray -> JSONArray().also { a -> for (v in e) a.put(value(v)) }
        is JsonPrimitive ->
            if (e.isString) e.content
            else
                when (e.content) {
                    "true" -> true
                    "false" -> false
                    else ->
                        e.content.toIntOrNull()
                            ?: e.content.toLongOrNull()
                            ?: e.content.toDoubleOrNull()
                            ?: throw JSONException("Not JSON: ${e.content.take(80)}")
                }
    }

private fun wrap(v: Any?): Any =
    when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject(v)
        is Collection<*> -> JSONArray(v)
        else -> checked(v)
    }

private fun checked(v: Any): Any {
    val n = (v as? Number)?.toDouble() ?: return v
    if (n.isNaN() || n.isInfinite()) throw JSONException("$n cannot be written")
    return v
}

private fun text(v: Any): String = if (v is Number) number(v) else v.toString()

private fun int(v: Any?): Int? =
    (v as? Number)?.toInt() ?: (v as? String)?.toDoubleOrNull()?.toInt()

private fun long(v: Any?): Long? =
    (v as? Number)?.toLong()
        ?: (v as? String)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

private fun double(v: Any?): Double? =
    (v as? Number)?.toDouble() ?: (v as? String)?.toDoubleOrNull()

private fun boolean(v: Any?): Boolean? =
    v as? Boolean ?: (v as? String)?.lowercase()?.toBooleanStrictOrNull()

/** Whole numbers are written without a fraction: 2.0 as 2. */
private fun number(n: Number): String {
    if (n !is Double && n !is Float) return n.toString()
    val d = n.toDouble()
    val whole = d.toLong()
    return if (whole.toDouble() == d) "$whole" else n.toString()
}

private fun quote(out: StringBuilder, s: String) {
    out.append('"')
    for (c in s) when (c) {
        '"' -> out.append("\\\"")
        '\\' -> out.append("\\\\")
        '\n' -> out.append("\\n")
        '\r' -> out.append("\\r")
        '\t' -> out.append("\\t")
        '\b' -> out.append("\\b")
        '\u000C' -> out.append("\\f")
        else ->
            if (c < ' ') out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else out.append(c)
    }
    out.append('"')
}

private fun write(out: StringBuilder, v: Any, indent: Int, depth: Int) {
    fun line(d: Int) {
        if (indent > 0) out.append('\n').append(" ".repeat(indent * d))
    }
    when (v) {
        is JSONObject -> {
            out.append('{')
            v.entries().forEachIndexed { i, (k, x) ->
                if (i > 0) out.append(',')
                line(depth + 1)
                quote(out, k)
                out.append(if (indent > 0) ": " else ":")
                write(out, x, indent, depth + 1)
            }
            if (v.length() > 0) line(depth)
            out.append('}')
        }
        is JSONArray -> {
            out.append('[')
            v.values().forEachIndexed { i, x ->
                if (i > 0) out.append(',')
                line(depth + 1)
                write(out, x, indent, depth + 1)
            }
            if (v.length() > 0) line(depth)
            out.append(']')
        }
        is Number -> out.append(number(v))
        is Boolean -> out.append(v)
        else -> if (v === JSONObject.NULL) out.append("null") else quote(out, v.toString())
    }
}
