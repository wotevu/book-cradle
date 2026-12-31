package io.github.wotevu.bookcradle.config

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import io.github.wotevu.bookcradle.core.BadDictionary
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Fetcher
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Stats
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.COLOURS
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shell.Tab
import io.github.wotevu.bookcradle.shell.Tabs
import io.github.wotevu.bookcradle.shell.page
import io.github.wotevu.bookcradle.shelves.ShelvesViewModel
import io.github.wotevu.bookcradle.stage.LocalStage
import io.github.wotevu.bookcradle.stage.Stage
import io.github.wotevu.bookcradle.stage.rememberBack
import io.github.wotevu.bookcradle.welcome.WELCOME

/** Navigation routes of the main settings screen and the sign-in screen. */
const val SETTINGS = "settings"
const val SIGN_IN = "sign-in"

/**
 * [Doors] implementation for the shell, plus settings navigation and actions. [a] is null only when
 * a screen is composed on its own, as in a test.
 */
class SettingsWays(
    private val out: Doors,
    private val nav: NavHostController,
    private val tabs: Tabs,
    private val a: Stage?,
    val vm: SettingsViewModel,
    private val shell: ShellViewModel,
    private val shelves: ShelvesViewModel,
    private val leave: () -> Unit,
) : Doors by out {
    /** The shell knows whether a user is signed in. */
    val home
        get() = shell.home

    private fun to(route: String) {
        nav.navigate(route) { launchSingleTop = true }
    }

    override fun options() {
        vm.search("")
        to(SETTINGS)
    }

    override fun settings(page: Page, line: String?) {
        vm.look(page, line)
        to(page.route)
    }

    override fun about() = settings(Page.ABOUT)

    fun colours() = to(COLOURS)

    /** Out of this screen; where it is the only one of its window, out of the window. */
    fun back() {
        if (nav.previousBackStackEntry == null) leave() else nav.popBackStack()
    }

    fun welcome() = to(WELCOME)

    /** Downloaded books have their own Library tab. */
    fun onPhone() {
        shelves.go(io.github.wotevu.bookcradle.shelves.Side.PHONE)
        tabs.go(Tab.LIBRARY)
    }

    fun ask(it: Ask) = vm.show(it)

    /** In a window of its own where the system has one for it, else here. */
    override fun signIn() {
        if (a?.signIn() != true) to(SIGN_IN)
    }

    fun signedIn() {
        if (a?.signedIn() == true) return
        // The screens below were made without a server.
        shell.shown()
        nav.popBackStack()
    }

    // ---- Actions

    fun clearCache() =
        Work.run({ Fetcher.clear() }, shell::problem) {
            shell.tell(Message(Res.string.set_cleared))
        }

    fun clearStats() {
        Stats.clear()
        Library.tell()
        shell.tell(Message(Res.string.set_stats_erased))
    }

    fun tipsAgain() {
        S.tipReader.reset()
        S.tipAloud.reset()
        shell.tell(Message(Res.string.tips_said))
    }

    /** Adds a dictionary from a file. */
    fun addDictionary() {
        a?.pick("*/*") { f ->
            shell.tell(Message(Res.string.dictionary_reading))
            Work.run(
                { Dictionaries.add(f.bytes, f.name) },
                {
                    if (it is BadDictionary) shell.tell(Message(Res.string.dictionary_add_wrong))
                    else shell.problem(it)
                },
            ) {
                shell.tell(Message(Res.string.dictionary_added))
            }
        }
    }

    fun removeDictionary(k: Dictionaries.Kept) =
        ask(
            Ask.Sure(
                Res.string.dictionary_remove,
                if (k.own) Res.string.dictionary_remove_own else Res.string.dictionary_remove_about,
                Res.string.remove,
            ) {
                Work.run({ Dictionaries.remove(k.id) }, shell::problem)
            }
        )

    fun backup() {
        a?.save(Backup.name(), "application/json", Backup::write)
    }

    fun restore() {
        a?.pick("*/*") { f ->
            val read = Backup.read(f.bytes)
            if (read == null) shell.tell(Message(Res.string.set_not_backup))
            else
                ask(
                    Ask.Sure(
                        Res.string.set_restore,
                        Res.string.set_restore_question,
                        Res.string.set_restore,
                    ) {
                        read.put()
                        Library.tell()
                        shell.tell(Message(Res.string.set_restored))
                    }
                )
        }
    }

    fun signOut() {
        shell.signOut()
        a?.signedOut()
    }
}

@Composable
fun rememberSettingsWays(
    vm: SettingsViewModel,
    shell: ShellViewModel,
    shelves: ShelvesViewModel,
    out: Doors,
    nav: NavHostController,
    tabs: Tabs,
): SettingsWays {
    val a = LocalStage.current
    val leave by rememberUpdatedState(rememberBack())
    return remember(vm, shell, shelves, out, nav, tabs, a) {
        SettingsWays(out, nav, tabs, a, vm, shell, shelves) { leave() }
    }
}

fun NavGraphBuilder.settingsPages(ways: SettingsWays) {
    page(SETTINGS) { SettingsScreen(ways) }
    for (p in Page.entries) page(p.route) { SettingsPage(p, ways) }
    page(SIGN_IN) { SignInPage(ways::signedIn, ways::back) }
}
