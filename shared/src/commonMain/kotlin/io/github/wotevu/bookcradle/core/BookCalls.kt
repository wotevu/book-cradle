package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.two
import io.github.wotevu.bookcradle.time.utc
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import okio.BufferedSink

// More Grimmory server calls, checked against version 3.6.0. Like all [Api] calls, they block.
// Fields the server omits are null (or empty). Times with a zone become milliseconds; days and
// times without one stay as written.

private fun JSONObject.string(name: String): String? = if (isNull(name)) null else optString(name)

private fun JSONObject.long(name: String): Long? = number(name)?.toLong()

private fun JSONObject.int(name: String): Int? = number(name)?.toInt()

private fun JSONObject.flag(name: String): Boolean? =
    if (isNull(name)) null else opt(name) as? Boolean

private fun JSONObject.moment(name: String): Long? =
    string(name)?.let {
        try {
            Instant.parse(it).toEpochMilliseconds()
        } catch (_: Exception) {
            null
        }
    }

private fun <T> JSONArray?.each(make: (JSONObject) -> T): List<T> =
    if (this == null) emptyList()
    else (0 until length()).mapNotNull { optJSONObject(it)?.let(make) }

private fun <T> JSONObject.each(name: String, make: (JSONObject) -> T): List<T> =
    optJSONArray(name).each(make)

private suspend fun Api.one(path: String) = JSONObject(get(path))

/** An empty response body means an empty list. */
private fun list(answer: String) = if (answer.isBlank()) JSONArray() else JSONArray(answer)

private suspend fun <T> Api.many(path: String, make: (JSONObject) -> T): List<T> =
    list(get(path)).each(make)

// Similar books

/** Books the server considers similar, closest first. */
suspend fun Api.similar(id: Long, limit: Int = 24): List<Book> =
    list(get("/api/v1/books/$id/recommendations?limit=$limit"))
        .each { o -> if (o.long("id") == null) null else Book(o) }
        .filterNotNull()

/** Whether similar-book recommendations are enabled on the server. */
suspend fun Api.similarOn(): Boolean =
    one("/api/v1/settings").flag("similarBookRecommendation") ?: false

// Book notes (not highlights)

data class BookNote(
    val id: Long?,
    val bookId: Long?,
    val title: String?,
    val content: String,
    val createdAt: String?,
    val updatedAt: String?,
)

private fun note(o: JSONObject) =
    BookNote(
        o.long("id"),
        o.long("bookId"),
        o.string("title"),
        o.text("content"),
        o.string("createdAt"),
        o.string("updatedAt"),
    )

suspend fun Api.bookNotes(bookId: Long): List<BookNote> =
    many("/api/v1/book-notes/book/$bookId", ::note)

/**
 * Creates a note, or updates [noteId] if given. The server rejects an empty [content]; a missing
 * [title] clears the old one.
 */
suspend fun Api.saveBookNote(
    bookId: Long,
    content: String,
    title: String? = null,
    noteId: Long? = null,
): BookNote {
    val o =
        JSONObject()
            .put("bookId", bookId)
            .put("content", content)
            .putOpt("title", title)
            .putOpt("id", noteId)
    return note(JSONObject(send("POST", "/api/v1/book-notes", o)))
}

suspend fun Api.dropBookNote(noteId: Long) {
    send("DELETE", "/api/v1/book-notes/$noteId", null)
}

// Reading sessions

data class ReadingSession(
    val id: Long?,
    val bookId: Long?,
    val bookTitle: String?,
    val bookType: String?,
    val start: Long?,
    val end: Long?,
    val seconds: Long?,
    val startProgress: Double?,
    val endProgress: Double?,
    val progressDelta: Double?,
    val startLocation: String?,
    val endLocation: String?,
    val createdAt: String?,
)

data class SessionPage(
    val sessions: List<ReadingSession>,
    val page: Int,
    val size: Int,
    val totalSessions: Long,
    val totalPages: Int,
)

