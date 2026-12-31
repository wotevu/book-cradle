package io.github.wotevu.bookcradle

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Entry
import io.github.wotevu.bookcradle.library.Sending
import io.github.wotevu.bookcradle.library.Storage
import io.github.wotevu.bookcradle.stage.Stage
import java.io.File
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.robolectric.RuntimeEnvironment

object Stores {
    /** As after a restart of the app: only what was written down is left. */
    fun restart() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        openStores(app::kept) { databaseOf(app).addCallback(hasty) }
    }

    /** Puts these books into the list, as if the server had sent them before. */
    fun library(books: List<JSONObject>, shelves: List<Pair<String, Int>> = emptyList()) {
        val rows = Library.read(JSONArray(books).toString()).mapIndexed { i, b -> BookRow.of(b, i) }
        Db.write {
            it.noBooks()
            it.addBooks(rows)
            it.noShelves()
            it.addShelves(shelves.mapIndexed { i, (name, n) -> ShelfRow(i, name, n) })
        }
        runBlocking { Library.open() }
        // Only the tests of the question itself want to be asked before the voice starts.
        S.askedToRunOn.set(true)
    }
}

// Tests name files the way Java does.

fun Storage(name: String, root: File) = Storage(name, root.toOkioPath())

fun Sending(a: Stage, api: Api?, files: List<File>, problem: (Exception) -> Unit) =
    Sending(a, api, files.map { it.toOkioPath() }, problem)

fun Entry(f: File) = Entry(f.toOkioPath(), f.isDirectory, f.length(), f.lastModified())

/** Nothing here has to survive a power cut, and waiting for the disk takes most of the time. */
private val hasty =
    object : RoomDatabase.Callback() {
        override suspend fun onOpen(connection: SQLiteConnection) {
            connection.execSQL("PRAGMA synchronous = OFF")
        }
    }
