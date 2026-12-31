package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.compose.rememberNavController
import io.github.wotevu.bookcradle.config.*
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.SheetFrame
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Shell
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shelves.ShelvesViewModel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class SettingsPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun before() {
        Shown.library()
        Keep.server = "https://books.example.net"
    }

    @After
    fun after() {
        Covers.source = null
        Keep.forget()
        Keep.server = ""
    }

    private fun settle() {
        repeat(12) {
            screen.waitForIdle()
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private lateinit var vm: SettingsViewModel

    private fun show(route: String, line: String? = null, ask: Ask? = null) {
        lateinit var shell: ShellViewModel
        screen.runOnUiThread {
            shell = ViewModelProvider(screen.activity)[ShellViewModel::class.java]
        }
        screen.setContent {
            BookCradleTheme {
                Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
                    Box(Modifier.padding(top = 30.dp)) { Shell(shell, Shown.Asked(), route, line) }
                    if (ask != null) {
                        val owner = ViewModelProvider(screen.activity)
                        val nav = rememberNavController()
                        val ways =
                            rememberSettingsWays(
                                owner[SettingsViewModel::class.java],
                                shell,
                                owner[ShelvesViewModel::class.java],
                                Shown.Asked(),
                                nav,
                                io.github.wotevu.bookcradle.shell.rememberTabs(
                                    nav,
                                    SETTINGS,
                                    owner[ShelvesViewModel::class.java],
                                ),
                            )
                        Box(Modifier.fillMaxSize().background(Look.colors.scrim)) {
                            SheetFrame(
                                Modifier.align(Alignment.BottomCenter).padding(top = 40.dp)
                            ) {
                                AskContent(ask, ways)
                            }
                        }
                    }
                }
            }
        }
        settle()
        screen.runOnUiThread {
            vm = ViewModelProvider(screen.activity)[SettingsViewModel::class.java]
        }
    }

    private fun save(name: String) {
        screen.onRoot().captureToImage()
        settle()
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    private fun up(dp: Int) {
        val d = screen.density.density
        screen.onRoot().performTouchInput {
            val slop = viewConfiguration.touchSlop
            swipe(
                Offset(width * .01f, height * .85f),
                Offset(width * .01f, height * .85f - dp * d - slop),
                3000,
            )
        }
        settle()
    }

    private fun page(p: Page, name: String, down: Int = 1) {
        show(p.route)
        save(name)
        repeat(down) {
            up(560)
            save("$name-${it + 2}")
        }
    }

    @Test
    fun main() {
        show(SETTINGS)
        save("settings")
        up(700)
        save("settings-lower")
    }

    @Test
    fun mainPaper() {
        DayNight.choose(AppThemes.paper)
        show(SETTINGS)
        save("settings-paper")
    }

    @Test fun stored() = page(Page.STORED, "settings-library-stored", 0)

    @Test
    fun dictionaries() {
        MadeWords.coming()
        page(Page.WORDS, "settings-dictionaries", 0)
    }

    @Test fun reminders() = page(Page.REMINDERS, "settings-reminders", 0)

    @Test fun group4() = page(Page.LOOK, "settings-app", 0)

    @Test fun server() = page(Page.SERVER, "settings-app-server", 0)

    @Test fun lock() = page(Page.LOCK, "settings-app-lock", 0)

    @Test fun about() = page(Page.ABOUT, "about", 1)

    @Test
    fun search() {
        show(SETTINGS)
        screen.runOnUiThread { vm.search("volume") }
        save("settings-search")
    }

    private val nine =
        listOf(
            Act.PAGE_UP,
            Act.MENU,
            Act.BOOKMARKS,
            Act.PAGE_UP,
            Act.MENU,
            Act.PAGE_DOWN,
            Act.DAY_NIGHT,
            Act.PAGE_DOWN,
            Act.PAGE_DOWN,
        )

    private fun squares() {
        S.save(S.grid, nine.map { it.name })
        S.tapBookmark.set(false)
        S.keyVolumeDown.set("PAGE_DOWN")
        S.keyVolumeUp.set("PAGE_UP")
        S.headsetPlay.set("SPEAK")
    }

    @Test
    fun taps() {
        squares()
        page(Page.TAPS, "taps", 1)
    }

    @Test
    fun tapsPaper() {
        squares()
        DayNight.choose(AppThemes.paper)
        show(Page.TAPS.route)
        save("taps-paper")
    }

    @Test
    fun tapsEink() {
        squares()
        S.eink.set(true)
        show(Page.TAPS.route)
        save("taps-eink")
    }

    @Test
    fun zones() {
        S.tapTop.set("PAGE_UP")
        S.tapBottom.set("PAGE_DOWN")
        show(Page.TAPS.route)
        for (i in 0..6) {
            S.tapZones.set(i)
            settle()
            save("taps-zones-${i + 1}")
        }
    }

    @Test
    fun swipes() {
        show(Page.TAPS.route, "swipes")
        save("taps-swipes")
    }

    @Test
    fun keys() {
        squares()
        show(Page.TAPS.route, S.keyVolumeUp.key)
        settle()
        screen.runOnUiThread { vm.aimed() }
        save("taps-keys")
    }

    @Test
    fun shake() {
        S.tilt.set(true)
        show(Page.TAPS.route, S.shakeSense.key)
        screen.runOnUiThread { vm.aimed() }
        save("taps-shake")
    }

    @Test
    fun choose() {
        squares()
        show(Page.TAPS.route, ask = Ask.Action("Middle", Act.MENU) {})
        save("taps-choose")
    }

    @Test
    fun time() {
        show(
            Page.REMINDERS.route,
            ask =
                Ask.Clock(Lines.find(Page.REMINDERS, S.remindAtTime.key)!!.setting as Setting.Time),
        )
        save("settings-time")
    }

    @Test
    fun order() {
        show(
            Page.TAPS.route,
            ask =
                Ask.Order(Lines.find(Page.TAPS, S.selectionButtons.key)!!.setting as Setting.Order),
        )
        save("settings-order")
    }

    @Test
    fun signIn() {
        Keep.user = ""
        Keep.server = ""
        Keep.forget()
        show(SIGN_IN)
        save("signin")
    }

    @Test
    fun signInPaper() {
        Keep.user = ""
        Keep.server = ""
        Keep.forget()
        DayNight.choose(AppThemes.paper)
        show(SIGN_IN)
        save("signin-paper")
    }
}