private fun session(o: JSONObject) =
    ReadingSession(
        o.long("id"),
        o.long("bookId"),
        o.string("bookTitle"),
        o.string("bookType"),
        o.moment("startTime"),
        o.moment("endTime"),
        o.long("durationSeconds"),
        o.number("startProgress"),
        o.number("endProgress"),
        o.number("progressDelta"),
        o.string("startLocation"),
        o.string("endLocation"),
        o.string("createdAt"),
    )

/** One page of a book's sessions, newest first; [size] is at most 100. */
suspend fun Api.sessions(bookId: Long, page: Int = 0, size: Int = 100): SessionPage {
    val o = one("/api/v1/reading-sessions/book/$bookId?page=$page&size=$size")
    val found = o.each("content", ::session)
    val about = o.optJSONObject("page") ?: o
    return SessionPage(
        found,
        about.int("number") ?: page,
        about.int("size") ?: size,
        about.long("totalElements") ?: found.size.toLong(),
        about.int("totalPages") ?: if (found.isEmpty()) 0 else 1,
    )
}

suspend fun Api.allSessions(bookId: Long): List<ReadingSession> {
    val all = ArrayList<ReadingSession>()
    var page = 0
    do {
        val p = sessions(bookId, page++)
        all += p.sessions
    } while (p.sessions.isNotEmpty() && page < p.totalPages)
    return all
}

// Reading statistics across all books. Requires the statistics permission (see
// [Permissions.mayUserStats]).
// These calls take the device's time zone. "period" is "all", "2026", "2026-03" or "2026-W09".

data class Value(val value: String?, val books: Long)

data class Spread(val rows: List<Value>, val other: Long?, val average: Double?)

data class LengthCell(val band: String?, val rating: Int?, val books: Long)

data class ComparisonCell(val outside: Int?, val rating: Int?, val books: Long, val gapSum: Double)

data class DecadeCell(val decade: Int?, val rating: Int?, val books: Long)

data class YearFlow(val year: Int?, val group: String?, val books: Long)

data class RatingFlow(val group: String?, val level: String?, val books: Long)

data class BookFlow(val byYear: List<YearFlow>, val byRating: List<RatingFlow>)

data class ActivityMonth(
    val month: String?,
    val added: Long,
    val finished: Long,
    val finishedPages: Long,
    val backlogChange: Long,
)

data class SeriesBar(
    val series: String?,
    val books: Long,
    val read: Long,
    val reading: Long,
    val partiallyRead: Long,
    val paused: Long,
    val abandoned: Long,
    val wontRead: Long,
    val unread: Long,
    val rating: Double?,
)

data class SeriesSummary(
    val top: List<SeriesBar>,
    val total: Long,
    val averageCompletion: Double?,
    val measured: Long,
    val completed: Long,
    val inProgress: Long,
    val notStarted: Long,
)

data class SeriesRow(
    val series: String?,
    val state: String?,
    val books: Long,
    val read: Long,
    val reading: Long,
    val intended: Long?,
    val completion: Double?,
    val rating: Double?,
    val nextUnread: String?,
)

data class SeriesPage(val rows: List<SeriesRow>, val matching: Long)

data class ProfileRow(val profile: String?, val trait: String?, val score: Int?)

/** [weekday]: 1 is Monday. */
data class Slot(val weekday: Int?, val hour: Int?, val seconds: Long)

/** [days]: how many times each weekday occurs in the period, Monday first. */
data class Slots(val rows: List<Slot>, val days: List<Long>)

data class DayCount(val day: String?, val sessions: Long)

data class Streaks(val current: Int, val longest: Int, val readingDays: Int)

data class Days(val rows: List<DayCount>, val streaks: Streaks)

data class GenreTime(val genre: String?, val seconds: Long)

data class WeekSession(
    val bookId: Long?,
    val title: String?,
    val format: String?,
    val start: Long?,
    val end: Long?,
)

data class Week(val rows: List<WeekSession>, val truncated: Boolean)

data class FinishedBook(val title: String?, val days: Long?)

data class FinishCount(val band: String?, val books: Long, val titles: List<FinishedBook>)

