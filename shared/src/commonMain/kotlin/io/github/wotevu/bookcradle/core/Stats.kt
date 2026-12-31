package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.time.atStartOfDay
import io.github.wotevu.bookcradle.time.minusSeconds
import io.github.wotevu.bookcradle.time.now
import io.github.wotevu.bookcradle.time.plusDays
import io.github.wotevu.bookcradle.time.secondsUntil
import io.github.wotevu.bookcradle.time.today
import io.github.wotevu.bookcradle.time.wholeSeconds
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import kotlinx.datetime.number

/**
 * Reading time, speed, progress and page turns. Stored only on this device.
 *
 * Reading is stored as [Sitting]s, which have times. Older data is only per calendar day; it is
 * kept and counts for the night of its date, since the share read after midnight is unknown. A
 * minute is in one of the two, never both.
 */
object Stats {
    class Day(
        val date: LocalDate,
        val book: Long,
        val seconds: Long,
        val letters: Long,
        val percent: Float,
    ) {
        val words
            get() = if (seconds < 20) 0 else (letters / 5.7 / (seconds / 60.0)).toInt()
    }

    /**
     * Reading without a long break, in local wall-clock time. It never crosses midnight or the end
     * of a night; a new one starts there. [heard]: seconds read aloud.
     */
    data class Sitting(
        val book: Long,
        val start: LocalDateTime,
        val end: LocalDateTime,
        val seconds: Long,
        val heard: Long,
        val letters: Long,
        val from: Float,
        val to: Float,
    ) {
        val date: LocalDate
            get() = start.date

        val night: LocalDate
            get() = Nights.date(start)
    }

    /** Breaks up to this many seconds stay within one sitting. */
    const val BREAK = 10 * 60L

    private val lock = SynchronizedObject()
    /** Per-day totals from before sittings existed. */
    private val read = HashMap<LocalDate, LinkedHashMap<Long, Day>>()
    private val sat = ArrayList<Sitting>()
    private val turned = HashMap<LocalDate, Int>()
    private var speed = 1400f
    /** Changes whenever the data changes. */
    @Volatile
    var version = 0
        private set

    private var byDate: List<Day>? = null
    private var byNight: List<Day>? = null
    /** Whether read aloud is active; set by the app. */
    var aloud: () -> Boolean = { false }

    private fun changed() {
        version++
        byDate = null
        byNight = null
    }

    suspend fun open() {
        val days = Db.ask { it.tables().readings() }.orEmpty()
        val turns = Db.ask { it.tables().turns() }.orEmpty()
        val known = Db.ask { it.tables().speed() }
        val sittings = Db.ask { it.journal().sittings() }.orEmpty()
        synchronized(lock) {
            read.clear()
            sat.clear()
            turned.clear()
            speed = known ?: 1400f
            for (r in days) put(
                Day(LocalDate.parse(r.date), r.book, r.seconds, r.letters, r.percent)
            )
            for (t in turns) turned[LocalDate.parse(t.date)] = t.turns
            sittings.mapTo(sat) {
                Sitting(
                    it.book,
                    LocalDateTime.parse(it.started),
                    LocalDateTime.parse(it.ended),
                    it.seconds,
                    it.heard,
                    it.letters,
                    it.fromPercent,
                    it.toPercent,
                )
            }
            changed()
        }
    }

    private fun put(d: Day) {
        read.getOrPut(d.date) { LinkedHashMap() }[d.book] = d
    }

    /** The next midnight or night end after [t]. */
    private fun border(t: LocalDateTime): LocalDateTime =
        t.date.atTime(Nights.MORNING, 0).let {
            if (t < it) it else t.date.plusDays(1).atStartOfDay()
        }

    /** [seconds] of reading that ended [at]. */
    fun add(
        book: Long,
        seconds: Long,
        letters: Long,
        percent: Float,
        at: LocalDateTime = now(),
        heard: Boolean = aloud(),
    ) =
        synchronized(lock) {
            val end = at.wholeSeconds()
            var from = end.minusSeconds(seconds)
            var left = seconds
            var rest = letters
            val rows = LinkedHashMap<LocalDateTime, Sitting>()
            do {
                val to = minOf(end, border(from))
                val part = from.secondsUntil(to)
                val some = if (part == left) rest else letters * part / seconds
                sit(book, from, to, part, some, percent, heard).let { rows[it.start] = it }
                left -= part
                rest -= some
                from = to
            } while (left > 0)
            val moved = learn(seconds, letters)
            changed()
            val kept =
                rows.values.map {
                    SittingRow(
                        "${it.start}",
                        book,
                        "${it.end}",
                        it.seconds,
                        it.heard,
                        it.letters,
                        it.from,
                        it.to,
                    )
                }
            val learned = if (moved) SpeedRow(0, speed) else null
            Db.change { d ->
                d.journal().putSittings(kept)
                learned?.let { d.tables().putSpeed(it) }
            }
        }

    private fun sit(
        book: Long,
        from: LocalDateTime,
        to: LocalDateTime,
        seconds: Long,
        letters: Long,
        percent: Float,
        heard: Boolean,
    ): Sitting {
        val ear = if (heard) seconds else 0
        val i = sat.indexOfLast { it.book == book }
        val s = sat.getOrNull(i)
        if (
            s != null &&
                s.date == from.date &&
                s.night == Nights.date(from) &&
                from >= s.start &&
                s.end.secondsUntil(from) <= BREAK
        )
            return s.copy(
                    end = maxOf(s.end, to),
                    seconds = s.seconds + seconds,
                    heard = s.heard + ear,
                    letters = s.letters + letters,
                    to = percent,
                )
                .also { sat[i] = it }
        return Sitting(book, from, to, seconds, ear, letters, percent, percent).also { sat += it }
    }

