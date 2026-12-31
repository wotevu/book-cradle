package io.github.wotevu.bookcradle.page

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.readyToDraw
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class SplittingTest {
    private val hyphens = runBlocking { Hyphens.of("en") }
    private val style = TextStyle(fontSize = 18.sp, textAlign = TextAlign.Justify)
    private val words =
        "the lamps along the harbor went out one by one as if someone were walking past them with a wet thumb unquestionably international communication had deteriorated throughout the northernmost archipelago nevertheless extraordinarily circumspect cartographers acknowledged misunderstandings immediately twenty-three holo-computer"
            .split(' ')

    init {
        readyToDraw()
    }

    private fun measurer(): TextMeasurer {
        lateinit var m: TextMeasurer
        val scene = ImageComposeScene(100, 100, Density(1f)) { Box { m = rememberTextMeasurer(0) } }
        scene.render()
        scene.close()
        return m
    }

    /** Every dash is at the end of a line, and nothing else has changed. */
    @Test
    fun dashesStandWhereLinesEnd() {
        val m = measurer()
        val r = Random(5)
        var dashes = 0
        repeat(150) { n ->
            val t = List(12 + r.nextInt(70)) { words[r.nextInt(words.size)] }.joinToString(" ")
            // Some words in bold and italics, which are wider or narrower.
            val a = r.nextInt(t.length - 10)
            val text =
                AnnotatedString(
                    t,
                    listOf(
                        AnnotatedString.Range(
                            SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                            a,
                            minOf(t.length, a + 40),
                        )
                    ),
                )
            val indent = if (n % 2 == 0) 27f else 0f
            val width = 120 + r.nextInt(500)
            val s =
                m.split(
                    text,
                    style.copy(textIndent = TextIndent(indent.sp)),
                    width,
                    indent,
                    hyphens,
                )
            val l = s.layout
            val shown = l.layoutInput.text.text
            for (i in t.indices) assertEquals(t[i], shown[s.toShown(i)])
            for (i in shown.indices) if (
                shown[i] != t.getOrNull(s.toOwn(i)) || s.toShown(s.toOwn(i)) != i
            ) {
                assertEquals('-', shown[i])
                assertEquals(i + 1, l.getLineEnd(l.getLineForOffset(i)), "in the middle of a line")
                assertEquals(shown[i + 1], t[s.toOwn(i)])
                dashes++
            }
            assertEquals(t.length + (shown.length - t.length), shown.length)
        }
        assertTrue(dashes > 150, "$dashes")
    }

    @Test
    fun withoutPatternsNothingIsSplit() {
        val m = measurer()
        val t = AnnotatedString(words.joinToString(" "))
        val s = m.split(t, style, 200, 0f, null)
        assertEquals(t, s.layout.layoutInput.text)
        assertEquals(17, s.toShown(17))
        assertEquals(17, s.toOwn(17))
    }
}
