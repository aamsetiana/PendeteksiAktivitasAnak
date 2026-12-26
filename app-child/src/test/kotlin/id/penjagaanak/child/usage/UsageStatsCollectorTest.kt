package id.penjagaanak.child.usage

import id.penjagaanak.child.FakeUsageClock
import id.penjagaanak.core.data.local.EventQueueEntity
import id.penjagaanak.core.data.repository.EventRepository
import id.penjagaanak.core.data.usage.AppUsageToday
import id.penjagaanak.core.data.usage.UsageTracker
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pengumpul pemakaian nyata (FR-04, FR-09).
 *
 * **Bug yang dijaga test ini:** setiap polling membaca ulang seluruh sesi hari
 * itu, sehingga pemakaian yang sama dicatat berkali-kali. Angka "waktu bermain"
 * membengkak dan batas waktu habis padahal anak baru memakai sebentar.
 */
class UsageStatsCollectorTest {

    private val zone = ZoneId.of("Asia/Jakarta")
    private val now = 1_796_436_000_000L // 5 Des 2026 09:00 WIB (02:00 UTC)

    private class FakeAccess(var granted: Boolean = true) : UsageAccess {
        override fun isGranted(): Boolean = granted
    }

    private class FakeReader(private val events: List<ForegroundEvent>) : UsageStatsReader {
        var calls = 0
        override fun events(fromMs: Long, toMs: Long): List<ForegroundEvent> {
            calls++
            return events
        }
    }

    private class FakeCursor(var value: Long = 0L) : UsageCursorStore {
        override fun lastPollMs(): Long = value
        override fun setLastPollMs(tsMs: Long) {
            value = tsMs
        }
    }

    /** Satu pemakaian yang dicatat, lengkap dengan harinya. */
    private data class Recorded(
        val packageName: String,
        val day: String,
        val durationMs: Long,
        val nowMs: Long,
    )

    /** Mencatat pemakaian yang masuk, bukan sekadar menerimanya. */
    private class FakeUsage : UsageTracker {
        val recorded = mutableListOf<Recorded>()

        override fun todayTotal(): Flow<Long> = flowOf(0L)
        override fun todayByApp(): Flow<List<AppUsageToday>> = flowOf(emptyList())
        override suspend fun reportForeground(packageName: String, nowMs: Long) = Unit
        override suspend fun recordUsage(
            packageName: String,
            day: String,
            durationMs: Long,
            nowMs: Long,
        ) {
            recorded += Recorded(packageName, day, durationMs, nowMs)
        }
    }

    private class FakeEvents : EventRepository {
        val enqueued = mutableListOf<EventQueueEntity>()
        override fun pendingCount(): Flow<Int> = MutableStateFlow(0)
        override suspend fun enqueueApp(
            packageName: String,
            action: String,
            durationMs: Long,
            tsEpochMs: Long,
            localDay: String?,
        ) {
            enqueued += EventQueueEntity(
                eventId = "e-${enqueued.size}",
                tsEpochMs = tsEpochMs,
                type = "app",
                target = packageName,
                action = action,
                durationMs = durationMs,
                localDay = localDay,
            )
        }

        override suspend fun enqueueWeb(domain: String, action: String, tsEpochMs: Long) = Unit
        override suspend fun pendingBatch(limit: Int): List<EventQueueEntity> = enqueued
        override suspend fun markSent(ids: List<String>) = Unit
    }

    private fun collector(
        events: List<ForegroundEvent>,
        access: FakeAccess = FakeAccess(),
        cursor: FakeCursor = FakeCursor(),
        usage: FakeUsage = FakeUsage(),
        queue: FakeEvents = FakeEvents(),
        appPackage: String = "id.penjagaanak.child",
        clock: FakeUsageClock = FakeUsageClock(nowMs = now, zoneId = zone),
    ) = DefaultUsageStatsCollector(
        reader = FakeReader(events),
        usageAccess = access,
        cursorStore = cursor,
        usageTracker = usage,
        eventRepository = queue,
        clock = clock,
        selfPackageName = appPackage,
    )

    @Test
    fun `tanpa izin akses penggunaan tidak ada yang dicatat`() = runTest {
        val usage = FakeUsage()
        val queue = FakeEvents()
        val hasil = collector(
            events = listOf(
                ForegroundEvent("com.a", now - 60_000, true),
                ForegroundEvent("com.a", now, false),
            ),
            access = FakeAccess(granted = false),
            usage = usage,
            queue = queue,
        ).collect(now)

        // Angka pemakaian tidak boleh dikarang saat izin belum ada (Larangan L8).
        assertEquals(CollectResult.NoPermission, hasil)
        assertTrue(usage.recorded.isEmpty())
        assertTrue(queue.enqueued.isEmpty())
    }

