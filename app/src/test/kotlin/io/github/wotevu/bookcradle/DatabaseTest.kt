package io.github.wotevu.bookcradle

import android.database.sqlite.SQLiteDatabase
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.plusDays
import io.github.wotevu.bookcradle.time.plusMinutes
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What is kept on the device. */
@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val day = LocalDate(2026, 3, 9)
    private val sent = Place(2, 140, 12.5f, "epubcfi(/6/6!/4/2)", "t/c2.xhtml", 1_000, true)
    private val unsent = Place(5, 0, 61.25f, "", "t/c5.xhtml", 2_000, false)
    private val all = listOf(Rule("b", "2"), Rule("a", "1"), Rule("c", ""))
    private val own = listOf(Rule("\"q\"", "\\$1\n"), Rule("z", "y"))

    @Before
    fun before() {
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
    }

    private fun openAll() = Stores.restart()

    private fun restart() = Stores.restart()

    @Test
    fun aChangeIsSeenAtOnceAndAfterARestart() {
        openAll()
        Places.keep(1, sent)
        assertEquals(sent, Places.of(1))
        Places.keep(1, unsent)
        assertEquals(unsent, Places.of(1))
        Places.keep(2, sent)
        Places.drop(2)
        assertNull(Places.of(2))
        Stats.add(1, 60, 600, 1f, day)
        Stats.add(1, 60, 600, 2f, day)
        Stats.turned(day)
        Stats.turned(day)
        assertEquals(120L, Stats.days().single().seconds)
        assertEquals(2, Stats.turns()[day])
        Rules.save(Rules.Kind.PAGE, null, all)
        Rules.save(Rules.Kind.PAGE, null, all.reversed())
        Rules.save(Rules.Kind.SPEECH, mapOf(null to own, 9L to all))
        assertEquals(all.reversed(), Rules.list(Rules.Kind.PAGE, null))
        val speed = Stats.perMinute()
        restart()
        assertEquals(unsent, Places.of(1))
        assertNull(Places.of(2))
        Stats.days().single().let {
            assertEquals(120L, it.seconds)
            assertEquals(1200L, it.letters)
            assertEquals(2f, it.percent, 0f)
        }
        assertEquals(2, Stats.turns()[day])
        assertEquals(speed, Stats.perMinute(), 0f)
        assertEquals(all.reversed(), Rules.list(Rules.Kind.PAGE, null))
        assertEquals(own, Rules.list(Rules.Kind.SPEECH, null))
        assertEquals(all, Rules.list(Rules.Kind.SPEECH, 9))
        Stats.clear()
        Rules.import(JSONObject().put("PAGE:4", Rules.write(own)))
        restart()
        assertTrue(Stats.days().isEmpty())
        assertTrue(Stats.turns().isEmpty())
        assertEquals(speed, Stats.perMinute(), 0f)
        assertEquals(own, Rules.list(Rules.Kind.PAGE, 4))
        assertTrue(Rules.list(Rules.Kind.SPEECH, null).isEmpty())
    }

    @Test
    fun theBookListIsReplacedAsAWhole() {
        Keep.plain = true
        val server = MockWebServer()
        var books = JSONArray(List(3) { Made.book(it) })
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse(
                        body =
                            if (request.url.encodedPath.endsWith("shelves"))
                                """[{"name":"Later","bookCount":2}]"""
                            else books.toString()
                    )
            }
        server.start()
        try {
            openAll()
            Keep.refresh = "b"
            val api = Api(server.url("/").toString())
            Library.refresh(api)
            assertEquals(3, Library.books.size)
            assertSame(Library.books, Library.flow.value)
            books = JSONArray(listOf(Made.book(7), Made.book(5)))
            Library.refresh(api)
            restart()
            assertEquals(listOf(107L, 105L), Library.books.map { it.id })
            assertEquals(listOf("Later" to 2), Library.shelves)
            // A replacement that breaks off half way leaves the list as it was.
            Db.write {
                it.noBooks()
                error("stopped")
            }
            restart()
            assertEquals(listOf(107L, 105L), Library.books.map { it.id })
            Library.replace(Book(Made.book(5).put("readStatus", "READ")))
            restart()
            assertEquals("READ", Library.find(105)!!.status)
            assertEquals(listOf(107L, 105L), Library.books.map { it.id })
            Library.clear()
            restart()
            assertTrue(Library.books.isEmpty() && Library.shelves.isEmpty())
        } finally {
            server.close()
        }
    }

    /**
     * The shape as it is written down. As long as its fingerprint is this one, the app opens the
     * database that is already on a device.
     */
    private val shape =
        JSONObject(
                File("../shared/schemas/io.github.wotevu.bookcradle.core.CradleDatabase/4.json")
                    .readText()
            )
            .getJSONObject("database")

    @Test
    fun opensWhatIsAlreadyOnTheDevice() {
        assertEquals(4, shape.getInt("version"))
        assertEquals("8f651989ffba25e96d4d549112787129", shape.getString("identityHash"))
        runBlocking { Db.close() }
        app.deleteDatabase(Db.NAME)
        val path = app.getDatabasePath(Db.NAME).also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            val tables = shape.getJSONArray("entities")
            for (n in 0 until tables.length()) tables.getJSONObject(n).let { t ->
                val name = t.getString("tableName")
                fun make(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", name))
                make(t.getString("createSql"))
                t.optJSONArray("indices")?.let { l ->
                    for (k in 0 until l.length()) make(l.getJSONObject(k).getString("createSql"))
                }
            }
            shape.getJSONArray("setupQueries").let { q ->
                for (n in 0 until q.length()) db.execSQL(q.getString(n))
            }
            db.execSQL(
                "INSERT INTO places VALUES (101, 2, 140, 12.5, 'epubcfi(/6/6!/4/2)', 't/c2.xhtml', 1000, 1)"
            )
            db.execSQL("INSERT INTO reading_days VALUES ('2026-03-09', 101, 120, 1710, 12.5)")
            db.execSQL("INSERT INTO marks VALUES (6, -1, 'BOOKMARK', 'x', '{}', 7)")
            db.execSQL("DELETE FROM marks")
            db.version = 4
        }
        openAll()
        assertEquals(sent, Places.of(101))
        assertEquals(120L, Stats.days().single().seconds)
        assertTrue(Stats.sittings().isEmpty())
        // The number of a deleted row is not given out again.
        assertEquals(7L, LocalMarks.add(-1, MarkRow.BOOKMARK, "y", JSONObject()))
        restart()
        assertEquals("y", LocalMarks.of(-1).single().cfi)
    }

    /** Oldest first. */
    @Test
    fun reportsAreKept() =
        runBlocking<Unit> {
            openAll()
            val b = Library.read(JSONArray(listOf(Made.book(1))).toString())[0]
            Reports.add(b, 500, 900, 1f, 2f)
            Reports.add(b, 100, 400, 0f, 1f)
            restart()
            assertEquals(
                listOf(100L to 400L, 500L to 900L),
                Reports.waiting().map { it.started to it.ended },
            )
            assertEquals("EPUB", Reports.waiting()[0].type)
        }

    @Test
    fun sittingsAreKept() {
        openAll()
        val at = LocalDateTime(2026, 3, 9, 23, 58)
        Stats.add(1, 60, 600, 1f, at)
        Stats.add(1, 240, 2400, 2f, at.plusMinutes(4), heard = true)
        val before = Stats.sittings()
        assertEquals(listOf(day, day.plusDays(1)), before.map { it.date })
        assertEquals(listOf(day, day), before.map { it.night })
        assertEquals(listOf(180L to 120L, 120L to 120L), before.map { it.seconds to it.heard })
        restart()
        assertEquals(before, Stats.sittings())
        Stats.clear()
        restart()
        assertTrue(Stats.sittings().isEmpty())
    }
}
