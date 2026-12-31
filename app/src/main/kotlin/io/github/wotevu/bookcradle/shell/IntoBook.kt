package io.github.wotevu.bookcradle.shell

import android.content.Context
import android.content.Intent
import io.github.wotevu.bookcradle.reader.ReaderActivity

/** Opens a book from the shell. */
object IntoBook {
    const val SPEAK = "speak"

    /** [speak]: read aloud starts as soon as the page is there. */
    fun reader(c: Context, book: Long, speak: Boolean = false): Intent =
        Intent(c, ReaderActivity::class.java).putExtra("book", book).putExtra(SPEAK, speak)
}
