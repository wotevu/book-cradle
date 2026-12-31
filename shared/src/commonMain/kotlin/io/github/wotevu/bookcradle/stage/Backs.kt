package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Who wants to know about Back, for systems that have no list of their own. */
object Backs {
    private val all = ArrayList<() -> Unit>()

    /** Tells the last one. False if nobody wants to know. */
    fun back(): Boolean {
        val last = all.lastOrNull() ?: return false
        last()
        return true
    }

    @Composable
    internal fun Handler(enabled: Boolean, onBack: () -> Unit) {
        val now by rememberUpdatedState(onBack)
        if (enabled)
            DisposableEffect(Unit) {
                val mine: () -> Unit = { now() }
                all += mine
                onDispose { all -= mine }
            }
    }
}
