package io.github.wotevu.bookcradle.core

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.SkipQueryVerification
import androidx.room3.Update

/**
 * A locally stored bookmark, highlight or note, for books not on the server; [Marks] reads and
 * writes them.
 */
@Entity(tableName = "marks", indices = [Index("book")])
data class MarkRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    /** Book id: negative for a local file, positive for a server book. */
    val book: Long,
    /** [BOOKMARK] or [MARK]. */
    val kind: String,
    /** Position in the book (CFI). */
    val cfi: String,
    /**
     * The other fields, using the server's names, as [Marks] reads them: title, or text, color,
     * style, note and chapterTitle.
     */
    val json: String,
    /** Creation time in milliseconds. */
    val time: Long,
) {
    companion object {
        const val BOOKMARK = "BOOKMARK"
        /** A highlight, with or without a note. */
        const val MARK = "HIGHLIGHT"
    }
}

@Dao
interface MarkTable {
    @Query("SELECT * FROM marks WHERE book = :book ORDER BY time, id")
    suspend fun of(book: Long): List<MarkRow>

    @Query("SELECT * FROM marks ORDER BY time, id") suspend fun all(): List<MarkRow>

    /** The highest id ever given, also to a deleted row; null while there was none. */
    @SkipQueryVerification
    @Query("SELECT MAX(seq) FROM sqlite_sequence WHERE name = 'marks'")
    suspend fun last(): Long?

    @Insert suspend fun add(row: MarkRow)

    @Update suspend fun change(row: MarkRow)

    @Query("DELETE FROM marks WHERE id = :id") suspend fun drop(id: Long)

    @Query("DELETE FROM marks WHERE book = :book") suspend fun dropBook(book: Long)
}
