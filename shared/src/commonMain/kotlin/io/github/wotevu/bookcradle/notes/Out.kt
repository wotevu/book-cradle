package io.github.wotevu.bookcradle.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.wotevu.bookcradle.stage.LocalStage
import io.github.wotevu.bookcradle.stage.Stage

/** Shares or saves notes. [a] is null only when a screen is composed on its own, as in a test. */
class Out(private val a: Stage?) {
    fun share(text: String) {
        a?.share(text)
    }

    fun copy(text: String) {
        a?.copy(text)
    }

    fun save(name: String, text: String) {
        a?.save(name, "text/plain") { text.encodeToByteArray() }
    }
}

@Composable
fun rememberOut(): Out {
    val a = LocalStage.current
    return remember(a) { Out(a) }
}
