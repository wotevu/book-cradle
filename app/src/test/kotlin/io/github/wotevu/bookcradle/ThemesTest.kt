package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import kotlinx.datetime.LocalTime
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThemesTest {
    @Before
    fun clean() {
        S.store.clear()
        S.autoTheme.set(true)
    }

    private fun at(h: Int, m: Int = 0) = Themes.tick(LocalTime(h, m))

    private fun cycle() {
        at(12)
        assertEquals(Themes.DAY, S.theme())
        Themes.apply("Deep blue")
        at(12, 1)
        assertEquals("Deep blue", S.theme())
        at(23)
        assertEquals(Themes.NIGHT, S.theme())
        Themes.apply("Old paper")
        at(23, 1)
        at(23, 59)
        at(0, 0)
        assertEquals("Old paper", S.theme())
    }

    @Test
    fun nightWeaveIsADarkLook() {
        assertEquals(15, Themes.list().size)
        assertEquals("near the top", 2, Themes.list().indexOfFirst { it.name == "Night weave" })
        Themes.apply("Night weave")
        assertEquals("night-weave", S.texture())
        assertEquals(0xFFCCCCCC.toInt(), S.fontColor())
        // The day/night button knows it for a dark one.
        Themes.swap()
        assertEquals(Themes.DAY, S.theme())
    }

    @Test
    fun actsOnceAtChange() {
        cycle()
        at(6)
        assertEquals(Themes.DAY, S.theme())
    }

    @Test
    fun edges() {
        at(5, 59)
        assertEquals(Themes.NIGHT, S.theme())
        at(6)
        assertEquals(Themes.DAY, S.theme())
        at(21, 59)
        assertEquals(Themes.DAY, S.theme())
        at(22)
        assertEquals(Themes.NIGHT, S.theme())
    }

    @Test
    fun nightStartsAfterMidnight() {
        S.dayTime.set("8:00")
        S.nightTime.set("1:30")
        at(0, 30)
        assertEquals("day", S.period())
        at(1, 30)
        assertEquals(Themes.NIGHT, S.theme())
        Themes.apply("Old paper")
        at(7, 59)
        assertEquals("Old paper", S.theme())
        at(8)
        assertEquals(Themes.DAY, S.theme())
    }

    @Test
    fun dayStartsAfterMidnight() {
        S.dayTime.set("1:00")
        S.nightTime.set("0:15")
        at(0, 30)
        assertEquals(Themes.NIGHT, S.theme())
        at(1)
        assertEquals(Themes.DAY, S.theme())
        at(0, 10)
        assertEquals("day", S.period())
    }

    @Test
    fun brightnessOnlyAtChange() {
        S.nightBrightOn.set(true)
        S.nightBright.set(3)
        assertEquals(3, at(23))
        assertNull(at(23, 5))
        assertNull(at(12))
    }

    @Test
    fun nightSwitchOff() {
        S.nightTimeOn.set(false)
        at(12)
        at(23)
        assertEquals(Themes.DAY, S.theme())
    }

    @Test
    fun followsSystem() {
        S.autoTheme.set(false)
        S.followSystem.set(true)
        Themes.tick(LocalTime(12, 0), true)
        assertEquals(Themes.NIGHT, S.theme())
        Themes.apply("Old paper")
        Themes.tick(LocalTime(12, 0), true)
        assertEquals("Old paper", S.theme())
        Themes.tick(LocalTime(12, 0), false)
        assertEquals(Themes.DAY, S.theme())
    }
}
