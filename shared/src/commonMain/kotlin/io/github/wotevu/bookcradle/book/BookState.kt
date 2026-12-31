package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.time.atStartOfDay
import io.github.wotevu.bookcradle.time.localTime
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.plusDays
import io.github.wotevu.bookcradle.time.plusSeconds
import io.github.wotevu.bookcradle.time.secondsUntil
import io.github.wotevu.bookcradle.time.until
import kotlin.math.floor
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/** Reading statuses on the server, in display order. */
val STATUSES =
    listOf(
        "UNSET",
        "UNREAD",
        "READING",
        "RE_READING",
        "READ",
        "PARTIALLY_READ",
        "PAUSED",
        "WONT_READ",
        "ABANDONED",
    )

/** A highlight, note or bookmark as listed. [color] is null for a bookmark. */
@Immutable
data class MarkLine(
    val id: Long,
    val cfi: String,
    val text: String,
    val note: String,
    val color: Int?,
    val chapter: String,
    val time: String,
)

/**
 * Local state of the book's main file. [part]: fraction downloaded, null if no download is running.
 */
@Immutable
data class Copy(val state: State, val part: Int? = null) {
    enum class State {
        NONE,
        WAITING,
        CACHED,
        KEPT,
    }
}

/**
 * A reading session. [start] is null when only the date is known, as with time counted only on this
 * device.
 */
@Immutable
data class ReadLine(
    val date: LocalDate,
    val start: LocalDateTime?,
    val seconds: Long,
    val from: Float?,
    val to: Float?,
    val listened: Boolean = false,
    val waiting: Boolean = false,
)

/**
 * Reading statistics for one book, from two overlapping sources: the server's sessions (reported by
 * this and other devices) and the device's own daily count ([Stats]). The larger of the two is used
 * for each day, so nothing is counted twice and reading the server never heard of is not lost.
 * Character counts, and so reading speed, exist only on the device.
 */
@Immutable
data class Reading(
    val seconds: Long,
    /** Null when there is no server to ask. */
    val sessions: Int?,
    val words: Int,
    /** Seconds per day, today last. */
    val days: List<Long>,
    /** Newest first. */
    val lines: List<ReadLine>,
    val started: LocalDate?,
    val finishBy: LocalDate?,
    val finished: LocalDate?,
) {
    companion object {
        const val DAYS = 14

        /**
         * A session that crosses midnight counts towards both days, as in the device's own count.
         */
        private fun perDay(l: List<ReadLine>): Map<LocalDate, Long> {
            val out = HashMap<LocalDate, Long>()
            for (s in l) {
                var at = s.start ?: s.date.atStartOfDay()
                var left = s.seconds
                while (left > 0) {
                    val part =
                        minOf(
                            left,
                            at.secondsUntil(at.date.plusDays(1).atStartOfDay()).coerceAtLeast(1),
                        )
                    out[at.date] = (out[at.date] ?: 0) + part
                    left -= part
                    at = at.plusSeconds(part)
                }
            }
            return out
        }

        /**
         * [sessions]: null if the server was not asked or did not answer. [minutesLeft]: from the
         * open book, if known on this device.
         */
        fun of(
            id: Long,
            sessions: List<ReadingSession>?,
            waiting: List<ReportRow>,
            percent: Float,
            finishedOn: Long?,
            done: Boolean,
            minutesLeft: Int?,
            now: LocalDateTime,
            zone: TimeZone = TimeZone.currentSystemDefault(),
        ): Reading {
            fun time(ms: Long) = localTime(ms, zone)
            val own = Stats.days().filter { it.book == id && it.seconds > 0 }
            val told =
                sessions.orEmpty().mapNotNull { s ->
                    val start = s.start ?: return@mapNotNull null
                    val at = time(start)
                    ReadLine(
                        at.date,
                        at,
                        s.seconds ?: s.end?.let { (it - start) / 1000 } ?: 0,
                        s.startProgress?.toFloat(),
                        s.endProgress?.toFloat(),
                        s.bookType == "AUDIOBOOK",
                    )
                } +
                    waiting
                        .filter { it.book == id }
                        .map { r ->
                            val at = time(r.started)
                            ReadLine(
                                at.date,
                                at,
                                (r.ended - r.started) / 1000,
                                r.startPercent,
                                r.endPercent,
                                waiting = true,
                            )
                        }
            val a = perDay(told)
            val b = own.associate { it.date to it.seconds }
            val days =
                (a.keys + b.keys)
                    .associateWith { maxOf(a[it] ?: 0, b[it] ?: 0) }
                    .filterValues { it > 0 }
            // Days without a server session are listed separately.
            val lines =
                (told +
                        own.filter { it.date !in a }
                            .map { ReadLine(it.date, null, it.seconds, null, it.percent) })
                    .sortedWith(
                        compareByDescending<ReadLine> { it.date }
                            .thenByDescending { it.start ?: it.date.atStartOfDay() }
                    )
            val total = days.values.sum()
            val today = now.date
            val first = days.keys.minOrNull()
            val counted = own.sumOf { it.seconds }
            val words =
                if (counted < 60) 0 else (own.sumOf { it.letters } / 5.7 / (counted / 60.0)).toInt()
            val last = List(DAYS) { days[today.minusDays(DAYS - 1L - it)] ?: 0L }
            // Without the open book's estimate, the remaining time is extrapolated from the time
            // read so far.
            val left =
                minutesLeft?.let { it * 60L }
                    ?: if (percent >= 5f && total >= 600)
                        (total / percent * (100 - percent)).toLong()
                    else null
            val span =
                first?.let {
                    (it.until(today) + 1).coerceIn(
                        1,
                        DAYS.toLong(),
                    )
                } ?: 1
            val pace = last.sum() / span
            // No finish date more than a year away.
            val by =
                left
                    ?.takeIf { !done && percent > 0 && pace > 0 }
                    ?.let { (it + pace - 1) / pace }
                    ?.takeIf { it <= 365 }
                    ?.let { today.plusDays(it) }
            return Reading(
                total,
                if (sessions == null) null else told.size,
                words,
                last,
                lines,
                first,
                by,
                if (done) finishedOn?.let { time(it).date } else null,
            )
        }
    }
}

