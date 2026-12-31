package io.github.wotevu.bookcradle.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.wotevu.bookcradle.core.Book
import okio.BufferedSink
import okio.Path

/** A file the user chose. */
class Picked(val name: String, val type: String, val bytes: ByteArray)

/** A file to hand over to another app. It is read only when it is its turn, for books are large. */
class Handed(val name: String, val type: String, val read: suspend () -> ByteArray)

/**
 * The edge of the window a layer comes from; [ALL] covers the window. [START] takes the full height
 * and the width its content asks for.
 */
enum class Edge {
    TOP,
    BOTTOM,
    START,
    ALL,
}

/** The ARGB colour over what is behind a layer from [Edge.START]. */
const val SIDE_DIM = 0x99000000

/**
 * The window of the app, and what only the system around it can do. Each system has its own; what
 * one of them cannot do is left as it is here and does nothing.
 */
interface Stage {
    // ---- Layers over the screen

    /**
     * Shows [content] over everything else; Back or a tap outside closes it unless it is [firm].
     * With [clear] what is behind stays bright. [closed] is called however it closes.
     */
    fun push(
        edge: Edge,
        clear: Boolean = false,
        firm: Boolean = false,
        closed: () -> Unit = {},
        content: @Composable () -> Unit,
    )

    /** Closes the top layer. False if there is none. */
    fun pop(): Boolean

    /** Whether the window is closed, so that an answer that comes late has no use any more. */
    val gone: Boolean
        get() = false

    /** A short message that goes away by itself. */
    fun toast(text: String)

    // ---- Files

    /** Lets the user choose a file. [type] is a MIME type and may end with a star. */
    fun pick(type: String, done: (Picked) -> Unit) {}

    /** Lets the user choose where to save something small. */
    fun save(name: String, type: String, data: () -> ByteArray) {}

    /** The same for a large file, which [write] writes piece by piece. */
    fun saveLarge(
        name: String,
        begun: () -> Unit,
        write: suspend (BufferedSink) -> Unit,
        fail: (Exception) -> Unit,
        done: () -> Unit,
    ) {}

    // ---- Other apps

    fun copy(text: String) {}

    fun share(text: String) {}

    fun share(files: List<Handed>, title: String? = null, fail: (Exception) -> Unit = {}) {}

    /** Opens a file of the device with another app, or shares it. */
    fun outside(file: Path, share: Boolean) {}

    /** An icon on the home screen that opens this book. */
    fun shortcut(book: Book) {}

    /** The page of the system where the user allows the app to see folders. */
    fun allowFiles() {}

    /** The page of the system about this app, with its battery limits and notifications. */
    fun systemPage() {}

    // ---- The app itself

    /** Opens a book, at [cfi] if there is one. */
    fun read(book: Long, aloud: Boolean = false, cfi: String = "") {}

    /** Before the first download: the system may ask whether the app may show its progress. */
    fun mayTell() {}

    /** The system may stop read aloud in the background, or hide its controls. */
    val mayBeStopped: Boolean
        get() = false

    /** Asks the system to let the app go on in the background; [done] is called after that. */
    fun runOn(done: () -> Unit) = done()

    /** The voices of the system for read aloud. */
    fun voices() {}

    /** Shows the sign-in in a window of its own. False: the shell has to show it. */
    fun signIn(): Boolean = false

    /** Closes the window that shows only the sign-in. False: this is no such window. */
    fun signedIn(): Boolean = false

    /** After signing out: back to Home if a book may be open below that can no longer be read. */
    fun signedOut() {}

    fun exit() {}
}

/** Null only when a screen is composed on its own, as in a test. */
val LocalStage = staticCompositionLocalOf<Stage?> { null }
