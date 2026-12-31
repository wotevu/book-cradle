package io.github.wotevu.bookcradle.core

/** What the screens ask of read aloud. Set by the part of the system that speaks. */
object Aloud {
    var stop: () -> Unit = {}
    /** A book is being read aloud, or paused. */
    var on: () -> Boolean = { false }
    /** The rules or the way of splitting text changed: the next sentence follows them. */
    var rebuild: () -> Unit = {}
}

/** The version of the app, set at app start. */
var appVersion = ""
