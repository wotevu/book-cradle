package io.github.wotevu.bookcradle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.reader.reading
import io.github.wotevu.bookcradle.shell.Shell
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shell.StageDoors
import io.github.wotevu.bookcradle.shell.Tab
import io.github.wotevu.bookcradle.stage.WindowStage
import io.github.wotevu.bookcradle.welcome.WELCOME

/** The whole app in one window. [openApp] must have run before. */
@Composable
fun CradleWindow(stage: WindowStage) = stage.Show {
    val vm = viewModel { ShellViewModel() }
    val doors = remember(stage, vm) { StageDoors(stage, vm) }
    // Whoever has books already needs no introduction, not even after signing out.
    val first = remember {
        if (vm.api != null || S.noServer()) S.welcomed.set(true)
        !S.welcomed()
    }
    // Also when the window comes back after it was hidden: the list may be old by then.
    LifecycleStartEffect(vm) {
        vm.shown()
        onStopOrDispose {}
    }
    val web = LocalUriHandler.current
    Shell(vm, doors, if (first) WELCOME else Tab.HOME.route) { nav, ways ->
        reading(stage, nav, ways, web)
    }
}
