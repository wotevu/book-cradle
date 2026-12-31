package io.github.wotevu.bookcradle.core

/**
 * Writes a crash down before the system ends the app as usual. [system] names it and the device.
 */
fun noteCrashes(system: String) {
    val next = Thread.getDefaultUncaughtExceptionHandler()
    if (next !is Noter) Thread.setDefaultUncaughtExceptionHandler(Noter(system, next))
}

private class Noter(
    private val system: String,
    private val next: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(t: Thread, e: Throwable) {
        Crashes.note(system, e)
        if (next != null) next.uncaughtException(t, e) else e.printStackTrace()
    }
}
