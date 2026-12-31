package io.github.wotevu.bookcradle.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.wotevu.bookcradle.stage.BackHandler

@Composable
internal actual fun WayBack(nav: NavHostController) {
    val here by nav.currentBackStackEntryAsState()
    BackHandler(here != null && nav.previousBackStackEntry != null) { nav.popBackStack() }
}

internal actual val backLeaves = false
