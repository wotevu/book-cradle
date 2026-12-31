package io.github.wotevu.bookcradle.core

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

// Reading a text takes no time worth mentioning here, so it can be waited for.

actual fun say(text: StringResource, vararg with: Any): String = runBlocking {
    if (with.isEmpty()) getString(text) else getString(text, *with)
}

actual fun say(text: PluralStringResource, n: Int, vararg with: Any): String = runBlocking {
    getPluralString(text, n, *with)
}
