package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.time.minusHours
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Reading counted by night.
 *
 * A night belongs to the day it began and ends at [MORNING]: at 00:30 it is still the previous
 * evening, and reading then counts towards it.
 *
 * Older [Stats] data is per calendar day without times, so minutes read after midnight count for
 * the new day there.
 */
object Nights {
    /** Hour at which a new reading day begins. */
    const val MORNING = 4
    /** Hour from which it counts as evening. */
    const val EVENING = 17

    /** The reading day of a time. */
    fun date(at: LocalDateTime): LocalDate = at.minusHours(MORNING.toLong()).date
}
