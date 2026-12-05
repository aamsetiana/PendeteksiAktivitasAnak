package id.penjagaanak.core.data.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penyaringan permintaan izin untuk tab Aplikasi.
 *
 * **Risiko bila salah:** tab Aplikasi menampilkan permintaan domain atau tambahan
 * waktu seolah aturan aplikasi. Orang tua lalu menekan "Izinkan" untuk sesuatu yang
 * bukan aplikasi — dan server bisa menulis baris `app_rules` palsu.
 */
class AppRequestsFilterTest {

    private fun req(id: String, type: String, target: String = "com.contoh.app") =
        PendingRequest(id = id, targetType = type, target = target, reason = null)

    @Test
    fun `hanya permintaan aplikasi yang lolos`() {
        val semua = listOf(
            req("1", "app"),
            req("2", "domain", "contoh.com"),
            req("3", "time", "waktu-bermain"),
        )

        val hasil = semua.appRequests()

        assertEquals(1, hasil.size)
        assertEquals("1", hasil.first().id)
    }

    @Test
    fun `tambahan waktu tidak pernah dianggap aplikasi`() {
        // Inilah bug yang pernah ada: "waktu-bermain" dikirim sebagai target_type
        // "app", sehingga tampil sebagai aplikasi dan bisa masuk app_rules.
        val hasil = listOf(req("1", "time", "waktu-bermain")).appRequests()
        assertTrue(hasil.isEmpty())
    }

    @Test
    fun `huruf besar kecil dan spasi tidak membuat permintaan hilang`() {
        val hasil = listOf(
            req("1", "APP"),
            req("2", " App "),
            req("3", "app"),
        ).appRequests()

        assertEquals(3, hasil.size)
    }

    @Test
    fun `jenis tidak dikenal tidak ditampilkan sebagai aplikasi`() {
        // Lebih baik tidak tampil di tab Aplikasi daripada salah tempat.
        val hasil = listOf(req("1", "sesuatu"), req("2", "")).appRequests()
        assertTrue(hasil.isEmpty())
    }

    @Test
    fun `daftar kosong tetap kosong`() {
        assertTrue(emptyList<PendingRequest>().appRequests().isEmpty())
    }
}
