package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable

@OptIn(ExperimentalLayoutApi::class)
internal actual val WindowInsets.Companion.keysAtRest: WindowInsets
    @Composable get() = navigationBarsIgnoringVisibility

@OptIn(ExperimentalLayoutApi::class)
internal actual val WindowInsets.Companion.clockAtRest: WindowInsets
    @Composable get() = statusBarsIgnoringVisibility