    @Test
    fun `sesi nyata dicatat ke pemakaian lokal dan antrian event`() = runTest {
        val usage = FakeUsage()
        val queue = FakeEvents()
        val cursor = FakeCursor(value = now - 120_000)

        collector(
            events = listOf(
                ForegroundEvent("com.google.android.youtube", now - 90_000, true),
                ForegroundEvent("com.google.android.youtube", now - 30_000, false),
            ),
            cursor = cursor,
            usage = usage,
            queue = queue,
        ).collect(now)

        assertEquals(1, usage.recorded.size)
        assertEquals("com.google.android.youtube", usage.recorded.single().packageName)
        assertEquals(60_000L, usage.recorded.single().durationMs)
        assertEquals("2026-12-05", usage.recorded.single().day)

        // Satu sumber, dua tujuan: launcher butuh angka lokal, orang tua butuh event.
        assertEquals(1, queue.enqueued.size)
        assertEquals("com.google.android.youtube", queue.enqueued.single().target)
        assertEquals(60_000L, queue.enqueued.single().durationMs)
        // Bukan "open"/"close": satu baris mewakili satu sesi berdurasi.
        assertEquals("session", queue.enqueued.single().action)
    }

    @Test
    fun `polling berikutnya tidak menghitung ulang sesi yang sama`() = runTest {
        val usage = FakeUsage()
        val cursor = FakeCursor(value = now - 120_000)
        val events = listOf(
            ForegroundEvent("com.a", now - 90_000, true),
            ForegroundEvent("com.a", now - 30_000, false),
        )
        val c = collector(events = events, cursor = cursor, usage = usage)

        c.collect(now)
        // Polling kedua satu menit kemudian: event yang sama masih dikembalikan
        // sistem karena jendela `queryEvents` inklusif di tepi.
        c.collect(now + 60_000)

        assertEquals("hanya sekali tercatat", 1, usage.recorded.size)
        assertEquals(60_000L, usage.recorded.single().durationMs)
    }

    @Test
    fun `pembacaan pertama mulai dari awal hari bukan dari nol epoch`() = runTest {
        val usage = FakeUsage()
        val cursor = FakeCursor(value = 0L)
        val awalHari = UsageSessionMath.dayStartMs(now, zone)

        collector(
            events = listOf(
                ForegroundEvent("com.a", awalHari + 60_000, true),
                ForegroundEvent("com.a", awalHari + 120_000, false),
            ),
            cursor = cursor,
            usage = usage,
        ).collect(now)

        assertEquals(60_000L, usage.recorded.single().durationMs)
        assertEquals(now, cursor.value)
    }

    @Test
    fun `waktu memakai launcher sendiri tidak dihitung sebagai waktu bermain`() = runTest {
        val usage = FakeUsage()
        val queue = FakeEvents()
        val cursor = FakeCursor(value = now - 120_000)

        collector(
            events = listOf(
                // Anak memandangi daftar ikon 60 detik.
                ForegroundEvent("id.penjagaanak.child", now - 120_000, true),
                ForegroundEvent("id.penjagaanak.child", now - 60_000, false),
                // Lalu membuka YouTube 30 detik.
                ForegroundEvent("com.google.android.youtube", now - 60_000, true),
                ForegroundEvent("com.google.android.youtube", now - 30_000, false),
            ),
            cursor = cursor,
            usage = usage,
            queue = queue,
        ).collect(now)

        // Launcher adalah rumah, bukan permainan: menghitungnya membuat batas
        // waktu habis hanya karena anak melihat layar utama.
        assertEquals(1, usage.recorded.size)
        assertEquals("com.google.android.youtube", usage.recorded.single().packageName)
        assertEquals(30_000L, usage.recorded.single().durationMs)
    }

    @Test
    fun `titik akhir pembacaan maju setelah pencatatan`() = runTest {
        val cursor = FakeCursor(value = now - 60_000)

        collector(events = emptyList(), cursor = cursor).collect(now)

        // Tanpa majunya titik ini, jendela yang sama dibaca terus-menerus.
        assertEquals(now, cursor.value)
    }

    @Test
    fun `tidak ada pemakaian baru bukan kegagalan`() = runTest {
        val usage = FakeUsage()
        val cursor = FakeCursor(value = now - 60_000)

        val hasil = collector(events = emptyList(), cursor = cursor, usage = usage).collect(now)

        assertEquals(CollectResult.Recorded(emptyList()), hasil)
        assertTrue(usage.recorded.isEmpty())
        assertEquals(now, cursor.value)
    }

