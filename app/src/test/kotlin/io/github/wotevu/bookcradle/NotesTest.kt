package io.github.wotevu.bookcradle

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.book.Part
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.notes.*
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.shell.ShellViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

/** The notebook of all books against a pretend server, without one, and signed out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class NotesTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = BookServer()
    private val shell by lazy { ShellViewModel() }
    private var scenario: ActivityScenario<ShellActivity>? = null

    @Before
    fun before() {
        Shown.library()
        server.start()
        server.likeThePictures()
        Notebook.open()
        server.marks.put(
            JSONObject()
                .put("id", 9)
                .put("bookId", 104)
                .put("cfi", "epubcfi(/6/4!/4/2)")
                .put("text", "Every clock in the harbor was wrong by the same minute.")
                .put("note", "")
                .put("color", "#FFA726")
                .put("style", "underline")
                .put("chapterTitle", "Chapter 2")
                .put("createdAt", "2026-12-10T21:00:00")
        )
    }

    @After
    fun after() {
        scenario?.close()
        server.close()
        Session.open = null
        Covers.source = null
        Keep.forget()
    }

    private fun notes(book: Long = 104, s: ShellViewModel = shell) =
        NotesViewModel(book, s).also { it.refresh() }

    private val NotesViewModel.now
        get() = state.value

    private val NotesViewModel.texts
        get() = now.shown.map { it.text }

    private fun ShellViewModel.heard(): List<String> =
        ArrayList<String>().also { l ->
            runBlocking {
                withTimeoutOrNull(50) {
                    messages.collect { l += it.said ?: say(it.text, *it.with) }
                }
            }
        }

    private fun entry(vm: NotesViewModel, part: String) = vm.now.shown.first { part in it.text }

    @Test
    fun everythingOfOneBook() {
        server.marks.put(
            JSONObject()
                .put("id", 11)
                .put("bookId", 101)
                .put("cfi", "epubcfi(/6/4!/4/2)")
                .put("text", "Of another book.")
                .put("note", "")
                .put("color", "#FFA726")
                .put("style", "underline")
                .put("chapterTitle", "Chapter 1")
                .put("createdAt", "2026-12-10T21:00:00")
        )
        shell.refresh()
        val vm = notes()
        val s = vm.now
        assertEquals(5, s.total)
        assertEquals(
            mapOf(Kind.HIGHLIGHT to 2, Kind.NOTE to 1, Kind.BOOKMARK to 1, Kind.ABOUT to 1),
            s.counts,
        )
        assertEquals("the newest first", s.shown.sortedByDescending { it.time }, s.shown)
        assertEquals("Salt and Starlight", s.title)
        assertFalse(s.asking)
        assertEquals(1, notes(101).now.total)
    }

    @Test
    fun filteringAndSearching() {
        shell.refresh()
        val vm = notes()
        vm.kind(Kind.BOOKMARK)
        assertEquals(listOf("The lighthouse keeper's tea"), vm.texts)
        vm.kind(Kind.BOOKMARK)
        assertEquals("a second tap takes it back", 5, vm.now.shown.size)
        val orange = Mark.color("#FFA726")
        vm.color(orange)
        assertEquals(2, vm.now.shown.size)
        assertEquals(mapOf(Kind.HIGHLIGHT to 2), vm.now.counts)
        vm.find("CLOCK")
        assertEquals("words and color together", 1, vm.now.shown.size)
        vm.color(orange)
        vm.find("whole book")
        assertEquals("in what was written on it", 1, vm.now.shown.size)
        vm.find("Read the third")
        assertEquals(Kind.ABOUT, vm.now.shown.single().kind)
        vm.find("nowhere")
        assertTrue(vm.now.shown.isEmpty())
        assertEquals(5, vm.now.total)
        assertTrue(vm.now.filtered)
        vm.all()
        assertEquals(5, vm.now.shown.size)
    }

    @Test
    fun aTapAsksForThePlace() {
        shell.refresh()
        val vm = notes()
        val went = ArrayList<Pair<Long, String>>()
        vm.place(entry(vm, "Every clock")) { b, c -> went += b to c }
        vm.place(entry(vm, "tea")) { b, c -> went += b to c }
        assertEquals(listOf(104L to "epubcfi(/6/4!/4/2)", 104L to "epubcfi(/6/8!/4/6)"), went)
        // Deleted elsewhere meanwhile, or not one of the marks that can be reached here: it says so
        // and opens nothing.
        server.marks = JSONArray()
        vm.place(entry(vm, "Every clock")) { b, c -> went += b to c }
        assertEquals(2, went.size)
        assertTrue(shell.heard().single().startsWith("Not found on your server"))
    }

    @Test
    fun changingANoteKeepsItsColourAndStyle() {
        shell.refresh()
        val vm = notes()
        val e = entry(vm, "Every clock")
        server.asked.clear()
        vm.show(NoteSheet.Write(e))
        assertEquals("", vm.draft)
        vm.write(e, " Which minute? ")
        val sent = JSONObject(server.changes.single().substringAfter("PUT /api/v1/annotations/9 "))
        assertEquals("Which minute?", sent.getString("note"))
        assertEquals("underline", sent.getString("style"))
        assertEquals("#FFA726", sent.getString("color"))
        entry(vm, "Every clock").let {
            assertEquals(Kind.NOTE, it.kind)
            assertEquals("Which minute?", it.note)
            vm.write(it, "")
        }
        assertEquals(
            "without words it is a highlight again",
            Kind.HIGHLIGHT,
            entry(vm, "Every clock").kind,
        )
        assertNull(vm.sheet.value)
        vm.write(entry(vm, "tea"), "Tea, third cup")
        assertTrue("Tea, third cup" in vm.texts)
        assertEquals("Tea, third cup", server.bookmarks.getJSONObject(0).getString("title"))
        val a = vm.now.shown.first { it.kind == Kind.ABOUT }
        vm.write(a, "Read it twice.")
        assertEquals("Read it twice.", server.notes.single().getString("content"))
        assertTrue("Read it twice." in vm.texts)
    }

    @Test
    fun aRefusedChangeChangesNothing() {
        shell.refresh()
        val vm = notes()
        val e = entry(vm, "Every clock")
        server.fails = { if (it.startsWith("GET")) 0 else 403 }
        vm.show(NoteSheet.Write(e))
        vm.draft = "Typed"
        vm.write(e, vm.draft)
        vm.drop(e)
        assertEquals(e, entry(vm, "Every clock"))
        assertEquals("Typed", vm.draft)
        assertEquals(listOf("Not for you", "Not for you"), shell.heard())
        assertFalse(vm.now.saving)
    }

    @Test
    fun deletingEachKind() {
        shell.refresh()
        val vm = notes()
        vm.drop(entry(vm, "Every clock"))
        vm.drop(entry(vm, "tea"))
        vm.drop(vm.now.shown.first { it.kind == Kind.ABOUT })
        assertEquals(
            listOf(
                "DELETE /api/v1/annotations/9",
                "DELETE /api/v1/bookmarks/7",
                "DELETE /api/v1/book-notes/60",
            ),
            server.changes.map { it.trim() },
        )
        assertEquals(2, vm.now.total)
        assertEquals(2, notes().now.total)
    }

    @Test
    fun aNewNoteAboutABook() {
        shell.refresh()
        val vm = notes(101)
        vm.show(NoteSheet.New(101))
        vm.new(101, " Ask Teo. ")
        assertEquals("Ask Teo.", server.notes.last().getString("content"))
        assertEquals(1, vm.now.total)
        vm.new(101, " ")
        assertEquals(2, server.notes.size)
    }

    @Test
    fun whatWasHereStaysWhenTheServerIsAway() {
        shell.refresh()
        notes()
        runBlocking { Db.flush() }
        server.fails = { 502 }
        val vm = notes()
        assertEquals(5, vm.now.total)
        assertTrue((vm.now.marks as Part.Here).old)
        assertFalse(vm.now.asking)
        // Also after a restart, from the file.
        Notebook.open()
        val later = notes()
        assertEquals(5, later.now.total)
        assertTrue((later.now.marks as Part.Here).old)
        // One of the two parts alone.
        server.fails = { if ("book-notes" in it) 500 else 0 }
        Notebook.open()
        File(app.filesDir, "notebook.json").delete()
        val part = notes()
        assertEquals(4, part.now.total)
        assertEquals(Part.Failed("Not for you"), part.now.about)
        assertTrue(part.now.marks is Part.Here)
    }

    @Test
    fun nothingWasEverMarked() {
        server.marks = JSONArray()
        server.bookmarks = JSONArray()
        server.notes.clear()
        shell.refresh()
        val s = notes().now
        assertEquals(0, s.total)
        assertTrue(s.marks is Part.Here)
    }

    private fun ownBook(): Long {
        val id = Files.book(MadeEpub.write(File(app.filesDir, "own/lantern.epub"), MadeEpub.two)).id
        Marks(id, null, here = true).run {
            add(
                "epubcfi(/6/2!/4)",
                "Rain on the harbor.",
                Mark.colors[0],
                Mark.WAVE,
                "",
                "Chapter 1",
            ) {}
            addBookmark("epubcfi(/6/2!/8)", "The stairs") {}
        }
        runBlocking { Db.flush() }
        return id
    }

    @Test
    fun signedOutOnlyThePhonesOwnAndNobodyIsAsked() {
        shell.refresh()
        notes()
        val id = ownBook()
        Keep.forget()
        S.noServer.set(true)
        server.asked.clear()
        val vm = notes(id, ShellViewModel())
        assertEquals(setOf("Rain on the harbor.", "The stairs"), vm.texts.toSet())
        assertEquals(Part.NoServer, vm.now.marks)
        assertFalse(
            "the server's words are not left lying about",
            File(app.filesDir, "notebook.json").exists(),
        )
        val went = ArrayList<Pair<Long, String>>()
        vm.place(entry(vm, "Rain")) { b, c -> went += b to c }
        assertEquals(listOf(id to "epubcfi(/6/2!/4)"), went)
        vm.write(entry(vm, "Rain"), "Still raining")
        runBlocking { Db.flush() }
        assertEquals("Still raining", entry(vm, "Rain").note)
        Marks.ofPhone()
            .map { it.second }
            .filterIsInstance<Mark>()
            .single()
            .let {
                assertEquals("Still raining", it.note)
                assertEquals("its style stays", Mark.WAVE, it.style)
            }
        vm.drop(entry(vm, "Rain"))
        vm.write(entry(vm, "stairs"), "The long stairs")
        assertEquals(listOf("The long stairs"), vm.texts)
        vm.refresh()
        assertEquals(emptyList<String>(), server.asked)
    }

    @Test
    fun asText() {
        shell.refresh()
        val t = Notebook.text(notes().now.shown)
        assertTrue(t.startsWith("Salt and Starlight\n\n"))
        assertTrue("Note: this is the whole book\n" in t)
        assertTrue("▪ The lighthouse keeper's tea" in t)
        assertTrue("Chapter 2\nEvery clock" in t)
    }

    // ---- In the frame

    /** Where the link on the page of the book leads. */
    private fun start() {
        scenario =
            ActivityScenario.launch(
                Intent(app, ShellActivity::class.java).putExtra("route", "book/104")
            )
        screen.waitForIdle()
        val link = hasText("All notes") and hasClickAction()
        screen
            .onAllNodes(
                hasScrollToNodeAction() and
                    SemanticsMatcher.keyIsDefined(
                        androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
                    )
            )
            .onFirst()
            .performScrollToNode(link)
        screen.onNode(link).performClick()
        screen.waitForIdle()
    }

    private fun shown(s: String) =
        screen
            .onAllNodesWithText(s, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun tap(m: SemanticsMatcher) {
        screen.onAllNodes(m and hasClickAction()).onFirst().performClick()
        screen.waitForIdle()
    }

    @Test
    fun fromThePageOfABookToThePlace() {
        start()
        assertTrue(shown("5 entries"))
        tap(hasText("Every clock", substring = true))
        shadowOf(app).nextStartedActivity!!.let {
            assertEquals(ReaderActivity::class.java.name, it.component!!.className)
            assertEquals(104L, it.getLongExtra("book", 0))
            assertEquals("epubcfi(/6/4!/4/2)", it.getStringExtra("cfi"))
        }
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
        assertFalse("back on the page of the book", shown("5 entries"))
    }

    @Test
    fun deletingAsksFirst() {
        start()
        tap(hasContentDescription("Options"))
        tap(hasText("Delete"))
        assertTrue(shown("This can’t be undone."))
        assertTrue(server.changes.isEmpty())
        tap(hasText("Cancel"))
        assertTrue(server.changes.isEmpty())
        tap(hasContentDescription("Options"))
        tap(hasText("Delete"))
        tap(hasText("Delete"))
        assertEquals(1, server.changes.size)
        assertTrue(shown("4 entries"))
    }
}
