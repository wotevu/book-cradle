package io.github.wotevu.bookcradle.core

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert

/**
 * One sitting with a book, counted on this device. [started] and [ended] are local wall-clock
 * times, so travelling never moves a night. A sitting lies within one calendar day and one night.
 */
@Entity(tableName = "sittings", primaryKeys = ["started", "book"])
data class SittingRow(
    val started: String,
    val book: Long,
    val ended: String,
    val seconds: Long,
    /** How many of [seconds] were read aloud. */
    val heard: Long,
    val letters: Long,
    val fromPercent: Float,
    val toPercent: Float,
)

/**
 * Local copy of a server reading session. This table and the two below belong to a journal the app
 * does not show at present; they stay, so that nothing in them is lost.
 */
@Entity(tableName = "told_sessions", indices = [Index("book")])
data class ToldRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val book: Long,
    val type: String,
    /** In milliseconds. */
    val started: Long,
    val seconds: Long,
    val fromPercent: Float?,
    val toPercent: Float?,
)

/** When the server was last asked for the sessions of a book. */
@Entity(tableName = "told_books")
data class ToldBookRow(@PrimaryKey val book: Long, val asked: Long)

/** The user's note about a night. Stored only locally: the server has no field for it. */
@Entity(tableName = "diary")
data class DiaryRow(@PrimaryKey val night: String, val text: String, val time: Long)

@Dao
interface JournalTable {
    @Query("SELECT * FROM sittings ORDER BY started, book") suspend fun sittings(): List<SittingRow>

    @Upsert suspend fun putSittings(rows: List<SittingRow>)

    @Query("DELETE FROM sittings") suspend fun noSittings()

    @Query("SELECT * FROM told_sessions ORDER BY started, id") suspend fun told(): List<ToldRow>

    @Query("DELETE FROM told_sessions WHERE book = :book") suspend fun dropTold(book: Long)

    @Insert suspend fun addTold(rows: List<ToldRow>)

    @Query("SELECT * FROM told_books") suspend fun toldBooks(): List<ToldBookRow>

    @Upsert suspend fun putToldBook(row: ToldBookRow)

    @Query("DELETE FROM told_sessions") suspend fun noTold()

    @Query("DELETE FROM told_books") suspend fun noToldBooks()

    @Query("SELECT * FROM diary") suspend fun diary(): List<DiaryRow>

    @Upsert suspend fun putDiary(row: DiaryRow)

    @Query("DELETE FROM diary WHERE night = :night") suspend fun dropDiary(night: String)
}
