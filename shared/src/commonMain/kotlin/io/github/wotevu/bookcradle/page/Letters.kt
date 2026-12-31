package io.github.wotevu.bookcradle.page

import androidx.compose.ui.graphics.drawscope.DrawScope

/** Whether the system can slant the letters of any font as far as it is told. */
internal expect val canLean: Boolean

/** Draws letters without smoothing their edges, where the system can do that. */
internal expect fun DrawScope.hard(draw: DrawScope.() -> Unit)
