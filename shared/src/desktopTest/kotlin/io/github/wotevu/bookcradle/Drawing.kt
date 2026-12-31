package io.github.wotevu.bookcradle

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation

/** In an app the window does this; a test that draws without a window has to do it itself. */
@OptIn(InternalComposeUiApi::class) fun readyToDraw() = registerSkikoComposeImplementation()
