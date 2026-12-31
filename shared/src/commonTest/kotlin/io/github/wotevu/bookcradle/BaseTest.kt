package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.core.grouped
import io.github.wotevu.bookcradle.core.hex
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.minusHours
import io.github.wotevu.bookcradle.time.secondsUntil
import io.github.wotevu.bookcradle.time.words
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class BaseTest {
    @Test
    fun jsonIsReadChangedAndWritten() {
        val o =
            JSONObject(
                """{"id":7,"big":12345678901,"r":4.5,"n":null,"s":"3","l":[1,"a",{"x":true}]}"""
            )
        assertEquals(7L, o.getLong("id"))
        assertEquals(12345678901, o.getLong("big"))
        assertEquals("7", o.getString("id"))
        assertEquals(3, o.optInt("s"))
        assertTrue(o.isNull("n") && o.has("n") && o.isNull("gone") && !o.has("gone"))
        assertEquals("", o.optString("gone"))
        assertNull(o.optJSONObject("l"))
        assertTrue(o.getJSONArray("l").getJSONObject(2).getBoolean("x"))
        assertFailsWith<JSONException> { o.getLong("gone") }
        assertFailsWith<JSONException> { JSONObject("not json") }
        o.put("r", null).put("two", 2.0).put("q", "a \"b\"\n").put("ids", JSONArray(listOf(1L, 2L)))
        assertEquals(
            """{"id":7,"big":12345678901,"n":null,"s":"3","l":[1,"a",{"x":true}],"two":2,"q":"a \"b\"\n","ids":[1,2]}""",
            o.toString(),
        )
        assertFalse(o.has("r"))
    }

    @Test
    fun daysAndTimes() {
        val wednesday = LocalDate(2026, 12, 30)
        assertEquals("30 Dec", wednesday.words())
        assertEquals("30 December 2026", wednesday.words(year = true, short = false))
        val late = LocalDateTime(2027, 1, 1, 2, 30)
        assertEquals(LocalDateTime(2026, 12, 31, 22, 30), late.minusHours(4))
        assertEquals(4 * 3600L, late.minusHours(4).secondsUntil(late))
    }

    @Test
    fun numbers() {
        assertEquals(
            listOf("3.1", "0.05", "-1.5", "2", "0.0"),
            listOf(
                3.14159.fixed(1),
                0.05f.fixed(2),
                (-1.5).fixed(1),
                1.6.fixed(0),
                (-0.01).fixed(1),
            ),
        )
        assertEquals("1,234,567", 1234567.grouped())
        assertEquals("FF2196F3", 0xFF2196F3.toInt().hex(8))
    }
}
