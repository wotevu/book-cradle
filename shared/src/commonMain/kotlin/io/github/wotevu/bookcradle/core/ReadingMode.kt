package io.github.wotevu.bookcradle.core

/** How to move through a book: continuous scrolling, or pages in one of two directions. */
enum class ReadingMode {
    SCROLL,
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT;

    val pages
        get() = this != SCROLL

    companion object {
        var now: ReadingMode
            get() = entries.firstOrNull { it.name == S.readingMode() } ?: SCROLL
            set(m) = S.readingMode.set(m.name)

        /** Page animations, default first. The numbers match Flips. */
        val flips = listOf(1, 2, 4, 3, 5, 0)
        var flip: Int
            get() = S.flip().takeIf { it in flips } ?: flips[0]
            set(k) = S.flip.set(k)
    }
}
