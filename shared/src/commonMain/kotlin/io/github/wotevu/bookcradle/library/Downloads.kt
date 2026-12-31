package io.github.wotevu.bookcradle.library

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage

/** Starts book downloads, done by [Fetcher] and [Copies]. */
object Downloads {
    fun start(a: Stage, books: List<Book>) {
        val new = books.filter { b ->
            b.id > 0 && Copies.flow.value.none { it.book == b.id && it.kept }
        }
        if (new.isEmpty()) {
            a.toast(say(Res.plurals.download_here_already, books.size))
            return
        }
        a.mayTell()
        Work.run(
            { Fetcher.download(new) },
            { a.toast(it.message ?: say(Res.string.did_not_work)) },
        )
        a.toast(
            if (new.size == 1) say(Res.string.download_one, new[0].title)
            else say(Res.plurals.download_many, new.size, new.size)
        )
    }
}
