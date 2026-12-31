package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable

actual fun keyName(number: Int): String = "$number"

actual fun freeSpace(): Long = 0

@Composable actual fun rememberBack(): () -> Unit = { Backs.back() }

@Composable actual fun AsTyped(content: @Composable () -> Unit) = content()