data class FinishTimes(
    val rows: List<FinishCount>,
    val median: Double?,
    val quickest: FinishedBook?,
    val longest: FinishedBook?,
)

private suspend fun Api.stats(path: String, zone: String, extra: String = "") =
    one("/api/v1/stats/reading/$path?tz=${Api.encode(zone)}$extra")

private fun here(): String = TimeZone.currentSystemDefault().id

private fun JSONObject.count(name: String) = long(name) ?: 0L

/**
 * [dimension]: format, language, metadata_score, page_band, publication_year, status, rating or
 * stopped.
 */
suspend fun Api.statsSpread(dimension: String, zone: String = here()): Spread =
    stats("distribution/$dimension", zone).let { o ->
        Spread(
            o.each("rows") { Value(it.string("value"), it.count("books")) },
            o.long("other"),
            o.number("average"),
        )
    }

suspend fun Api.statsLength(zone: String = here()): List<LengthCell> =
    stats("length", zone).each("rows") {
        LengthCell(it.string("band"), it.int("rating"), it.count("books"))
    }

suspend fun Api.statsComparison(zone: String = here()): List<ComparisonCell> =
    stats("comparison", zone).each("rows") {
        ComparisonCell(
            it.int("outside"),
            it.int("rating"),
            it.count("books"),
            it.number("gapSum") ?: 0.0,
        )
    }

suspend fun Api.statsDecades(zone: String = here()): List<DecadeCell> =
    stats("decade", zone).each("rows") {
        DecadeCell(it.int("decade"), it.int("rating"), it.count("books"))
    }

suspend fun Api.statsFlow(zone: String = here()): BookFlow =
    stats("flow", zone).let { o ->
        BookFlow(
            o.each("byYear") { YearFlow(it.int("year"), it.string("group"), it.count("books")) },
            o.each("byRating") {
                RatingFlow(it.string("group"), it.string("level"), it.count("books"))
            },
        )
    }

/** Books added and finished per month. */
suspend fun Api.statsActivity(zone: String = here()): List<ActivityMonth> =
    stats("activity", zone).each("rows") {
        ActivityMonth(
            it.string("month"),
            it.count("added"),
            it.count("finished"),
            it.count("finishedPages"),
            it.count("backlogChange"),
        )
    }

suspend fun Api.statsSeriesSummary(zone: String = here()): SeriesSummary =
    stats("series/summary", zone).let { o ->
        val top =
            o.each("top") {
                SeriesBar(
                    it.string("series"),
                    it.count("books"),
                    it.count("read"),
                    it.count("reading"),
                    it.count("partiallyRead"),
                    it.count("paused"),
                    it.count("abandoned"),
                    it.count("wontRead"),
                    it.count("unread"),
                    it.number("rating"),
                )
            }
        SeriesSummary(
            top,
            o.count("total"),
            o.number("averageCompletion"),
            o.count("measured"),
            o.count("completed"),
            o.count("inProgress"),
            o.count("notStarted"),
        )
    }

/**
 * [state]: in-progress, paused, not-started, completed, abandoned or null for all; [sort]:
 * progress, rating, books or name.
 */
suspend fun Api.statsSeries(
    page: Int = 0,
    search: String = "",
    state: String? = null,
    sort: String = "progress",
    zone: String = here(),
): SeriesPage {
    val extra =
        "&page=$page&sort=$sort" +
            (if (search.isBlank()) "" else "&search=${Api.encode(search.trim())}") +
            (if (state == null) "" else "&state=$state")
    val o = stats("series", zone, extra)
    return SeriesPage(
        o.each("rows") {
            SeriesRow(
                it.string("series"),
                it.string("state"),
                it.count("books"),
                it.count("read"),
                it.count("reading"),
                it.long("intended"),
                it.number("completion"),
                it.number("rating"),
                it.string("nextUnread"),
            )
        },
        o.count("matching"),
    )
}

suspend fun Api.statsProfile(zone: String = here()): List<ProfileRow> =
    stats("profile", zone).each("rows") {
        ProfileRow(it.string("profile"), it.string("trait"), it.int("score"))
    }

