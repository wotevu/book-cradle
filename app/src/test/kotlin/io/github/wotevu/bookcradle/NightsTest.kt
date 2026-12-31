package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.Nights
import io.github.wotevu.bookcradle.core.Stats
import io.github.wotevu.bookcradle.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reading is counted by night, which ends at four, in sittings. */
@RunWith(RobolectricTestRunner::class)
class NightsTest {
    private val book = 5L

    @Before fun clean() = Stats.clear()

    private fun day(d: Int) = LocalDate(2026, 12, d)

    private fun at(d: Int, h: Int, m: Int = 0): LocalDateTime = day(d).atTime(h, m)

    /** Read on this phone from [start] on, a page every two minutes. */
    private fun read(start: LocalDateTime, minutes: Int, b: Long = book) {
        for (i in 1..minutes / 2) Stats.add(b, 120, 1140, 10f + i, start.plusMinutes(2L * i), false)
    }

    @Test
    fun theNightEndsAtFour() {
        assertEquals(day(7), Nights.date(at(8, 3, 59)))
        assertEquals(day(8), Nights.date(at(8, 4, 0)))
    }

    @Test
    fun aNightGoesOnUntilFour() {
        read(at(8, 23, 30), 60)
        assertEquals(listOf(60L), Stats.nights().map { it.seconds / 60 })
        assertEquals(setOf(day(8)), Stats.sittings().map { it.night }.toSet())
        assertEquals(
            "the calendar still has two days",
            listOf(30L, 30L),
            Stats.days().map { it.seconds / 60 },
        )
    }

    @Test
    fun atFourTheNextDayBegins() {
        read(at(9, 3, 40), 40)
        assertEquals(listOf(day(8), day(9)), Stats.sittings().map { it.night })
        assertEquals(listOf(20L, 20L), Stats.sittings().map { it.seconds / 60 })
    }

    @Test
    fun aPageThatCrossesMidnightIsCutThere() {
        Stats.add(book, 300, 3000, 5f, at(9, 0, 1))
        val l = Stats.sittings()
        assertEquals(listOf(240L, 60L), l.map { it.seconds })
        assertEquals(3000L, l.sumOf { it.letters })
        assertEquals(listOf(day(8), day(9)), l.map { it.date })
        assertEquals(1, l.map { it.night }.distinct().size)
    }

    @Test
    fun aBreakEndsASitting() {
        read(at(8, 20), 20)
        read(at(8, 20, 28), 10)
        read(at(8, 22), 10)
        read(at(8, 22, 5), 4, b = 6)
        assertEquals(
            listOf(1800L, 600L),
            Stats.sittings().filter { it.book == book }.map { it.seconds },
        )
        assertEquals(1, Stats.sittings().count { it.book == 6L })
    }

    @Test
    fun oldSumsAndNewSittingsOfOneDayAddUp() {
        Stats.add(book, 600, 3000, 40f, day(8))
        read(at(8, 21), 20)
        assertEquals(30L, Stats.days().single().seconds / 60)
        assertEquals(30L, Stats.nights().single().seconds / 60)
    }
}
