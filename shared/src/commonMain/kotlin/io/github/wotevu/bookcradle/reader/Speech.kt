package io.github.wotevu.bookcradle.reader

import io.github.wotevu.bookcradle.core.Chapter
import io.github.wotevu.bookcradle.core.Reciter
import io.github.wotevu.bookcradle.core.Session

/** Read aloud, as the reading screen uses it. It goes on when the screen is left. */
interface Speech {
    interface Listener {
        fun piece(c: Chapter, range: IntRange) {}

        fun state() {}

        fun problem(text: String) {}
    }

    val state: Reciter.State

    val on
        get() = state != Reciter.State.STOPPED

    /** Null while it is still starting. */
    val reciter: Reciter?

    val listeners: MutableSet<Listener>

    /** Where the pages of a chapter begin, for reading page by page; null if it is not known. */
    var pages: (Int) -> IntArray?

    fun start(s: Session, index: Int, letter: Int)

    fun stop()

    /** Says a single word at a normal pace, unless a book is being read. */
    fun say(word: String)

    val loudest: Int
    var volume: Int
}
