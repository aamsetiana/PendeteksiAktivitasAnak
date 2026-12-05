package id.penjagaanak.core.data.usage

import id.penjagaanak.core.data.local.DailyUsageDao
import id.penjagaanak.core.data.local.DailyUsageEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Pemakaian satu aplikasi hari ini. */
data class AppUsageToday(
    val packageName: String,
    val totalMs: Long,
)

/**
 * Pencatat pemakaian layar harian di perangkat anak.
 *
 * Prinsip: hitung **selisih waktu nyata** antara dua laporan sesi aplikasi, bukan
 * menambah asumsi per detik. Dengan begitu:
 * - perangkat tidur / aplikasi di latar belakang tidak menambah waktu,
 * - jam yang mundur tidak membuat angka negatif,
 * - sesi sangat panjang dipecah agar tidak melewati tengah malam.
 */
interface UsageTracker {
    /** Total pemakaian semua aplikasi hari ini. */
    fun todayTotal(): Flow<Long>

    /** Pemakaian per aplikasi hari ini, urut terbanyak. */
    fun todayByApp(): Flow<List<AppUsageToday>>

    /**
     * Catat bahwa [packageName] baru saja terlihat di depan pada waktu [nowMs].
     *
     * Waktu yang dicatat adalah selisih dari laporan sebelumnya untuk aplikasi
     * yang sama pada hari yang sama.
     */
    suspend fun reportForeground(packageName: String, nowMs: Long)
}

@Singleton
class RoomUsageTracker @Inject constructor(
    private val dao: DailyUsageDao,
) : UsageTracker {

    override fun todayTotal(): Flow<Long> =
        dao.observeDay(todayKey()).map { rows -> rows.sumOf { it.totalMs } }

    override fun todayByApp(): Flow<List<AppUsageToday>> =
        dao.observeDay(todayKey()).map { rows ->
            rows.map { AppUsageToday(it.packageName, it.totalMs) }
        }

    override suspend fun reportForeground(packageName: String, nowMs: Long) {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString()
        val existing = dao.get(day, packageName)

        val delta = UsageMath.sessionDeltaMs(
            previousLastForegroundMs = existing?.lastForegroundMs,
            nowMs = nowMs,
        )
        dao.upsert(
            DailyUsageEntity(
                day = day,
                packageName = packageName,
                totalMs = (existing?.totalMs ?: 0) + delta,
                lastForegroundMs = nowMs,
            ),
        )
    }

    private fun todayKey(): String = LocalDate.now(ZoneId.systemDefault()).toString()
}

/**
 * Perhitungan murni (tanpa Android/Room) agar bisa diuji.
 *
 * Sesi yang lebih lama dari [MAX_SESSION_MS] dianggap tidak realistis — misalnya
 * perangkat mati berhari-hari — sehingga dibatasi agar angka tidak meledak.
 */
object UsageMath {

    /** Batas satu sesi yang masih dianggap "sedang dipakai" (30 menit). */
    const val MAX_SESSION_MS: Long = 30 * 60_000L

    fun sessionDeltaMs(previousLastForegroundMs: Long?, nowMs: Long): Long {
        if (previousLastForegroundMs == null) return 0
        val diff = nowMs - previousLastForegroundMs
        // Jam mundur atau laporan ganda → tidak ada tambahan.
        if (diff <= 0) return 0
        return minOf(diff, MAX_SESSION_MS)
    }
}
