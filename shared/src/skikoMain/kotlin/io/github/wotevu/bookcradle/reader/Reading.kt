package io.github.wotevu.bookcradle.reader

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.UriHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.config.SIGN_IN
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.long
import io.github.wotevu.bookcradle.shell.text
import io.github.wotevu.bookcradle.stage.WindowStage

private const val READ = "read/{book}?aloud={aloud}&cfi={cfi}"

/**
 * The reading screen as one of the screens of the app, for systems where that is one window. From
 * now on [stage] leads there, and to the sign-in.
 */
internal fun NavGraphBuilder.reading(
    stage: WindowStage,
    nav: NavHostController,
    doors: Doors,
    web: UriHandler,
) {
    stage.toBook = { book, aloud, cfi ->
        nav.navigate("read/$book?aloud=$aloud&cfi=${Api.encode(cfi)}") {
            // Another book instead of this one, not on top of it.
            popUpTo(READ) { inclusive = true }
        }
    }
    stage.toSignIn = { nav.navigate(SIGN_IN) { launchSingleTop = true } }
    composable(
        READ,
        listOf(
            navArgument("book") { type = NavType.LongType },
            navArgument("aloud") { defaultValue = "false" },
            navArgument("cfi") { defaultValue = "" },
        ),
    ) { e ->
        val trail = viewModel { Trail() }
        val device = remember(stage, nav, doors) { WindowDevice(stage, nav, doors, web) }
        ReaderScreen(
            stage,
            device,
            e.long("book")!!,
            trail,
            e.text("cfi") ?: "",
            e.text("aloud") == "true",
        )
    }
}

/** A window without what only phones have. */
private class WindowDevice(
    private val stage: WindowStage,
    private val nav: NavHostController,
    private val doors: Doors,
    private val web: UriHandler,
) : Device {
    override val covered
        get() = stage.covered

    override val speech
        get() = stage.speech

    override fun web(address: String) =
        try {
            web.openUri(address)
            true
        } catch (_: IllegalArgumentException) {
            false
        }

    override fun settings(page: Page?) = if (page == null) doors.options() else doors.settings(page)

    override fun bookPage(book: Long) = doors.page(book)

    override fun read(book: Long) = stage.read(book)

    override fun leave() {
        nav.popBackStack()
    }
}
