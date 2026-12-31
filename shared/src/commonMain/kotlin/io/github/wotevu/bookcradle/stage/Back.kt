package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable

/**
 * What the Back button, gesture or key does while this is on screen and [enabled]. The one composed
 * last is asked first. Where there is no such button every screen also has a visible way back.
 */
@Composable expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)