/** Reading time by weekday and hour. */
suspend fun Api.statsSlots(period: String = "all", zone: String = here()): Slots =
    stats("slots", zone, "&period=$period").let { o ->
        val days = o.optJSONArray("days")
        Slots(
            o.each("rows") { Slot(it.int("weekday"), it.int("hour"), it.count("seconds")) },
            List(days?.length() ?: 0) { days!!.optLong(it) },
        )
    }

/** Sessions per day of a year (for the heatmap), and the streaks. */
suspend fun Api.statsDays(year: Int, zone: String = here()): Days =
    stats("days", zone, "&year=$year").let { o ->
        val s = o.optJSONObject("streaks") ?: JSONObject()
        Days(
            o.each("rows") { DayCount(it.string("day"), it.count("sessions")) },
            Streaks(s.int("current") ?: 0, s.int("longest") ?: 0, s.int("readingDays") ?: 0),
        )
    }

suspend fun Api.statsGenres(zone: String = here()): List<GenreTime> =
    stats("genres", zone).each("rows") { GenreTime(it.string("genre"), it.count("seconds")) }

/** The sessions of one ISO week, for the timeline. */
suspend fun Api.statsWeek(year: Int, week: Int, zone: String = here()): Week =
    stats("week", zone, "&week=$year-W${two(week)}").let { o ->
        Week(
            o.each("rows") {
                WeekSession(
                    it.long("bookId"),
                    it.string("title"),
                    it.string("format"),
                    it.moment("start"),
                    it.moment("end"),
                )
            },
            o.flag("truncated") ?: false,
        )
    }

private fun finished(o: JSONObject) = FinishedBook(o.string("title"), o.long("days"))

suspend fun Api.statsDaysToFinish(year: Int, zone: String = here()): FinishTimes =
    stats("days-to-finish", zone, "&year=$year").let { o ->
        FinishTimes(
            o.each("rows") {
                FinishCount(it.string("band"), it.count("books"), it.each("titles", ::finished))
            },
            o.number("median"),
            o.optJSONObject("quickest")?.let(::finished),
            o.optJSONObject("longest")?.let(::finished),
        )
    }

// Older statistics endpoints. The server marks them as deprecated, but some data (reading speed,
// timeline with totals) is only available here.
// They use the server's time zone for days and hours.

data class DateCount(val date: String?, val count: Long)

data class TimelineEntry(
    val bookId: Long?,
    val bookTitle: String?,
    val bookType: String?,
    val start: String?,
    val end: String?,
    val sessions: Long,
    val seconds: Long,
)

data class SpeedDay(val date: String?, val progressPerMinute: Double?, val sessions: Long)

data class PeakHour(val hour: Int?, val sessions: Long, val seconds: Long)

/** [day]: 1 is Sunday here. */
data class FavoriteDay(val day: Int?, val name: String?, val sessions: Long, val seconds: Long)

data class GenreStats(
    val genre: String?,
    val books: Long,
    val sessions: Long,
    val seconds: Long,
    val sessionsPerBook: Double?,
)

data class CompletionMonth(
    val year: Int?,
    val month: Int?,
    val books: Long,
    val byStatus: Map<String, Long>,
    val finished: Long,
    val completionRate: Double?,
)

data class MonthCount(val year: Int?, val month: Int?, val count: Long)

data class PageTurner(
    val bookId: Long?,
    val bookTitle: String?,
    val categories: List<String>,
    val pages: Int?,
    val personalRating: Int?,
    val gripScore: Int?,
    val sessions: Long,
    val averageSeconds: Double?,
    val acceleration: Double?,
    val gapReduction: Double?,
    val finishBurst: Boolean?,
)

data class RacePoint(
    val bookId: Long?,
    val bookTitle: String?,
    val time: Long?,
    val endProgress: Double?,
)

data class RatingCount(val rating: Int?, val count: Long)

data class ProgressRange(val range: String?, val min: Int?, val max: Int?, val count: Long)

data class StatusCount(val status: String?, val count: Long)

