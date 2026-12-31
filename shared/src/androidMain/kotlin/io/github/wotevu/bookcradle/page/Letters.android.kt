package io.github.wotevu.bookcradle.page

import android.graphics.Paint
import android.graphics.PaintFlagsDrawFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas

internal actual val canLean = true

private val plain = PaintFlagsDrawFilter(Paint.ANTI_ALIAS_FLAG, 0)

internal actual fun DrawScope.hard(draw: DrawScope.() -> Unit) {
    val c = drawContext.canvas.nativeCanvas
    val before = c.drawFilter
    c.drawFilter = plain
    draw()
    c.drawFilter = before
}
