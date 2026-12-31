package io.github.wotevu.bookcradle.core

import androidx.room3.ColumnInfo
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Update
import androidx.room3.Upsert
import androidx.room3.withWriteTransaction
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * A book of the server's list, in server order. The columns are used for sorting and filtering;
 * [json] is the full server record.
 */
@Entity(tableName = "books")
data class BookRow(
    @PrimaryKey val id: Long,
    val position: Int,
    val title: String,
    val sortTitle: String,
    val author: String,
    val series: String,
    val seriesNumber: Double?,
    val added: Long,
    val lastRead: Long,
    val library: String,
    val status: String,
    val rating: Int,
    val percent: Float,
    val fileType: String,
    val json: String,
) {
    companion object {
        fun of(b: Book, position: Int) =
            BookRow(
                b.id,
                position,
                b.title,
                b.sortTitle,
                b.authors.firstOrNull() ?: "",
                b.series,
                b.seriesNumber,
                b.added,
                b.lastRead,
                b.library,
                b.status,
                b.rating,
                b.percent,
                b.fileType,
                b.json.toString(),
            )
    }
}

@Entity(tableName = "shelves")
data class ShelfRow(@PrimaryKey val position: Int, val name: String, val bookCount: Int)

@Entity(tableName = "places")
data class PlaceRow(
    @PrimaryKey val book: Long,
    val spine: Int,
    val letter: Int,
    val percent: Float,
    val cfi: String,
    val href: String,
    val time: Long,
    val sent: Boolean,
) {
    fun place() = Place(spine, letter, percent, cfi, href, time, sent)

    companion object {
        fun of(book: Long, p: Place) =
            PlaceRow(book, p.spine, p.letter, p.percent, p.cfi, p.href, p.time, p.sent)
    }
}

/** Reading of one book on one calendar day; data from before [SittingRow] existed. */
@Entity(tableName = "reading_days", primaryKeys = ["date", "book"])
data class ReadingRow(
    val date: String,
    val book: Long,
    val seconds: Long,
    val letters: Long,
    val percent: Float,
)

@Entity(tableName = "page_turns") data class TurnRow(@PrimaryKey val date: String, val turns: Int)

/** Single-row table. */
@Entity(tableName = "reading_speed")
data class SpeedRow(@PrimaryKey val id: Int, val lettersPerMinute: Float)

/** One rule of a replacement list. [book] is null in the lists for all books. */
@Entity(tableName = "rules")
data class RuleRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val kind: String,
    val book: Long?,
    val position: Int,
    @ColumnInfo(name = "from_text") val from: String,
    @ColumnInfo(name = "to_text") val to: String,
)

@Dao
interface Tables {
    @Query("SELECT * FROM books ORDER BY position") suspend fun books(): List<BookRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addBooks(rows: List<BookRow>)

    @Update suspend fun changeBook(row: BookRow)

    @Query("DELETE FROM books") suspend fun noBooks()

    @Query("SELECT * FROM shelves ORDER BY position") suspend fun shelves(): List<ShelfRow>

    @Insert suspend fun addShelves(rows: List<ShelfRow>)

    @Query("DELETE FROM shelves") suspend fun noShelves()

    @Query("SELECT * FROM places") suspend fun places(): List<PlaceRow>

    @Upsert suspend fun putPlaces(rows: List<PlaceRow>)

    @Query("DELETE FROM places WHERE book = :book") suspend fun dropPlace(book: Long)

    @Query("DELETE FROM places") suspend fun noPlaces()

    @Query("SELECT * FROM reading_days ORDER BY date, rowid")
    suspend fun readings(): List<ReadingRow>

    @Upsert suspend fun putReadings(rows: List<ReadingRow>)

    @Query("DELETE FROM reading_days") suspend fun noReadings()

    @Query("SELECT * FROM page_turns") suspend fun turns(): List<TurnRow>

    @Upsert suspend fun putTurns(rows: List<TurnRow>)

    @Query("DELETE FROM page_turns") suspend fun noTurns()