data class BookSpread(
    val ratings: List<RatingCount>,
    val progress: List<ProgressRange>,
    val statuses: List<StatusCount>,
)

/** [day] uses the server numbering, 1 is Sunday; [hour] has a fraction for the minutes. */
data class ScatterPoint(val hour: Double?, val minutes: Double?, val day: Int?)

data class StreakDay(val date: String?, val active: Boolean)

data class Streak(
    val current: Int,
    val longest: Int,
    val totalDays: Int,
    val last52Weeks: List<StreakDay>,
)

data class BookSpan(
    val bookId: Long?,
    val title: String?,
    val pages: Int?,
    val first: String?,
    val last: String?,
    val sessions: Long,
    val seconds: Long,
    val maxProgress: Double?,
    val readStatus: String?,
)

private const val OLD = "/api/v1/user-stats/reading/"

private fun dateCount(o: JSONObject) = DateCount(o.string("date"), o.count("count"))

/** "?year=2026&month=3", including only the values given. */
private fun whenever(year: Int?, month: Int?) =
    listOfNotNull(year?.let { "year=$it" }, month?.let { "month=$it" }).joinToString("&").let {
        if (it.isEmpty()) it else "?$it"
    }

suspend fun Api.heatmap(year: Int): List<DateCount> = many("${OLD}heatmap?year=$year", ::dateCount)

suspend fun Api.monthHeatmap(year: Int, month: Int): List<DateCount> =
    many("${OLD}heatmap/monthly?year=$year&month=$month", ::dateCount)

/** Every day with any reading, all time. */
suspend fun Api.readingDates(): List<DateCount> = many("${OLD}dates", ::dateCount)

suspend fun Api.timeline(year: Int, week: Int): List<TimelineEntry> =
    many("${OLD}timeline?year=$year&week=$week") {
        TimelineEntry(
            it.long("bookId"),
            it.string("bookTitle"),
            it.string("bookType"),
            it.string("startDate"),
            it.string("endDate"),
            it.count("totalSessions"),
            it.count("totalDurationSeconds"),
        )
    }

suspend fun Api.readingSpeed(year: Int): List<SpeedDay> =
    many("${OLD}speed?year=$year") {
        SpeedDay(it.string("date"), it.number("avgProgressPerMinute"), it.count("totalSessions"))
    }

suspend fun Api.peakHours(year: Int? = null, month: Int? = null): List<PeakHour> =
    many("${OLD}peak-hours${whenever(year, month)}") {
        PeakHour(it.int("hourOfDay"), it.count("sessionCount"), it.count("totalDurationSeconds"))
    }

suspend fun Api.favoriteDays(year: Int? = null, month: Int? = null): List<FavoriteDay> =
    many("${OLD}favorite-days${whenever(year, month)}") {
        FavoriteDay(
            it.int("dayOfWeek"),
            it.string("dayName"),
            it.count("sessionCount"),
            it.count("totalDurationSeconds"),
        )
    }

suspend fun Api.genreStats(): List<GenreStats> =
    many("${OLD}genres") {
        GenreStats(
            it.string("genre"),
            it.count("bookCount"),
            it.count("totalSessions"),
            it.count("totalDurationSeconds"),
            it.number("averageSessionsPerBook"),
        )
    }

suspend fun Api.completionTimeline(year: Int): List<CompletionMonth> =
    many("${OLD}completion-timeline?year=$year") {
        val s = it.optJSONObject("statusBreakdown") ?: JSONObject()
        val by = s.keys().asSequence().associateWith { k -> s.optLong(k) }
        CompletionMonth(
            it.int("year"),
            it.int("month"),
            it.count("totalBooks"),
            by,
            it.count("finishedBooks"),
            it.number("completionRate"),
        )
    }

suspend fun Api.completionHeatmap(): List<MonthCount> =
    many("${OLD}book-completion-heatmap") {
        MonthCount(it.int("year"), it.int("month"), it.count("count"))
    }

