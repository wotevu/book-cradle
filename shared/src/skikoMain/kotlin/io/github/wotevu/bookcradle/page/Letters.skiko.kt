package io.github.wotevu.bookcradle.page

import androidx.compose.ui.graphics.drawscope.DrawScope

internal actual val canLean = false

internal actual fun DrawScope.hard(draw: DrawScope.() -> Unit) = draw()
