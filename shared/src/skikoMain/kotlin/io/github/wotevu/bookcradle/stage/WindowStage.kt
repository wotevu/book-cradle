package io.github.wotevu.bookcradle.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.reader.Speech
import kotlinx.coroutines.delay

/** A [Stage] for systems where the whole app is one window: it draws its layers itself. */
abstract class WindowStage : Stage {
    private class Layer(
        val edge: Edge,
        val clear: Boolean,
        val firm: Boolean,
        val closed: () -> Unit,
        val content: @Composable () -> Unit,
    )

    private val layers = mutableStateListOf<Layer>()
    private var said by mutableStateOf<String?>(null)

    override fun push(
        edge: Edge,
        clear: Boolean,
        firm: Boolean,
        closed: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        layers += Layer(edge, clear, firm, closed, content)
    }

    override fun pop(): Boolean {
        val l = layers.removeLastOrNull() ?: return false
        l.closed()
        return true
    }

    /** A panel is open over the screen. */
    val covered
        get() = layers.isNotEmpty()

    /** Read aloud; null if this system cannot. */
    open val speech: Speech?
        get() = null

    /** Leads to the reading screen; set by the screens of the app. */
    internal var toBook: (book: Long, aloud: Boolean, cfi: String) -> Unit = { _, _, _ -> }

    /** Leads to the sign-in; set by the screens of the app. */
    internal var toSignIn: () -> Unit = {}

    override fun signIn(): Boolean {
        toSignIn()
        return true
    }

    override fun read(book: Long, aloud: Boolean, cfi: String) = toBook(book, aloud, cfi)

    override fun toast(text: String) {
        said = text
    }

    /** The app: [content] with the layers and messages over it. */
    @Composable
    fun Show(content: @Composable () -> Unit) =
        CompositionLocalProvider(LocalStage provides this) {
            BookCradleTheme {
                Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
                    content()
                    for (l in layers) key(l) { Over(l) }
                    said?.let { Said(it) }
                }
            }
        }

    @Composable
    private fun Over(l: Layer) {
        BackHandler { if (!l.firm) pop() }
        Box(
            Modifier.fillMaxSize()
                .then(
                    if (l.clear || l.edge == Edge.ALL) Modifier
                    else if (l.edge == Edge.START) Modifier.background(Color(SIDE_DIM))
                    else Modifier.background(Look.colors.scrim)
                )
                .clickable(remember { MutableInteractionSource() }, null) { if (!l.firm) pop() },
            when (l.edge) {
                Edge.TOP -> Alignment.TopCenter
                Edge.BOTTOM -> Alignment.BottomCenter
                Edge.START -> Alignment.CenterStart
                Edge.ALL -> Alignment.Center
            },
        ) {
            // A click beside the buttons of a layer is not one on what is behind it.
            Box(
                Modifier.clickable(remember { MutableInteractionSource() }, null) {}
                    .then(
                        if (l.edge == Edge.START)
                            Modifier.fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                )
                        else Modifier
                    )
            ) {
                l.content()
            }
        }
    }

    @Composable
    private fun Said(text: String) {
        LaunchedEffect(text) {
            delay(2500)
            if (said == text) said = null
        }
        Box(Modifier.fillMaxSize().navigationBarsPadding(), Alignment.BottomCenter) {
            Text(
                text,
                Modifier.padding(24.dp)
                    .background(Look.colors.card3, Shapes.choice)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                Look.colors.text,
                style = Look.type.body,
            )
        }
    }
}