suspend fun Api.pageTurners(): List<PageTurner> =
    many("${OLD}page-turner-scores") {
        PageTurner(
            it.long("bookId"),
            it.string("bookTitle"),
            it.texts("categories"),
            it.int("pageCount"),
            it.int("personalRating"),
            it.int("gripScore"),
            it.count("totalSessions"),
            it.number("avgSessionDurationSeconds"),
            it.number("sessionAcceleration"),
            it.number("gapReduction"),
            it.flag("finishBurst"),
        )
    }

suspend fun Api.completionRace(year: Int): List<RacePoint> =
    many("${OLD}completion-race?year=$year") {
        RacePoint(
            it.long("bookId"),
            it.string("bookTitle"),
            it.moment("sessionDate"),
            it.number("endProgress"),
        )
    }

suspend fun Api.bookSpread(): BookSpread =
    one("${OLD}book-distributions").let { o ->
        BookSpread(
            o.each("ratingDistribution") { RatingCount(it.int("rating"), it.count("count")) },
            o.each("progressDistribution") {
                ProgressRange(it.string("range"), it.int("min"), it.int("max"), it.count("count"))
            },
            o.each("statusDistribution") { StatusCount(it.string("status"), it.count("count")) },
        )
    }

suspend fun Api.sessionScatter(year: Int): List<ScatterPoint> =
    many("${OLD}session-scatter?year=$year") {
        ScatterPoint(it.number("hourOfDay"), it.number("durationMinutes"), it.int("dayOfWeek"))
    }

suspend fun Api.streak(): Streak =
    one("${OLD}streak").let { o ->
        Streak(
            o.int("currentStreak") ?: 0,
            o.int("longestStreak") ?: 0,
            o.int("totalReadingDays") ?: 0,
            o.each("last52Weeks") { StreakDay(it.string("date"), it.flag("active") ?: false) },
        )
    }

suspend fun Api.bookTimeline(year: Int): List<BookSpan> =
    many("${OLD}book-timeline?year=$year") {
        BookSpan(
            it.long("bookId"),
            it.string("title"),
            it.int("pageCount"),
            it.string("firstSessionDate"),
            it.string("lastSessionDate"),
            it.count("totalSessions"),
            it.count("totalDurationSeconds"),
            it.number("maxProgress"),
            it.string("readStatus"),
        )
    }

// Reviews from other sites

data class Review(
    val id: Long?,
    val provider: String?,
    val reviewer: String?,
    val title: String?,
    val rating: Double?,
    val date: Long?,
    val body: String?,
    val country: String?,
    val spoiler: Boolean?,
    val followers: Int?,
    val textReviews: Int?,
)

private fun review(o: JSONObject) =
    Review(
        o.long("id"),
        o.string("metadataProvider"),
        o.string("reviewerName"),
        o.string("title"),
        o.number("rating"),
        o.moment("date"),
        o.string("body"),
        o.string("country"),
        o.flag("spoiler"),
        o.int("followersCount"),
        o.int("textReviewsCount"),
    )

/** The reviews stored on the server. It may fetch some first, which can take a while. */
suspend fun Api.reviews(bookId: Long): List<Review> = many("/api/v1/reviews/book/$bookId", ::review)

/** Deletes and refetches the reviews (unless locked). Requires permission to edit metadata. */
suspend fun Api.refreshReviews(bookId: Long): List<Review> =
    list(send("POST", "/api/v1/reviews/book/$bookId/refresh", null)).each(::review)

suspend fun Api.dropReview(reviewId: Long) {
    send("DELETE", "/api/v1/reviews/$reviewId", null)
}

suspend fun Api.dropReviews(bookId: Long) {
    send("DELETE", "/api/v1/reviews/book/$bookId", null)
}

// Files of a book

/**
 * [PRIMARY] is the main file, [FORMAT] the same book in another format, [EXTRA] any supplementary
 * file. The file that is read is [Book.fileId].
 */
enum class FileRole {
    PRIMARY,
    FORMAT,
    EXTRA,
}

data class BookFile(
    val id: Long,
    val role: FileRole,
    val name: String?,
    val type: String?,
    val extension: String?,
    val sizeKb: Long?,
    val added: Long?,
    val description: String?,
    val folder: Boolean,
)

