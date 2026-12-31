package io.github.wotevu.bookcradle.library

import coil3.ImageLoader
import coil3.request.allowHardware

/** Page turns draw pages into bitmaps, which does not work with hardware bitmaps. */
internal actual fun ImageLoader.Builder.simple() = allowHardware(false)
