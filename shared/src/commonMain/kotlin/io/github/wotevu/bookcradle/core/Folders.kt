package io.github.wotevu.bookcradle.core

import okio.Path

/** Where the app keeps its files. Set at app start, before anything else is opened. */
object Folders {
    /** What stays. */
    lateinit var files: Path
    /** What the system may delete to make room. */
    lateinit var cache: Path
}

internal val Path.isFile
    get() = disk.metadataOrNull(this)?.isRegularFile == true

internal val Path.length
    get() = disk.metadataOrNull(this)?.size ?: 0

internal fun Path.delete() {
    disk.delete(this, mustExist = false)
}
