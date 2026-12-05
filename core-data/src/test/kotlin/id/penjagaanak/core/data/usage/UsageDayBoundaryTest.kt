package id.penjagaanak.core.data.usage

import id.penjagaanak.core.data.local.DailyUsageDao
import id.penjagaanak.core.data.local.DailyUsageEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Batas hari pada hitungan pemakaian (FR-09 AC2).
 *
 * **Bug yang dijaga test ini:** tanggal dikunci sekali saat flow dibuat. Launcher
 * anak adalah layar Home yang hidup berhari-hari, jadi setelah tengah malam ia
 * terus membaca baris **kemarin** — "waktu bermain terpakai" tidak pernah kembali
 * ke nol dan anak tetap terkunci padahal harinya sudah berganti.
 */
class UsageDayBoundaryTest {

    private val zone = ZoneId.of("Asia/Jakarta")

    /** Jam yang bisa dimajukan test. */
    private class FakeClock(var nowMs: Long, private val zone: ZoneId) : UsageClock {
        override fun nowMs(): Long = nowMs
        override fun zone(): ZoneId = zone
    }

    private class FakeDao(
        private val rows: Map<String, List<DailyUsageEntity>> = emptyMap(),
    ) : DailyUsageDao {
        val observedDays = mutableListOf<String>()

        override suspend fun upsert(usage: DailyUsageEntity) = Unit
        override suspend fun forDay(day: String): List<DailyUsageEntity> = rows[day].orEmpty()

        override fun observeDay(day: String): Flow<List<DailyUsageEntity>> {
            observedDays += day
            return flowOf(rows[day].orEmpty())
        }

        override suspend fun get(day: String, packageName: String): DailyUsageEntity? = null
        override suspend fun deleteBefore(beforeDay: String): Int = 0
    }

    private fun hariIni(): LocalDate = LocalDate.now(zone)

    private fun epoch(hari: LocalDate, jam: Int = 10): Long =
        hari.atTime(jam, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `kunci hari mengikuti waktu sekarang`() {
        val hari = hariIni()

        assertEquals(hari.toString(), DayBoundary.dayKey(epoch(hari), zone))
        assertEquals(
            hari.minusDays(1).toString(),
            DayBoundary.dayKey(epoch(hari.minusDays(1)), zone),
        )
    }

    @Test
    fun `hitung mundur ke tengah malam tidak negatif dan tidak nol`() {
        val tengahMalam = hariIni().atStartOfDay(zone).toInstant().toEpochMilli()

        // Tepat tengah malam: jangan sampai loop pemanggil berputar tanpa jeda.
        assertEquals(24 * 60 * 60 * 1_000L, DayBoundary.msUntilNextDay(tengahMalam, zone))
        // Satu detik sebelum tengah malam.
        assertEquals(1_000L, DayBoundary.msUntilNextDay(tengahMalam - 1_000, zone))
        // Jam mundur (mis. pengaturan waktu diubah) tidak menghasilkan angka negatif.
        assertEquals(
            24 * 60 * 60 * 1_000L,
            DayBoundary.msUntilNextDay(tengahMalam - 24 * 60 * 60 * 1_000L, zone),
        )
    }

    @Test
    fun `pemakaian hari ini nol setelah tengah malam lewat`() = runTest {
        val hari = hariIni()
        val kemarin = hari.minusDays(1)

        // Kemarin anak memakai 2 jam; hari ini belum ada pemakaian.
        val dao = FakeDao(
            mapOf(
                kemarin.toString() to listOf(
                    DailyUsageEntity(kemarin.toString(), "com.contoh", 2 * 60 * 60_000L, 0L),
                ),
            ),
        )
        val clock = FakeClock(epoch(hari, jam = 23), zone)
        val tracker = RoomUsageTracker(dao, clock)

        // Satu flow yang **sama**, seperti launcher yang berlangganan sekali dan
        // dibiarkan hidup berhari-hari. Mengumpulkan flow baru tiap pemeriksaan
        // akan menyembunyikan bug ini.
        val nilai = mutableListOf<Long>()
        val job = launch { tracker.todayTotal().collect { nilai += it } }

        runCurrent()
        assertEquals(listOf(0L), nilai)

        // Lewat tengah malam — HP dipakai sampai malam lalu dibiarkan menyala.
        val menujuBesok = DayBoundary.msUntilNextDay(clock.nowMs(), zone)
        clock.nowMs = epoch(hari.plusDays(1), jam = 1)
        advanceTimeBy(menujuBesok)
        runCurrent()

        // Tetap 0, bukan 2 jam milik kemarin: harinya sudah berganti.
        assertEquals(listOf(0L, 0L), nilai)
        // Yang dibaca memang kunci hari yang baru.
        assertEquals(
            setOf(hari.toString(), hari.plusDays(1).toString()),
            dao.observedDays.toSet(),
        )
        job.cancel()
    }

    @Test
    fun `hari yang sama hanya dibaca sekali`() = runTest {
        val hari = hariIni()
        val dao = FakeDao(
            mapOf(
                hari.toString() to listOf(
                    DailyUsageEntity(hari.toString(), "com.contoh", 60_000L, 0L),
                ),
            ),
        )
        val tracker = RoomUsageTracker(dao, FakeClock(epoch(hari), zone))

        assertEquals(60_000L, tracker.todayTotal().first())
        // Tanpa `distinctUntilChanged`, tiap emisi tanggal akan memicu query yang
        // sama berulang.
        assertEquals(1, dao.observedDays.size)
    }

    @Test
    fun `perhitungan selisih sesi tidak menghitung jam mundur`() {
        assertEquals(0L, UsageMath.sessionDeltaMs(null, 1_000L))
        assertEquals(0L, UsageMath.sessionDeltaMs(2_000L, 1_000L))
        assertEquals(1_000L, UsageMath.sessionDeltaMs(1_000L, 2_000L))
        // Sesi sangat panjang (mis. perangkat mati berhari-hari) dibatasi.
        assertEquals(UsageMath.MAX_SESSION_MS, UsageMath.sessionDeltaMs(0L, 48 * 60 * 60_000L))
    }
}
