package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.res.Res
import io.github.wotevu.bookcradle.res.allPluralStringResources
import io.github.wotevu.bookcradle.res.allStringResources
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

// A web page cannot wait for a file, so all texts are read once, before the first screen.

private val texts = HashMap<String, String>()
private val forms = HashMap<String, Pair<String, String>>()

/** To be called before anything else. */
suspend fun loadTexts() {
    for ((name, text) in Res.allStringResources) texts[name] = getString(text)
    for ((name, text) in Res.allPluralStringResources) forms[name] =
        getPluralString(text, 1) to getPluralString(text, 2)
}

private fun filled(text: String, with: Array<out Any>) =
    with.foldIndexed(text) { i, t, w ->
        t.replace("%${i + 1}\$s", "$w").replace("%${i + 1}\$d", "$w")
    }

actual fun say(text: StringResource, vararg with: Any): String = filled(texts[text.key] ?: "", with)

actual fun say(text: PluralStringResource, n: Int, vararg with: Any): String =
    filled(forms[text.key]?.let { if (n == 1) it.first else it.second } ?: "", with)