private fun bookFile(o: JSONObject, role: FileRole): BookFile? =
    o.long("id")?.let {
        BookFile(
            it,
            role,
            o.string("fileName"),
            o.string("bookType"),
            o.string("extension"),
            o.long("fileSizeKb"),
            o.moment("addedOn"),
            o.string("description"),
            o.flag("folderBased") ?: false,
        )
    }

/** All files of a book, primary first. */
val Book.files: List<BookFile>
    get() =
        listOfNotNull(json.optJSONObject("primaryFile")?.let { bookFile(it, FileRole.PRIMARY) }) +
            json.each("alternativeFormats") { bookFile(it, FileRole.FORMAT) }.filterNotNull() +
            json.each("supplementaryFiles") { bookFile(it, FileRole.EXTRA) }.filterNotNull()

/**
 * Downloads one file of [book] into [to]. The primary file is only served at the book's own
 * download URL, which requires the download permission.
 */
suspend fun Api.downloadFile(
    book: Book,
    fileId: Long,
    to: BufferedSink,
    started: (Transfer) -> Unit = {},
    progress: (Long, Long) -> Unit = { _, _ -> },
) =
    if (fileId == book.mainFileId) download(book.id, to, started, progress)
    else fetch("/api/v1/books/${book.id}/files/$fileId/download", to, started, progress)

/** All files of a book in one archive. */
suspend fun Api.downloadAll(
    bookId: Long,
    to: BufferedSink,
    started: (Transfer) -> Unit = {},
    progress: (Long, Long) -> Unit = { _, _ -> },
) = fetch("/api/v1/books/$bookId/download-all", to, started, progress)

/**
 * Adds a file to a book: as another format if [isBook] (then [bookType], e.g. "PDF", should be
 * given), else as a supplementary file. Requires the upload permission.
 */
suspend fun Api.attachFile(
    bookId: Long,
    name: String,
    data: ByteArray,
    isBook: Boolean,
    bookType: String? = null,
    description: String? = null,
): BookFile? {
    val fields = buildMap {
        put("isBook", isBook.toString())
        bookType?.let { put("bookType", it) }
        description?.let { put("description", it) }
    }
    val o =
        JSONObject(
            upload(
                    "/api/v1/books/$bookId/files",
                    name,
                    data,
                    "application/octet-stream",
                    fields,
                )
                .decodeToString()
        )
    return bookFile(o, if (isBook) FileRole.FORMAT else FileRole.EXTRA)
}

/** The source book and the new book created from the detached file. */
data class Detached(val source: Book?, val made: Book?)

/**
 * Detaches one file into a new book. Requires the library management permission; the last file of a
 * book cannot be detached.
 */
suspend fun Api.detachFile(bookId: Long, fileId: Long, copyDetails: Boolean = true): Detached {
    val o =
        JSONObject(
            send(
                "POST",
                "/api/v1/books/$bookId/files/$fileId/detach",
                JSONObject().put("copyMetadata", copyDetails),
            )
        )
    fun book(name: String) =
        o.optJSONObject(name)?.takeIf { it.long("id") != null }?.let { Book(it) }
    return Detached(book("sourceBook"), book("newBook"))
}

/**
 * Deletes a file from the server's disk. The server refuses the primary file. Requires the delete
 * permission.
 */
suspend fun Api.deleteFile(bookId: Long, fileId: Long) {
    send("DELETE", "/api/v1/books/$bookId/files/$fileId", null)
}

// Finished date, rating, progress

/**
 * Sets the date a book was finished. The web app sends null to clear it, but version 3.6.0 seems to
 * reject that; [Api.setStatus] with anything but "READ" does clear it.
 */
suspend fun Api.setFinishedOn(bookId: Long, at: Long?) {
    send(
        "POST",
        "/api/v1/books/progress",
        JSONObject()
            .put("bookId", bookId)
            .put(
                "dateFinished",
                at?.let { utc(it) } ?: JSONObject.NULL,
            ),
    )
}