/** State of the book screen. [item] is null while nothing is known about the book. */
@Immutable
data class BookPageState(
    val item: BookItem?,
    /** A server book, not a local file. */
    val ofServer: Boolean,
    val signedIn: Boolean,
    /** A request for the book is in progress. */
    val asking: Boolean,
    /** Why the server's data for this book is missing, if it is. */
    val trouble: Part.Failed?,
    /** A change has been sent and not yet answered. */
    val saving: Boolean,
    /** The user's server permissions; all false until the server has reported them. */
    val may: Permissions,
    val rating: Int,
    val status: String,
    val copy: Copy,
    val files: List<BookFile>,
    /** State of the local copy. */
    val own: OwnFile?,
    val series: SeriesPageState?,
    val reading: Reading,
    val sessions: Part<Unit>,
    val marks: Part<List<MarkLine>>,
    val notes: Part<List<BookNote>>,
    val reviews: Part<List<Review>>,
    /** Inner null: suggestions are turned off on the server. */
    val similar: Part<List<BookItem>?>,
)

@Immutable data class OwnFile(val path: String, val bytes: Long, val changed: Long)

/** Bottom sheets of the book screen. */
sealed interface BookSheet {
    data object Menu : BookSheet

    data object Status : BookSheet

    data object Finished : BookSheet

    /** Before the server fills in details by itself. */
    data object Fetch : BookSheet

    /** [note]: the note to edit, or null for a new one. */
    data class Note(val note: BookNote?) : BookSheet

    data class DropNote(val note: BookNote) : BookSheet
}

/** One position in a series: a book, or a number the library does not have. */
@Immutable
data class SeriesPlace(
    val number: String?,
    val item: BookItem?,
    val seconds: Long = 0,
    val finished: LocalDate? = null,
    val rating: Int = 0,
    val pages: Int = 0,
)

/**
 * [books]: total number of books in the series as far as known. [current] is the book being read,
 * [next] the one to start after it.
 */
@Immutable
data class SeriesPageState(
    val name: String,
    val author: String,
    val places: List<SeriesPlace>,
    val books: Int,
    val current: Long?,
    val next: Long?,
    val seconds: Long,
) {
    val items
        get() = places.mapNotNull { it.item }

    val finished
        get() = items.count { it.finished }

    companion object {
        /** More missing books than this means bad data, not a long series. */
        private const val MOST = 200

        fun number(n: Double) = if (n == floor(n)) n.toLong().toString() else n.toString()

        /** The server's list, local files, and downloaded books while signed out. */
        private fun known() = Library.books + Files.flow.value.map { it.toBook() } + Books.stored()

        /**
         * Null if no book of the series is known. [plus]: a book that belongs to it but is in no
         * list.
         */
        fun of(
            name: String,
            plus: Book? = null,
            zone: TimeZone = TimeZone.currentSystemDefault(),
        ): SeriesPageState? {
            if (name.isEmpty()) return null
            val l =
                (known().filter { it.series == name } + listOfNotNull(plus))
                    .distinctBy { it.id }
                    .sortedWith(
                        compareBy<Book> { it.seriesNumber ?: Double.MAX_VALUE }
                            .thenBy { it.sortTitle }
                            .thenBy { it.id }
                    )
            if (l.isEmpty()) return null
            val here = Copies.flow.value.filter { it.complete }.mapTo(HashSet()) { it.book }
            val pins = S.strings(S.pinned).toSet()
            val time =
                Stats.days().groupBy { it.book }.mapValues { (_, d) -> d.sumOf { it.seconds } }
            val have = l.map { b ->
                SeriesPlace(
                    b.seriesNumber?.let(::number),
                    BookItem.of(b, here, pins),
                    time[b.id] ?: 0,
                    finishedOn(b)?.let { localTime(it, zone).date },
                    (b.rating + 1) / 2,
                    b.details.optInt("pageCount"),
                )
            }
            val total = l.maxOf { it.details.optInt("seriesTotal") }
            val numbers = l.mapNotNull { it.seriesNumber }
            // Missing numbers can only be worked out if every book has a number, and only while
            // there is a server list.
            val gone =
                if (!Keep.known || total !in 1..MOST || numbers.size < l.size) emptyList()
                else
                    (1..total).filter { it.toDouble() !in numbers }.map { SeriesPlace("$it", null) }
            val places = (have + gone).sortedBy { it.number?.toDouble() ?: Double.MAX_VALUE }
            val current = l.filter { it.reading }.maxByOrNull { it.lastRead }
            val from = l.indexOfLast { it.finished || it === current } + 1
            val next = (l.drop(from) + l.take(from)).firstOrNull { !it.finished && !it.reading }
            return SeriesPageState(
                name,
                l.first().authors.firstOrNull() ?: "",
                places,
                maxOf(places.size, if (total <= MOST) total else 0),
                current?.id,
                next?.id,
                l.sumOf { time[it.id] ?: 0 },
            )
        }
    }
}

/** The server's finish time of a book. */
fun finishedOn(b: Book): Long? =
    if (!b.finished) null
    else
        b.json.text("dateFinished").let {
            try {
                Instant.parse(it).toEpochMilliseconds()
            } catch (_: IllegalArgumentException) {
                null
            }
        }
