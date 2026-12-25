package id.penjagaanak.child.usage

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Perhitungan durasi pemakaian dari event UsageStats.
 *
 * **Risiko bila salah:** angka "waktu bermain" yang dilihat anak dan orang tua
 * salah. Dobel hitung membuat batas waktu habis terlalu cepat (tidak adil);
 * hitungan hilang membuat batas tidak pernah tercapai (aturan tidak jalan).
 */
class UsageSessionMathTest {

    private val zone = ZoneId.of("Asia/Jakarta")

    /** 5 Des 2026 10:00 WIB. */
    private val base = 1_796_436_000_000L

    private fun event(pkg: String, tsMs: Long, foreground: Boolean) =
        ForegroundEvent(packageName = pkg, tsMs = tsMs, foreground = foreground)

    @Test
    fun `sesi sederhana dihitung dari foreground sampai background`() {
        val sessions = UsageSessionMath.sessionsFrom(
            listOf(
                event("com.a", base, foreground = true),
                event("com.a", base + 60_000, foreground = false),
            ),
            toMs = base + 120_000,
        )

        assertEquals(1, sessions.size)
        assertEquals(base, sessions.single().startMs)
        assertEquals(base + 60_000, sessions.single().endMs)
    }

    @Test
    fun `sesi yang masih berjalan dihitung sampai waktu pembacaan`() {
        // Aplikasi masih terbuka saat dibaca: tanpa ini, pemakaian yang sedang
        // berlangsung tidak terhitung sama sekali.
        val sessions = UsageSessionMath.sessionsFrom(
            listOf(event("com.a", base, foreground = true)),
            toMs = base + 45_000,
        )

        assertEquals(1, sessions.size)
        assertEquals(base, sessions.single().startMs)
        // `null` berarti masih berjalan; pemotongan yang menentukan ujungnya.
        assertEquals(null, sessions.single().endMs)
    }

    @Test
    fun `background tanpa foreground diabaikan`() {
        // Tanpa titik awal, durasi tidak bisa diketahui. Menebaknya berarti
        // menciptakan angka palsu (Larangan L8).
        val sessions = UsageSessionMath.sessionsFrom(
            listOf(event("com.a", base, foreground = false)),
            toMs = base + 60_000,
        )

        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `dua foreground berurutan memotong sesi sebelumnya`() {
        // Anak berpindah aplikasi tanpa event background untuk yang pertama
        // (bisa terjadi saat proses aplikasi pertama dibunuh sistem).
        val sessions = UsageSessionMath.sessionsFrom(
            listOf(
                event("com.a", base, foreground = true),
                event("com.b", base + 30_000, foreground = true),
                event("com.b", base + 50_000, foreground = false),
            ),
            toMs = base + 60_000,
        )

        assertEquals(2, sessions.size)
        assertEquals("com.a", sessions[0].packageName)
        assertEquals(base + 30_000, sessions[0].endMs)
        assertEquals("com.b", sessions[1].packageName)
        assertEquals(20_000L, sessions[1].endMs!! - sessions[1].startMs)
    }

    @Test
    fun `potongan hanya mengambil bagian setelah polling sebelumnya`() {
        val sessions = listOf(
            ForegroundSession("com.a", base, base + 100_000),
        )

        // Polling kedua mulai di base+60.000: hanya 40 detik terakhir yang baru.
        val slices = UsageSessionMath.slices(sessions, base + 60_000, base + 120_000, zone)

        assertEquals(1, slices.size)
        assertEquals(40_000L, slices.single().durationMs)
    }

    @Test
    fun `sesi yang seluruhnya sudah tercatat tidak dihitung lagi`() {
        val sessions = listOf(ForegroundSession("com.a", base, base + 10_000))

        val slices = UsageSessionMath.slices(sessions, base + 20_000, base + 60_000, zone)

        assertTrue("sesi lama tidak boleh dihitung ulang", slices.isEmpty())
    }

    @Test
    fun `sesi yang menyeberang tengah malam dipecah ke dua hari`() {
        val tengahMalam = UsageSessionMath.dayStartMs(base, zone) + 24 * 60 * 60_000L
        val sessions = listOf(
            ForegroundSession("com.a", tengahMalam - 30_000, tengahMalam + 90_000),
        )

        val slices = UsageSessionMath.slices(sessions, tengahMalam - 60_000, tengahMalam + 120_000, zone)

        assertEquals(2, slices.size)
        val kemarin = slices.first { it.day == UsageSessionMath.dayKey(tengahMalam - 1, zone) }
        val hariIni = slices.first { it.day == UsageSessionMath.dayKey(tengahMalam, zone) }
        assertEquals(30_000L, kemarin.durationMs)
        assertEquals(90_000L, hariIni.durationMs)
    }

    @Test
    fun `jendela waktu mundur tidak menghasilkan potongan negatif`() {
        val sessions = listOf(ForegroundSession("com.a", base, base + 60_000))

        // Jam perangkat mundur: `to` lebih awal dari `from`.
        val slices = UsageSessionMath.slices(sessions, base + 60_000, base + 30_000, zone)

        assertTrue(slices.isEmpty())
    }

    @Test
    fun `sesi yang belum berakhir dipotong di batas waktu pembacaan`() {
        val sessions = listOf(ForegroundSession("com.a", base, endMs = null))

        val slices = UsageSessionMath.slices(sessions, base, base + 25_000, zone)

        assertEquals(25_000L, slices.single().durationMs)
    }

    @Test
    fun `dua sesi aplikasi sama dalam satu hari dijumlahkan`() {
        val sessions = listOf(
            ForegroundSession("com.a", base, base + 10_000),
            ForegroundSession("com.a", base + 60_000, base + 75_000),
        )

        val slices = UsageSessionMath.slices(sessions, base, base + 120_000, zone)

        assertEquals(1, slices.size)
        assertEquals(25_000L, slices.single().durationMs)
    }

    @Test
    fun `aplikasi berbeda menghasilkan potongan terpisah`() {
        val sessions = listOf(
            ForegroundSession("com.a", base, base + 10_000),
            ForegroundSession("com.b", base + 10_000, base + 25_000),
        )

        val slices = UsageSessionMath.slices(sessions, base, base + 30_000, zone)

        assertEquals(2, slices.size)
        assertEquals(15_000L, slices.first { it.packageName == "com.b" }.durationMs)
    }

    @Test
    fun `awal hari mengikuti zona waktu perangkat`() {
        val start = UsageSessionMath.dayStartMs(base, zone)
        // 5 Des 2026 00:00 WIB = 4 Des 17:00 UTC.
        assertEquals("2026-12-04T17:00:00Z", java.time.Instant.ofEpochMilli(start).toString())
        assertEquals("2026-12-05", UsageSessionMath.dayKey(start, zone))
    }

    @Test
    fun `zona waktu berbeda menghasilkan kunci hari berbeda`() {
        // 5 Des 2026 18:00 UTC = 6 Des 01:00 WIB.
        val ts = 1_796_493_600_000L
        assertEquals("2026-12-05", UsageSessionMath.dayKey(ts, ZoneId.of("UTC")))
        assertEquals("2026-12-06", UsageSessionMath.dayKey(ts, zone))
    }
}
