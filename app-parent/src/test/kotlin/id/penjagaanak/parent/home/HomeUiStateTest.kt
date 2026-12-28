package id.penjagaanak.parent.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun `perangkat yang melaporkan izinnya dicabut tidak disebut terlindungi`() {
        // Perangkat sendiri melapor `protection_ok = false`: aturan tersimpan,
        // tetapi izin Akses penggunaan/notifikasi dicabut sehingga durasi tidak
        // terukur dan batas waktu tidak ditegakkan. Kartu hijau di sini adalah
        // klaim kosong (Larangan L8).
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = false,
            protectionOk = false,
        )

        assertFalse(state.isProtectionActive)
        assertEquals("Izin di HP anak perlu diperiksa", state.protectionTitle)
        assertEquals("Perlu diperiksa", state.protectionStatusLabel)
        assertTrue(state.protectionNote!!.contains("Akses penggunaan"))
    }

    @Test
    fun `perangkat yang melaporkan perlindungan utuh disebut terlindungi`() {
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = false,
            protectionOk = true,
        )

        assertTrue(state.isProtectionActive)
        assertEquals("Anak Anda terlindungi", state.protectionTitle)
        assertEquals("Aktif", state.protectionStatusLabel)
        assertNull(state.protectionNote)
    }

    @Test
    fun `status izin yang belum diketahui tidak dianggap bocor`() {
        // `null` = server versi lama belum mengirim `protection_ok`. Ketiadaan
        // data bukan bukti izin dicabut, jadi kartu tetap memakai kalimat biasa.
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = false,
            protectionOk = null,
        )

        assertTrue(state.isProtectionActive)
        assertEquals("Anak Anda terlindungi", state.protectionTitle)
        assertNull(state.protectionNote)
    }

    @Test
    fun `HP yang berhenti melapor tidak dituduh izinnya dicabut`() {
        // Cron `flag_offline_devices` (0004) menyetel `protection_ok = false` untuk
        // perangkat yang berhenti melapor. Nilai itu tidak boleh dibaca sebagai
        // "izin dicabut": sebabnya beda dan jalan keluarnya beda (HP mati vs izin
        // dimatikan) — sebab yang salah adalah data karangan (Larangan L8).
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 1,
            lastSeenAt = "2026-12-05T08:00:00Z",
            lastSeenIsStale = true,
            protectionOk = false,
        )

        assertFalse(state.isProtectionActive)
        assertEquals("HP anak belum melapor lagi", state.protectionTitle)
        assertNull(state.protectionNote)
    }

    @Test
    fun `belum ada HP anak - tidak ada catatan izin yang menyesatkan`() {
        // Tanpa perangkat, catatan "izin di HP anak dicabut" tidak masuk akal.
        val state = HomeUiState(
            childId = "child-1",
            isPaired = true,
            pairedDeviceCount = 0,
            protectionOk = false,
        )

        assertFalse(state.isProtectionActive)
        assertEquals("HP anak belum terhubung", state.protectionTitle)
        assertNull(state.protectionNote)
    }
}
