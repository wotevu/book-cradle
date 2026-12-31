package io.github.wotevu.bookcradle.core

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query

/** A reading session not yet sent to the server. */
@Entity(tableName = "reports")
data class ReportRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val book: Long,
    /** File type, in server terms. */
    val type: String,
    /** In milliseconds. */
    val started: Long,
    val ended: Long,
    val startPercent: Float,
    val endPercent: Float,
)

@Dao
interface ReportTable {
    @Query("SELECT * FROM reports ORDER BY started, id") suspend fun all(): List<ReportRow>

    @Insert suspend fun add(row: ReportRow)

    @Query("DELETE FROM reports WHERE id = :id") suspend fun drop(id: Long)
}