suspend fun Api.resetRatings(ids: List<Long>) {
    send("POST", "/api/v1/books/reset-personal-rating", JSONArray(ids))
}

/**
 * Which progress to reset: the server's own progress and status (still called BOOKLORE in the API),
 * KOReader's or Kobo's.
 */
enum class Progress {
    BOOKLORE,
    KOREADER,
    KOBO,
}

/** Resetting more than one book may require a bulk permission. At most 500 books. */
suspend fun Api.resetProgress(ids: List<Long>, what: Progress = Progress.BOOKLORE) {
    send("POST", "/api/v1/books/reset-progress?type=${what.name}", JSONArray(ids))
}

// Metadata search

data class CoverImage(val url: String, val width: Int?, val height: Int?, val index: Int?)

/**
 * Cover search on other sites, results one by one; return false from [item] to stop. Requires
 * permission to edit metadata.
 */
suspend fun Api.searchCovers(
    bookId: Long,
    title: String,
    author: String,
    isbn: String = "",
    coverType: String = "ebook",
    item: (CoverImage) -> Boolean,
) {
    val ask =
        JSONObject()
            .put("title", title)
            .put("author", author)
            .put("isbn", isbn)
            .put("coverType", coverType)
    var on = true
    stream("/api/v1/books/$bookId/metadata/covers", ask) { o ->
        o.string("url")?.let {
            on = item(CoverImage(it, o.int("width"), o.int("height"), o.int("index")))
        }
        on
    }
}

/** The metadata embedded in the book's file, in the same shape as [Book.details]. */
suspend fun Api.fileDetails(bookId: Long): JSONObject = one("/api/v1/books/$bookId/file-metadata")

/**
 * Changes details of several books at once; [changes] uses the names of the server's request.
 * Fields left out stay as they are. The server also changes locked fields, and does not report
 * books it could not change.
 */
suspend fun Api.editMany(ids: List<Long>, changes: JSONObject) {
    val o = JSONObject(changes.toString()).put("bookIds", JSONArray(ids))
    send("PUT", "/api/v1/books/bulk-edit-metadata", o)
}

data class Provider(val name: String, val enabled: Boolean)

/** The metadata providers of the server, and whether each is enabled. */
suspend fun Api.providers(): List<Provider> {
    needs(Needs.PROVIDERS)
    return many("/api/v1/metadata/providers") { o ->
            o.string("name")?.let { Provider(it, o.flag("enabled") ?: false) }
        }
        .filterNotNull()
}

// The signed-in user

/**
 * The user's permissions. The "may" properties are also true for administrators, as on the server.
 */
data class Permissions(
    val admin: Boolean = false,
    val editDetails: Boolean = false,
    val editMany: Boolean = false,
    val upload: Boolean = false,
    val download: Boolean = false,
    val deleteFiles: Boolean = false,
    val manageLibrary: Boolean = false,
    val userStats: Boolean = false,
    val bulkResetProgress: Boolean = false,
    val bulkResetKoReader: Boolean = false,
) {
    val mayEditDetails
        get() = admin || editDetails

    val mayEditMany
        get() = admin || editMany

    val mayUpload
        get() = admin || upload

    val mayDownload
        get() = admin || download

    val mayDelete
        get() = admin || deleteFiles

    val mayManageLibrary
        get() = admin || manageLibrary

    val mayUserStats
        get() = admin || userStats
}

suspend fun Api.permissions(): Permissions {
    val o = one("/api/v1/users/me").optJSONObject("permissions") ?: return Permissions()
    fun has(name: String) = o.flag(name) ?: false
    return Permissions(
        has("admin"),
        has("canEditMetadata"),
        has("canBulkEditMetadata"),
        has("canUpload"),
        has("canDownload"),
        has("canDeleteBook"),
        has("canManageLibrary"),
        has("canAccessUserStats"),
        has("canBulkResetBookloreReadProgress") || has("canBulkResetGrimmoryReadProgress"),
        has("canBulkResetKoReaderReadProgress"),
    )
}
