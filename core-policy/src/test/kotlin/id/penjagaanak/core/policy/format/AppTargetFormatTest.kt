package id.penjagaanak.core.policy.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Nama target untuk layar orang tua.
 *
 * **Bug yang dijaga test ini:** permintaan izin domain tampil sebagai "Com" atau
 * "Id" karena diproses sebagai nama paket. Orang tua lalu menyetujui sesuatu yang
 * tidak bisa ia kenali — dan itu keputusan yang menyangkut anaknya.
 */
class AppTargetFormatTest {

    @Test
    fun `domain ditampilkan apa adanya, bukan dianggap nama paket`() {
        assertEquals("contoh.com", AppTargetFormat.display("domain", "contoh.com"))
        assertEquals(
            "belajar.kemdikbud.go.id",
            AppTargetFormat.display("domain", "belajar.kemdikbud.go.id"),
        )
        // Ini yang dulu rusak: "Com" dan "Id".
        assertEquals(false, AppTargetFormat.display("domain", "contoh.com") == "Com")
    }

    @Test
    fun `domain dibersihkan dari skema, www, path, dan huruf besar`() {
        assertEquals(
            "contoh.com",
            AppTargetFormat.display("domain", "https://www.CONTOH.com/halaman?x=1"),
        )
        assertEquals("contoh.com", AppTargetFormat.display("domain", "http://contoh.com/"))
    }

    @Test
    fun `aplikasi tetap memakai nama paket yang dirapikan`() {
        assertEquals(
            "Youtube",
            AppTargetFormat.display("app", "com.google.android.youtube"),
        )
        assertEquals("Instagram", AppTargetFormat.display("app", "com.instagram.android"))
    }

    @Test
    fun `jenis target tidak dikenal diperlakukan sebagai aplikasi`() {
        // Lebih baik menampilkan nama aplikasi daripada menebak sebagai domain.
        assertEquals("Whatsapp", AppTargetFormat.display(null, "com.whatsapp"))
        assertEquals("Whatsapp", AppTargetFormat.display("", "com.whatsapp"))
        assertEquals("Whatsapp", AppTargetFormat.display("APP", "com.whatsapp"))
    }

    @Test
    fun `tambahan waktu tidak tampil sebagai nama aplikasi`() {
        // Bug nyata: "waktu-bermain" pernah tampil sebagai "Waktu-bermain"
        // seolah aplikasi, lalu bisa masuk daftar aturan aplikasi.
        assertEquals(
            "Tambahan waktu bermain",
            AppTargetFormat.display("time", "waktu-bermain"),
        )
        assertEquals("Tambahan waktu bermain", AppTargetFormat.display("TIME", ""))
    }

    @Test
    fun `target kosong tidak menghasilkan teks kosong`() {
        assertEquals("Situs", AppTargetFormat.display("domain", "   "))
        assertEquals("Aplikasi", AppTargetFormat.display("app", ""))
        assertTrue(AppTargetFormat.display("domain", "").isNotBlank())
    }
}
