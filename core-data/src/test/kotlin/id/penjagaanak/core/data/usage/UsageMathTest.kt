package id.penjagaanak.core.data.usage

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Perhitungan pemakaian menentukan angka "waktu bermain" yang dilihat anak dan
 * orang tua. Salah hitung = batas waktu tidak adil, jadi perilakunya dikunci.
 */
class UsageMathTest {

    @Test
    fun `laporan pertama tidak menambah waktu`() {
        // Tanpa titik acuan sebelumnya, tidak ada durasi yang bisa dihitung.
        assertEquals(0L, UsageMath.sessionDeltaMs(null, nowMs = 1_000_000))
    }

    @Test
    fun `selisih waktu dihitung apa adanya`() {
        val start = 1_000_000L
        assertEquals(60_000L, UsageMath.sessionDeltaMs(start, start + 60_000))
        assertEquals(5_000L, UsageMath.sessionDeltaMs(start, start + 5_000))
    }

    @Test
    fun `jam mundur tidak menghasilkan waktu negatif`() {
        assertEquals(0L, UsageMath.sessionDeltaMs(1_000_000, 900_000))
        assertEquals(0L, UsageMath.sessionDeltaMs(1_000_000, 1_000_000))
    }

    @Test
    fun `sesi sangat panjang dibatasi agar angka tidak meledak`() {
        // Mis. perangkat mati semalaman lalu dinyalakan lagi.
        val semalaman = 10 * 60 * 60_000L
        assertEquals(UsageMath.MAX_SESSION_MS, UsageMath.sessionDeltaMs(0L, semalaman))
    }

    @Test
    fun `batas sesi masuk akal untuk pemakaian anak`() {
        // Di bawah satu jam, tetapi cukup longgar untuk sesi menonton wajar.
        assertEquals(30 * 60_000L, UsageMath.MAX_SESSION_MS)
    }
}
