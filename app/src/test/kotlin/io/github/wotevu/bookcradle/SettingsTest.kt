package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.config.*
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.reader.Zones
import io.github.wotevu.bookcradle.shell.ShellActivity
import java.io.File
import kotlinx.coroutines.runBlocking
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
 * The settings in the frame: every line stores what it says, the lines that wait for others, the
 * search, the map of taps and keys, backup, and the settings two screens shared.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class SettingsTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null
    private lateinit var a: ShellActivity

    @Before
    fun before() {
        Shown.library()
        runBlocking { Rules.open() }
    }

    @After
    fun after() {
        scenario?.close()
        Session.open = null
        Covers.source = null
        Keep.forget()
    }

    private fun open(page: Page? = null, line: String? = null) {
        scenario?.close()
        scenario = ActivityScenario.launch(ShellActivity.settings(app, page, line))
        scenario!!.onActivity {
            a = it
            shadowOf(it).setIsTaskRoot(false)
        }
        screen.waitForIdle()
    }

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun click(m: SemanticsMatcher) {
        val n = screen.onNode(m)
        if (
            screen
                .onAllNodes(m and hasAnyAncestor(hasScrollAction()))
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
            n.performScrollTo()
        n.performClick()
        screen.waitForIdle()
    }

    private fun tap(s: String) = click(hasText(s) and hasClickAction() and !hasSetTextAction())

    private fun inSheet(s: String) =
        click(hasText(s) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun square(s: String) {
        val n = screen.onAllNodes(hasContentDescription(s))[0]
        n.performScrollTo().performClick()
        screen.waitForIdle()
    }

    private fun back() {
        screen.runOnUiThread { a.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }

    private fun type(name: String, s: String) {
        screen.onNode(hasContentDescription(name) and hasSetTextAction()).performTextReplacement(s)
        screen.waitForIdle()
    }

    private fun slide(name: String, to: Float) {
        screen
            .onNode(hasContentDescription(name) and hasProgressBarRangeInfo())
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(to) }
        screen.waitForIdle()
    }

    private fun hasProgressBarRangeInfo() =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private fun word(id: org.jetbrains.compose.resources.StringResource) = say(id)

    // ---- The list of lines

    @Test
    fun everyLineHasAKeyOfItsOwnAndOnlyKnownSettings() {
        for (p in Page.entries) {
            val keys = Lines.of(p).flatMap { it.lines }.map { it.key }
            assertEquals(p.name, keys.size, keys.toSet().size)
        }
        // No setting stands in two places.
        val prefs = Lines.all.flatMap { it.setting.prefs }
        assertEquals(prefs.groupBy { it.key }.filter { it.value.size > 1 }.keys, emptySet<String>())
        for (l in Lines.all) for (u in l.setting.under) assertNotNull(
            "${l.setting.key} waits for ${u.key}",
            Lines.find(l.page, u.key),
        )
        // Every one of the controls is here, but for what the menus in a book have.
        assertEquals(
            setOf("orientation"),
            S.control.map { it.key }.toSet() - prefs.map { it.key }.toSet(),
        )
    }

    /** What a menu in a book or the Library can change has no second place here. */
    @Test
    fun nothingIsHereThatAMenuHas() {
        val code = File("../shared/src/commonMain/kotlin/io/github/wotevu/bookcradle")
        val menus =
            (File(code, "reader/menu").listFiles()!!.toList() +
                    listOf("shelves/Overs.kt", "shelves/Drops.kt").map { File(code, it) })
                .joinToString("") { it.readText() }
        val used =
            mapOf(
                // Its switch is needed for what hangs on it here.
                "tilt" to "Tilt to turn",
                // Only read there.
                "askAtStart" to "sheets close when the app is locked",
                "selectionButtons" to "the box over selected text",
                "tapZones" to "the first tip",
                "tapBookmark" to "the first tip",
            )
        val keys = Lines.all.flatMap { it.setting.prefs }.map { it.key }.toSet()
        assertEquals(
            used.keys,
            keys.filter { Regex("""\bS\.$it\b""").containsMatchIn(menus) }.toSet(),
        )
    }

    @Test
    fun everySwitchChangesItsSettingAndShowsIt() {
        for (p in Page.entries) {
            // Those that wait for others are there once all are on.
            for (l in Lines.of(p).flatMap { it.lines }) for (u in l.under) u.set(true)
            for (l in Lines.of(p)) for (s in l.lines.filterIsInstance<Setting.Switch>()) if (
                s.there()
            ) {
                for (u in s.under) u.set(true)
                open(p, s.key)
                val was = s.pref()
                val m = hasText(word(s.name)) and isToggleable()
                // Two halves of the day, or two kinds of lists, call theirs by the same name.
                val same =
                    Lines.of(p)
                        .filter { it.side == l.side }
                        .flatMap { it.lines }
                        .filter { it.name == s.name && it.shown && it.there() }
                val n = screen.onAllNodes(m)[same.indexOf(s)]
                n.performScrollTo().performClick()
                screen.waitForIdle()
                assertEquals("${p.name} ${s.key}", !was, s.pref())
                if (s.shown) {
                    n.assertIsToggleable()
                    assertEquals(
                        s.key,
                        if (was) androidx.compose.ui.state.ToggleableState.Off
                        else androidx.compose.ui.state.ToggleableState.On,
                        n.fetchSemanticsNode().config[SemanticsProperties.ToggleableState],
                    )
                }
                s.pref.set(was)
            }
        }
    }

    @Test
    fun numbersTimesAndWords() {
        open(Page.TAPS, S.shakeSense.key)
        slide("Sensitivity", 80f)
        assertEquals(80, S.shakeSense())
        click(hasText("80") and hasClickAction())
        type("Sensitivity", "101")
        screen.onNode(hasText("Save") and hasClickAction()).assertIsNotEnabled()
        type("Sensitivity", "33")
        inSheet("Save")
        assertEquals(33, S.shakeSense())
        open(Page.TAPS, S.longTapTime.key)
        slide("Long press duration", 62f)
        assertEquals("in whole steps", .6f, S.longTapTime(), .001f)
        open(Page.REMINDERS)
        S.remindAt.set(true)
        screen.waitForIdle()
        tap("Reminder time")
        assertTrue(shown("Save"))
        inSheet("Save")
        assertEquals("23:30", S.remindAtTime())
        tap("Set time reminder text")
        type("Set time reminder text", "Bed!")
        inSheet("Save")
        assertEquals("Bed!", S.remindAtText())
        assertTrue(shown("Bed!"))
        open(Page.WORDS)
        S.dictionary.set(2)
        screen.waitForIdle()
        tap("Address of the web page")
        type("Address of the web page", "https://words.example")
        assertTrue(shown("The address must contain %s where the word goes."))
        screen.onNode(hasText("Save") and hasClickAction()).assertIsNotEnabled()
        type("Address of the web page", "https://words.example/%s")
        inSheet("Save")
        assertEquals("https://words.example/%s", S.dictionaryUrl())
    }

    @Test
    fun dictionariesAreRemovedAndWanted() {
        MadeWords.coming()
        open(Page.WORDS)
        assertTrue(shown("62%"))
        tap("Get")
        assertEquals(setOf("wiktionary", "websters-1913"), Dictionaries.state.value.coming.keys)
        tap("62%")
        assertEquals(setOf("websters-1913"), Dictionaries.state.value.coming.keys)
        tap("WordNet")
        inSheet("Remove")
        assertTrue(Dictionaries.state.value.kept.isEmpty())
        tap("Search on Google")
        assertFalse(S.dictionaryGoogle())
    }

    @Test
    fun linesWaitForTheSwitchTheyBelongTo() {
        S.remindAt.set(false)
        open(Page.REMINDERS)
        assertFalse(shown("Reminder time"))
        click(hasText("Remind me at a set time") and isToggleable())
        assertTrue(shown("Reminder time"))
        S.remindAt.set(false)
        screen.waitForIdle()
        assertFalse(shown("Reminder time"))
        // What belongs to the server is there only with one.
        open(Page.STORED)
        assertTrue(shown("Wi-Fi only"))
        Keep.forget()
        open(Page.STORED)
        assertFalse(shown("Wi-Fi only"))
        assertTrue(shown("Sign in to a server"))
    }

    @Test
    fun undoAndAsItCame() {
        S.remindAt.set(true)
        open(Page.REMINDERS)
        assertFalse(shown("Undo changes"))
        assertTrue(shown("Reset to default"))
        click(hasText("Remind me to take a break") and isToggleable())
        click(hasText("Remind me at a set time") and isToggleable())
        assertNotEquals(S.remindLong.default, S.remindLong())
        tap("Undo changes")
        assertEquals(S.remindLong.default, S.remindLong())
        assertTrue(S.remindAt())
        assertFalse(shown("Undo changes"))
        S.fontSize.set(20f)
        tap("Reset to default")
        assertTrue("it asks first", S.remindAt())
        inSheet("Reset to default")
        assertFalse(S.remindAt())
        assertEquals("not of this page", 20f, S.fontSize(), 0f)
        assertFalse(shown("Reset to default"))
    }

    // ---- The search

    @Test
    fun theSearchFindsByNameAndByOtherWords() {
        fun find(s: String) = Lines.search(s) { word(it) }.map { it.setting.key }
        assertEquals("keyVolumeUp", find("volume up").first())
        assertTrue("theme" in find("AMOLED"))
        assertTrue("tapZones" !in find("grid") && "taps" in find("9 square grid"))
        assertTrue("signOut" in find("log out"))
        Keep.forget()
        assertFalse("signOut" in find("log out"))
        assertTrue(find("   ").isEmpty())
        assertTrue(find("zebra").isEmpty())
        // Every line can be found by its own name.
        for (l in Lines.all) if (l.setting.there())
            assertTrue(l.setting.key, l.setting.key in find(word(l.setting.name)))
    }

    @Test
    fun aFoundLineOpensItsPageWithTheLineInView() {
        open()
        type("Search settings", "arrow left")
        assertTrue(shown("Taps, swipes and keys › Keys"))
        tap("Arrow left")
        screen.onNode(hasText("Arrow left") and hasClickAction()).assertIsDisplayed()
        assertFalse(shown("Long press action"))
        back()
        assertTrue("the search is as it was", shown("Arrow left"))
        back()
        assertTrue(shown("Appearance"))
        // One that waits for a switch leads to the switch.
        S.deadEdge.set(false)
        type("Search settings", "disable touch bottom")
        tap("Bottom")
        screen.onNode(hasText("Ignore touches at the edges") and isToggleable()).assertIsDisplayed()
        back()
        type("Search settings", "zebra")
        assertTrue(shown("Nothing found"))
        open(Page.TAPS, S.tiltDown.key)
        assertTrue(shown("Tilt to turn pages"))
        back()
        assertTrue("opened for this page alone", a.isFinishing)
    }

    // ---- Taps, swipes and keys

    @Test
    fun theActionsAreAllThere() {
        assertEquals(33, Act.entries.size)
        val l = actGroups.flatMap { it.second }
        assertEquals(Act.entries.toSet(), l.toSet())
        assertEquals(33, l.size)
        assertEquals(33, l.map { word(it.words.name) }.toSet().size)
    }

    @Test
    fun zonesAndSquares() {
        S.tapTop.set("NONE")
        S.tapBottom.set("NONE")
        open(Page.TAPS)
        assertTrue(
            shown(
                "Tap a part of the page, then choose what it does. When you read by scrolling, a " +
                    "tap anywhere opens the menu."
            )
        )
        square("Forward zone: Nothing")
        tap("Change")
        assertTrue(shown("One of 33 actions"))
        inSheet("Next page")
        assertEquals("PAGE_DOWN", S.tapBottom())
        assertTrue(
            screen
                .onAllNodesWithContentDescription("Back zone: Nothing")
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
        square("Menu zone: Open the menu")
        assertFalse("the menu stays", shown("Change"))
        square("Preset 7")
        assertEquals(6, S.tapZones())
        click(hasText("9 squares") and isToggleable())
        assertEquals(
            listOf(
                Act.NONE,
                Act.NONE,
                Act.NONE,
                Act.NONE,
                Act.NONE,
                Act.NONE,
                Act.PAGE_DOWN,
                Act.PAGE_DOWN,
                Act.PAGE_DOWN,
            ),
            Zones.grid(),
        )
        assertTrue("the middle is chosen", shown("MIDDLE"))
        square("Top left: Nothing")
        tap("Change")
        inSheet("Night / day")
        assertEquals(Act.DAY_NIGHT, Zones.at(.1f, .1f))
        assertEquals(Act.MENU, Zones.at(.5f, .5f))
        assertEquals(Act.PAGE_DOWN, Zones.at(.9f, .9f))
        // Switched off and on again they are as they were.
        val nine = S.grid()
        click(hasText("9 squares") and isToggleable())
        assertEquals("", S.grid())
        click(hasText("9 squares") and isToggleable())
        assertEquals(nine, S.grid())
        // Whoever gives the middle something else is told that the menu is out of reach.
        square("Middle: Open the menu")
        tap("Change")
        inSheet("Bookmarks")
        assertEquals(Act.BOOKMARKS, Zones.at(.5f, .5f))
        assertTrue(
            screen
                .onAllNodesWithText("Nothing opens the reader menu", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
        S.keyVolumeUp.set("MENU")
        screen.waitForIdle()
        assertTrue(
            screen
                .onAllNodesWithText("Nothing opens the reader menu", substring = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
        square("Preset 1")
        assertEquals("", S.grid())
        assertEquals(0, S.tapZones())
        tap("Reset to default")
        inSheet("Reset to default")
        assertEquals("PAGE_DOWN", S.tapBottom())
        assertEquals(1, S.tapZones())
        assertEquals("NONE", S.keyVolumeUp())
    }

    @Test
    fun everySlotTakesAnAction() {
        S.tilt.set(true)
        for (l in Lines.all) (l.setting as? Setting.Slot)?.let { s ->
            val new = if (s.pref() == "RULER") "DUAL" else "RULER"
            open(l.page, s.key)
            val name = word(s.name)
            // Names such as "Menu" are also names of other things there; the line is the one with
            // its value.
            val here =
                Lines.of(l.page)
                    .filter { it.side == l.section.side }
                    .flatMap { it.lines }
                    .filterIsInstance<Setting.Slot>()
                    .filter { it.name == s.name }
            assertEquals(name, 1, here.size)
            click(hasText(name) and hasText(word(Act.of(s.pref()).words.name)) and hasClickAction())
            inSheet(word(Act.of(new).words.name))
            assertEquals(s.key, new, s.pref())
        }
    }

    @Test
    fun swipes() {
        open(Page.TAPS, "swipes")
        for ((name, p) in
            listOf(
                "Swipe left" to S.swipeLeft,
                "Swipe right" to S.swipeRight,
                "Swipe up" to S.swipeUp,
                "Swipe down" to S.swipeDown,
            )) {
            square("$name: Nothing")
            tap("Change")
            inSheet("Read aloud")
            assertEquals(name, "SPEAK", p())
            square("$name: Read aloud")
        }
    }

    @Test
    fun anyOtherKey() {
        open(Page.TAPS, S.keyMap.key)
        tap("Add a key")
        assertTrue(shown("Press the key now"))
        val vm = androidx.lifecycle.ViewModelProvider(a)[SettingsViewModel::class.java]
        screen.runOnUiThread { vm.key(KeyEvent.KEYCODE_PAGE_DOWN) }
        screen.waitForIdle()
        assertEquals(mapOf(KeyEvent.KEYCODE_PAGE_DOWN to Act.NONE), KeyMap.now())
        inSheet("Autoscroll")
        assertEquals(Act.AUTO_SCROLL, KeyMap.now()[KeyEvent.KEYCODE_PAGE_DOWN])
        assertEquals("[\"93=AUTO_SCROLL\"]", S.keyMap())
        assertTrue(shown(KeyMap.name(93)))
        screen
            .onNodeWithContentDescription("Remove ${KeyMap.name(93)}")
            .performScrollTo()
            .performClick()
        screen.waitForIdle()
        assertTrue(KeyMap.now().isEmpty())
    }

    @Test
    fun aPressedKeyIsHeard() {
        open(Page.TAPS, S.keyMap.key)
        tap("Add a key")
        screen.onNode(isDialog()).assertExists()
        screen
            .onNode(isFocused() and hasAnyAncestor(isDialog()))
            .performKeyPress(
                androidx.compose.ui.input.key.KeyEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CAMERA)
                )
            )
        screen.waitForIdle()
        assertEquals(setOf(KeyEvent.KEYCODE_CAMERA), KeyMap.now().keys)
        assertTrue(shown("Key ${KeyMap.name(KeyEvent.KEYCODE_CAMERA)}"))
    }

    @Test
    fun buttonsAndTheirOrder() {
        val all = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "b", "d"), Chosen.lines(all, listOf("a", "c", "b")))
        assertEquals(listOf("a", "b", "c"), Chosen.switched(all, listOf("a", "c"), "b", true))
        assertEquals(listOf("c", "a"), Chosen.raised(listOf("a", "c"), "c"))
        assertEquals(listOf("a"), Chosen.raised(listOf("a"), "a"))
        open(Page.TAPS, S.selectionButtons.key)
        assertTrue(shown("7 of 8"))
        tap("Buttons for selected text")
        click(hasText("Highlight") and isToggleable())
        assertEquals("Copy,Note,Dict.,Speak,Share,Search", S.selectionButtons())
        screen.onNodeWithContentDescription("Search: move up").performScrollTo().performClick()
        screen.waitForIdle()
        assertEquals("Copy,Note,Dict.,Speak,Search,Share", S.selectionButtons())
        inSheet("Reset to default")
        assertEquals(S.selectionButtons.default, S.selectionButtons())
    }

    @Test
    fun recentBooksAndTranslating() {
        assertEquals(
            "showRecent",
            Lines.search("recent books in the reading window") { word(it) }.first().setting.key,
        )
        open(Page.LOOK, S.showRecent.key)
        click(hasText("Recent books in the menu") and isToggleable())
        assertTrue(S.showRecent())
        open(Page.TAPS, S.selectionButtons.key)
        tap("Buttons for selected text")
        click(hasText("Translate") and isToggleable())
        assertTrue(S.selectionButtons().endsWith("Search,Translate"))
    }

    // ---- Ways out, and things done

    @Test
    fun waysToOtherPages() {
        open()
        tap("Appearance")
        tap("Theme")
        assertTrue(shown("9 themes"))
        back()
        back()
        tap("About Book Cradle")
        assertTrue(shown("Version ${BuildConfig.VERSION_NAME}"))
        tap("Lora")
        assertTrue(
            screen
                .onAllNodesWithText("SIL OPEN FONT LICENSE", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
        inSheet("Close")
        back()
        tap("Books on this phone")
        tap("Books on this phone")
        assertTrue(shown("No downloads yet"))
    }

    @Test
    fun statisticsAreErasedOnlyAfterAQuestion() {
        open(Page.LOCK)
        tap("Erase all statistics")
        inSheet("Cancel")
        assertTrue(Stats.days().sumOf { it.seconds } > 0)
        tap("Erase all statistics")
        inSheet("Erase")
        assertEquals(0L, Stats.days().sumOf { it.seconds })
    }

    private fun answer(f: File) {
        val s = shadowOf(a).nextStartedActivityForResult
        screen.runOnUiThread {
            shadowOf(a)
                .receiveResult(s.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(f)))
        }
        screen.waitForIdle()
    }

    @Test
    fun aBackupAndTheWayBack() {
        S.fontSize.set(22f)
        Rules.save(Rules.Kind.SPEECH, null, listOf(Rule("Yu", "You")))
        S.noServer.set(false)
        val f = File(app.cacheDir, "b.json").apply { writeText("") }
        open(Page.LOCK)
        tap("Create backup")
        answer(f)
        val o = JSONObject(f.readText())
        assertEquals("Book Cradle", o.getString("app"))
        assertFalse("reader" in f.readText() && "refresh" in f.readText())
        S.fontSize.reset()
        Rules.save(Rules.Kind.SPEECH, null, emptyList())
        S.noServer.set(true)
        tap("Restore")
        answer(f)
        assertEquals("it asks first", S.fontSize.default, S.fontSize(), 0f)
        inSheet("Restore")
        assertEquals(22f, S.fontSize(), 0f)
        assertEquals(listOf(Rule("Yu", "You")), Rules.list(Rules.Kind.SPEECH, null))
        assertTrue("whether there is a server is this phone's business", S.noServer())
        for (bad in
            listOf(
                "hello",
                "{}",
                """{"settings":{"fontSize":9},"rules":{"PAGE:all":"broken"}}""",
            )) {
            f.writeText(bad)
            tap("Restore")
            answer(f)
            assertEquals(bad, 22f, S.fontSize(), 0f)
            assertFalse(shown("Cancel"))
        }
    }

    @Test
    fun aLockedAppHidesTheSheet() {
        open(Page.TAPS, S.selectionButtons.key)
        tap("Buttons for selected text")
        assertTrue(shown("Translate"))
        S.askAtStart.set(true)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        screen.waitForIdle()
        screen.onAllNodes(isDialog()).assertCountEquals(0)
        S.askAtStart.set(false)
    }

    // ---- Settings two screens had for one thing

    @Test
    fun whatWasStoredUnderAnOldNameSurvives() {
        fun phone(vararg v: Pair<String, Boolean>) {
            S.store.clear()
            v.forEach { S.store.putBoolean(it.first, it.second) }
            S.open(app.kept("settings"))
        }
        phone("coverText" to false)
        assertFalse(S.libraryNames())
        assertFalse(S.store.hasKey("coverText"))
        // Read once: what is chosen afterwards stays.
        S.libraryNames.set(true)
        S.open(app.kept("settings"))
        assertTrue(S.libraryNames())
        phone("coverText" to true, "libraryNames" to false)
        assertFalse("the newer one was chosen already", S.libraryNames())
        phone()
        assertTrue(S.libraryNames())
        // A backup with the older names.
        S.restore("""{"coverText":false}""")
        assertFalse(S.libraryNames())
        assertFalse("coverText" in S.export())
    }
}