    @Query("SELECT lettersPerMinute FROM reading_speed WHERE id = 0") suspend fun speed(): Float?

    @Upsert suspend fun putSpeed(row: SpeedRow)

    @Query("DELETE FROM reading_speed") suspend fun noSpeed()

    @Query("SELECT * FROM rules ORDER BY position") suspend fun rules(): List<RuleRow>

    @Insert suspend fun addRules(rows: List<RuleRow>)

    @Query("DELETE FROM rules WHERE kind = :kind AND book IS :book")
    suspend fun dropRules(kind: String, book: Long?)

    @Query("DELETE FROM rules") suspend fun noRules()
}

@Database(
    entities =
        [
            BookRow::class,
            ShelfRow::class,
            PlaceRow::class,
            ReadingRow::class,
            TurnRow::class,
            SpeedRow::class,
            RuleRow::class,
            CopyRow::class,
            FileRow::class,
            MarkRow::class,
            ReportRow::class,
            SittingRow::class,
            ToldRow::class,
            ToldBookRow::class,
            DiaryRow::class,
        ],
    version = 4,
    exportSchema = true,
)
@ConstructedBy(CradleDatabaseConstructor::class)
abstract class CradleDatabase : RoomDatabase() {
    abstract fun tables(): Tables

    abstract fun copies(): CopyTable

    abstract fun files(): FileTable

    abstract fun marks(): MarkTable

    abstract fun reports(): ReportTable

    abstract fun journal(): JournalTable
}

/** Room writes the other half of this for every system. */
@Suppress("KotlinNoActualForExpect", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object CradleDatabaseConstructor : RoomDatabaseConstructor<CradleDatabase> {
    override fun initialize(): CradleDatabase
}

/**
 * The app's single database. The stores, such as [Library] and [Places], load it into memory at app
 * start; changes update memory immediately and are then queued with [change], which applies them in
 * order. A question asked with [ask] waits for the changes before it.
 */
object Db {
    const val NAME = "cradle.db"
    private val scope = CoroutineScope(SupervisorJob() + beside)
    private var line: Channel<suspend () -> Unit>? = null
    private var database: CradleDatabase? = null

    /** Whether the database could not be read. Nothing is written to it then. */
    @Volatile
    var failed = false
        private set

    /** Opens the database, once. False: it cannot be used until the next app start. */
    suspend fun open(builder: () -> RoomDatabase.Builder<CradleDatabase>): Boolean {
        if (database == null) {
            failed = false
            database = builder().setQueryCoroutineContext(beside).build()
            val new = Channel<suspend () -> Unit>(Channel.UNLIMITED)
            line = new
            scope.launch { for (work in new) work() }
            // The file is only opened when something is asked.
            ask { it.tables().speed() }
        }
        return !failed
    }

    /** Null if the database cannot be read. */
    suspend fun <T> ask(read: suspend (CradleDatabase) -> T): T? {
        val db = database ?: return null
        val answer = CompletableDeferred<T?>()
        val sent = line?.trySend {
            answer.complete(
                if (failed) null
                else
                    try {
                        read(db)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("The database cannot be used", e)
                        failed = true
                        null
                    }
            )
        }
        return if (sent?.isSuccess == true) answer.await() else null
    }

    /** Queues a change. [work] runs as one transaction. */
    fun change(work: suspend (CradleDatabase) -> Unit) {
        val db = database ?: return
        line?.trySend {
            if (!failed)
                try {
                    db.withWriteTransaction { work(db) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Not saved", e)
                }
        }
    }

    /** [change] for the tables of the server's list, positions, days and rules. */
    fun write(work: suspend (Tables) -> Unit) = change { work(it.tables()) }

    /** Waits until all queued changes are written. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        if (line?.trySend { done.complete(Unit) }?.isSuccess == true) done.await()
    }

    /** Writes queued changes and closes, as on app exit; the next [open] reads the file again. */
    suspend fun close() {
        flush()
        line?.close()
        line = null
        database?.close()
        database = null
        failed = false
    }
}
