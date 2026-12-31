package io.github.wotevu.bookcradle.core

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.SkipQueryVerification
import androidx.room3.Update
import io.github.wotevu.bookcradle.json.JSONObject

/** A book file in device storage. The app only reads it; [Files] manages these rows. */
@Entity(tableName = "files", indices = [Index("path", unique = true)])
data class FileRow(
    /**
     * Never reused, also after deletion. The app identifies the book by the negated id, see [book].
     */
    @PrimaryKey(autoGenerate = true) val id: Long,
    /** Absolute file path. */
    val path: String,
    /**
     * Size in bytes and modification time in milliseconds. If either differs, the file was replaced
     * and is read again.
     */
    val size: Long,
    val modified: Long,
    /** For sorting and search; also in [json]. The author is the first one, or empty. */
    val title: String,
    val author: String,
    /** Book metadata in the shape [Book] reads, without the id. */
    val json: String,
    /** When the app first saw the file, in milliseconds. */
    val added: Long,
    /** Last read, in milliseconds; 0 if never. */
    val lastRead: Long,
    /** Reading progress, 0 to 100. */
    val percent: Float,
    /** Path of the cover image extracted into app storage; empty if the book has none. */
    val cover: String,
) {
    /**
     * Server books have positive ids and local files negative ones, so both can share positions,
     * statistics and replacement lists.
     */
    val book
        get() = -id
}

@Dao
interface FileTable {
    @Query("SELECT * FROM files ORDER BY id") suspend fun all(): List<FileRow>

    /** The highest id ever given, also to a deleted row; null while there was none. */
    @SkipQueryVerification
    @Query("SELECT MAX(seq) FROM sqlite_sequence WHERE name = 'files'")
    suspend fun last(): Long?

    @Insert suspend fun add(row: FileRow)

    @Update suspend fun change(row: FileRow)

    @Query("DELETE FROM files WHERE id = :id") suspend fun drop(id: Long)
}

/** The [Book] for this row, as used by the lists and the reader. */
fun FileRow.toBook(): Book =
    Book(JSONObject(json).put("id", book)).also {
        it.percent = percent
        it.lastRead = lastRead
    }
