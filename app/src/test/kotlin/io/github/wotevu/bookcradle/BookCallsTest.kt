package io.github.wotevu.bookcradle

import com.sun.net.httpserver.HttpServer
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONObject
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookCallsTest {
    private lateinit var server: HttpServer
    private lateinit var api: Api
    @Volatile private var code = 200
    @Volatile private var answer: (String) -> String = { "" }
    /** "METHOD path?query" and body of every request. */
    private val asked = ArrayList<Pair<String, String>>()

    @Before
    fun start() {
        Keep.plain = true
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            val line =
                "${x.requestMethod} ${x.requestURI.rawPath}" +
                    (x.requestURI.rawQuery?.let { "?$it" } ?: "")
            synchronized(asked) {
                asked += line to x.requestBody.readBytes().toString(Charsets.UTF_8)
            }
            val b = answer(line).toByteArray()
            x.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
            if (b.isNotEmpty()) x.responseBody.write(b)
            x.close()
        }
        server.start()
        api = Api("http://127.0.0.1:${server.address.port}")
        Keep.access = "a"
        Keep.refresh = "r"
        Keep.server = api.server
    }

    @After
    fun stop() {
        server.stop(0)
        Keep.plain = false
    }

    private fun say(body: String) {
        answer = { body }
    }

    private val line
        get() = asked.last().first

    private val body
        get() = JSONObject(asked.last().second)

    private fun refused(call: suspend () -> Unit) {
        code = 403
        say("""{"message":"Not for you"}""")
        val e = assertThrows(ServerError::class.java) { call() }
        assertEquals(403, e.code)
        assertEquals("Not for you", e.message)
        code = 200
    }

    @Test
    fun similar() =
        runBlocking<Unit> {
            say(
                """[{"id":5,"metadata":{"title":"The Made Up Tower","authors":["N. Body"]},"primaryFile":{"id":50,"bookType":"EPUB"}},{"id":6},{"title":"no id"}]"""
            )
            val got = api.similar(3)
            assertEquals("GET /api/v1/books/3/recommendations?limit=24", line)
            assertEquals(listOf(5L, 6L), got.map { it.id })
            assertEquals("The Made Up Tower", got[0].title)
            assertEquals("", got[1].title)
            say("[]")
            assertTrue(api.similar(3, 4).isEmpty())
            assertEquals("GET /api/v1/books/3/recommendations?limit=4", line)
            refused { api.similar(3) }
        }

    @Test
    fun similarSwitch() =
        runBlocking<Unit> {
            say("""{"similarBookRecommendation":true,"autoBookSearch":false}""")
            assertTrue(api.similarOn())
            assertEquals("GET /api/v1/settings", line)
            say("{}")
            assertFalse(api.similarOn())
            refused { api.similarOn() }
        }

    @Test
    fun notes() =
        runBlocking<Unit> {
            say(
                """[{"id":1,"userId":2,"bookId":3,"title":"Thought","content":"A lamp.","createdAt":"2026-01-02T03:04:05","updatedAt":"2026-01-03T03:04:05"},{}]"""
            )
            val got = api.bookNotes(3)
            assertEquals("GET /api/v1/book-notes/book/3", line)
            assertEquals(
                BookNote(1, 3, "Thought", "A lamp.", "2026-01-02T03:04:05", "2026-01-03T03:04:05"),
                got[0],
            )
            assertEquals(BookNote(null, null, null, "", null, null), got[1])

            say("""{"id":9,"bookId":3,"content":"New"}""")
            assertEquals(9L, api.saveBookNote(3, "New").id)
            assertEquals("POST /api/v1/book-notes", line)
            assertEquals(3, body.getInt("bookId"))
            assertEquals("New", body.getString("content"))
            assertFalse(body.has("id"))
            assertFalse(body.has("title"))
            api.saveBookNote(3, "Better", "Head", 9)
            assertEquals("POST /api/v1/book-notes", line)
            assertEquals(9, body.getInt("id"))
            assertEquals("Head", body.getString("title"))

            code = 204
            say("")
            api.dropBookNote(9)
            assertEquals("DELETE /api/v1/book-notes/9", line)
            refused { api.saveBookNote(3, "x") }
            refused { api.bookNotes(3) }
            refused { api.dropBookNote(9) }
        }

    private val oneSession =
        """{"id":7,"bookId":3,"bookTitle":"Salt Road","bookType":"EPUB","startTime":"2026-01-02T03:00:00Z","endTime":"2026-01-02T03:10:00Z","durationSeconds":600,
        "startProgress":1.5,"endProgress":4.0,"progressDelta":2.5,"startLocation":"a","endLocation":"b","createdAt":"2026-01-02T03:10:01"}"""

    @Test
    fun sessions() =
        runBlocking<Unit> {
            say(
                """{"content":[$oneSession,{}],"page":{"size":2,"number":0,"totalElements":3,"totalPages":2}}"""
            )
            val p = api.sessions(3, size = 2)
            assertEquals("GET /api/v1/reading-sessions/book/3?page=0&size=2", line)
            assertEquals(
                listOf(0L, 2L, 3L, 2L),
                listOf(p.page.toLong(), p.size.toLong(), p.totalSessions, p.totalPages.toLong()),
            )
            val s = p.sessions[0]
            assertEquals(
                ReadingSession(
                    7,
                    3,
                    "Salt Road",
                    "EPUB",
                    1767322800000,
                    1767323400000,
                    600,
                    1.5,
                    4.0,
                    2.5,
                    "a",
                    "b",
                    "2026-01-02T03:10:01",
                ),
                s,
            )
            assertNull(p.sessions[1].id)
            assertNull(p.sessions[1].start)
            say("{}")
            assertEquals(SessionPage(emptyList(), 0, 100, 0, 0), api.sessions(3))
            refused { api.sessions(3) }
        }

    @Test
    fun allSessions() =
        runBlocking<Unit> {
            answer = { l ->
                val n = if ("page=0" in l) 0 else 1
                """{"content":[{"id":$n}],"page":{"number":$n,"totalPages":2,"totalElements":2,"size":100}}"""
            }
            assertEquals(listOf(0L, 1L), api.allSessions(3).map { it.id })
            assertEquals(
                listOf(
                    "GET /api/v1/reading-sessions/book/3?page=0&size=100",
                    "GET /api/v1/reading-sessions/book/3?page=1&size=100",
                ),
                asked.map { it.first },
            )
            asked.clear()
            say("""{"content":[],"page":{"totalPages":5}}""")
            assertTrue(api.allSessions(3).isEmpty())
            assertEquals(1, asked.size)
        }

    /** Asks with a full answer, checks the address, then asks again with an empty object. */
    private suspend fun <T> stats(path: String, full: String, call: suspend () -> T): Pair<T, T> {
        say(full)
        val a = call()
        assertEquals("GET /api/v1/stats/reading/$path", line)
        say("{}")
        return a to call()
    }

    @Test
    fun statsOfBooks() =
        runBlocking<Unit> {
            val z = "Europe/Paris"
            val q = "tz=Europe%2FParis"
            stats(
                    "distribution/status?$q",
                    """{"rows":[{"value":"READ","books":4},{"value":3,"books":1},{}],"other":2,"average":3.5}""",
                ) {
                    api.statsSpread("status", z)
                }
                .let { (a, b) ->
                    assertEquals(
                        Spread(listOf(Value("READ", 4), Value("3", 1), Value(null, 0)), 2, 3.5),
                        a,
                    )
                    assertEquals(Spread(emptyList(), null, null), b)
                }
            stats("length?$q", """{"rows":[{"band":"200-299","rating":4,"books":2}]}""") {
                    api.statsLength(z)
                }
                .let { (a, b) ->
                    assertEquals(listOf(LengthCell("200-299", 4, 2)), a)
                    assertTrue(b.isEmpty())
                }
            stats(
                    "comparison?$q",
                    """{"rows":[{"outside":3,"rating":4,"books":2,"gapSum":1.5}]}""",
                ) {
                    api.statsComparison(z)
                }
                .let { (a, _) -> assertEquals(listOf(ComparisonCell(3, 4, 2, 1.5)), a) }
            stats("decade?$q", """{"rows":[{"decade":1990,"rating":5,"books":1}]}""") {
                    api.statsDecades(z)
                }
                .let { (a, _) -> assertEquals(listOf(DecadeCell(1990, 5, 1)), a) }
            stats(
                    "flow?$q",
                    """{"byYear":[{"year":null,"group":"READ","books":2}],"byRating":[{"group":"READ","level":"5","books":1}]}""",
                ) {
                    api.statsFlow(z)
                }
                .let { (a, b) ->
                    assertEquals(
                        BookFlow(
                            listOf(YearFlow(null, "READ", 2)),
                            listOf(RatingFlow("READ", "5", 1)),
                        ),
                        a,
                    )
                    assertEquals(BookFlow(emptyList(), emptyList()), b)
                }
            stats(
                    "activity?$q",
                    """{"rows":[{"month":"2026-01","added":3,"finished":1,"finishedPages":250,"backlogChange":-1}]}""",
                ) {
                    api.statsActivity(z)
                }
                .let { (a, _) -> assertEquals(listOf(ActivityMonth("2026-01", 3, 1, 250, -1)), a) }
            stats("profile?$q", """{"rows":[{"profile":"DNA","trait":"patient","score":70}]}""") {
                    api.statsProfile(z)
                }
                .let { (a, _) -> assertEquals(listOf(ProfileRow("DNA", "patient", 70)), a) }
            stats("genres?$q", """{"rows":[{"genre":"Fable","seconds":90}]}""") {
                    api.statsGenres(z)
                }
                .let { (a, _) -> assertEquals(listOf(GenreTime("Fable", 90)), a) }
        }

    @Test
    fun statsOfSeries() =
        runBlocking<Unit> {
            stats(
                    "series/summary?tz=UTC",
                    """{"top":[{"series":"Glass","books":9,"read":1,"reading":2,"partiallyRead":3,"paused":4,"abandoned":5,"wontRead":6,"unread":7,"rating":4.5}],
            "total":2,"averageCompletion":0.5,"measured":2,"completed":1,"inProgress":1,"notStarted":0}""",
                ) {
                    api.statsSeriesSummary("UTC")
                }
                .let { (a, b) ->
                    assertEquals(
                        SeriesSummary(
                            listOf(SeriesBar("Glass", 9, 1, 2, 3, 4, 5, 6, 7, 4.5)),
                            2,
                            0.5,
                            2,
                            1,
                            1,
                            0,
                        ),
                        a,
                    )
                    assertEquals(SeriesSummary(emptyList(), 0, null, 0, 0, 0, 0), b)
                }
            stats(
                    "series?tz=UTC&page=1&sort=name&search=two%20words&state=paused",
                    """{"rows":[{"series":"Glass","state":"paused","books":3,"read":1,"reading":0,"intended":5,"completion":0.2,"rating":null,"nextUnread":"Two"}],"matching":1}""",
                ) {
                    api.statsSeries(1, "two words", "paused", "name", "UTC")
                }
                .let { (a, b) ->
                    assertEquals(
                        SeriesPage(
                            listOf(SeriesRow("Glass", "paused", 3, 1, 0, 5, 0.2, null, "Two")),
                            1,
                        ),
                        a,
                    )
                    assertEquals(SeriesPage(emptyList(), 0), b)
                }
            say("{}")
            api.statsSeries(zone = "UTC")
            assertEquals("GET /api/v1/stats/reading/series?tz=UTC&page=0&sort=progress", line)
        }

    @Test
    fun statsOfSessions() =
        runBlocking<Unit> {
            stats(
                    "slots?tz=UTC&period=2026-03",
                    """{"rows":[{"weekday":1,"hour":23,"seconds":60}],"days":[4,4,4,4,5,5,5]}""",
                ) {
                    api.statsSlots("2026-03", "UTC")
                }
                .let { (a, b) ->
                    assertEquals(Slots(listOf(Slot(1, 23, 60)), listOf(4, 4, 4, 4, 5, 5, 5)), a)
                    assertEquals(Slots(emptyList(), emptyList()), b)
                }
            stats(
                    "days?tz=UTC&year=2026",
                    """{"rows":[{"day":"2026-01-02","sessions":2}],"streaks":{"current":1,"longest":3,"readingDays":9}}""",
                ) {
                    api.statsDays(2026, "UTC")
                }
                .let { (a, b) ->
                    assertEquals(Days(listOf(DayCount("2026-01-02", 2)), Streaks(1, 3, 9)), a)
                    assertEquals(Days(emptyList(), Streaks(0, 0, 0)), b)
                }
            stats(
                    "week?tz=UTC&week=2026-W05",
                    """{"rows":[{"bookId":3,"title":"Salt Road","format":"EPUB","start":"2026-01-02T03:00:00Z","end":"2026-01-02T03:10:00Z"}],"truncated":true}""",
                ) {
                    api.statsWeek(2026, 5, "UTC")
                }
                .let { (a, b) ->
                    assertEquals(
                        Week(
                            listOf(
                                WeekSession(3, "Salt Road", "EPUB", 1767322800000, 1767323400000)
                            ),
                            true,
                        ),
                        a,
                    )
                    assertEquals(Week(emptyList(), false), b)
                }
            stats(
                    "days-to-finish?tz=UTC&year=2026",
                    """{"rows":[{"band":"under-a-week","books":1,"titles":[{"title":"Salt Road","days":3}]}],"median":3.0,"quickest":{"title":"Salt Road","days":3},"longest":null}""",
                ) {
                    api.statsDaysToFinish(2026, "UTC")
                }
                .let { (a, b) ->
                    val f = FinishedBook("Salt Road", 3)
                    assertEquals(
                        FinishTimes(
                            listOf(FinishCount("under-a-week", 1, listOf(f))),
                            3.0,
                            f,
                            null,
                        ),
                        a,
                    )
                    assertEquals(FinishTimes(emptyList(), null, null, null), b)
                }
            refused { api.statsDays(2026) }
        }

    /** The older statistics: a list with one full entry and one empty one. */
    private suspend fun <T> old(path: String, entry: String, call: suspend () -> List<T>): List<T> {
        say("[$entry,{}]")
        val got = call()
        assertEquals("GET /api/v1/user-stats/reading/$path", line)
        assertEquals(2, got.size)
        return got
    }

    @Test
    fun olderStats() =
        runBlocking<Unit> {
            assertEquals(
                DateCount("2026-01-02", 3),
                old("heatmap?year=2026", """{"date":"2026-01-02","count":3}""") {
                    api.heatmap(2026)
                }[0],
            )
            old("heatmap/monthly?year=2026&month=3", "{}") { api.monthHeatmap(2026, 3) }
            old("dates", "{}") { api.readingDates() }
            assertEquals(
                TimelineEntry(
                    3,
                    "Salt Road",
                    "EPUB",
                    "2026-01-02T03:00:00",
                    "2026-01-02T04:00:00",
                    2,
                    500,
                ),
                old(
                    "timeline?year=2026&week=5",
                    """{"bookId":3,"bookTitle":"Salt Road","bookType":"EPUB","startDate":"2026-01-02T03:00:00","endDate":"2026-01-02T04:00:00","totalSessions":2,"totalDurationSeconds":500}""",
                ) {
                    api.timeline(2026, 5)
                }[0],
            )
            assertEquals(
                SpeedDay("2026-01-02", 0.4, 2),
                old(
                    "speed?year=2026",
                    """{"date":"2026-01-02","avgProgressPerMinute":0.4,"totalSessions":2}""",
                ) {
                    api.readingSpeed(2026)
                }[0],
            )
            assertEquals(
                PeakHour(22, 4, 900),
                old(
                    "peak-hours",
                    """{"hourOfDay":22,"sessionCount":4,"totalDurationSeconds":900}""",
                ) {
                    api.peakHours()
                }[0],
            )
            old("peak-hours?year=2026&month=3", "{}") { api.peakHours(2026, 3) }
            assertEquals(
                FavoriteDay(1, "Sunday", 4, 900),
                old(
                    "favorite-days?year=2026",
                    """{"dayOfWeek":1,"dayName":"Sunday","sessionCount":4,"totalDurationSeconds":900}""",
                ) {
                    api.favoriteDays(2026)
                }[0],
            )
            assertEquals(
                GenreStats("Fable", 2, 5, 600, 2.5),
                old(
                    "genres",
                    """{"genre":"Fable","bookCount":2,"totalSessions":5,"totalDurationSeconds":600,"averageSessionsPerBook":2.5}""",
                ) {
                    api.genreStats()
                }[0],
            )
            assertEquals(
                CompletionMonth(2026, 1, 3, mapOf("READ" to 2L, "PAUSED" to 1L), 2, 66.5),
                old(
                    "completion-timeline?year=2026",
                    """{"year":2026,"month":1,"totalBooks":3,"statusBreakdown":{"READ":2,"PAUSED":1},"finishedBooks":2,"completionRate":66.5}""",
                ) {
                    api.completionTimeline(2026)
                }[0],
            )
            assertEquals(
                MonthCount(2026, 1, 2),
                old("book-completion-heatmap", """{"year":2026,"month":1,"count":2}""") {
                    api.completionHeatmap()
                }[0],
            )
            assertEquals(
                PageTurner(3, "Salt Road", listOf("Fable"), 200, 4, 80, 6, 300.0, 1.2, 0.5, true),
                old(
                    "page-turner-scores",
                    """{"bookId":3,"bookTitle":"Salt Road","categories":["Fable"],"pageCount":200,"personalRating":4,"gripScore":80,"totalSessions":6,"avgSessionDurationSeconds":300.0,"sessionAcceleration":1.2,"gapReduction":0.5,"finishBurst":true}""",
                ) {
                    api.pageTurners()
                }[0],
            )
            assertEquals(
                RacePoint(3, "Salt Road", 1767322800000, 40.0),
                old(
                    "completion-race?year=2026",
                    """{"bookId":3,"bookTitle":"Salt Road","sessionDate":"2026-01-02T03:00:00Z","endProgress":40.0}""",
                ) {
                    api.completionRace(2026)
                }[0],
            )
            assertEquals(
                ScatterPoint(22.5, 12.0, 3),
                old(
                    "session-scatter?year=2026",
                    """{"hourOfDay":22.5,"durationMinutes":12.0,"dayOfWeek":3}""",
                ) {
                    api.sessionScatter(2026)
                }[0],
            )
            assertEquals(
                BookSpan(3, "Salt Road", 200, "2026-01-01", "2026-01-05", 4, 900, 55.0, "READING"),
                old(
                    "book-timeline?year=2026",
                    """{"bookId":3,"title":"Salt Road","pageCount":200,"firstSessionDate":"2026-01-01","lastSessionDate":"2026-01-05","totalSessions":4,"totalDurationSeconds":900,"maxProgress":55.0,"readStatus":"READING"}""",
                ) {
                    api.bookTimeline(2026)
                }[0],
            )
            refused { api.heatmap(2026) }
        }

    @Test
    fun olderStatsInOnePiece() =
        runBlocking<Unit> {
            say(
                """{"ratingDistribution":[{"rating":5,"count":2}],"progressDistribution":[{"range":"0-25%","min":0,"max":25,"count":1}],"statusDistribution":[{"status":"READ","count":3}]}"""
            )
            assertEquals(
                BookSpread(
                    listOf(RatingCount(5, 2)),
                    listOf(ProgressRange("0-25%", 0, 25, 1)),
                    listOf(StatusCount("READ", 3)),
                ),
                api.bookSpread(),
            )
            assertEquals("GET /api/v1/user-stats/reading/book-distributions", line)
            say("{}")
            assertEquals(BookSpread(emptyList(), emptyList(), emptyList()), api.bookSpread())
            say(
                """{"currentStreak":2,"longestStreak":5,"totalReadingDays":8,"last52Weeks":[{"date":"2026-01-02","active":true}]}"""
            )
            assertEquals(Streak(2, 5, 8, listOf(StreakDay("2026-01-02", true))), api.streak())
            assertEquals("GET /api/v1/user-stats/reading/streak", line)
            say("{}")
            assertEquals(Streak(0, 0, 0, emptyList()), api.streak())
            refused { api.streak() }
            refused { api.bookSpread() }
        }

    @Test
    fun reviews() =
        runBlocking<Unit> {
            say(
                """[{"id":4,"metadataProvider":"GoodReads","reviewerName":"Pat Invented","title":"Fine","rating":4.0,"date":"2026-01-02T03:00:00Z","body":"Good.","country":"NZ","spoiler":false,"followersCount":1,"textReviewsCount":2},{"id":5}]"""
            )
            val got = api.reviews(3)
            assertEquals("GET /api/v1/reviews/book/3", line)
            assertEquals(
                Review(
                    4,
                    "GoodReads",
                    "Pat Invented",
                    "Fine",
                    4.0,
                    1767322800000,
                    "Good.",
                    "NZ",
                    false,
                    1,
                    2,
                ),
                got[0],
            )
            assertNull(got[1].body)
            assertNull(got[1].spoiler)
            assertEquals(2, api.refreshReviews(3).size)
            assertEquals("POST /api/v1/reviews/book/3/refresh", line)
            code = 204
            say("")
            assertTrue(api.reviews(3).isEmpty())
            api.dropReview(4)
            assertEquals("DELETE /api/v1/reviews/4", line)
            api.dropReviews(3)
            assertEquals("DELETE /api/v1/reviews/book/3", line)
            refused { api.reviews(3) }
            refused { api.refreshReviews(3) }
            refused { api.dropReview(4) }
            refused { api.dropReviews(3) }
        }

    private val withFiles =
        Book(
            JSONObject(
                """{"id":3,"primaryFile":{"id":30,"bookId":3,"fileName":"salt.epub","bookType":"EPUB","extension":"epub","fileSizeKb":12,"addedOn":"2026-01-02T03:00:00Z","book":true,"folderBased":false},
        "alternativeFormats":[{"id":31,"fileName":"salt.pdf","bookType":"PDF","book":true}],"supplementaryFiles":[{"id":32,"description":"A map","book":false},{}]}"""
            )
        )

    @Test
    fun filesOfABook() {
        val f = withFiles.files
        assertEquals(listOf(30L, 31L, 32L), f.map { it.id })
        assertEquals(
            BookFile(
                30,
                FileRole.PRIMARY,
                "salt.epub",
                "EPUB",
                "epub",
                12,
                1767322800000,
                null,
                false,
            ),
            f[0],
        )
        assertEquals(
            BookFile(32, FileRole.EXTRA, null, null, null, null, null, "A map", false),
            f[2],
        )
        assertEquals(FileRole.FORMAT, f[1].role)
        assertTrue(Book(JSONObject("""{"id":3}""")).files.isEmpty())
    }

    @Test
    fun downloads() =
        runBlocking<Unit> {
            say("bytes")
            suspend fun got(call: suspend (Buffer) -> Unit) = Buffer().also { call(it) }.readUtf8()
            var seen = 0L to 0L
            assertEquals(
                "bytes",
                got { api.downloadFile(withFiles, 31, it, progress = { a, b -> seen = a to b }) },
            )
            assertEquals("GET /api/v1/books/3/files/31/download", line)
            assertEquals(5L to 5L, seen)
            assertEquals("bytes", got { api.downloadFile(withFiles, 30, it) })
            assertEquals("GET /api/v1/books/3/download", line)
            assertEquals("bytes", got { api.downloadAll(3, it) })
            assertEquals("GET /api/v1/books/3/download-all", line)
            refused { api.downloadFile(withFiles, 31, Buffer()) }
            refused { api.downloadAll(3, Buffer()) }
        }

    @Test
    fun attachDetachDelete() =
        runBlocking<Unit> {
            say("""{"id":33,"fileName":"salt.mobi","bookType":"MOBI","book":true}""")
            assertEquals(
                BookFile(33, FileRole.FORMAT, "salt.mobi", "MOBI", null, null, null, null, false),
                api.attachFile(3, "salt.mobi", "DATA".toByteArray(), true, "MOBI", "Second"),
            )
            assertEquals("POST /api/v1/books/3/files", line)
            val sent = asked.last().second
            fun part(name: String, value: String) =
                assertTrue(
                    name,
                    Regex("name=\"$name\"[^\\n]*\\r\\n(?:Content-[^\\n]*\\r\\n)*\\r\\n$value\\r\\n")
                        .containsMatchIn(sent),
                )
            assertTrue(sent.contains("filename=\"salt.mobi\""))
            assertTrue(sent.contains("DATA"))
            part("isBook", "true")
            part("bookType", "MOBI")
            part("description", "Second")
            say("{}")
            assertNull(api.attachFile(3, "map.png", ByteArray(1), false))
            assertFalse(asked.last().second.contains("bookType"))
            assertFalse(asked.last().second.contains("description"))

            say("""{"sourceBook":{"id":3},"newBook":{"id":8}}""")
            val d = api.detachFile(3, 31)
            assertEquals("POST /api/v1/books/3/files/31/detach", line)
            assertTrue(body.getBoolean("copyMetadata"))
            assertEquals(listOf(3L, 8L), listOf(d.source!!.id, d.made!!.id))
            say("{}")
            assertEquals(Detached(null, null), api.detachFile(3, 31, false))
            assertFalse(body.getBoolean("copyMetadata"))

            code = 204
            say("")
            api.deleteFile(3, 31)
            assertEquals("DELETE /api/v1/books/3/files/31", line)
            refused { api.attachFile(3, "a", ByteArray(1), false) }
            refused { api.detachFile(3, 31) }
            refused { api.deleteFile(3, 31) }
        }

    @Test
    fun finishedRatingProgress() =
        runBlocking<Unit> {
            code = 204
            api.setFinishedOn(3, 1767322800000)
            assertEquals("POST /api/v1/books/progress", line)
            assertEquals("2026-01-02T03:00:00Z", body.getString("dateFinished"))
            assertEquals(3, body.getInt("bookId"))
            assertEquals(2, body.length())
            api.setFinishedOn(3, null)
            assertTrue(body.has("dateFinished") && body.isNull("dateFinished"))
            api.resetRatings(listOf(3, 4))
            assertEquals("POST /api/v1/books/reset-personal-rating", line)
            assertEquals("[3,4]", asked.last().second)
            for (p in Progress.entries) {
                api.resetProgress(listOf(3), p)
                assertEquals("POST /api/v1/books/reset-progress?type=${p.name}", line)
                assertEquals("[3]", asked.last().second)
            }
            api.resetProgress(listOf(3))
            assertTrue(line.endsWith("type=BOOKLORE"))
            refused { api.setFinishedOn(3, 0) }
            refused { api.resetRatings(listOf(3)) }
            refused { api.resetProgress(listOf(3)) }
        }

    @Test
    fun covers() =
        runBlocking<Unit> {
            say(
                "data:{\"url\":\"http://pictures.invalid/1.jpg\",\"width\":600,\"height\":900,\"index\":1}\n\ndata:{}\n\ndata:{\"url\":\"http://pictures.invalid/2.jpg\"}\n\n"
            )
            val got = ArrayList<CoverImage>()
            api.searchCovers(3, "Salt Road", "N. Body") {
                got += it
                true
            }
            assertEquals("POST /api/v1/books/3/metadata/covers", line)
            assertEquals(
                listOf("Salt Road", "N. Body", "", "ebook"),
                listOf("title", "author", "isbn", "coverType").map { body.getString(it) },
            )
            assertEquals(
                listOf(
                    CoverImage("http://pictures.invalid/1.jpg", 600, 900, 1),
                    CoverImage("http://pictures.invalid/2.jpg", null, null, null),
                ),
                got,
            )
            got.clear()
            api.searchCovers(3, "a", "b") {
                got += it
                false
            }
            assertEquals(1, got.size)
            code = 403
            assertEquals(
                403,
                assertThrows(ServerError::class.java) { api.searchCovers(3, "a", "b") { true } }
                    .code,
            )
        }

    @Test
    fun fileDetailsAndProviders() =
        runBlocking<Unit> {
            say("""{"title":"Salt Road","authors":["N. Body"]}""")
            assertEquals("Salt Road", api.fileDetails(3).getString("title"))
            assertEquals("GET /api/v1/books/3/file-metadata", line)
            say("{}")
            assertEquals(0, api.fileDetails(3).length())
            say("""[{"name":"GoodReads","enabled":true},{"name":"Google"},{}]""")
            assertEquals(
                listOf(Provider("GoodReads", true), Provider("Google", false)),
                api.providers(),
            )
            assertEquals("GET /api/v1/metadata/providers", line)
            refused { api.fileDetails(3) }
            refused { api.providers() }
        }

    @Test
    fun permissions() =
        runBlocking<Unit> {
            say(
                """{"id":1,"username":"reader","permissions":{"admin":false,"canEditMetadata":true,"canUpload":false,"canDownload":true,"canDeleteBook":false,"canManageLibrary":true,"canAccessUserStats":true,"canBulkResetBookloreReadProgress":true}}"""
            )
            val p = api.permissions()
            assertEquals("GET /api/v1/users/me", line)
            assertEquals(
                Permissions(
                    editDetails = true,
                    download = true,
                    manageLibrary = true,
                    userStats = true,
                    bulkResetProgress = true,
                ),
                p,
            )
            assertTrue(p.mayEditDetails)
            assertTrue(p.mayDownload)
            assertFalse(p.mayUpload)
            assertFalse(p.mayDelete)
            say("""{"permissions":{"admin":true}}""")
            val a = api.permissions()
            assertTrue(
                a.mayEditDetails &&
                    a.mayUpload &&
                    a.mayDownload &&
                    a.mayDelete &&
                    a.mayManageLibrary &&
                    a.mayUserStats
            )
            say("{}")
            assertEquals(Permissions(), api.permissions())
            refused { api.permissions() }
        }
}
