package id.penjagaanak.core.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Pemakaian harian satu aplikasi di perangkat anak.
 *
 * Kunci gabungan `day` + `packageName` membuat satu baris per aplikasi per hari,
 * sehingga pembaruan cukup `upsert` (idempoten) — aman walau proses mati di tengah jalan.
 *
 * `day` memakai format ISO (`2026-12-05`) mengikuti zona waktu perangkat.
 */
@Entity(tableName = "daily_usage", primaryKeys = ["day", "packageName"])
data class DailyUsageEntity(
    val day: String,
    val packageName: String,
    val totalMs: Long,
    val lastForegroundMs: Long,
)

@Dao
interface DailyUsageDao {

    @Upsert
    suspend fun upsert(usage: DailyUsageEntity)

    @Query("SELECT * FROM daily_usage WHERE day = :day ORDER BY totalMs DESC")
    suspend fun forDay(day: String): List<DailyUsageEntity>

    @Query("SELECT * FROM daily_usage WHERE day = :day ORDER BY totalMs DESC")
    fun observeDay(day: String): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage WHERE day = :day AND packageName = :packageName LIMIT 1")
    suspend fun get(day: String, packageName: String): DailyUsageEntity?

    /** Hapus data lebih tua dari [beforeDay] agar penyimpanan tidak tumbuh tanpa batas. */
    @Query("DELETE FROM daily_usage WHERE day < :beforeDay")
    suspend fun deleteBefore(beforeDay: String): Int
}
