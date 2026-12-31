package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable
import io.github.wotevu.bookcradle.core.Folders

actual fun keyName(number: Int): String = java.awt.event.KeyEvent.getKeyText(number)

actual fun freeSpace(): Long = Folders.files.toFile().usableSpace

@Composable actual fun rememberBack(): () -> Unit = { Backs.back() }

@Composable actual fun AsTyped(content: @Composable () -> Unit) = content()
