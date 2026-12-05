package id.penjagaanak.core.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Durasi tampil di kartu status dan daftar aktivitas; salah format = salah baca
 * oleh orang tua. Test ini mengunci perilakunya.
 */
class DurationFormatTest {

    @Test
    fun `format ringkas memakai menit dan jam`() {
        assertEquals("0m", DurationFormat.short(0))
        assertEquals("0m", DurationFormat.short(30_000))
        assertEquals("1m", DurationFormat.short(60_000))
        assertEquals("10m", DurationFormat.short(600_000))
        assertEquals("52m", DurationFormat.short(52 * 60_000L))
        assertEquals("1j", DurationFormat.short(60 * 60_000L))
        assertEquals("1j 40m", DurationFormat.short(100 * 60_000L))
        // Menit dua digit agar lebar teks stabil di daftar.
        assertEquals("2j 05m", DurationFormat.short(125 * 60_000L))
    }

    @Test
    fun `format kalimat memakai kata lengkap`() {
        assertEquals("0 menit", DurationFormat.spoken(0))
        assertEquals("52 menit", DurationFormat.spoken(52 * 60_000L))
        assertEquals("1 jam", DurationFormat.spoken(60 * 60_000L))
        assertEquals("1 jam 40 menit", DurationFormat.spoken(100 * 60_000L))
    }

    @Test
    fun `durasi negatif dianggap nol`() {
        assertEquals("0m", DurationFormat.short(-5_000))
        assertEquals("0 menit", DurationFormat.spoken(-5_000))
    }

    @Test
    fun `format presisi menampilkan detik saat selisihnya menentukan`() {
        // Batas 1 menit yang terpakai 75 detik harus terlihat melewati batas.
        // Dengan pembulatan ke bawah, keduanya tampil "1 menit" dan blokirnya
        // tampak tidak masuk akal bagi anak.
        assertEquals("1 menit 15 detik", DurationFormat.precise(75_000))
        assertEquals("1 menit", DurationFormat.precise(60_000))
        assertEquals("45 detik", DurationFormat.precise(45_000))
        assertEquals("2 jam 5 menit", DurationFormat.precise(125 * 60_000L))
        assertEquals("0 detik", DurationFormat.precise(-5_000))
    }

    @Test
    fun `detik dibulatkan ke bawah ke menit`() {
        // 59 detik belum genap semenit — jangan tampil "1m".
        assertEquals("0m", DurationFormat.short(59_999))
        assertEquals("1m", DurationFormat.short(119_999))
    }
}
