package io.github.wotevu.bookcradle

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.kept
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.Palette
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The themes: each can be read, each can be chosen. */
@RunWith(RobolectricTestRunner::class)
class AppThemesTest {
    private fun readable(who: String, on: Color, under: Color) {
        val c = ColorUtils.calculateContrast(on.compositeOver(under).toArgb(), under.toArgb())
        assertTrue("$who: $c", c >= 4.5)
    }

    private fun check(who: String, p: Palette) {
        for ((n, g) in listOf("bg" to p.bg, "card" to p.card)) {
            readable("$who text on $n", p.text, g)
            readable("$who soft on $n", p.soft, g)
        }
        readable("$who onAccent", p.onAccent, p.accent)
        readable("$who onSkyAccent", p.onSkyAccent, p.skyAccent)
        for ((n, g) in listOf("sky1" to p.sky1, "sky2" to p.sky2, "sky3" to p.sky3)) readable(
            "$who onSky on $n",
            p.onSky,
            g,
        )
    }

    @Test
    fun everyThemeCanBeRead() {
        for (t in AppThemes.all) {
            check(t.id, t.palette)
            check("${t.id} black", t.palette.black())
        }
    }

    @Test
    fun anyAccentColourCanBeRead() {
        for (t in AppThemes.all) for (c in
            listOf(
                0xFFF3BE6B,
                0xFF90CAF9,
                0xFF26A69A,
                0xFFE53935,
                0xFFB0BEC5,
                0xFF000000,
                0xFFFFFFFF,
            )) t.palette.accented(Color(c)).let { p ->
            check("${t.id} with ${c.toString(16)}", p)
            readable("${t.id} with ${c.toString(16)}: accent", p.accent, p.bg)
        }
    }

    @Test
    fun eachIsChosenByItsId() {
        val app = RuntimeEnvironment.getApplication()
        S.open(app.kept("settings"))
        assertSame(AppThemes.night, AppThemes.chosen())
        assertEquals(9, AppThemes.all.map { it.id }.toSet().size)
        for (t in AppThemes.all) {
            S.appTheme.set(t.id)
            assertSame(t, AppThemes.chosen())
            assertEquals(t.palette, AppThemes.palette())
            assertEquals(t.id, say(t.name).lowercase())
        }
    }
}
