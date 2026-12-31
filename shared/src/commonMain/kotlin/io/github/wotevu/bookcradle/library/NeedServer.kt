package io.github.wotevu.bookcradle.library

import io.github.wotevu.bookcradle.core.ServerError
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.core.why
import io.github.wotevu.bookcradle.reader.menu.ask
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage

/** For features that need a server, while the app is used without one. */
object NeedServer {
    /** [what] is the full sentence: what cannot be done and why. */
    fun tell(a: Stage, what: String) {
        a.ask(null, what, say(Res.string.sign_in)) { signIn(a) }
    }

    fun signIn(a: Stage) {
        a.signIn()
    }

    /** User-facing message for a failed server call. */
    fun said(e: Exception): String = why(e)?.let { say(it) } ?: own(e)

    /** The exception's own message. */
    fun own(e: Exception): String =
        e.message ?: if (e is ServerError) "" else e::class.simpleName ?: ""
}
