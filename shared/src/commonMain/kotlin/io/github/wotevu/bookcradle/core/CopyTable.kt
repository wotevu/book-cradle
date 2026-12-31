package io.github.wotevu.bookcradle.core

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert

/** A server book stored on the device. [Copies] manages the files. */
@Entity(tableName = "copies")
data class CopyRow(
    /** Server book id. */
    @PrimaryKey val book: Long,
    /** File name without folder; the folder follows from [kept]. */
    val name: String,
    /** Size of the stored file; 0 while incomplete. */
    val bytes: Long,
    /** True: downloaded by the user and permanent. False: cached and may be evicted. */
    val kept: Boolean,
    /**
     * False while the download is requested but not finished, so an interrupted one can be resumed.
     */
    val complete: Boolean,
    /** Download time in milliseconds; 0 while incomplete. */
    val fetched: Long,
    /** Last opened, in milliseconds; 0 if not since download. */
    val opened: Long,
    /**
     * Server file id and size at download. A different value on the server means the file was
     * replaced.
     */
    val fileId: Long,
    val fileKb: Long,
    /**
     * The last server JSON for the book, used when neither the server nor the book list is
     * available.
     */
    val json: String,
) {
    /** Timestamp used for cache eviction. */
    val used
        get() = maxOf(fetched, opened)
}

@Dao
interface CopyTable {
    @Query("SELECT * FROM copies") suspend fun all(): List<CopyRow>

    @Upsert suspend fun put(row: CopyRow)

    @Query("DELETE FROM copies WHERE book = :book") suspend fun drop(book: Long)
}
