package io.github.wotevu.bookcradle.reader

import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Rule
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.reader.menu.*
import io.github.wotevu.bookcradle.stage.Stage

/** Panels shared by the reader and the settings screens, and names used by the settings. */
object Panels {
    val selectionNames =
        listOf("Copy", "Highlight", "Note", "Dict.", "Speak", "Share", "Search", "Translate")
    val barNames =
        listOf(
            Act.ORIENTATION,
            Act.DAY_NIGHT,
            Act.SPEAK,
            Act.AUTO_SCROLL,
            Act.CHAPTERS,
            Act.BOOKMARKS,
            Act.BRIGHTNESS,
            Act.FONT_SIZE,
            Act.SEARCH,
            Act.TILT,
            Act.VISUAL,
            Act.CONTROL,
            Act.THEME,
            Act.BOOK_INFO,
            Act.RULER,
            Act.DUAL,
        )

    /** Word replacement lists. With [kind] SPEECH only the spoken text changes, not the page. */
    fun names(
        a: Stage,
        all: Boolean = false,
        kind: Rules.Kind = Rules.Kind.PAGE,
        first: Rule? = null,
    ) = a.namesPanel(all, kind, first)

    fun voiceOptions(a: Stage) = a.aloudOptions()

    fun voices(a: Stage) = a.voices()

    fun scrollOptions(a: Stage, start: Boolean, go: () -> Unit) {
        a.scrollPanel(start, go)
    }
}
