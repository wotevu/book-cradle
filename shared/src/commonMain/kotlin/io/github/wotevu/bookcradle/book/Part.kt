package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.core.unreachable

/** A part of a screen that is loaded on its own. */
@Immutable
sealed interface Part<out T> {
    data object Waiting : Part<Nothing>

    /** [old]: the value is from an earlier load because the latest one failed. */
    data class Here<T>(val value: T, val old: Boolean = false) : Part<T>

    /** [said] is the server's error message; null if there was no response. */
    data class Failed(val said: String?) : Part<Nothing>

    /** Needs a server, and none is set up. */
    data object NoServer : Part<Nothing>
}

val <T> Part<T>.value: T?
    get() = (this as? Part.Here<T>)?.value

/** The server's error message, or null if the server was unreachable. */
fun said(e: Exception): String? = if (unreachable(e)) null else e.message?.ifEmpty { null }
