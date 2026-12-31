package io.github.wotevu.bookcradle.page

import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

private val lying = Paint(Paint.ANTI_ALIAS_FLAG)

internal actual fun DrawScope.shadowed(path: Path, color: Color, radius: Float, shadow: Color) =
    drawIntoCanvas {
        lying.color = color.toArgb()
        lying.setShadowLayer(radius, 0f, 0f, shadow.toArgb())
        it.nativeCanvas.drawPath(path.asAndroidPath(), lying)
    }
