package io.github.wotevu.bookcradle.look

import androidx.compose.ui.text.font.FontFamily

internal actual val systemFonts: Map<String, FontFamily> =
    linkedMapOf(
        "Default" to FontFamily.Default,
        "Serif" to FontFamily.Serif,
        "Monospace" to FontFamily.Monospace,
        "Cursive" to FontFamily.Cursive,
    )
