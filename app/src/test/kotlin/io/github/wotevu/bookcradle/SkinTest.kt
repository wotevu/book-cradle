package io.github.wotevu.bookcradle

import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.kept
import io.github.wotevu.bookcradle.look.AppTheme
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.ui.Skin
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SkinTest {
    @Before
    fun before() {
        S.open(RuntimeEnvironment.getApplication().kept("settings"))
    }

    private fun light(c: Int): Double {
        fun part(v: Int) =
            (v / 255.0).let { if (it <= .04045) it / 12.92 else ((it + .055) / 1.055).pow(2.4) }
        return .2126 * part(Color.red(c)) +
            .7152 * part(Color.green(c)) +
            .0722 * part(Color.blue(c))
    }

    private fun contrast(a: Int, b: Int) =
        (maxOf(light(a), light(b)) + .05) / (minOf(light(a), light(b)) + .05)

    private fun hue(c: Int) = FloatArray(3).also { Color.colorToHSV(c, it) }

    /** Every theme, and the dark ones in pure black too. */
    private val looks = AppThemes.all.flatMap { t -> listOf(t to false, t to true) }

    private fun set(l: Pair<AppTheme, Boolean>, accent: Int = 0, paper: Boolean = false) {
        S.appTheme.set(l.first.id)
        S.amoled.set(l.second)
        S.eink.set(paper)
        S.accent.set(accent)
        Skin.wear()
    }

    private fun name(l: Pair<AppTheme, Boolean>) = l.first.id + if (l.second) " black" else ""

    private val surfaces
        get() = listOf(Skin.card, Skin.page, Skin.dialog, Skin.popup or Color.BLACK, Skin.filled)

    private fun all() =
        listOf(
            Skin.page,
            Skin.card,
            Skin.cardEdge,
            Skin.bar,
            Skin.head,
            Skin.dialog,
            Skin.popup,
            Skin.panel,
            Skin.text,
            Skin.soft,
            Skin.line,
            Skin.accent,
            Skin.blue,
            Skin.button,
            Skin.filled,
            Skin.field,
            Skin.ring,
            Skin.moon,
            Skin.skyLow,
        )

    private fun check(what: String) {
        for (on in surfaces) assertTrue("accent $what", contrast(Skin.accent, on) >= 4.5)
        for (on in surfaces + Skin.field) assertTrue("text $what", contrast(Skin.text, on) >= 4.5)
        for (on in listOf(Skin.card, Skin.page, Skin.dialog)) assertTrue(
            "soft $what",
            contrast(Skin.soft, on) >= 4.5,
        )
        assertTrue("control $what", contrast(Skin.blue, Skin.card) >= 3.0)
        assertTrue("knob $what", contrast(Color.WHITE, Skin.blue) >= 1.8)
        assertNotEquals("filled $what", Skin.card, Skin.filled)
        assertTrue("ring $what", contrast(Skin.ring, 0xFF202020.toInt()) >= 4.5)
        assertTrue(
            "sky $what",
            contrast(Skin.onSky, Skin.skyLow) >= 4.5 && contrast(Skin.onSky, Skin.skyTop) >= 4.5,
        )
        // Every surface is solid enough to read on, and none of them is see-through by accident.
        assertTrue(
            what,
            listOf(Skin.page, Skin.card, Skin.dialog, Skin.head, Skin.field, Skin.filled).all {
                Color.alpha(it) == 255
            },
        )
    }

    @Test
    fun everyThemeCanBeRead() {
        for (l in looks) {
            set(l)
            check(name(l))
        }
    }

    @Test
    fun theColoursAreTheOnesOfTheTheme() {
        for (t in AppThemes.all) {
            set(t to false)
            val p = t.palette
            assertEquals(
                t.id,
                listOf(p.bg, p.card, p.card, p.text, p.soft, p.line, p.accent, p.accentBg).map {
                    it.toArgb()
                },
                listOf(
                    Skin.page,
                    Skin.card,
                    Skin.head,
                    Skin.text,
                    Skin.soft,
                    Skin.line,
                    Skin.accent,
                    Skin.filled,
                ),
            )
            assertEquals(t.id, !p.light, Skin.night)
        }
        set(AppThemes.plum to true)
        assertEquals(Color.BLACK, Skin.page)
        set(AppThemes.paper to true)
        assertEquals(AppThemes.paper.palette.bg.toArgb(), Skin.page)
    }

    @Test
    fun readableWithAnyColor() {
        // Very dark, middle, very light and greyish, all round the wheel; black, white and grey
        // too.
        val kinds = listOf(1f to .12f, .85f to .7f, .12f to 1f, .2f to .5f)
        val colors =
            (0 until 24).flatMap { h ->
                kinds.map { (s, v) -> Color.HSVToColor(floatArrayOf(h * 15f, s, v)) }
            } + listOf(Color.BLACK, Color.WHITE, Color.GRAY)
        for (l in looks) for (c in colors) {
            set(l, c)
            check("#%06X in %s".format(c and 0xFFFFFF, name(l)))
        }
    }

    @Test
    fun keepsTheHue() {
        for (l in looks) for (h in 0 until 360 step 15) for (v in listOf(.7f, 1f)) {
            set(l, Color.HSVToColor(floatArrayOf(h.toFloat(), .9f, v)))
            for (x in listOf(Skin.accent, Skin.blue)) {
                val off = Math.abs(hue(x)[0] - h).let { minOf(it, 360 - it) }
                assertTrue("$h $v ${name(l)}: ${hue(x)[0]}", off < 6f)
            }
        }
    }

    @Test
    fun noChoiceIsTheThemesOwn() {
        for (l in looks) {
            set(l)
            val first = all()
            set(l, Color.GREEN)
            assertNotEquals(name(l), first, all())
            set(l)
            assertEquals(name(l), first, all())
        }
    }

    @Test
    fun paperStaysBlackAndWhite() {
        set(looks[0], paper = true)
        val first = all()
        assertTrue(Skin.paper)
        assertEquals(Color.WHITE, Skin.page)
        assertEquals(Color.BLACK, Skin.text)
        check("paper")
        for (l in looks) {
            set(l, Color.RED, paper = true)
            assertEquals(name(l), first, all())
        }
    }
}
