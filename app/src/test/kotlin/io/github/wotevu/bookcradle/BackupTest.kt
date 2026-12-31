package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import io.github.wotevu.bookcradle.config.Backup
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.reader.*
import io.github.wotevu.bookcradle.reader.menu.LookPart
import io.github.wotevu.bookcradle.reader.menu.lookPanel
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.ui.Screen
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast

/**
 * Every import, export, backup and restore, from the real link to the bytes and back. Only
 * Android's own file picker is not there: the test answers it with a file of its own, through the
 * same activity result the picker would give.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class BackupTest {
    @get:org.junit.Rule val screen = createEmptyComposeRule()
    /** What the panels show is pressed here; the chapter list has its own windows. */
    private val p by lazy { Pressing(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var readerScreen: ActivityController<ReaderActivity>? = null
    private var files = 0

    @Before
    fun before() {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        Stores.library(listOf(Made.book(0)))
        S.lastBook.set(100)
        S.chaptersAtNew.set(false)
        S.askBeforeSpeak.set(false)
        Session.open = Session(Library.books[0], Made.contents, Made.source)
    }

    @After
    fun after() {
        Speaker.stop()
        Speaker.service = null
        Speaker.listeners.clear()
        Session.open = null
    }

    // ---- Driving the screens

    private fun idle() = ShadowLooper.idleMainLooper()

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private fun window() = ShadowDialog.getLatestDialog().window!!.decorView

    private fun click(v: View) {
        var x: View = v
        while (!x.hasOnClickListeners()) x = x.parent as View
        x.performClick()
        idle()
    }

    private fun pressable(v: View) =
        generateSequence(v) { it.parent as? View }.any { it.hasOnClickListeners() }

    /** A button by what it says; a title that says the same is passed over. */
    private fun find(where: View, text: String) =
        all(where).firstOrNull {
            it is TextView && it.text.toString().equals(text, true) && pressable(it)
        }
            ?: all(where).firstOrNull { it is TextView && it.text.toString() == text }
            ?: all(where).firstOrNull { it.contentDescription == text }

    private fun press(where: View, text: String) = click(find(where, text) ?: error("No \"$text\""))

    private fun press(text: String) = press(window(), text)

    private fun toast() = ShadowToast.getTextOfLatestToast()

    private fun reader(): ReaderActivity {
        readerScreen =
            Robolectric.buildActivity(
                    ReaderActivity::class.java,
                    Intent(app, ReaderActivity::class.java).putExtra("book", 100L),
                )
                .setup()
        idle()
        return readerScreen!!.get()
    }

    /** A page of the frame, where the same panels and file questions work as over a book. */
    private fun home(): Screen =
        Robolectric.buildActivity(ShellActivity::class.java).setup().get().also { idle() }

    private fun newFile(content: ByteArray? = null) =
        File(app.cacheDir, "picked-${++files}").also { f -> content?.let { f.writeBytes(it) } }

    /**
     * What the picker does once the reader has chosen: the address of the file comes back as the
     * result.
     */
    private fun answer(a: Activity, f: File) = answer(a, Uri.fromFile(f))

    private fun answer(a: Activity, u: Uri): Intent {
        val asked = shadowOf(a).nextStartedActivityForResult ?: error("No file was asked for")
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(u))
        idle()
        return asked.intent
    }

    // ---- Replacement lists

    private fun list(a: Screen, kind: Rules.Kind, all: Boolean = false) {
        Panels.names(a, all, kind)
        idle()
    }

    private fun exported(a: Screen, kind: Rules.Kind, all: Boolean = false): String {
        list(a, kind, all)
        p.press("Export")
        val f = newFile()
        val i = answer(a, f)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, i.action)
        assertEquals("replacements.txt", i.getStringExtra(Intent.EXTRA_TITLE))
        p.press("Cancel")
        return f.readText()
    }

    /** Import into the list, then Save (or Cancel). */
    private fun imported(
        a: Screen,
        kind: Rules.Kind,
        file: ByteArray,
        all: Boolean = false,
        end: String = "Save",
    ) {
        list(a, kind, all)
        p.press("Import")
        answer(a, newFile(file))
        p.press(end)
    }

    /** Lines the plain "from=to" form can carry. */
    private val simple =
        listOf(
            Rule("Mira", "Mara"),
            Rule("lamp ", ""),
            Rule(" Teo", " Theo "),
            Rule("[", ""),
            Rule("]", ""),
            Rule("...", ""),
            Rule("\"", ""),
            Rule("name", "a=b=c"),
            Rule("Ünï 名前 ☂", "имя"),
            Rule("\\[\\d+\\]", ""),
            Rule("(\\w+)-nim", "Master \$1"),
            Rule("*Mr. (K)", "C:\\x"),
            Rule("[TN]", ""),
        )
    /** Lines it cannot carry. */
    private val awkward =
        listOf(
            Rule("a=b", "c"),
            Rule("=", ""),
            Rule("\\d=\\d", "\$1\\"),
            Rule("tab\there", "x"),
            Rule("x", "one\ttwo"),
            Rule("y", "first\nsecond"),
            Rule("two\nlines", "z"),
            Rule("cr", "a\r\nb"),
        )

    @Test
    fun aSimpleListGoesOutAsPlainLines() {
        val a = reader()
        for (kind in Rules.Kind.entries) {
            Rules.save(kind, 100, simple)
            assertEquals(simple.joinToString("\n") { "${it.from}=${it.to}" }, exported(a, kind))
        }
    }

    private fun roundTrip(rules: List<Rule>) {
        val a = reader()
        for (kind in Rules.Kind.entries) for (all in listOf(false, true)) {
            val book = if (all) null else 100L
            Rules.save(kind, book, rules)
            val file = exported(a, kind, all)
            Rules.save(kind, book, emptyList())
            imported(a, kind, file.toByteArray(), all)
            assertEquals("$kind all=$all\n$file", rules, Rules.list(kind, book))
            assertEquals("${rules.size} added", toast())
            Rules.save(kind, book, emptyList())
        }
    }

    @Test fun simpleLinesComeBack() = roundTrip(simple)

    @Test fun awkwardLinesComeBack() = roundTrip(simple + awkward)

    @Test
    fun oneAwkwardLineComesBack() {
        for (r in
            awkward + Rule("\uFEFFmark", "") + Rule("[1]", "") + Rule("[]", "x")) assertEquals(
            listOf(r),
            Rules.read(Rules.file(listOf(r))),
        )
    }

    @Test
    fun twoThousandLines() {
        val many = List(2000) { Rule("word$it", if (it % 2 == 0) "" else "w $it") }
        val a = reader()
        Rules.save(Rules.Kind.PAGE, null, many)
        val file = exported(a, Rules.Kind.PAGE, all = true)
        Rules.save(Rules.Kind.PAGE, null, emptyList())
        imported(a, Rules.Kind.PAGE, file.toByteArray(), all = true)
        assertEquals(many, Rules.list(Rules.Kind.PAGE, null))
        Stores.restart()
        assertEquals(many, Rules.list(Rules.Kind.PAGE, null))
    }

    @Test
    fun anEmptyList() {
        val a = reader()
        assertEquals("", exported(a, Rules.Kind.PAGE))
        imported(a, Rules.Kind.PAGE, ByteArray(0))
        assertTrue(Rules.list(Rules.Kind.PAGE, 100).isEmpty())
        assertEquals("0 added", toast())
    }

    @Test
    fun byteOrderMarkAndWindowsLines() {
        val a = reader()
        imported(
            a,
            Rules.Kind.SPEECH,
            "\uFEFFone=1\r\ntwo = 2 \r\n\r\nno sign here\r\n=nothing\r\n[=\r\n".toByteArray(),
        )
        assertEquals(
            listOf(Rule("one", "1"), Rule("two ", " 2 "), Rule("[", "")),
            Rules.list(Rules.Kind.SPEECH, 100),
        )
    }

    /**
     * "[]=" looks like the start of the app's own form; the rest of the file must not be lost over
     * it.
     */
    @Test
    fun aFileThatStartsWithBrackets() {
        assertEquals(listOf(Rule("[]", ""), Rule("a", "b")), Rules.read("[]=\na=b"))
        assertEquals(listOf(Rule("[]", ""), Rule("a", "]")), Rules.read("[]=\na=]"))
        assertEquals(emptyList<Rule>(), Rules.read("[]\n"))
    }

    @Test
    fun whatIsThereAlreadyIsNotAddedAgain() {
        val a = reader()
        Rules.save(Rules.Kind.PAGE, 100, listOf(Rule("a", "1"), Rule("b", "2")))
        imported(a, Rules.Kind.PAGE, "a=1\nc=3\nb=other".toByteArray())
        assertEquals(
            listOf(Rule("a", "1"), Rule("b", "2"), Rule("c", "3"), Rule("b", "other")),
            Rules.list(Rules.Kind.PAGE, 100),
        )
        assertEquals("2 added, 1 already in the list", toast())
        imported(a, Rules.Kind.PAGE, "a=1\nc=3\nb=other".toByteArray())
        assertEquals(4, Rules.list(Rules.Kind.PAGE, 100).size)
        assertEquals("0 added, 3 already in the list", toast())
        // The list for all books is another list: the same lines go in there.
        imported(a, Rules.Kind.PAGE, "a=1".toByteArray(), all = true)
        assertEquals(listOf(Rule("a", "1")), Rules.list(Rules.Kind.PAGE, null))
    }

    @Test
    fun anImportIsKeptOnlyWhenSaved() {
        val a = reader()
        imported(a, Rules.Kind.PAGE, "a=1".toByteArray(), end = "Cancel")
        assertTrue(Rules.list(Rules.Kind.PAGE, 100).isEmpty())
        // The tab that is open takes the lines.
        list(a, Rules.Kind.PAGE)
        p.press("All books")
        p.press("Import")
        answer(a, newFile("z=9".toByteArray()))
        p.press("Save")
        assertTrue(Rules.list(Rules.Kind.PAGE, 100).isEmpty())
        assertEquals(listOf(Rule("z", "9")), Rules.list(Rules.Kind.PAGE, null))
    }

    @Test
    fun aFileThatCannotBeOpened() {
        val a = reader()
        val gone = File(app.cacheDir, "not-there")
        list(a, Rules.Kind.PAGE)
        p.press("Import")
        answer(a, gone)
        assertTrue(toast(), toast().startsWith("This file could not be read"))
        themes(a)
        p.press("Import")
        answer(a, gone)
        assertEquals("This file could not be read", toast())
        a.popAll()
        org.robolectric.shadows.ShadowToast.reset()
        restore(a, gone)
        assertEquals("This file could not be read", toast())
        assertNull(restored)
    }

    // ---- Themes

    private fun themes(a: Screen) {
        a.popAll()
        a.lookPanel(LookPart.THEMES)
        p.idle()
    }

    private fun themesOut(a: Screen): String {
        themes(a)
        p.press("Export")
        val f = newFile()
        answer(a, f)
        return f.readText()
    }

    private fun themesIn(a: Screen, file: String) {
        themes(a)
        p.press("Import")
        answer(a, newFile(file.toByteArray()))
    }

    @Test
    fun noThemesOfOnesOwn() {
        val a = home()
        val file = themesOut(a)
        assertEquals(0, JSONArray(file).length())
        themesIn(a, file)
        assertEquals("0 sets of page colors added", toast())
        assertEquals("", S.themes())
    }

    @Test
    fun themesComeBackAndOnce() {
        val a = home()
        S.fontSize.set(23.5f)
        S.fontName.set("Literata")
        S.marginLeft.set(31)
        Themes.save(Themes.current("Mine ✓ = 1"))
        val file = themesOut(a)
        S.themes.set("")
        S.fontSize.reset()
        S.fontName.reset()
        S.marginLeft.reset()
        themesIn(a, "\uFEFF$file")
        themesIn(a, file)
        assertEquals(
            listOf("Mine ✓ = 1"),
            Themes.list().map { it.name }.filter { it.startsWith("Mine") },
        )
        assertEquals(1, JSONArray(S.themes()).length())
        S.themeColorsOnly.set(false)
        Themes.apply("Mine ✓ = 1")
        assertEquals(23.5f, S.fontSize(), 0f)
        assertEquals("Literata", S.fontName())
        assertEquals(31, S.marginLeft())
    }

    @Test
    fun aThemeWithThingsThisPhoneDoesNotHave() {
        val a = reader()
        val all =
            JSONObject()
                .put("fontName", "No Such Font")
                .put("texture", "file:gone.img")
                .put("fontSize", "large")
                .put("bold", 3)
                .put("flip", 2)
                .put("unheard", true)
        themesIn(
            a,
            JSONArray(listOf(Theme("Strange", -1, -16777216, "file:gone.img", all).write()))
                .toString(),
        )
        themes(a)
        assertTrue(p.shows("Strange"))
        S.themeColorsOnly.set(false)
        p.press("Strange")
        assertEquals("Strange", S.theme())
        assertEquals("No Such Font", S.fontName())
        // Values of the wrong kind are left alone instead of breaking the next read.
        assertEquals(S.fontSize.default, S.fontSize(), 0f)
        assertEquals(false, S.bold())
        assertEquals(2, S.flip())
        readerScreen!!.pause().resume()
        idle()
        a.reader!!.rebuild()
        idle()
        assertNotNull(a.page.page)
    }

    @Test
    fun notAThemeFile() {
        val a = home()
        for (bad in listOf("hello", "{}", "[1,2]", "[{\"name\":\"half\"}]")) {
            themesIn(a, bad)
            assertEquals(bad, "This file has no page colors in it", toast())
        }
        assertEquals("", S.themes())
    }

    // ---- Backup and restore

    private val speech = listOf(Rule("SPEECH", "x=y"), Rule("z ", ""))

    private fun fill() {
        S.fontSize.set(21.5f)
        S.italicSkew.set(-0.3f)
        S.indentSize.set(3f)
        S.longTapTime.set(0.6f)
        S.marginLeft.set(0)
        S.bold.set(true)
        S.speed.set(31)
        S.nameRegex.set(false)
        S.speechRegex.set(true)
        S.remindAtText.set("Sleep = now\n☾")
        S.lastBook.set(123456789012L)
        Themes.save(Themes.current("Mine"))
        Themes.drop("Rose")
        Rules.save(Rules.Kind.PAGE, null, simple)
        Rules.save(Rules.Kind.PAGE, 100, awkward)
        Rules.save(Rules.Kind.PAGE, 7, listOf(Rule("g", "h")))
        Rules.save(Rules.Kind.SPEECH, null, speech)
        Rules.save(Rules.Kind.SPEECH, 100, listOf(Rule("s", "t")))
    }

    private fun checkFilled() {
        assertEquals(21.5f, S.fontSize(), 0f)
        assertEquals(-0.3f, S.italicSkew(), 0f)
        assertEquals(3f, S.indentSize(), 0f)
        assertEquals(0.6f, S.longTapTime(), 0f)
        assertEquals(0, S.marginLeft())
        assertTrue(S.bold())
        assertEquals(31, S.speed())
        assertFalse(S.nameRegex())
        assertTrue(S.speechRegex())
        assertEquals("Sleep = now\n☾", S.remindAtText())
        assertEquals(123456789012L, S.lastBook())
        assertTrue(Themes.list().any { it.name == "Mine" })
        assertFalse(Themes.list().any { it.name == "Rose" })
        assertEquals(simple, Rules.list(Rules.Kind.PAGE, null))
        assertEquals(awkward, Rules.list(Rules.Kind.PAGE, 100))
        assertEquals(listOf(Rule("g", "h")), Rules.list(Rules.Kind.PAGE, 7))
        assertEquals(speech, Rules.list(Rules.Kind.SPEECH, null))
        assertEquals(listOf(Rule("s", "t")), Rules.list(Rules.Kind.SPEECH, 100))
    }

    /**
     * The settings page asks for the file in the same way; what it shows around that is tried in
     * SettingsTest.
     */
    private fun backup(a: Screen): String {
        a.popAll()
        a.save(Backup.name(), "application/json", Backup::write)
        val f = newFile()
        val i = answer(a, f)
        assertEquals("application/json", i.type)
        assertTrue(
            i.getStringExtra(Intent.EXTRA_TITLE)!!.matches(
                Regex("book-cradle-\\d{4}-\\d\\d-\\d\\d\\.json")
            )
        )
        assertEquals("Saved", toast())
        return f.readText()
    }

    /** Whether the last file was a backup; null while none was read. */
    private var restored: Boolean? = null

    private fun restore(a: Screen, file: String, confirm: Boolean = true) =
        restore(a, newFile(file.toByteArray()), confirm)

    private fun restore(a: Screen, file: File, confirm: Boolean = true) {
        a.popAll()
        restored = null
        a.pick("*/*") { f ->
            val read = Backup.read(f.bytes)
            restored = read != null
            if (confirm) read?.put()
        }
        answer(a, file)
    }

    private fun freshPhone() {
        runBlocking { Db.close() }
        app.deleteDatabase(Db.NAME)
        S.store.clear()
        Stores.restart()
        assertTrue(Rules.list(Rules.Kind.PAGE, null).isEmpty())
        assertEquals(0L, S.lastBook())
    }

    @Test
    fun backupOntoAFreshPhone() {
        fill()
        val file = backup(home())
        assertFalse(file.contains("refresh"))
        assertEquals("Book Cradle", JSONObject(file).getString("app"))
        freshPhone()
        restore(home(), file)
        assertEquals(true, restored)
        checkFilled()
        S.open(app.kept("settings"))
        Stores.restart()
        checkFilled()
    }

    @Test
    fun restoreTakesBackWhatWasChangedAfterwards() {
        S.marginRight.set(4)
        val file = backup(home())
        // Everything here was as it came when the backup was made, so the backup does not name it.
        fill()
        S.marginRight.set(9)
        restore(home(), file)
        assertEquals(4, S.marginRight())
        assertEquals(S.fontSize.default, S.fontSize(), 0f)
        assertTrue(S.nameRegex())
        assertFalse(S.speechRegex())
        assertEquals("", S.themes())
        assertEquals("", S.themesGone())
        for (kind in Rules.Kind.entries) for (book in listOf(null, 7L, 100L)) assertTrue(
            Rules.list(kind, book).isEmpty()
        )
    }

    @Test
    fun cancelledRestoreChangesNothing() {
        val file = backup(home())
        fill()
        restore(home(), file, confirm = false)
        checkFilled()
    }

    @Test
    fun whatIsNotABackup() {
        fill()
        val a = home()
        val good = backup(a)
        fun damaged(change: JSONObject.() -> Unit) = JSONObject(good).apply(change).toString()
        val bad =
            listOf(
                "",
                "hello",
                "[]",
                "{}",
                "a=b\nc=d",
                good.take(good.length / 2),
                damaged { remove("rules") },
                damaged { remove("settings") },
                damaged { getJSONObject("rules").put("PAGE:all", "not a list") },
                damaged {
                    getJSONObject("rules").put("SPEECH:100", "[1]")
                    getJSONObject("settings").put("speed", 5)
                },
            )
        for (file in bad) {
            restore(a, file)
            assertEquals(file.take(80), false, restored)
            checkFilled()
        }
    }

    @Test
    fun aBackupWithAByteOrderMark() {
        fill()
        val file = backup(home())
        freshPhone()
        restore(home(), "\uFEFF" + file.replace("\n", "\r\n"))
        checkFilled()
    }

    /**
     * The shape a backup had while the lists were still in preferences: the same key names, every
     * list as text.
     */
    @Test
    fun aBackupFromBeforeTheDatabase() {
        val file =
            JSONObject()
                .put("app", "Book Cradle")
                .put(
                    "settings",
                    JSONObject().put("fontSize", 18).put("lastBook", 100).put("speed", 40),
                )
                .put(
                    "rules",
                    JSONObject()
                        .put("PAGE:all", "[[\"a\",\"b\"]]")
                        .put("SPEECH:100", "[[\"c \",\"\"]]")
                        .put("PAGE:9", "[]"),
                )
                .toString(1)
        freshPhone()
        restore(home(), file)
        assertEquals(18f, S.fontSize(), 0f)
        assertEquals(100L, S.lastBook())
        assertEquals(40, S.speed())
        assertEquals(listOf(Rule("a", "b")), Rules.list(Rules.Kind.PAGE, null))
        assertEquals(listOf(Rule("c ", "")), Rules.list(Rules.Kind.SPEECH, 100))
    }

    private val voiceBackup =
        JSONObject()
            .put("app", "Book Cradle")
            .put("settings", JSONObject())
            .put("rules", JSONObject().put("PAGE:all", Rules.write(listOf(Rule("lamps", "PIERS")))))
            .toString()

    @Test
    fun restoreFromTheOpenBook() {
        val a = reader()
        assertTrue("lamps" in a.page.chapter!!.text.toString())
        restore(a, voiceBackup)
        readerScreen!!.pause().resume()
        idle()
        // The chapter is made anew beside the test.
        repeat(100) {
            if ("lamps" in a.page.chapter!!.text) {
                Thread.sleep(10)
                screen.waitForIdle()
            }
        }
        val now = a.page.chapter!!.text.toString()
        assertTrue(now.take(200), "PIERS" in now)
        assertFalse("lamps" in now)
    }

    /** The voice reads on while the library is on the screen; what is restored there reaches it. */
    @Test
    fun restoreWhileTheVoiceReads() {
        val a = reader()
        a.act(Act.SPEAK)
        val i = shadowOf(app).nextStartedService
        Robolectric.buildService(SpeechService::class.java, i).create().startCommand(0, 1)
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        if (tts.spokenTextList.isEmpty()) tts.onInitListener.onInit(0)
        ShadowTextToSpeech.getLastTextToSpeechInstance().setOnUtteranceProgressListener(null)
        idle()
        assertTrue(tts.spokenTextList.joinToString(), tts.spokenTextList.any { 'e' in it })
        val library = home()
        readerScreen!!.pause().stop().destroy()
        val from = tts.spokenTextList.size
        // Every "e": wherever in the chapter the voice has got to.
        restore(library, voiceBackup.replace("lamps", "e"))
        val said = tts.spokenTextList.drop(from).joinToString(" | ")
        assertTrue(said, "PIERS" in said && 'e' !in said)
    }

    // ---- The other files that go out or come in

    @Test
    fun bookmarksOfTheOpenBook() {
        val a = reader()
        Session.open!!
            .marks
            .add("epubcfi(/6/2!/4/2)", "a highlighted line", 0, Mark.FILLED, "my note", "One", {})
        a.act(Act.BOOKMARKS)
        p.press("Share")
        p.press("Export to file")
        val f = newFile()
        val i = answer(a, f)
        assertEquals("text/plain", i.type)
        assertTrue(
            f.readText(),
            "“a highlighted line”" in f.readText() && "Note: my note" in f.readText(),
        )
    }
}

/** Stands in for the picker's side of a file: it has a name and can be opened. */
class Named : android.content.ContentProvider() {
    lateinit var file: File

    override fun onCreate() = true

    override fun query(
        u: Uri,
        columns: Array<out String>?,
        where: String?,
        args: Array<out String>?,
        order: String?,
    ) =
        android.database
            .MatrixCursor(arrayOf(android.provider.OpenableColumns.DISPLAY_NAME))
            .apply { addRow(arrayOf(u.lastPathSegment)) }

    override fun openFile(u: Uri, mode: String): android.os.ParcelFileDescriptor =
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(u: Uri): String? = null

    override fun insert(u: Uri, v: android.content.ContentValues?): Uri? = null

    override fun delete(u: Uri, where: String?, args: Array<out String>?) = 0

    override fun update(
        u: Uri,
        v: android.content.ContentValues?,
        where: String?,
        args: Array<out String>?,
    ) = 0
}
