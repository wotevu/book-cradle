package io.github.wotevu.bookcradle.page

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint

internal actual fun DrawScope.shadowed(path: Path, color: Color, radius: Float, shadow: Color) {
    drawIntoCanvas {
        val soft = Paint()
        soft.color = shadow.toArgb()
        // The same softness as Android gives a shadow of this radius.
        soft.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, radius * .57735f + .5f)
        it.skiaCanvas.drawPath(path.asSkiaPath(), soft)
    }
    drawPath(path, color)
}
