package id.penjagaanak.parent.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kartu status di Beranda.
 *
 * **Risiko bila salah:** aplikasi mengklaim "Anak Anda terlindungi" padahal belum
 * ada HP anak yang menjalankan aturan. Orang tua lalu mengira anaknya aman dan
 * berhenti memeriksa. Larangan L8: jangan tampilkan klaim yang belum terbukti.
 */
class HomeUiStateTest {

    @Test
    fun `profil anak saja belum berarti terlindungi`() {
        // `isPaired` hanya menandakan profil anak ada di perangkat orang tua.
        val state = HomeUiState(childId = "child-1", isPaired = true, pairedDeviceCount = 0)

        assertFalse(state.isProtectionActive)
    }

    @Test
    fun `ada HP anak yang pairing berarti perlindungan aktif`() {
        val state = HomeUiState(childId = "child-1", isPaired = true, pairedDeviceCount = 1)

        assertTrue(state.isProtectionActive)
    }

    @Test
    fun `jumlah perangkat belum diketahui bukan berarti nol`() {
        // Server versi lama belum mengirim `device_count`. Menyimpulkannya sebagai
        // nol akan menampilkan "HP anak belum terhubung" untuk perangkat yang
        // sebenarnya sudah terhubung.
        val state = HomeUiState(childId = "child-1", isPaired = true, pairedDeviceCount = null)

        assertFalse(state.isProtectionActive)
    }

    @Test
    fun `HP anak yang berhenti melapor tidak disebut terlindungi`() {
        // Bug nyata: kartu tetap hijau "Anak Anda terlindungi" meski HP anak sudah
        // berjam-jam tidak melapor. Aturannya mungkin masih tersimpan di sana,
        // tetapi tidak ada bukti perangkatnya hidup — bisa saja dimatikan atau
        // aplikasinya dihentikan. Itu klaim kosong (Larangan L8).
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = true,
        )

        assertFalse(state.isProtectionActive)
    }

    @Test
    fun `HP anak yang baru melapor disebut terlindungi`() {
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = false,
        )

        assertTrue(state.isProtectionActive)
    }

    @Test
    fun `keadaan awal tidak mengklaim terlindungi`() {
        val state = HomeUiState()

        assertFalse(state.isPaired)
        assertFalse(state.isProtectionActive)
    }
}
