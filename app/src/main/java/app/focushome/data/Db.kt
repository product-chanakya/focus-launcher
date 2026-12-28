package app.focushome.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "daily_usage", primaryKeys = ["date", "pkg"])
data class DailyUsageRow(val date: String, val pkg: String, val minutes: Int, val opens: Int)

@Entity(tableName = "day_summary")
data class DaySummaryRow(
    @PrimaryKey val date: String,
    val totalMinutes: Int,
    val unlocks: Int,
    val budgetMinutes: Int,
    val focusLine: String,
)

/** One row each time the pause screen shows. opened = false means you turned back. */
@Entity(tableName = "pause_log")
data class PauseRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val pkg: String,
    val opened: Boolean,
    val overLimit: Boolean,
)

/** A notification held for the digest. Keyed by Android's notification key, so updates replace it. */
@Entity(tableName = "held")
data class HeldRow(
    @PrimaryKey val notifKey: String,
    val pkg: String,
    val title: String,
    val text: String,
    val ts: Long,
    val shown: Boolean = false,
)

@Dao
interface FocusDao {
    @Upsert suspend fun upsertUsage(rows: List<DailyUsageRow>)
    @Upsert suspend fun upsertSummary(row: DaySummaryRow)

    @Query("SELECT * FROM day_summary WHERE date = :date")
    suspend fun summary(date: String): DaySummaryRow?

    @Insert suspend fun logPause(row: PauseRow)

    @Query("SELECT COUNT(*) FROM pause_log WHERE ts >= :since")
    fun pausesSince(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM pause_log WHERE ts >= :since AND opened = 0")
    fun turnedBackSince(since: Long): Flow<Int>

    @Upsert suspend fun hold(row: HeldRow)

    @Query("SELECT * FROM held WHERE shown = 0 ORDER BY ts DESC")
    fun pending(): Flow<List<HeldRow>>

    @Query("SELECT * FROM held WHERE shown = 0 ORDER BY ts DESC")
    suspend fun pendingNow(): List<HeldRow>

    @Query("UPDATE held SET shown = 1 WHERE shown = 0")
    suspend fun markAllShown()

    @Query("DELETE FROM held WHERE ts < :before")
    suspend fun pruneHeld(before: Long)
}

@Database(
    entities = [DailyUsageRow::class, DaySummaryRow::class, PauseRow::class, HeldRow::class],
    version = 1,
    exportSchema = false,
)
abstract class FocusDb : RoomDatabase() {
    abstract fun dao(): FocusDao

    companion object {
        @Volatile private var instance: FocusDb? = null

        fun get(ctx: Context): FocusDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, FocusDb::class.java, "focus.db")
                .build()
                .also { instance = it }
        }
    }
}
