package id.penjagaanak.core.policy.format

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Nama aplikasi tampil di kartu permintaan izin dan daftar aktivitas.
 *
 * Dua bug nyata pernah lolos ke layar: `com.mojang.minecraftpe` tampil
 * "Minecraftpe" dan `com.instagram.android` tampil "Android" — yang kedua
 * menyesatkan karena terbaca seperti sistem operasi.
 */
class AppNameFormatTest {

    @Test
    fun `nama paket biasa`() {
        assertEquals("Youtube", AppNameFormat.display("com.google.android.youtube"))
        assertEquals("Whatsapp", AppNameFormat.display("com.whatsapp"))
        assertEquals("Instagram", AppNameFormat.display("com.instagram.android"))
    }

    @Test
    fun `akhiran teknis dibuang bila masih bermakna`() {
        assertEquals("Minecraft", AppNameFormat.display("com.mojang.minecraftpe"))
        assertEquals("Snapchat", AppNameFormat.display("com.snapchat.android.lite"))
    }

    @Test
    fun `akhiran dipertahankan bila nama menjadi terlalu pendek`() {
        // Nama paket yang seluruhnya kata teknis tetap ditampilkan apa adanya.
        assertEquals("Android", AppNameFormat.display("com.android"))
    }

    @Test
    fun `segmen teknis terakhir dilewati ke segmen sebelumnya`() {
        // "pe" dianggap akhiran teknis, jadi dipakai segmen sebelumnya.
        assertEquals("Example", AppNameFormat.display("com.example.pe"))
        // "app" juga dilewati.
        assertEquals("Kamera", AppNameFormat.display("com.contoh.kamera.app"))
    }

    @Test
    fun `garis bawah menjadi spasi dan tiap kata berhuruf besar`() {
        assertEquals("Nama Panjang", AppNameFormat.display("com.contoh.nama_panjang"))
    }

    @Test
    fun `masukan kosong atau aneh tidak menghasilkan teks kosong`() {
        assertEquals("Aplikasi", AppNameFormat.display(""))
        assertEquals("Aplikasi", AppNameFormat.display("   "))
        // Nama tanpa titik tetap dipakai apa adanya.
        assertEquals("Simple", AppNameFormat.display("simple"))
    }
}
