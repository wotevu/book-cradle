package io.github.wotevu.bookcradle.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.beside
import io.github.wotevu.bookcradle.look.decodePicture
import io.github.wotevu.bookcradle.page.cleared
import io.github.wotevu.bookcradle.stage.Edge
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.math.pow
import kotlinx.coroutines.withContext

/** A picture of the book over the whole window, to zoom and move. A tap closes it. */
fun Stage.pictureView(s: Session, href: String) =
    push(Edge.ALL) {
        var picture by remember { mutableStateOf<ImageBitmap?>(null) }
        var zoom by remember { mutableFloatStateOf(1f) }
        var move by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(href) {
            try {
                picture =
                    withContext(beside) { decodePicture(s.picture(href), 4096)?.let(::cleared) }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "")
            }
        }
        /** Zooms around a place given from the middle of the window. */
        fun scale(by: Float, around: Offset) {
            val to = (zoom * by).coerceIn(1f, 12f)
            move = around - (around - move) * (to / zoom)
            zoom = to
            if (zoom == 1f) move = Offset.Zero
        }
        Box(
            Modifier.fillMaxSize()
                .background(if (S.imageWhite()) Color.White else Color.Black)
                .pointerInput(Unit) { detectTapGestures { pop() } }
                .pointerInput(Unit) {
                    detectTransformGestures { at, pan, by, _ ->
                        move += pan
                        scale(by, at - Offset(size.width / 2f, size.height / 2f))
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.type != PointerEventType.Scroll) continue
                            val c = e.changes.first()
                            val middle = Offset(size.width / 2f, size.height / 2f)
                            scale(1.2f.pow(-c.scrollDelta.y), c.position - middle)
                        }
                    }
                }
        ) {
            picture?.let {
                Image(
                    it,
                    null,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = move.x
                        translationY = move.y
                    },
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
