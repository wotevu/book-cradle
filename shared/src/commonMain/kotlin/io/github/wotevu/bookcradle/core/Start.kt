package io.github.wotevu.bookcradle.core

/** What the app shows when it is opened. */
enum class Start {
    /** The book if the app was closed while reading, otherwise Home. */
    WHERE_LEFT,
    LAST_BOOK,
    HOME,
    LIBRARY;

    companion object {
        val now
            get() = entries.getOrElse(S.startWith()) { WHERE_LEFT }

        /** The book to open at once, or null. */
        fun book(): Long? =
            S.lastBook().takeIf {
                it != 0L && (now == LAST_BOOK || now == WHERE_LEFT && S.readerOpen())
            }
    }
}
