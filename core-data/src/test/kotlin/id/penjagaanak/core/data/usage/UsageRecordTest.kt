package id.penjagaanak.core.data.usage

import id.penjagaanak.core.data.local.DailyUsageDao
import id.penjagaanak.core.data.local.DailyUsageEntity
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pencatatan durasi pemakaian yang **sudah terukur** (`UsageStatsManager`).
 *
 * **Risiko bila salah:** durasi dari sesi nyata masuk ke hari yang salah atau
 * ditambahkan dua kali. Angka "waktu bermain" lalu tidak cocok dengan yang
 * dilihat orang tua, dan batas waktu habis pada jam yang tidak masuk akal
 * (Larangan L8).
 */
class UsageRecordTest {

    private val zone = ZoneId.of("Asia/Jakarta")
    private val hariIni = "2026-12-05"
    private val kemarin = "2026-12-04"

    /** DAO di memori: cukup untuk memeriksa baris apa yang benar-benar ditulis. */
    private class MemoryDao : DailyUsageDao {
        val rows = mutableMapOf<Pair<String, String>, DailyUsageEntity>()
        var deletedBefore: String? = null

        override suspend fun upsert(usage: DailyUsageEntity) {
            rows[usage.day to usage.packageName] = usage
        }

        override suspend fun forDay(day: String): List<DailyUsageEntity> =
            rows.values.filter { it.day == day }

        override fun observeDay(day: String): Flow<List<DailyUsageEntity>> = flowOf(emptyList())

        override suspend fun get(day: String, packageName: String): DailyUsageEntity? =
            rows[day to packageName]

        override suspend fun deleteBefore(beforeDay: String): Int {
            deletedBefore = beforeDay
            return 0
        }
    }

    private class FixedClock(private val nowMs: Long, private val zone: ZoneId) : UsageClock {
        override fun nowMs(): Long = nowMs
        override fun zone(): ZoneId = zone
    }

    private fun tracker(dao: MemoryDao): RoomUsageTracker =
        RoomUsageTracker(dao, FixedClock(1_796_436_000_000L, zone))

    @Test
    fun `durasi terukur ditambahkan ke hari yang disebut pemanggil`() = runTest {
        val dao = MemoryDao()

        tracker(dao).recordUsage(
            packageName = "com.google.android.youtube",
            day = hariIni,
            durationMs = 60_000L,
            nowMs = 1_796_436_000_000L,
        )

        val row = dao.rows[hariIni to "com.google.android.youtube"]
        assertEquals(60_000L, row?.totalMs)
    }

    @Test
    fun `dua sesi aplikasi sama dijumlahkan bukan ditimpa`() = runTest {
        val dao = MemoryDao()
        val t = tracker(dao)

        t.recordUsage("com.a", hariIni, 30_000L, 1_796_436_000_000L)
        t.recordUsage("com.a", hariIni, 45_000L, 1_796_436_100_000L)

        assertEquals(75_000L, dao.rows[hariIni to "com.a"]?.totalMs)
    }

    @Test
    fun `hari dari pemanggil dipakai apa adanya walau jam di baris itu berbeda`() = runTest {
        val dao = MemoryDao()

        // Potongan kemarin: `nowMs`-nya tepat di tengah malam (= awal hari ini).
        // Menurunkan hari dari `nowMs` akan menaruh 30 detik ini di hari ini.
        tracker(dao).recordUsage(
            packageName = "com.a",
            day = kemarin,
            durationMs = 30_000L,
            nowMs = 1_796_436_000_000L,
        )

        assertEquals(30_000L, dao.rows[kemarin to "com.a"]?.totalMs)
        assertTrue(
            "potongan kemarin tidak boleh tercatat di hari ini",
            dao.rows[hariIni to "com.a"] == null,
        )
    }

    @Test
    fun `durasi nol atau negatif diabaikan`() = runTest {
        val dao = MemoryDao()
        val t = tracker(dao)

        t.recordUsage("com.a", hariIni, 0L, 1_796_436_000_000L)
        t.recordUsage("com.a", hariIni, -5_000L, 1_796_436_000_000L)

        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `titik acuan laporan ketukan ikon ikut dimajukan`() = runTest {
        val dao = MemoryDao()

        tracker(dao).recordUsage("com.a", hariIni, 60_000L, 1_796_436_000_000L)

        // Tanpa ini, bila izin Usage Access dicabut nanti, `reportForeground`
        // menghitung selisih dari waktu lama dan menambah lonjakan palsu.
        assertEquals(1_796_436_000_000L, dao.rows[hariIni to "com.a"]?.lastForegroundMs)
    }
}
