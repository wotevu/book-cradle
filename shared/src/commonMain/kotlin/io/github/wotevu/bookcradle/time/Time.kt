package io.github.wotevu.bookcradle.time

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

// Dates and times in the words the rest of the app uses.

/** Now, on the clock of this device. */
fun now(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

fun today(): LocalDate = now().date

/** Milliseconds since 1970. */
fun millis(): Long = Clock.System.now().toEpochMilliseconds()

fun localTime(ms: Long, zone: TimeZone = TimeZone.currentSystemDefault()): LocalDateTime =
    Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)

/** "2026-12-30T10:00:00Z" for milliseconds since 1970, as the server writes times. */
fun utc(ms: Long): String = Instant.fromEpochMilliseconds(ms).toString()

/** The reverse of [utc]; null if it is no such time. */
fun parseUtc(s: String): Long? = Instant.parseOrNull(s)?.toEpochMilliseconds()

fun LocalDateTime.millis(zone: TimeZone = TimeZone.currentSystemDefault()): Long =
    toInstant(zone).toEpochMilliseconds()

fun LocalDate.plusDays(n: Long): LocalDate = plus(n, DateTimeUnit.DAY)

fun LocalDate.minusDays(n: Long): LocalDate = minus(n, DateTimeUnit.DAY)

fun LocalDate.atStartOfDay(): LocalDateTime = atTime(0, 0)

fun LocalDate.until(other: LocalDate): Long = daysUntil(other).toLong()

/** Without the part of a second. */
fun LocalDateTime.wholeSeconds(): LocalDateTime =
    LocalDateTime(date, LocalTime(hour, minute, second))

// A time without a zone moves by the clock face: summer time does not matter here.
fun LocalDateTime.plusSeconds(n: Long): LocalDateTime =
    (toInstant(UtcOffset.ZERO) + n.seconds).toLocalDateTime(TimeZone.UTC)

fun LocalDateTime.plusMinutes(n: Long): LocalDateTime = plusSeconds(n * 60)

fun LocalDateTime.minusSeconds(n: Long): LocalDateTime = plusSeconds(-n)

fun LocalDateTime.minusHours(n: Long): LocalDateTime = plusSeconds(-n * 3600)

/** Seconds from this time to a later one. */
fun LocalDateTime.secondsUntil(other: LocalDateTime): Long =
    (other.toInstant(UtcOffset.ZERO) - toInstant(UtcOffset.ZERO)).inWholeSeconds

private val MONTHS =
    listOf(
        "January",
        "February",
        "March",
        "April",
        "May",
        "June",
        "July",
        "August",
        "September",
        "October",
        "November",
        "December",
    )

/** "December", or "Dec" if [short]. The app speaks English only so far. */
fun monthName(month: Int, short: Boolean = false): String =
    MONTHS[month - 1].let { if (short) it.take(3) else it }

/** "Monday", or "Mon" if [short]. */
fun dayName(day: DayOfWeek, short: Boolean = false): String =
    day.name.lowercase().replaceFirstChar { it.uppercase() }.let { if (short) it.take(3) else it }

/** 21 December 2026: "21 Dec" ([short]) or "21 December", with the year if [year]. */
fun LocalDate.words(year: Boolean = false, short: Boolean = true): String =
    "$day ${monthName(month.number, short)}" + if (year) " ${this.year}" else ""

/** "09:05" */
fun LocalTime.clock(): String = two(hour) + ":" + two(minute)

fun LocalDateTime.clock(): String = time.clock()

/** A number with at least two digits. */
fun two(n: Int): String = n.toString().padStart(2, '0')

private val began = TimeSource.Monotonic.markNow()

/** Milliseconds since some moment, for measuring how long something takes. Tests replace it. */
var elapsed: () -> Long = { began.elapsedNow().inWholeMilliseconds }
