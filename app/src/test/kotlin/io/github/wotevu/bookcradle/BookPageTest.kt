package io.github.wotevu.bookcradle

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.book.*
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.time.millis
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The page of a book, the series, and the pages to change, find and compare details, against a
 * pretend server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class BookPageTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = BookServer()
    private var scenario: ActivityScenario<ShellActivity>? = null

    @Before
    fun before() {
        Shown.library()
        server.start()
        server.likeThePictures()
    }

    @After
    fun after() {
        scenario?.close()
        server.close()
        Session.open = null
        Covers.source = null
        Keep.forget()
    }

    /** What passed by at the lower edge since the last look. */
    private fun ShellViewModel.heard(): List<String> =
        ArrayList<String>().also { l ->
            runBlocking {
                withTimeoutOrNull(50) {
                    messages.collect { l += it.said ?: say(it.text, *it.with) }
                }
            }
        }

    private fun page(shell: ShellViewModel = ShellViewModel(), id: Long = Shown.OPEN) =
        BookViewModel(id, shell) { Shown.EVENING }.also { it.refresh() }

    private val BookViewModel.now
        get() = state.value

    private fun signOut() {
        Keep.forget()
        server.asked.clear()
    }

    // ---- The page of a book: asking

    @Test
    fun whatThePhoneKnowsIsThereBeforeAnyAnswer() {
        val later = ArrayDeque<suspend () -> Unit>()
        Work.start = { later += it }
        val vm = page()
        val s = vm.now
        assertEquals("Salt and Starlight", s.item!!.title)
        assertTrue(s.asking)
        assertEquals(46f, s.item!!.percent)
        assertTrue(s.reading.seconds > 0)
        assertEquals(7, s.series!!.books)
        assertTrue(
            listOf(s.sessions, s.marks, s.notes, s.reviews, s.similar).all { it is Part.Waiting }
        )
        assertFalse("nothing is offered before the server has said so", s.may.mayEditDetails)
        while (later.isNotEmpty()) runBlocking { later.removeFirst()() }
        val t = vm.now
        assertFalse(t.asking)
        assertTrue(t.may.mayEditDetails)
        assertEquals(3, t.marks.value!!.size)
        assertEquals(1, t.notes.value!!.size)
        assertEquals(3, t.reviews.value!!.size)
        assertEquals(listOf(110L, 102L, 108L, 113L), t.similar.value!!.map { it.id })
        assertEquals(2, t.files.size)
        assertEquals(4, t.rating)
    }

    @Test
    fun nothingThereIsNotAFailure() {
        server.notes.clear()
        server.marks = JSONArray()
        server.bookmarks = JSONArray()
        server.reviews = ""
        server.sessions = JSONArray()
        server.similarOn = false
        Stats.clear()
        val s = page().now
        assertEquals(emptyList<Any>(), s.marks.value)
        assertEquals(emptyList<Any>(), s.notes.value)
        assertEquals(emptyList<Any>(), s.reviews.value)
        assertEquals(0, s.reading.sessions)
        assertEquals(0L, s.reading.seconds)
        assertTrue("switched off on the server", s.similar is Part.Here && s.similar.value == null)
    }

    @Test
    fun onePartThatFailsLeavesTheOthersAlone() {
        val parts =
            listOf<Pair<String, (BookPageState) -> Part<*>>>(
                "/reading-sessions/" to { it.sessions },
                "/annotations/" to { it.marks },
                "/book-notes/" to { it.notes },
                "/reviews/" to { it.reviews },
                "/recommendations" to { it.similar },
            )
        for ((path, part) in parts) {
            server.fails = { if (path in it) 500 else 0 }
            val vm = page()
            assertEquals(path, Part.Failed("Not for you"), part(vm.now))
            assertEquals(path, 1, parts.count { it.second(vm.now) is Part.Failed })
            assertNotNull(vm.now.item)
            server.fails = { 0 }
            vm.refresh()
            assertTrue(path, part(vm.now) is Part.Here)
        }
    }

    @Test
    fun whatWasHereStaysWhenTheNextLookFails() {
        val vm = page()
        server.fails = { 502 }
        vm.refresh()
        val s = vm.now
        assertNotNull(s.trouble)
        assertEquals("Salt and Starlight", s.item!!.title)
        assertEquals(3, s.reviews.value!!.size)
        assertTrue((s.reviews as Part.Here).old)
        assertTrue((s.sessions as Part.Here).old)
    }

    @Test
    fun aBookOnlyTheServerKnows() {
        Library.clear()
        val s = page().now
        assertEquals("Salt and Starlight", s.item!!.title)
        assertNull(s.trouble)
        server.fails = { if (it.endsWith("/books/104")) 404 else 0 }
        assertNull(page().now.item)
    }

    @Test
    fun anEndedSignInIsSaidOnce() {
        val shell = ShellViewModel()
        server.fails = { 401 }
        val vm = page(shell)
        assertEquals(listOf("Please sign in again"), shell.heard())
        assertFalse(vm.now.signedIn)
        assertEquals(Part.NoServer, vm.now.reviews)
    }

    // ---- The page of a book: changing

    @Test
    fun aChangeGoesToTheServerAndItsAnswerIsShown() {
        val vm = page()
        vm.rate(5)
        assertEquals(10, server.books[104L]!!.getInt("personalRating"))
        assertEquals(5, vm.now.rating)
        assertEquals("the list too", 10, Library.find(104)!!.rating)
        vm.rate(0)
        assertEquals(0, vm.now.rating)
        vm.status("READ")
        assertEquals("READ", vm.now.status)
        assertTrue(vm.now.item!!.finished)
        vm.finishedOn(LocalDate(2026, 12, 20))
        assertEquals(LocalDate(2026, 12, 20), vm.now.reading.finished)
        vm.status("PAUSED")
        assertEquals("PAUSED", vm.now.status)
        assertNull(vm.now.reading.finished)
        // Changed on the server's own page meanwhile.
        server.details().put("title", "Salt and Ice")
        vm.refresh()
        assertEquals("Salt and Ice", vm.now.item!!.title)
    }

    @Test
    fun aRefusedChangeLeavesThePageAsItIsOnTheServer() {
        val shell = ShellViewModel()
        val vm = page(shell)
        val before = vm.now
        server.fails = { if (it.startsWith("GET")) 0 else 403 }
        vm.rate(1)
        vm.status("ABANDONED")
        vm.show(BookSheet.Note(null))
        vm.draft = "Typed for nothing?"
        vm.saveNote(vm.draft, null)
        assertEquals(before.rating, vm.now.rating)
        assertEquals(before.status, vm.now.status)
        assertEquals(before.notes, vm.now.notes)
        assertFalse(vm.now.saving)
        assertEquals(List(3) { "Not for you" }, shell.heard())
        assertEquals("Typed for nothing?", vm.draft)
        assertNotNull("the words are still there", vm.sheet.value)
    }

    @Test
    fun notesAreAddedChangedAndDeleted() {
        val vm = page()
        vm.show(BookSheet.Note(null))
        vm.saveNote(" Ask about the coast. ", null)
        assertNull(vm.sheet.value)
        assertEquals(
            listOf("Read the third one again before the last.", "Ask about the coast."),
            vm.now.notes.value!!.map { it.content },
        )
        val n = vm.now.notes.value!!.last()
        vm.show(BookSheet.Note(n))
        assertEquals("Ask about the coast.", vm.draft)
        vm.saveNote("Ask about the map.", n)
        assertEquals("Ask about the map.", vm.now.notes.value!!.last().content)
        assertEquals(2, server.notes.size)
        vm.dropNote(vm.now.notes.value!!.last())
        assertEquals(1, vm.now.notes.value!!.size)
        vm.show(BookSheet.Note(null))
        assertEquals("what was changed before is not in a new note", "", vm.draft)
    }

    @Test
    fun reviewsThatCannotBeFetchedAnewStay() {
        val vm = page()
        server.fails = { if ("refresh" in it) 403 else 0 }
        vm.refreshReviews()
        assertEquals(3, vm.now.reviews.value!!.size)
        server.fails = { 0 }
        server.reviews = "[]"
        vm.refreshReviews()
        assertEquals(0, vm.now.reviews.value!!.size)
    }

    @Test
    fun aDownloadShowsAndCanBeTakenBack() =
        runBlocking<Unit> {
            val vm = page()
            assertEquals(Copy.State.NONE, vm.now.copy.state)
            Copies.fetch(Api(Keep.server), Library.find(104)!!, kept = false)
            vm.refresh()
            assertEquals(Copy.State.CACHED, vm.now.copy.state)
            assertTrue(vm.now.item!!.onPhone)
            vm.keep()
            vm.refresh()
            assertEquals(Copy.State.KEPT, vm.now.copy.state)
            vm.remove()
            vm.refresh()
            assertEquals(Copy.State.NONE, vm.now.copy.state)
        }

    // ---- Without a server

    @Test
    fun aFileOfThePhoneAsksNobody() {
        val id = Files.book(MadeEpub.write(File(app.filesDir, "own/lantern.epub"), MadeEpub.two)).id
        Files.moved(id, 34f)
        Stats.add(id, 1800, 40000, 34f, LocalDate(2026, 12, 28))
        Marks(id, null, here = true).add(
            "epubcfi(/6/2!/4)",
            "Rain on the harbor.",
            Mark.colors[0],
            Mark.FILLED,
            "",
            "One",
        ) {
            throw it
        }
        for (signedIn in listOf(true, false)) {
            if (!signedIn) Keep.forget()
            server.asked.clear()
            val s = page(id = id).now
            assertEquals(emptyList<String>(), server.asked.toList())
            assertFalse(s.asking)
            assertNull(s.trouble)
            assertFalse(s.may.mayEditDetails)
            assertEquals("The Lantern Keeper", s.item!!.title)
            assertTrue(s.item!!.onPhone)
            assertTrue(s.item!!.book.description.contains("Lamps"))
            assertEquals(1800L, s.reading.seconds)
            assertNull(s.reading.sessions)
            assertEquals(1, s.reading.lines.size)
            assertEquals("Rain on the harbor.", s.marks.value!!.single().text)
            assertTrue(s.own!!.path.endsWith("lantern.epub"))
            assertEquals(Part.NoServer, s.notes)
            assertEquals(Part.NoServer, s.reviews)
            assertEquals(Part.NoServer, s.similar)
        }
    }

    @Test
    fun aStoredBookSignedOutAsksNobody() =
        runBlocking<Unit> {
            Copies.fetch(Api(Keep.server), Library.find(104)!!, kept = true)
            Library.clear()
            signOut()
            val vm = page()
            val s = vm.now
            assertEquals("Salt and Starlight", s.item!!.title)
            assertEquals(Copy.State.KEPT, s.copy.state)
            assertFalse(s.signedIn)
            assertFalse(s.asking)
            assertTrue(s.reading.seconds > 0)
            assertTrue(
                listOf(s.sessions, s.marks, s.notes, s.reviews, s.similar).all {
                    it == Part.NoServer
                }
            )
            vm.rate(5)
            vm.status("READ")
            vm.saveNote("x", null)
            vm.fetchDetails()
            vm.refreshReviews()
            vm.shown()
            assertEquals(Part.NoServer, EditViewModel(104, ShellViewModel()).state.value.loaded)
            assertEquals(Part.NoServer, FindViewModel(104, ShellViewModel()).state.value.loaded)
            assertEquals(emptyList<String>(), server.asked.toList())
        }

    // ---- Reading

    private fun session(at: String, seconds: Long) =
        ReadingSession(
            1,
            5,
            null,
            "EPUB",
            LocalDateTime.parse(at).millis(TimeZone.UTC),
            null,
            seconds,
            10.0,
            12.0,
            null,
            null,
            null,
            null,
        )

    private fun reading(
        sessions: List<ReadingSession>?,
        waiting: List<ReportRow> = emptyList(),
        percent: Float = 50f,
        done: Boolean = false,
        left: Int? = null,
    ) = Reading.of(5, sessions, waiting, percent, null, done, left, Shown.EVENING, TimeZone.UTC)

    private fun day(d: Int) = LocalDate(2026, 12, d)

    @Test
    fun nothingIsCountedTwiceAndNothingIsLost() {
        Stats.clear()
        Stats.add(5, 1200, 10000, 40f, day(28))
        Stats.add(5, 600, 5000, 45f, day(20))
        // The 28th was reported by this phone and read further on another device; the 20th never
        // reached the server; the 27th was read elsewhere.
        val r =
            reading(
                listOf(
                    session("2026-12-28T20:00:00", 1200),
                    session("2026-12-28T21:00:00", 300),
                    session("2026-12-27T20:00:00", 900),
                )
            )
        assertEquals(1500L + 900 + 600, r.seconds)
        assertEquals(3, r.sessions)
        assertEquals(4, r.lines.size)
        assertEquals(day(20), r.lines.last().date)
        assertNull(r.lines.last().start)
        assertEquals(day(20), r.started)
        assertEquals(1500L, r.days[12])
        assertEquals(0L, r.days[13])
        assertEquals((15000 / 5.7 / 30).toInt(), r.words)
        // Without an answer the phone's own count stands.
        reading(null).let {
            assertEquals(1800L, it.seconds)
            assertNull(it.sessions)
            assertEquals(2, it.lines.size)
        }
    }

    @Test
    fun aNightThatCrossesMidnightBelongsToBothDays() {
        Stats.clear()
        Stats.add(5, 1800, 9000, 40f, day(27))
        Stats.add(5, 1800, 9000, 42f, day(28))
        val r = reading(listOf(session("2026-12-27T23:30:00", 3600)))
        assertEquals(3600L, r.seconds)
        assertEquals(1, r.lines.size)
        assertEquals(1800L, r.days[11])
        assertEquals(1800L, r.days[12])
    }

    @Test
    fun whatIsNotSentYetIsShownAsSuch() {
        Stats.clear()
        val at = LocalDateTime(2026, 12, 29, 20, 0).millis(TimeZone.UTC)
        val r =
            reading(
                emptyList(),
                listOf(
                    ReportRow(1, 5, "EPUB", at, at + 600_000, 1f, 2f),
                    ReportRow(2, 6, "EPUB", at, at + 600_000, 1f, 2f),
                ),
            )
        assertEquals(600L, r.seconds)
        assertTrue(r.lines.single().waiting)
    }

    @Test
    fun thePaceIsOnlySaidWhenThereIsOne() {
        Stats.clear()
        Stats.add(5, 3600, 30000, 50f, day(29))
        Stats.add(5, 3600, 30000, 50f, day(28))
        assertEquals("an hour a day, two hours left", day(31), reading(null, left = 120).finishBy)
        assertEquals("as long as it took so far", day(31), reading(null).finishBy)
        assertNull(reading(null, done = true).finishBy)
        assertNull(reading(null, percent = 0f, left = 600).finishBy)
        Stats.clear()
        assertNull(reading(null, left = 120).finishBy)
    }

    // ---- The series

    @Test
    fun aSeriesIsInOrderWithItsGaps() =
        runBlocking<Unit> {
            page()
            val s = SeriesPageState.of("Tales of the Harbor")!!
            assertEquals(listOf("1", "2", "3", "4", "5", "6", "7"), s.places.map { it.number })
            assertNull(s.places[6].item)
            assertEquals(7, s.books)
            assertEquals(2, s.finished)
            assertEquals(104L, s.current)
            assertEquals(112L, s.next)
            // Signed out there is no library to miss a book in.
            Copies.fetch(Api(Keep.server), Library.find(104)!!, kept = true)
            Library.clear()
            Keep.forget()
            assertEquals(
                listOf("3"),
                SeriesPageState.of("Tales of the Harbor")!!.places.map { it.number },
            )
            assertNull(SeriesPageState.of(""))
            assertNull(SeriesPageState.of("Unheard of"))
        }

    @Test
    fun inARowOfOneSeriesOnlyWhatTellsTheBooksApartIsNamed() {
        assertEquals(
            "Part 1 Vol. 2",
            apart("Tales of the Harbor Part 1 Vol. 2", "Tales of the Harbor"),
        )
        assertEquals(
            "The Lantern Keeper",
            apart("Tales of the Harbor: The Lantern Keeper", "tales of the harbor"),
        )
        // A bare number is on the cover already, and a title of its own stays whole.
        assertEquals("Tales of the Harbor 2", apart("Tales of the Harbor 2", "Tales of the Harbor"))
        assertEquals("Tales of the Harbor", apart("Tales of the Harbor", "Tales of the Harbor"))
        assertEquals("Thirteen Bells", apart("Thirteen Bells", "Tales of the Harbor"))
        assertEquals("Thirteen Bells", apart("Thirteen Bells", ""))
    }

    @Test
    fun severalBooksAreMarkedAtOnce() {
        val vm = SeriesViewModel("Tales of the Harbor", ShellViewModel())
        vm.pick(true)
        vm.pick(104)
        vm.pick(112)
        vm.pick(111)
        vm.pick(111)
        vm.mark("READ")
        assertEquals(
            JSONArray(listOf(104, 112)).toString(),
            JSONObject(server.asked.single { "books/status" in it }.substringAfter("status "))
                .getJSONArray("bookIds")
                .toString(),
        )
        assertNull(vm.state.value.picked)
        assertEquals(4, vm.state.value.series!!.finished)
        assertEquals(111L, vm.state.value.series!!.next)
    }

    // ---- Changing details

    private fun edit(shell: ShellViewModel = ShellViewModel()) = EditViewModel(104, shell)

    @Test
    fun onlyWhatWasChangedIsSent() {
        val before = JSONObject(server.details().toString())
        val vm = edit()
        var done = false
        assertEquals(0, vm.state.value.changes.size)
        vm.type(Detail.SUBTITLE, Held("A tale of tides"))
        vm.type(Detail.AUTHORS, Held(listOf("Mira Holt", "Brandt, Teo")))
        vm.type(Detail.PAGES, Held("420"))
        assertEquals(3, vm.state.value.changes.size)
        vm.type(Detail.PAGES, Held("412"))
        assertEquals("typed back", 2, vm.state.value.changes.size)
        vm.save { done = true }
        assertTrue(done)
        val now = server.details()
        assertEquals("A tale of tides", now.getString("subtitle"))
        assertEquals(
            "a comma in a name is no second name",
            "[\"Mira Holt\",\"Brandt, Teo\"]",
            now.getJSONArray("authors").toString(),
        )
        assertEquals(before.getString("description"), now.getString("description"))
        assertEquals(before.getInt("pageCount"), now.getInt("pageCount"))
        assertEquals(listOf("Mira Holt", "Brandt, Teo"), Library.find(104)!!.authors)
    }

    @Test
    fun whatDoesNotFitIsNotSent() {
        val shell = ShellViewModel()
        val vm = edit(shell)
        var done = false
        for ((d, t) in
            listOf(
                Detail.PAGES to "many",
                Detail.PUBLISHED to "last spring",
                Detail.TITLE to "  ",
            )) {
            val old = vm.state.value.now.getValue(d)
            vm.type(d, Held(t))
            vm.save { done = true }
            assertEquals(d, vm.state.value.wrong)
            vm.type(d, old)
        }
        assertFalse(done)
        assertEquals(emptyList<String>(), server.changes)
        assertEquals(
            listOf("This value isn’t valid", "This value isn’t valid", "A book needs a title"),
            shell.heard(),
        )
    }

    @Test
    fun aRefusedSaveKeepsWhatWasTyped() {
        val shell = ShellViewModel()
        val vm = edit(shell)
        var done = false
        server.fails = { if (it.startsWith("PUT")) 403 else 0 }
        vm.type(Detail.PUBLISHER, Held("Tide House"))
        vm.save { done = true }
        assertFalse(done)
        assertFalse(vm.state.value.saving)
        assertEquals("Tide House", vm.state.value.now[Detail.PUBLISHER]!!.text)
        assertEquals("Harbor Press", Library.find(104)!!.details.getString("publisher"))
        assertEquals(listOf("Not for you"), shell.heard())
    }

    @Test
    fun aDetailTheServerKeepsIsSaid() {
        val shell = ShellViewModel()
        val vm = edit(shell)
        var done = false
        server.stubborn = setOf("title")
        vm.type(Detail.TITLE, Held("Sugar"))
        vm.type(Detail.PUBLISHER, Held("Tide House"))
        vm.save { done = true }
        assertFalse(done)
        assertEquals("Salt and Starlight", vm.state.value.now[Detail.TITLE]!!.text)
        assertEquals("Tide House", vm.state.value.now[Detail.PUBLISHER]!!.text)
        assertEquals(listOf("Saved, but the server didn’t change 1 of them"), shell.heard())
    }

    @Test
    fun locksAndCoversAreTheServersAtOnceAndKeepWhatIsTyped() {
        val vm = edit()
        assertEquals(setOf("title", "seriesName", "seriesNumber", "cover"), vm.state.value.locks)
        vm.type(Detail.SUBTITLE, Held("Half typed"))
        vm.lock("title")
        vm.lock("publisher")
        assertFalse(server.details().getBoolean("titleLocked"))
        assertTrue(server.details().getBoolean("publisherLocked"))
        assertEquals(
            setOf("publisher", "seriesName", "seriesNumber", "cover"),
            vm.state.value.locks,
        )
        vm.searchCovers()
        val c = vm.state.value.covers!!
        assertEquals(5, c.found.size)
        assertFalse(c.running)
        vm.coverFrom(c.found[1].url)
        assertTrue(server.asked.any { "from-url" in it && "cover1.png" in it })
        assertNull(vm.state.value.covers)
        assertEquals("Half typed", vm.state.value.now[Detail.SUBTITLE]!!.text)
        assertEquals(1, vm.state.value.changes.size)
    }

    @Test
    fun whoMayNotChangeDetailsIsToldSo() {
        server.rights = JSONObject()
        assertFalse(edit().state.value.may)
        assertFalse(page().now.may.mayEditDetails)
        val f = FindViewModel(104, ShellViewModel())
        assertFalse(f.state.value.may)
        assertTrue(server.asked.none { "prospective" in it || "providers" in it })
    }

    @Test
    fun descriptionsKeepTheirParagraphs() {
        assertEquals("One line & more", paragraphs("One line & more"))
        assertEquals(
            "<p>One &amp; two</p><p>Three<br>four</p>",
            paragraphs("One & two\n\nThree\nfour"),
        )
        assertEquals("One & two\n\nThree\nfour", plain(paragraphs("One & two\n\nThree\nfour")))
        assertEquals("Plain\n\nwords", plain("Plain\n\nwords"))
        assertEquals("5 < 6 & 7", plain("5 < 6 & 7"))
    }

    // ---- Finding and comparing

    private fun FindViewModel.row(d: Detail) = state.value.rows.first { it.id == d }

    @Test
    fun theSearchAsksTheSitesTheServerUses() {
        val vm = FindViewModel(104, ShellViewModel())
        val s = vm.state.value
        val ask =
            JSONObject(server.asked.single { "prospective" in it }.substringAfter("prospective "))
        assertEquals(
            "[\"GoodReads\",\"Google\",\"Hardcover\",\"Amazon\"]",
            ask.getJSONArray("providers").toString(),
        )
        assertEquals("Salt and Starlight", ask.getString("title"))
        assertEquals("Mira Holt", ask.getString("author"))
        assertEquals(3, s.results.found.size)
        assertFalse(s.results.running)
        assertEquals(listOf("Amazon"), s.silent)
        assertEquals("GoodReads", s.best!!.site)
        vm.only("Google")
        assertEquals(1, vm.state.value.shown.size)
        vm.site("Douban", true)
        vm.site("Google", false)
        vm.isbn("978-0-00-000000-2")
        vm.search()
        val again =
            JSONObject(server.asked.last { "prospective" in it }.substringAfter("prospective "))
        assertEquals(
            "[\"GoodReads\",\"Hardcover\",\"Amazon\",\"Douban\"]",
            again.getJSONArray("providers").toString(),
        )
        assertEquals("9780000000002", again.getString("isbn"))
        server.found = JSONArray()
        vm.search()
        assertEquals(0, vm.state.value.results.found.size)
        server.fails = { if ("prospective" in it) 500 else 0 }
        vm.search()
        assertNotNull(vm.state.value.results.failed)
    }

    /**
     * The book as it is before details are taken: no description, one genre, another number of
     * pages.
     */
    private fun poor() {
        server
            .details()
            .put("description", JSONObject.NULL)
            .put("categories", JSONArray(listOf("Fantasy")))
            .put("pageCount", 398)
            .put("seriesTotal", JSONObject.NULL)
    }

    @Test
    fun onlyWhatIsTickedIsTaken() {
        poor()
        val shell = ShellViewModel()
        val vm = FindViewModel(104, shell)
        vm.choose(vm.state.value.results.found[0])
        var done = false
        assertTrue(vm.row(Detail.TITLE).same)
        assertFalse(vm.row(Detail.GENRES).same)
        assertTrue(vm.row(Detail.SERIES).locked)
        assertEquals("what is missing, at first", setOf(Detail.DESCRIPTION), vm.state.value.taken)
        vm.take(vm.row(Detail.GENRES))
        vm.save { done = true }
        val d = server.details()
        assertTrue(done)
        assertEquals(3, d.getJSONArray("categories").length())
        assertTrue(d.getString("description").startsWith("The winter fleet"))
        assertEquals("not ticked", 398, d.getInt("pageCount"))
        assertTrue(d.isNull("seriesTotal"))
        assertTrue("no cover", server.asked.none { "cover/from-url" in it })
        assertEquals(listOf("Saved"), shell.heard())
        assertEquals(3, Library.find(104)!!.genres.size)
    }

    @Test
    fun everythingLeavesOutWhatIsLocked() {
        poor()
        val vm = FindViewModel(104, ShellViewModel())
        vm.choose(vm.state.value.results.found[0])
        vm.takeAll()
        assertEquals(setOf(Detail.DESCRIPTION, Detail.GENRES, Detail.PAGES), vm.state.value.taken)
        assertFalse("the cover is locked", vm.state.value.cover)
        vm.take(vm.row(Detail.SERIES))
        vm.takeCover()
        assertEquals(5, vm.state.value.ticked)
        vm.save {}
        assertEquals(7, server.details().getInt("seriesTotal"))
        assertTrue(server.asked.any { "cover/from-url" in it })
    }

    @Test
    fun aRefusedTakeChangesNothing() {
        poor()
        val shell = ShellViewModel()
        val vm = FindViewModel(104, shell)
        vm.choose(vm.state.value.results.found[0])
        server.fails = { if (it.startsWith("PUT")) 403 else 0 }
        var done = false
        vm.save { done = true }
        assertFalse(done)
        assertFalse(vm.state.value.saving)
        assertEquals(1, vm.state.value.ticked)
        assertTrue(server.details().isNull("description"))
        assertEquals(listOf("Not for you"), shell.heard())
    }

    // ---- Several books at once

    @Test
    fun severalBooksAreChangedTogether() {
        for ((id, genres) in
            mapOf(102L to listOf("Fantasy", "Cozy"), 109L to listOf("Fantasy"))) server
            .details(id)
            .put("categories", JSONArray(genres))
            .put("language", "en")
        Library.refresh(Api(Keep.server))
        val shell = ShellViewModel()
        val vm = ManyViewModel(listOf(102, 109), shell)
        assertEquals(listOf("Fantasy"), Many.common(vm.state.value.books, Detail.GENRES)!!.all)
        assertNull("they differ", Many.common(vm.state.value.books, Detail.AUTHORS))
        vm.wish(Detail.AUTHORS, Wish(Held(listOf("Mira Holt")), How.SET))
        vm.wish(Detail.GENRES, Wish(Held(listOf("Seafaring")), How.ADD))
        vm.wish(Detail.PUBLISHER, Wish(Held("Tide House"), How.SET))
        vm.wish(Detail.LANGUAGE, Wish(Held(""), How.EMPTY))
        // What does not fit is not sent.
        vm.wish(Detail.PUBLISHED, Wish(Held("last year"), How.SET))
        vm.save {}
        assertTrue(server.changes.isEmpty())
        assertEquals(Detail.PUBLISHED, vm.state.value.wrong)
        assertEquals(listOf("This value isn’t valid"), shell.heard())
        vm.wish(Detail.PUBLISHED, Many.start(Detail.PUBLISHED))
        var done = false
        vm.save { done = true }
        assertTrue(done)
        assertEquals(listOf("Saved in 2 of 2 books"), shell.heard())
        // Authors are replaced although genres are added, and only the chosen books change.
        assertEquals(2, server.changes.size)
        Library.find(102)!!.let {
            assertEquals(listOf("Mira Holt"), it.authors)
            assertEquals(listOf("Fantasy", "Cozy", "Seafaring"), it.genres)
            assertEquals("Tide House", it.details.getString("publisher"))
            assertTrue(it.details.isNull("language"))
        }
        assertFalse("Seafaring" in Library.find(103)!!.genres)
        // The server says nothing about a book it could not change; the app does.
        server.stubborn = setOf("109")
        val again = ManyViewModel(listOf(102, 109), shell)
        again.wish(Detail.TAGS, Wish(Held(listOf("Lamps")), How.ADD))
        again.save {}
        assertEquals(listOf("Saved in 1 of 2 books"), shell.heard())
    }

    /** Every book gets back what it had, not what its neighbour had. */
    @Test
    fun theLastEditOfSeveralBooksCanBeUndone() {
        val genres =
            mapOf(102L to listOf("Fantasy", "Cozy"), 109L to emptyList(), 103L to listOf("Epic"))
        for ((id, l) in genres) server
            .details(id)
            .put("categories", JSONArray(l))
            .put("publisher", if (id == 109L) JSONObject.NULL else "Press $id")
            .put("seriesTotal", if (id == 102L) 7 else JSONObject.NULL)
        Library.refresh(Api(Keep.server))
        val ids = genres.keys.toList()
        fun now() = ids.map { id ->
            server.details(id).let { d ->
                listOf("authors", "categories", "tags", "publisher", "seriesTotal").map {
                    d.opt(it).toString()
                }
            }
        }
        val before = now()
        val shell = ShellViewModel()
        fun edit(vararg w: Pair<Detail, Wish>) {
            val vm = ManyViewModel(ids, shell)
            w.forEach { (d, x) -> vm.wish(d, x) }
            vm.save {}
        }
        edit(
            Detail.AUTHORS to Wish(Held(listOf("Nobody")), How.SET),
            Detail.GENRES to Wish(Held(listOf("Wrong")), How.ADD),
            Detail.TAGS to Wish(Held(""), How.EMPTY),
            Detail.PUBLISHER to Wish(Held("Wrong House"), How.SET),
            Detail.TOTAL to Wish(Held("99"), How.SET),
        )
        assertNotEquals(before, now())
        // Also after the app was closed in between.
        ManyUndo.open()
        shell.heard()
        ManyUndo.run(shell)
        assertEquals(before, now())
        assertEquals(listOf("Old details are back in 3 of 3 books"), shell.heard())
        assertNull("once", ManyUndo.last.value)
        // What was changed again afterwards is not touched.
        edit(Detail.PUBLISHER to Wish(Held("Wrong House"), How.SET))
        server.details(103).put("publisher", "By hand")
        ManyUndo.run(shell)
        assertEquals("Press 102", server.details(102).getString("publisher"))
        assertTrue(server.details(109).isNull("publisher"))
        assertEquals("By hand", server.details(103).getString("publisher"))
        assertEquals("Old details are back in 2 of 3 books", shell.heard().last())
        // Another server has other books with these numbers.
        edit(Detail.PUBLISHER to Wish(Held("Wrong House"), How.SET))
        val sent = server.changes.size
        val here = Keep.server
        Keep.server = "http://127.0.0.1:1"
        ManyUndo.run(ShellViewModel())
        Keep.server = here
        assertEquals(sent, server.changes.size)
    }

    // ---- In the frame

    private fun start(): ShellActivity {
        scenario = ActivityScenario.launch(ShellActivity::class.java)
        lateinit var a: ShellActivity
        scenario!!.onActivity { a = it }
        screen.waitForIdle()
        return a
    }

    private fun back() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun button(s: String) = hasClickAction() and (hasText(s) or hasContentDescription(s))

    private fun tap(s: String) {
        screen.onAllNodes(button(s)).onLast().performClick()
        screen.waitForIdle()
    }

    private fun hold(s: String) {
        screen
            .onAllNodes(hasContentDescription(s, substring = true) and hasClickAction())
            .onFirst()
            .performScrollTo()
            .performTouchInput { longClick() }
        screen.waitForIdle()
    }

    private fun find(s: String) {
        screen
            .onAllNodes(hasScrollToNodeAction())
            .onFirst()
            .performScrollToNode(hasAnyDescendant(hasText(s)) or hasText(s))
        screen.waitForIdle()
    }

    @Test
    fun theHoldMenuLeadsToThePagesAndBack() {
        val a = start()
        hold("Salt and Starlight")
        tap("Book page")
        assertTrue(shown("Continue reading"))
        assertTrue(shown("TALES OF THE HARBOR · 3 OF 7"))
        assertFalse("Home is not behind it", shown("Book Cradle"))
        assertFalse(a.covered)
        tap("More")
        tap("Edit details")
        assertTrue(shown("Lock all"))
        assertFalse(a.covered)
        back()
        assertTrue(shown("Continue reading"))
        back()
        assertTrue("Home again", shown("Book Cradle"))
        hold("Salt and Starlight")
        tap("Edit details")
        assertTrue(shown("Lock all"))
        back()
        hold("Salt and Starlight")
        tap("Find details online")
        assertTrue(shown("Search again"))
        back()
        assertTrue(shown("Read aloud"))
    }

    @Test
    fun aMarkOpensTheReaderAtItsPlace() {
        start()
        hold("Salt and Starlight")
        tap("Book page")
        find("“A coast is only a promise the sea has not broken yet.”")
        screen
            .onAllNodes(hasText("A coast is only", substring = true) and hasClickAction())
            .onFirst()
            .performClick()
        screen.waitForIdle()
        val i = shadowOf(app).nextStartedActivity
        assertEquals(ReaderActivity::class.java.name, i.component!!.className)
        assertEquals(104L, i.getLongExtra("book", 0))
        assertEquals("epubcfi(/6/2!/4/2)", i.getStringExtra("cfi"))
    }

    @Test
    fun fromTheSearchToTheSavedBookAndBackToWhereItBegan() {
        poor()
        start()
        hold("Salt and Starlight")
        tap("Find details online")
        find("Salt and Starlight")
        screen
            .onAllNodes(
                hasText("Goodreads") and hasClickAction() and hasText("Mira Holt", substring = true)
            )
            .onFirst()
            .performClick()
        screen.waitForIdle()
        assertTrue(shown("Choose what to use"))
        tap("Use 1 selected")
        assertTrue(server.details().getString("description").startsWith("The winter fleet"))
        assertTrue(shown("Read aloud"))
        assertFalse(shown("Choose what to use"))
    }

    /** The server changes the details by itself, so that is said and asked before. */
    @Test
    fun askedBeforeTheServerFillsInDetails() {
        start()
        hold("Salt and Starlight")
        tap("Book page")
        fun asked() = server.changes.any { "tasks/start" in it }
        screen.onNode(hasContentDescription("More") and hasClickAction()).performClick()
        screen.waitForIdle()
        assertTrue(shown("See what is found and choose what to use"))
        tap("Fill in details automatically")
        assertTrue(shown("Fill in details automatically?"))
        assertFalse(asked())
        tap("Let me choose")
        assertFalse(asked())
        assertTrue("where one chooses", shown("Find details online"))
        back()
        screen.onNode(hasContentDescription("More") and hasClickAction()).performClick()
        screen.waitForIdle()
        tap("Fill in details automatically")
        tap("Fill in")
        assertTrue("${server.changes}", asked())
    }

    /** A swipe to the side goes on to the next section, and back. */
    @Test
    fun aSwipeGoesToTheNextSection() {
        start()
        hold("Salt and Starlight")
        tap("Book page")
        fun chosen(tab: String) =
            screen.onAllNodes(hasText(tab) and isSelectable()).fetchSemanticsNodes().any {
                it.config[SemanticsProperties.Selected]
            }
        fun swipe(left: Boolean) {
            screen.onRoot().performTouchInput {
                val y = height * .3f
                val a = Offset(width * .85f, y)
                val b = Offset(width * .15f, y)
                swipe(if (left) a else b, if (left) b else a, 200)
            }
            screen.waitForIdle()
        }
        assertTrue(chosen("Series"))
        swipe(left = true)
        assertTrue(chosen("About"))
        swipe(left = true)
        assertTrue(chosen("Notes"))
        swipe(left = false)
        assertTrue(chosen("About"))
    }

    @Test
    fun theDayOfTheEndCanBeSet() {
        server.books[104L]!!.put("readStatus", "READ").put("dateFinished", "2026-12-20T12:00:00Z")
        start()
        hold("Salt and Starlight")
        tap("Book page")
        tap("My reading")
        screen
            .onAllNodes(hasText("Finished 20 Dec", substring = true) and hasClickAction())
            .onFirst()
            .performScrollTo()
            .performClick()
        screen.waitForIdle()
        assertTrue(shown("Date finished"))
        tap("Save")
        assertTrue(
            "${server.changes}",
            server.changes.any { "books/progress" in it && "2026-12-20T" in it },
        )
    }

    @Test
    fun theSeriesAndTheSessionsHavePagesOfTheirOwn() {
        start()
        hold("Salt and Starlight")
        tap("Book page")
        tap("TALES OF THE HARBOR · 3 OF 7")
        assertTrue(shown("Continue book 3"))
        tap("Select books")
        assertTrue(shown("0 books"))
        back()
        assertTrue("Back ends the marking first", shown("Continue book 3") && shown("Select books"))
        back()
        tap("My reading")
        tap("All 5 sessions")
        assertTrue(shown("9% → 22%"))
        back()
        assertFalse(shown("9% → 22%"))
    }

    @Test
    fun leavingWithChangesAsksFirst() {
        start()
        hold("Salt and Starlight")
        tap("Edit details")
        screen.onNodeWithContentDescription("Subtitle").performTextInput("New")
        screen.waitForIdle()
        assertTrue(shown("Save 1 change"))
        back()
        assertTrue(shown("Discard 1 change?"))
        tap("Discard")
        assertFalse(shown("Discard 1 change?"))
        assertTrue(shown("Read aloud"))
        assertEquals(emptyList<String>(), server.changes)
    }

    @Test
    fun whoMayNotIsNotOffered() {
        server.rights = JSONObject()
        start()
        hold("Salt and Starlight")
        tap("Book page")
        find("Files")
        assertFalse(shown("Edit details"))
        assertFalse(shown("Fill in details automatically"))
        tap("More")
        assertFalse(shown("Edit details"))
        assertTrue(shown("Reading status"))
    }
}
