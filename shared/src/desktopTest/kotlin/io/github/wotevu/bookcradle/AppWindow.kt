package io.github.wotevu.bookcradle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.desktop.DesktopStage
import java.io.File
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import org.jetbrains.skia.EncodedImageFormat

/** Like a real window, which lives on Swing's thread. */
fun <T> onScreenThread(work: () -> T): T {
    var r: Result<T>? = null
    SwingUtilities.invokeAndWait { r = runCatching(work) }
    return r!!.getOrThrow()
}

/** A window of this size in pixels that is drawn into pictures, with the app in it. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class AppWindow(
    width: Int,
    height: Int,
    density: Float,
    content: @Composable () -> Unit = { CradleWindow(DesktopStage({}) { null }) },
) {
    private var time = 0L
    private val owner =
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    private val scene = onScreenThread {
        // Everything runs on one thread, as in a real window; fonts cannot be used by two at once.
        ImageComposeScene(
            width,
            height,
            Density(density),
            coroutineContext = Dispatchers.Swing,
        ) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
        }
    }

    /** One frame, [ms] after the last one. */
    fun frame(ms: Long = 16) = onScreenThread {
        time += ms * 1_000_000
        scene.render(time)
    }

    /** Texts, fonts and lists are loaded beside the screen, so a few frames pass. */
    fun settle() =
        repeat(30) {
            frame(100)
            Thread.sleep(20)
        }

    /** Goes on until [what] is so, however busy the computer is; after ten seconds it fails. */
    fun until(what: () -> Boolean) {
        repeat(500) {
            if (onScreenThread(what)) return
            frame(100)
            Thread.sleep(20)
        }
        throw AssertionError("It did not happen within ten seconds")
    }

    fun send(type: PointerEventType, at: Offset, kind: PointerType = PointerType.Mouse, ms: Long) =
        onScreenThread {
            scene.sendPointerEvent(
                type,
                at,
                timeMillis = ms,
                type = kind,
                button = PointerButton.Primary.takeIf { kind == PointerType.Mouse },
            )
        }

    /** Several fingers at once; those not [down] have just been lifted. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun fingers(type: PointerEventType, at: List<Offset>, ms: Long, down: Boolean = true) =
        onScreenThread {
            scene.sendPointerEvent(
                type,
                at.mapIndexed { i, o ->
                    ComposeScenePointer(PointerId(i.toLong()), o, down, PointerType.Touch)
                },
                timeMillis = ms,
            )
        }

    fun click(x: Float, y: Float) {
        for (type in listOf(PointerEventType.Press, PointerEventType.Release)) onScreenThread {
            scene.sendPointerEvent(type, Offset(x, y), button = PointerButton.Primary)
        }
        // Away again, or what it rests on looks different.
        onScreenThread { scene.sendPointerEvent(PointerEventType.Exit, Offset(-1f, -1f)) }
        settle()
    }

    /** Presses and lets go of a key. */
    fun key(key: Key) = onScreenThread {
        for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) scene.sendKeyEvent(
            KeyEvent(key, type)
        )
    }

    /** Pulls the mouse from one place to another with its button held. */
    fun drag(from: Offset, to: Offset) {
        send(PointerEventType.Press, from, ms = 1000)
        for (i in 1..5) send(
            PointerEventType.Move,
            from + (to - from) * (i / 5f),
            ms = 1000L + 20 * i,
        )
        send(PointerEventType.Release, to, ms = 1200)
        settle()
    }

    fun wheel(at: Offset, by: Float) = onScreenThread {
        scene.sendPointerEvent(PointerEventType.Scroll, at, Offset(0f, by))
    }

    /** As it is at this moment. */
    fun shot(name: String): ByteArray {
        val b = frame(0).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File("build/pictures/$name.png").apply { parentFile.mkdirs() }.writeBytes(b)
        return b
    }

    fun picture(name: String): ByteArray {
        settle()
        return shot(name)
    }

    fun close() {
        onScreenThread { scene.close() }
        owner.viewModelStore.clear()
        runBlocking { Work.end() }
    }
}
