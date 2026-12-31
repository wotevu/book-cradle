package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.time.millis
import io.github.wotevu.bookcradle.time.utc
import okio.IOException

/**
 * The last crash, written down so that the user can report it. It stays on the device: nothing is
 * sent unless the user does it.
 */
object Crashes {
    /** What was just written, and what the user has been told about. */
    private val fresh
        get() = Folders.files / "crash-new.txt"

    private val told
        get() = Folders.files / "crash.txt"

    /** Whether the app ended in a crash the last time, until the user has been told. */
    var ended = false

    /** Looks at the start of the app whether there is something new. */
    fun open() {
        ended = fresh.isFile
        if (ended)
            try {
                disk.atomicMove(fresh, told)
            } catch (_: IOException) {
                ended = false
            }
    }

    /** Called while the app is ending, so it does as little as possible and never fails. */
    fun note(system: String, e: Throwable) {
        try {
            disk.write(fresh) { writeUtf8(report(system, e)) }
        } catch (_: Throwable) {}
    }

    fun last(): String? =
        try {
            if (told.isFile) disk.read(told) { readUtf8() } else null
        } catch (_: IOException) {
            null
        }

    fun forget() = told.delete()

    internal fun report(system: String, e: Throwable): String =
        "Book Cradle $appVersion\n$system\n${utc(millis()).take(16).replace('T', ' ')} UTC\n\n" +
            hide(e.stackTraceToString()).take(MOST)

    /** Takes out what could tell whose phone this is and what is read on it. */
    private fun hide(text: String): String {
        val own =
            try {
                val server = Keep.server
                listOf(server, server.substringAfter("://").substringBefore('/'), Keep.user)
            } catch (_: Throwable) {
                emptyList()
            }
        return own.filter { it.length > 2 }
            .fold(text) { t, s -> t.replace(s, "…", ignoreCase = true) }
            .replace(LINK) { it.groupValues[1] + "…" }
            .replace(FILE, "…")
    }

    private const val MOST = 12_000
    private val LINK = Regex("\\b([a-z]+://)[^\\s\"')]+")

    /** Up to the end of the line, since titles have spaces. */
    private val FILE = Regex("(/(storage|sdcard|mnt|home|Users)/|\\b[A-Za-z]:\\\\).*")
}