    /** [add] when only the calendar day is known. */
    fun add(book: Long, seconds: Long, letters: Long, percent: Float, date: LocalDate) =
        synchronized(lock) {
            val was = read[date]?.get(book)
            val day =
                Day(
                    date,
                    book,
                    (was?.seconds ?: 0) + seconds,
                    (was?.letters ?: 0) + letters,
                    percent,
                )
            put(day)
            val moved = learn(seconds, letters)
            changed()
            val row = ReadingRow("$date", book, day.seconds, day.letters, percent)
            val learned = if (moved) SpeedRow(0, speed) else null
            Db.write { t ->
                t.putReadings(listOf(row))
                learned?.let { t.putSpeed(it) }
            }
        }

    /** A moving average of characters per minute. */
    private fun learn(seconds: Long, letters: Long): Boolean {
        if (seconds <= 0 || letters <= 0) return false
        val now = (letters * 60.0 / seconds).coerceIn(200.0, 6000.0)
        val weight = (seconds / 1800.0).coerceAtMost(.5)
        speed = (speed * (1 - weight) + now * weight).toFloat()
        return true
    }

    fun perMinute(): Float =
        synchronized(lock) {
            speed
        }

    /** Reading by calendar day and book. */
    fun days(): List<Day> =
        synchronized(lock) {
            byDate ?: sums { it.date }.also { byDate = it }
        }

    /** Reading by night: before the morning counts for the previous evening. */
    fun nights(): List<Day> =
        synchronized(lock) {
            byNight ?: sums { it.night }.also { byNight = it }
        }

    private fun sums(day: (Sitting) -> LocalDate): List<Day> {
        val out = HashMap<Pair<LocalDate, Long>, Day>()
        for (d in read.values) for (x in d.values) out[x.date to x.book] = x
        for (s in sat) (day(s) to s.book).let { k ->
            val was = out[k]
            out[k] =
                Day(
                    k.first,
                    s.book,
                    (was?.seconds ?: 0) + s.seconds,
                    (was?.letters ?: 0) + s.letters,
                    s.to,
                )
        }
        return out.values.sortedByDescending { it.date }
    }

    fun sittings(): List<Sitting> =
        synchronized(lock) {
            ArrayList(sat)
        }

    /** Counts a page turn, by night. */
    fun turned(date: LocalDate = Nights.date(now())) =
        synchronized(lock) {
            val n = (turned[date] ?: 0) + 1
            turned[date] = n
            changed()
            Db.write { it.putTurns(listOf(TurnRow("$date", n))) }
        }

    fun turns(): Map<LocalDate, Int> =
        synchronized(lock) {
            HashMap(turned)
        }

    /** Keeps the reading speed: "time left" is computed from it and it is not a shown statistic. */
    fun clear() =
        synchronized(lock) {
            read.clear()
            sat.clear()
            turned.clear()
            changed()
            Db.change { d ->
                d.tables().noReadings()
                d.tables().noTurns()
                d.journal().noSittings()
            }
        }

    class Total(val seconds: Long, val letters: Long) {
        val hours
            get() = seconds / 3600.0

        val wpm
            get() = if (seconds < 20) 0 else (letters / 5.7 / (seconds / 60.0)).toInt()
    }

    private fun total(l: List<Day>) = Total(l.sumOf { it.seconds }, l.sumOf { it.letters })

    class All(val total: Total, val turns: Int, val secondsPerPage: Double, val pagesPerHour: Int)

    fun all(): All {
        val days = days()
        val turns = turns()
        val n = turns.values.sum()
        // Only days with counted pages tell anything about time per page.
        val s = nights().filter { it.date in turns }.sumOf { it.seconds }
        return All(
            total(days),
            n,
            if (n == 0) 0.0 else s.toDouble() / n,
            if (s == 0L) 0 else (n * 3600.0 / s).roundToInt(),
        )
    }

    /** Years with reading, plus the current one. */
    fun years(days: List<Day> = days(), today: LocalDate = today()): List<Int> =
        (days.map { it.date.year } + today.year).distinct().sorted()

    /**
     * [months]: hours from January. [books]: most read first. [read]: finished books last read in
     * this year.
     */
    class Year(
        val months: List<Double>,
        val total: Total,
        val books: List<Pair<Long, Total>>,
        val read: Int,
    )

    fun year(y: Int, finished: (Long) -> Boolean, days: List<Day> = days()): Year {
        val l = days.filter { it.date.year == y }
        val last = days.groupBy { it.book }.mapValues { (_, d) -> d.maxOf { it.date } }
        return Year(
            (1..12).map { m -> total(l.filter { it.date.month.number == m }).hours },
            total(l),
            l.groupBy { it.book }
                .map { (b, d) -> b to total(d) }
                .sortedByDescending { it.second.seconds },
            last.count { (b, d) -> d.year == y && finished(b) },
        )
    }

    fun duration(minutes: Long): String =
        if (minutes < 60) "$minutes mins" else "${minutes / 60} hrs ${minutes % 60} mins"
}
