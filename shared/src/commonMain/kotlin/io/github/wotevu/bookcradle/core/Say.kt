package io.github.wotevu.bookcradle.core

import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

// Texts of the app outside of screens: for messages, notifications and windows of the system.
// Screens use stringResource, which follows a change of language by itself.

expect fun say(text: StringResource, vararg with: Any): String

/** The form of [text] for [n]. */
expect fun say(text: PluralStringResource, n: Int, vararg with: Any): String
