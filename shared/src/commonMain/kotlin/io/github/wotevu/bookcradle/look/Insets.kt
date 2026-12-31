package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable

/**
 * The bars of the system at their full size, also while they are hidden or still coming in. For
 * what comes together with them over the page of a book: with their size of the moment it would
 * slide up with them.
 */
@get:Composable internal expect val WindowInsets.Companion.keysAtRest: WindowInsets

@get:Composable internal expect val WindowInsets.Companion.clockAtRest: WindowInsets

/** How long menus, panels and sheets take to come up, in milliseconds. */
const val QUICK = 100
