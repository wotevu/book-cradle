package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Backs.Handler(enabled, onBack)
