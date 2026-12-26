package id.penjagaanak.core.data.usage

import id.penjagaanak.core.data.local.DailyUsageDao
import id.penjagaanak.core.data.local.DailyUsageEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Pemakaian satu aplikasi hari ini. */
data class AppUsageToday(
    val packageName: String,
    val totalMs: Long,
)

/**
 * Sumber waktu untuk hitungan harian.
 *
 * Dipisah dari [RoomUsageTracker] supaya pergantian hari bisa diuji tanpa
 * menunggu tengah malam sungguhan — dan pergantian hari itu justru bagian yang
 * paling mudah salah.
 */
interface UsageClock {
    fun nowMs(): Long
    fun zone(): ZoneId
}

@Singleton
class SystemUsageClock @Inject constructor() : UsageClock {
    override fun nowMs(): Long = System.currentTimeMillis()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}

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

    /**
     * Tambahkan durasi pemakaian yang **sudah terukur** (mis. sesi nyata dari
     * `UsageStatsManager`), bukan ditebak dari selisih dua ketukan ikon.
     *
     * **Mengapa perlu metode terpisah:** [reportForeground] hanya bisa mengukur
     * waktu di antara dua laporan untuk aplikasi yang sama, sehingga durasi
     * sebenarnya di dalam aplikasi lain tidak pernah terhitung. Sesi dari
     * UsageStats punya awal dan akhir yang jelas; menambahkannya langsung
     * membuat angka "waktu bermain" mencerminkan pemakaian nyata.
     *
     * [day] wajib disebut pemanggil karena sesi yang menyeberang tengah malam
     * dipecah menjadi dua potongan dengan hari berbeda. Menurunkannya dari
     * [nowMs] akan menaruh potongan **kemarin** pada hari ini — waktunya
     * terlihat terpakai padahal harinya baru mulai.
     *
     * Durasi nol/negatif diabaikan: tidak ada pemakaian yang bisa dicatat.
     */
    suspend fun recordUsage(packageName: String, day: String, durationMs: Long, nowMs: Long)
}

@Singleton
class RoomUsageTracker @Inject constructor(
    private val dao: DailyUsageDao,
    private val clock: UsageClock,
) : UsageTracker {

    /**
     * Aliran tanggal hari ini.
     *
     * **Mengapa bukan `todayKey()` sekali di awal:** launcher anak adalah layar
     * Home yang hidup berhari-hari. Dulu tanggal dikunci saat flow dibuat, jadi
     * setelah tengah malam launcher terus membaca baris **kemarin** — "waktu
     * bermain terpakai" tidak pernah kembali ke nol dan anak tetap terkunci
     * padahal harinya sudah berganti (FR-09 AC2). Di sini tanggal dievaluasi
     * ulang setiap kali tengah malam lewat.
     */
    private fun dayFlow(): Flow<String> = flow {
        while (true) {
            val nowMs = clock.nowMs()
            emit(DayBoundary.dayKey(nowMs, clock.zone()))
            delay(DayBoundary.msUntilNextDay(nowMs, clock.zone()))
        }
    }.distinctUntilChanged()

    override fun todayTotal(): Flow<Long> =
        dayFlow()
            .flatMapLatest { day -> dao.observeDay(day) }
            .map { rows -> rows.sumOf { it.totalMs } }

    override fun todayByApp(): Flow<List<AppUsageToday>> =
        dayFlow()
            .flatMapLatest { day -> dao.observeDay(day) }
            .map { rows -> rows.map { AppUsageToday(it.packageName, it.totalMs) } }

    override suspend fun reportForeground(packageName: String, nowMs: Long) {
        val day = DayBoundary.dayKey(nowMs, clock.zone())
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

        purgeOld(nowMs)
    }

    /**
     * Tambahkan durasi yang sudah terukur (sesi `UsageStatsManager`).
     *
     * **Mengapa tidak lewat [reportForeground]:** metode itu hanya bisa menghitung
     * selisih antara dua laporan untuk aplikasi yang sama, sehingga waktu di dalam
     * aplikasi lain tidak pernah terhitung dan sesi panjang terpotong batas
     * [UsageMath.MAX_SESSION_MS]. Sesi UsageStats punya awal dan akhir yang jelas.
     *
     * [day] dipakai apa adanya (bukan diturunkan dari [nowMs]): pemanggil sudah
     * memecah sesi lintas tengah malam, dan potongan kemarin harus tetap tercatat
     * di hari kemarin.
     */
    override suspend fun recordUsage(packageName: String, day: String, durationMs: Long, nowMs: Long) {
        if (durationMs <= 0) return

        val existing = dao.get(day, packageName)

        dao.upsert(
            DailyUsageEntity(
                day = day,
                packageName = packageName,
                totalMs = (existing?.totalMs ?: 0) + durationMs,
                // Titik acuan `reportForeground` ikut dimajukan: bila izin Usage
                // Access dicabut nanti, laporan ketukan ikon tidak menghitung
                // selisih dari waktu yang sudah lama (lonjakan 30 menit palsu).
                lastForegroundMs = nowMs,
            ),
        )

        purgeOld(nowMs)
    }

    private suspend fun purgeOld(nowMs: Long) {
        // Buang riwayat lama. Tanpa ini tabel tumbuh selamanya: satu baris per
        // aplikasi per hari, tanpa batas. Dijalankan di sini karena laporan
        // pemakaian adalah satu-satunya titik tulis.
        dao.deleteBefore(
            DayBoundary.dayKey(
                nowMs - RETENTION_DAYS * 24L * 60 * 60 * 1_000,
                clock.zone(),
            ),
        )
    }

    private companion object {
        /**
         * Riwayat pemakaian yang disimpan.
         *
         * Hanya laporan 7 hari terakhir yang ditampilkan (`GET /reports/daily`),
         * jadi menyimpan lebih dari itu tidak berguna dan hanya memperbesar
         * penyimpanan di HP anak.
         */
        const val RETENTION_DAYS = 30L
    }
}

/** Batas hari menurut zona waktu perangkat. */
object DayBoundary {

    /** Kunci hari (`2026-12-05`) untuk waktu [nowMs] di zona [zone]. */
    fun dayKey(nowMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString()

    /**
     * Lama menunggu sampai tanggal berganti, dalam milidetik.
     *
     * Minimal satu detik supaya loop pemanggil tidak berputar tanpa jeda bila
     * jam perangkat tepat di tengah malam (atau jamnya mundur).
     */
    fun msUntilNextDay(nowMs: Long, zone: ZoneId): Long {
        val now = Instant.ofEpochMilli(nowMs)
        val besok = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        return (besok.toEpochMilli() - nowMs).coerceAtLeast(1_000L)
    }

    /** Tanggal untuk [nowMs] di zona [zone]. */
    fun date(nowMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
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