    @Test
    fun `jam mundur tidak membuat pencatatan berputar`() = runTest {
        val usage = FakeUsage()
        val cursor = FakeCursor(value = now)

        val hasil = collector(
            events = listOf(ForegroundEvent("com.a", now - 60_000, true)),
            cursor = cursor,
            usage = usage,
        ).collect(now - 10_000)

        assertEquals(CollectResult.Recorded(emptyList()), hasil)
        assertTrue(usage.recorded.isEmpty())
        // Titik akhir tidak dimundurkan: memundurkannya akan membaca ulang
        // pemakaian yang sudah tercatat.
        assertEquals(now, cursor.value)
    }

    @Test
    fun `sesi lintas tengah malam dicatat pada hari masing-masing`() = runTest {
        val usage = FakeUsage()
        val awalHariIni = UsageSessionMath.dayStartMs(now, zone)
        val cursor = FakeCursor(value = awalHariIni - 60_000)

        collector(
            events = listOf(
                // Anak bermain 30 detik sebelum tengah malam dan 90 detik sesudahnya.
                ForegroundEvent("com.a", awalHariIni - 30_000, true),
                ForegroundEvent("com.a", awalHariIni + 90_000, false),
            ),
            cursor = cursor,
            usage = usage,
        ).collect(now)

        // Bug yang dijaga: hari diturunkan dari akhir potongan, sehingga 30 detik
        // milik kemarin ikut tercatat di hari ini — "waktu bermain" langsung
        // terpakai padahal harinya baru mulai (FR-09 AC2).
        val perHari = usage.recorded.associate { it.day to it.durationMs }
        assertEquals(
            mapOf(
                UsageSessionMath.dayKey(awalHariIni - 1, zone) to 30_000L,
                UsageSessionMath.dayKey(awalHariIni, zone) to 90_000L,
            ),
            perHari,
        )
    }

    @Test
    fun `zona waktu diambil dari jam yang disuntik, bukan zona mesin`() = runTest {
        // `now` = 02:00 UTC tanggal 5 Des. Di Los Angeles itu masih **tanggal 4**
        // pukul 18:00, jadi awal hari lokal = 4 Des 08:00 UTC.
        val usage = FakeUsage()
        val zonaMesinLain = ZoneId.of("America/Los_Angeles")
        val awalHariLokal = UsageSessionMath.dayStartMs(now, zonaMesinLain)
        val cursor = FakeCursor(value = 0L)

        collector(
            events = listOf(
                ForegroundEvent("com.a", awalHariLokal + 60_000, true),
                ForegroundEvent("com.a", awalHariLokal + 120_000, false),
            ),
            cursor = cursor,
            usage = usage,
            clock = FakeUsageClock(nowMs = now, zoneId = zonaMesinLain),
        ).collect(now)

        // **Bug yang dijaga:** kolektor dulu memakai `ZoneId.systemDefault()`.
        // Di perangkat keduanya sama, tetapi di test zona sistem mengikuti mesin:
        // test batas hari lolos di laptop WIB dan gagal di runner CI yang UTC
        // (persis yang terjadi pada PR ini). Yang diuji di sini: zona yang
        // dipakai adalah zona yang disuntik, bukan zona mesin yang kebetulan
        // sedang berjalan.
        assertEquals(60_000L, usage.recorded.single().durationMs)
        assertEquals("2026-12-04", usage.recorded.single().day)
    }

    @Test
    fun `event membawa tanggal lokal yang sama dengan hari pencatatan`() = runTest {
        val queue = FakeEvents()
        val awalHariIni = UsageSessionMath.dayStartMs(now, zone)
        val cursor = FakeCursor(value = awalHariIni - 60_000)

        collector(
            events = listOf(
                // 30 detik sebelum tengah malam + 90 detik sesudahnya.
                ForegroundEvent("com.a", awalHariIni - 30_000, true),
                ForegroundEvent("com.a", awalHariIni + 90_000, false),
            ),
            cursor = cursor,
            queue = queue,
        ).collect(now)

        // **Mengapa ini penting:** server tidak tahu zona waktu HP anak. Tanpa
        // `local_day`, ia mengelompokkan laporan dengan tanggal UTC — pemakaian
        // 00:00–07:00 WIB akan tampil di hari kemarin. Tanggal lokal yang sudah
        // dihitung di sini harus ikut ke antrian event, bukan hanya ke
        // `daily_usage` lokal.
        val kemarin = UsageSessionMath.dayKey(awalHariIni - 1, zone)
        val hariIni = UsageSessionMath.dayKey(awalHariIni, zone)
        assertEquals(listOf(kemarin, hariIni), queue.enqueued.map { it.localDay })
        assertEquals(listOf(30_000L, 90_000L), queue.enqueued.map { it.durationMs })
    }
}
