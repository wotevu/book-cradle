package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable

internal actual val WindowInsets.Companion.keysAtRest: WindowInsets
    @Composable get() = navigationBars

internal actual val WindowInsets.Companion.clockAtRest: WindowInsets
    @Composable get() = statusBars
