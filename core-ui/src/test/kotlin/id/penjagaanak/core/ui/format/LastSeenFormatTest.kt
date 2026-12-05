package id.penjagaanak.core.ui.format

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kalimat "terakhir melapor" di Beranda orang tua.
 *
 * **Risiko bila salah:** orang tua membaca waktu yang salah tentang HP anaknya.
 * Dua kesalahan yang paling mudah terjadi: mengarang waktu saat server tidak
 * mengirimnya, dan menyebutnya "terakhir terlihat" padahal aplikasi ini tidak
 * memantau layar anak (`ADR-008`).
 */
class LastSeenFormatTest {

    private val sekarang = Instant.parse("2026-12-05T15:00:00Z")

    @Test
    fun `laporan baru disebut baru saja`() {
        assertEquals(
            "Baru saja",
            LastSeenFormat.relativeLabel("2026-12-05T14:59:10Z", sekarang),
        )
    }

    @Test
    fun `laporan beberapa menit lalu memakai menit`() {
        assertEquals(
            "5 menit lalu",
            LastSeenFormat.relativeLabel("2026-12-05T14:55:00Z", sekarang),
        )
    }

    @Test
    fun `laporan berjam-jam lalu memakai jam`() {
        assertEquals(
            "3 jam lalu",
            LastSeenFormat.relativeLabel("2026-12-05T12:00:00Z", sekarang),
        )
    }

    @Test
    fun `laporan berhari-hari lalu memakai hari`() {
        assertEquals(
            "2 hari lalu",
            LastSeenFormat.relativeLabel("2026-12-03T15:00:00Z", sekarang),
        )
    }

    @Test
    fun `lama sekali tidak menjadi angka hari yang membingungkan`() {
        // "412 hari lalu" tidak menambah informasi apa pun dan terlihat seperti
        // galat perhitungan.
        assertEquals(
            "Lebih dari seminggu lalu",
            LastSeenFormat.relativeLabel("2025-01-01T00:00:00Z", sekarang),
        )
    }

    @Test
    fun `waktu yang tidak dikirim server tidak dikarang`() {
        assertNull(LastSeenFormat.relativeLabel(null, sekarang))
        assertNull(LastSeenFormat.relativeLabel("", sekarang))
        assertNull(LastSeenFormat.relativeLabel("bukan-waktu", sekarang))
    }

    @Test
    fun `jam perangkat yang lebih lambat tidak menghasilkan angka negatif`() {
        // Server bisa sedikit lebih maju dari jam HP orang tua.
        assertEquals(
            "Baru saja",
            LastSeenFormat.relativeLabel("2026-12-05T15:00:30Z", sekarang),
        )
    }

    @Test
    fun `format dengan offset waktu tetap terbaca`() {
        // Supabase mengirim UTC, tetapi bentuk dengan offset tidak boleh gagal
        // diurai dan berakhir sebagai "tidak diketahui".
        assertEquals(
            "1 jam lalu",
            LastSeenFormat.relativeLabel("2026-12-05T21:00:00+07:00", sekarang),
        )
    }

    @Test
    fun `laporan lebih tua dari ambang server dianggap basi`() {
        // Ambang 45 menit sama dengan cron server, supaya HP orang tua dan server
        // tidak saling bertentangan soal perangkat ini offline atau tidak.
        assertTrue(LastSeenFormat.isStale("2026-12-05T14:00:00Z", sekarang))
        assertFalse(LastSeenFormat.isStale("2026-12-05T14:30:00Z", sekarang))
    }

    @Test
    fun `waktu tidak diketahui bukan berarti basi`() {
        // Tanpa laporan sama sekali, "basi" adalah kesimpulan yang tidak berdasar.
        assertFalse(LastSeenFormat.isStale(null, sekarang))
    }
}
