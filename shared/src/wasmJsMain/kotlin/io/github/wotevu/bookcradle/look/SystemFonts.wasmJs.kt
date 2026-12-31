package io.github.wotevu.bookcradle.look

import androidx.compose.ui.text.font.FontFamily

/** A browser does not hand its fonts to the app, so there is only the built-in one. */
internal actual val systemFonts: Map<String, FontFamily> = mapOf("Default" to FontFamily.Default)
