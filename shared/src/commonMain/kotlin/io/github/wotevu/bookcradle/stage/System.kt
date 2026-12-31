package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key

/** The number by which the settings remember a key. */
fun number(e: KeyEvent): Int =
    (e.key.keyCode shr 32).toInt().takeIf { it != 0 } ?: e.key.keyCode.toInt()

/** "Page down"; the number for a key without a name. */
expect fun keyName(number: Int): String

/** Bytes left where the app keeps its files; 0 if unknown. */
expect fun freeSpace(): Long

/** What the arrow at the top of a screen does: the same as Back. */
@Composable expect fun rememberBack(): () -> Unit

/** No autocorrect or auto-space: replacements would then not match. */
@Composable expect fun AsTyped(content: @Composable () -> Unit)
