package io.github.wotevu.bookcradle.shell

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController

/** Android tells the navigation itself. */
@Composable internal actual fun WayBack(nav: NavHostController) {}

internal actual val backLeaves = true
