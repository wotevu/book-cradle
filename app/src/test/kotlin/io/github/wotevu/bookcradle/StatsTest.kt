package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.plusDays
import kotlinx.datetime.LocalDate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StatsTest {
    @Before
    fun clean() {
        RuntimeEnvironment.getApplication().getSharedPreferences("stats", 0).edit().clear().apply()
    }

    private val d = LocalDate(2026, 3, 9)

    @Test
    fun addsUpADay() {
        Stats.add(1, 60, 570, 10f, d)
        Stats.add(1, 60, 1140, 12.5f, d)
        Stats.add(2, 30, 0, 1f, d)
        Stats.add(1, 5, 50, 13f, d.plusDays(1))
        val l = Stats.days()
        assertEquals(listOf(d.plusDays(1), d, d), l.map { it.date })
        val one = l.single { it.book == 1L && it.date == d }
        assertEquals(120L, one.seconds)
        assertEquals(1710L, one.letters)
        assertEquals(12.5f, one.percent, 0.001f)
        assertEquals(150, one.words)
        assertEquals(0, l.first().words)
    }

    @Test
    fun countsPageTurns() {
        assertEquals(0, Stats.all().turns)
        assertEquals(0.0, Stats.all().secondsPerPage, 0.0)
        Stats.add(1, 600, 5700, 1f, d)
        repeat(20) { Stats.turned(d) }
        Stats.turned(d.plusDays(1))
        // A day without counted pages says nothing about the time per page.
        Stats.add(1, 6000, 5700, 2f, d.minusDays(1))
        assertEquals(mapOf(d to 20, d.plusDays(1) to 1), Stats.turns())
        assertEquals(21, Stats.all().turns)
        assertEquals(600.0 / 21, Stats.all().secondsPerPage, 0.001)
        assertEquals(126, Stats.all().pagesPerHour)
        assertEquals(2, Stats.days().size)
        val speed = Stats.perMinute()
        Stats.clear()
        assertTrue(Stats.days().isEmpty())
        assertEquals(0, Stats.all().turns)
        assertEquals(speed, Stats.perMinute(), 0f)
    }

    @Test
    fun sumsUpAYear() {
        Stats.add(1, 3600, 57000, 50f, LocalDate(d.year - 1, d.month, d.day))
        Stats.add(1, 1800, 28500, 100f, d)
        Stats.add(2, 3600, 57000, 100f, LocalDate(d.year - 1, d.month, d.day))
        Stats.add(3, 900, 0, 5f, d.plusDays(61))
        assertEquals(listOf(2025, 2026), Stats.years(today = d))
        val y = Stats.year(2026, { it != 3L })
        assertEquals(.5, y.months[2], 0.001)
        assertEquals(.25, y.months[4], 0.001)
        assertEquals(0.0, y.months[0], 0.0)
        assertEquals(2700L, y.total.seconds)
        assertEquals(listOf(1L, 3L), y.books.map { it.first })
        assertEquals(1, y.read)
        // Book 2 was last read the year before.
        assertEquals(1, Stats.year(2025, { it != 3L }).read)
    }

    @Test
    fun speedMovesSlowlyAndStaysSane() {
        assertEquals(1400f, Stats.perMinute(), 0f)
        Stats.add(1, 60, 2000, 0f, d)
        assertTrue(Stats.perMinute() > 1400f && Stats.perMinute() < 1450f)
        repeat(30) { Stats.add(1, 1800, 1_000_000, 0f, d) }
        assertEquals(6000f, Stats.perMinute(), 1f)
        repeat(30) { Stats.add(1, 1800, 1, 0f, d) }
        assertEquals(200f, Stats.perMinute(), 1f)
        val before = Stats.perMinute()
        Stats.add(1, 100, 0, 0f, d)
        assertEquals(before, Stats.perMinute(), 0f)
    }
}
