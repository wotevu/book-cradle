package io.github.wotevu.bookcradle.shell

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.config.SETTINGS
import io.github.wotevu.bookcradle.config.SIGN_IN
import io.github.wotevu.bookcradle.core.Crashes
import io.github.wotevu.bookcradle.core.Opening
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Start
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.LocalUnderClock
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.UnderClock
import io.github.wotevu.bookcradle.stage.LocalStage
import io.github.wotevu.bookcradle.ui.Screen
import io.github.wotevu.bookcradle.ui.Skin
import io.github.wotevu.bookcradle.ui.frame
import io.github.wotevu.bookcradle.welcome.WELCOME

/**
 * The main activity: Home and Library tabs and the screens behind them, in Compose. As a [Screen]
 * it gets the app lock, and the panels available on any screen (options, book information) work
 * here too.
 */
class ShellActivity : Screen() {
    private val vm: ShellViewModel by viewModels()
    private var light = false
    /** Whether the status bar is over a light background. */
    private var clock = false

    /**
     * While a panel is open, Back goes to it. Re-added each time so that it takes priority over the
     * screen's handlers.
     */
    private val backToLayer =
        object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismiss()
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val doors = StageDoors(this, vm)
        // Whoever has books already needs no introduction, not even after signing out.
        if (vm.api != null || S.noServer()) S.welcomed.set(true)
        val first = !S.welcomed()
        root.setBackgroundColor(AppThemes.palette().bg.toArgb())
        root.addView(
            ComposeView(this).apply {
                setContent {
                    BookCradleTheme {
                        val c = Look.colors
                        val under = remember { UnderClock() }
                        val sky = under.sky
                        // Panels on this activity use the same colors. Over the night sky, status
                        // bar icons follow the sky.
                        SideEffect {
                            light = c.light
                            clock = if (sky) c.onSky().light else c.light
                            root.setBackgroundColor(c.bg.toArgb())
                            recolor()
                            bars()
                        }
                        CompositionLocalProvider(
                            LocalUnderClock provides under,
                            LocalStage provides this@ShellActivity,
                        ) {
                            Shell(
                                vm,
                                doors,
                                intent.getStringExtra(ROUTE)
                                    ?: if (first) WELCOME
                                    else if (Start.now == Start.LIBRARY) Tab.LIBRARY.route
                                    else Tab.HOME.route,
                                intent.getStringExtra(LINE),
                            )
                        }
                    }
                }
            },
            frame(),
        )
        if (
            state != null ||
                intent.action != Intent.ACTION_MAIN ||
                !intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        )
            return
        val server = vm.api != null
        if (first) return
        // If the book was what made the app crash, it would do so at every start.
        if (Crashes.ended) S.readerOpen.set(false)
        val last = if (Crashes.ended) null else Start.book()
        // After signing out, start on the sign-in screen until the user chooses.
        if (!server && !S.noServer()) doors.signIn()
        // Without a server, only books on the phone can be opened.
        else if (last != null && (server && last > 0 || Opening.here(last))) doors.read(last)
    }

    override fun onStart() {
        super.onStart()
        vm.shown()
        // Removes local books whose files are gone.
        Work.run({ LocalFiles.tidy() }) { gone -> if (S.lastBook() in gone) S.lastBook.set(0L) }
    }

    override fun onStop() {
        super.onStop()
        // Bottom sheets are separate windows and would show above the app lock.
        if (S.askAtStart()) vm.close()
    }

    /** Opened by another activity for a specific screen, not from the launcher. */
    val aside
        get() = intent.hasExtra(ROUTE)

    /** Also out of the list of recent apps. */
    override fun exit() = finishAndRemoveTask()

    companion object {
        private const val ROUTE = "route"
        private const val LINE = "line"

        private fun at(c: Context, route: String) =
            Intent(c, ShellActivity::class.java).putExtra(ROUTE, route)

        /**
         * Intent for settings from activities outside the shell: the main screen, or one [page]
         * with a row in view ([io.github.wotevu.bookcradle.config.Lines]; for a setting the key is
         * its Pref's). Back returns to the caller.
         */
        fun settings(c: Context, page: Page? = null, line: String? = null): Intent =
            at(c, page?.route ?: SETTINGS).putExtra(LINE, line)

        /** Intent for the book screen, from the reader; Back returns to the book. */
        fun bookPage(c: Context, book: Long): Intent = at(c, "book/$book")

        /** Intent for the sign-in screen, which closes itself when done. */
        fun signIn(c: Context): Intent = at(c, SIGN_IN)

        /** Intent for the color screen alone, from other activities; Back returns to them. */
        fun colors(c: Context): Intent = at(c, COLORS)
    }

    override fun signedIn(): Boolean = aside.also { if (it) finish() }

    override fun signedOut() {
        // Opened over a book that may no longer be readable after signing out: restart at Home.
        if (aside)
            startActivity(
                Intent(this, ShellActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
    }

    override fun layered() {
        backToLayer.remove()
        if (covered) onBackPressedDispatcher.addCallback(this, backToLayer)
        bars()
    }

    /**
     * Status bar icons are dark over a light background (which depends on what is behind them);
     * navigation bar icons on a light screen.
     */
    private fun bars() =
        WindowCompat.getInsetsController(window, root).run {
            isAppearanceLightStatusBars = if (covered) !Skin.night else clock
            isAppearanceLightNavigationBars = if (covered) !Skin.night else light
        }
}
