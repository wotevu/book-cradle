package io.github.wotevu.bookcradle

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.config.Side
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.reader.menu.*
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.stage.Stage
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
import org.robolectric.annotation.Config

/**
 * A switch stays under the finger, what it shows is in sight, and no panel is half empty; see
 * [io.github.wotevu.bookcradle.look.SheetRoom]. Checked for every switch of every settings page and
 * every panel of the reader; [nothingIsForgotten] finds new ones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class SteadyTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val on by lazy { OpenReader(screen) }
    private var scenario: ActivityScenario<ShellActivity>? = null

    @Before
    fun before() {
        Shown.library()
        S.remindAt.set(false)
        runBlocking { Rules.open() }
    }

    @After
    fun after() {
        scenario?.close()
        on.close()
        Covers.source = null
        Session.open = null
        Keep.forget()
    }

    private val switches = SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)

    private fun SemanticsNodeInteraction.top() = fetchSemanticsNode().positionInWindow.y

    /** The words of every row, and whether they are in sight. */
    private fun rows(): Map<String, Boolean> =
        screen
            .onAllNodes(
                there and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                useUnmergedTree = true,
            )
            .fetchSemanticsNodes()
            .associate {
                it.config[SemanticsProperties.Text].joinToString() to
                    (it.boundsInWindow.height >= it.size.height / 2f)
            }

    /** The switches that move when they are turned on or off, or show something out of sight. */
    private fun moving(where: String, idle: () -> Unit): List<String> {
        val out = ArrayList<String>()
        for (i in screen.onAllNodes(switches).fetchSemanticsNodes().indices) {
            val n = screen.onAllNodes(switches)[i]
            val name =
                n.fetchSemanticsNode()
                    .config
                    .getOrElseNullable(SemanticsProperties.Text) { null }
                    ?.firstOrNull()
                    ?.text ?: "number $i"
            // From below, so that as little as possible is left under it.
            try {
                screen.onAllNodes(switches).onLast().performScrollTo()
                n.performScrollTo()
            } catch (_: AssertionError) {}
            idle()
            val at = n.top()
            // On and off again, so that the next one is met as it was.
            repeat(2) {
                val before = rows()
                n.performClick()
                idle()
                val by = n.top() - at
                if (by !in -1f..1f) out += "$where: $name moved by $by"
                val new = rows() - before.keys
                // In a longer list one has to scroll anyway.
                if (before.values.all { it } && new.isNotEmpty() && new.values.none { it })
                    out += "$where: $name shows ${new.keys.first()} out of sight"
            }
        }
        return out.distinct()
    }

    /** Every panel of the reader with a switch in it. */
    private val panels: Map<String, (Stage) -> Any> =
        LookPart.entries.associate { "display ${it.name}" to { s: Stage -> s.lookPanel(it) } } +
            mapOf(
                "brightness" to { it.brightnessPanel() },
                "reading mode" to { it.readingModeSettings() },
                "status line" to { it.bottomLineSettings() },
                "pictures" to { it.pictureSettings() },
                "day and night" to { it.dayNightSettings() },
                "autoscroll" to { it.scrollPanel(false) {} },
                "read aloud" to { it.aloudOptions() },
                "note" to { it.notePanel("lamp", "", true, {}) { _, _ -> } },
                "bookmark" to { it.bookmarkPanel("Chapter 1") {} },
                "replacements" to { it.namesPanel(false, Rules.Kind.PAGE, null) },
            )

    /** What else opens over the reader; no switch there shows or hides anything. */
    private val nothingToShow =
        setOf(
            "addFont",
            "addPicture",
            "aloudTip",
            "ask",
            "askColor",
            "askFont",
            "askRotation",
            "askTime",
            "askToRunOn",
            "askWords",
            "choose",
            "fontList",
            "hanging",
            "layoutMenu",
            "meaningPanel",
            "menuButtons",
            "moreForWords",
            "namesHelp",
            "namesPreview",
            "options",
            "over",
            "placesPanel",
            "readerTip",
            "rename",
            "rulerSettings",
            "saveLayout",
            "saveTheme",
            "searchPanel",
            "sheet",
            "show",
            "sidePanel",
            "tell",
            "themeMenu",
            "tip",
            "voiceList",
            "whole",
        )

    /** How much of the panel below its last row is empty, in dp. */
    private fun empty(): Float {
        val words =
            screen
                .onAllNodes(
                    there and
                        (SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or
                            hasClickAction()),
                    useUnmergedTree = true,
                )
                .fetchSemanticsNodes()
        val low = words.maxOf { it.positionInWindow.y + it.size.height }
        return (on.a.root.height - low) / screen.density.density
    }

    /** A panel is as high as what is in it; at most about two rows are kept free below. */
    @Test
    fun noPanelIsHalfEmpty() {
        on.open(Shown.OPEN)
        val out = ArrayList<String>()
        for ((name, open) in panels) for (mode in ReadingMode.entries) {
            if (name != "reading mode" && mode != ReadingMode.SCROLL) continue
            ReadingMode.now = mode
            open(on.a)
            p.idle()
            val dp = empty()
            println("$name $mode: $dp dp empty")
            if (dp > 130) out += "$name $mode: $dp dp"
            on.a.popAll()
            p.idle()
        }
        // From one mode to another the panel takes the height it needs, also after a switch.
        on.a.readingModeSettings()
        for ((name, long) in
            listOf("Scroll" to false, "Left to right" to true, "Scroll" to false)) {
            p.press(name)
            assertEquals(name, long, p.shows("Page animation"))
            if (empty() > 130) out += "$name: ${empty()} dp"
            if (long) p.press("Page turn sound")
        }
        assertEquals("", out.joinToString("\n"))
    }

    @Test
    fun inTheReader() {
        on.open(Shown.OPEN)
        val out = ArrayList<String>()
        for ((name, open) in panels) {
            open(on.a)
            p.idle()
            assertTrue(name, screen.onAllNodes(switches).fetchSemanticsNodes().isNotEmpty())
            out += moving(name) { p.idle(60) }
            on.a.popAll()
            p.idle()
        }
        assertEquals("", out.joinToString("\n"))
    }

    @Test
    fun inTheSettings() {
        val out = ArrayList<String>()
        for (page in Page.entries) {
            scenario?.close()
            scenario =
                ActivityScenario.launch(
                    ShellActivity.settings(RuntimeEnvironment.getApplication(), page)
                )
            screen.waitForIdle()
            val sides = if (page == Page.TAPS) Side.entries.map { say(it.label) } else listOf(null)
            for (side in sides) {
                if (side != null) {
                    screen
                        .onNode(
                            hasText(side) and
                                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
                        )
                        .performClick()
                    screen.waitForIdle()
                }
                out += moving("${page.name} ${side ?: ""}") { screen.waitForIdle() }
            }
        }
        assertEquals("", out.joinToString("\n"))
    }

    /**
     * A new panel with a switch has to be in [panels], and rows in a panel come and go only in the
     * way that keeps room for them.
     */
    @Test
    fun nothingIsForgotten() {
        val code = File("../shared/src/commonMain/kotlin/io/github/wotevu/bookcradle/reader/menu")
        val here = File("src/test/kotlin/io/github/wotevu/bookcradle/SteadyTest.kt").readText()
        val out = ArrayList<String>()
        for (f in code.listFiles()!!.sorted()) {
            val text = f.readText()
            Regex("""\n *if \((now\(|fromSettings ).*\)( \{)?(?=\n)""").findAll(text).forEach {
                out += "${f.name}: OnlyIf or OneOf instead of ${it.value.trim()}"
            }
            for (name in
                Regex("""\bfun Stage\.(\w+)""").findAll(text).map { it.groupValues[1] }) if (
                name !in nothingToShow && "it.$name(" !in here && "s.$name(" !in here
            )
                out += "${f.name}: $name is neither in panels nor in nothingToShow"
        }
        assertEquals("", out.joinToString("\n"))
    }
}
