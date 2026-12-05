package id.penjagaanak.parent.pairing

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Teks sisa waktu kode pairing.
 *
 * **Mengapa diuji:** kode pairing dibacakan dari layar. Bila teksnya kacau
 * ("37907474 menit"), orang tua mengira aplikasi rusak dan tidak jadi menghubungkan
 * HP anak — padahal kodenya baik-baik saja.
 */
class PairingCountdownFormatTest {

    @Test
    fun `nol dan negatif menjadi nol detik`() {
        assertEquals("0 detik", formatRemaining(0))
        assertEquals("0 detik", formatRemaining(-5))
    }

    @Test
    fun `kurang dari satu menit hanya menampilkan detik`() {
        assertEquals("48 detik", formatRemaining(48))
    }

    @Test
    fun `menit dan detik ditampilkan bersama`() {
        assertEquals("9 menit 12 detik", formatRemaining(9 * 60 + 12))
    }

    @Test
    fun `tepat satu menit tidak menyebut detik`() {
        assertEquals("1 menit", formatRemaining(60))
    }

    @Test
    fun `di atas satu jam memakai jam`() {
        // Kasus nyata dari verifikasi: server mengirim kedaluwarsa jauh di masa
        // depan, dan layar menampilkan "37907474 menit".
        assertEquals("2 jam", formatRemaining(2 * 3_600))
        assertEquals("1 jam 30 menit", formatRemaining(3_600 + 30 * 60))
    }

    @Test
    fun `nilai sangat besar tidak menghasilkan angka mentah`() {
        val teks = formatRemaining(2_274_448_488L)

        // Tidak ada angka jutaan menit; satuannya jam.
        assertEquals("631791 jam 14 menit", teks)
        assertEquals(false, teks.contains("37907474"))
    }

    @Test
    fun `kode sepuluh menit tampil wajar`() {
        // Durasi kode yang sebenarnya (API.md §1).
        assertEquals("10 menit", formatRemaining(600))
    }
}
