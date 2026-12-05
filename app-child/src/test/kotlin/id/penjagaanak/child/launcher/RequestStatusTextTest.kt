package id.penjagaanak.child.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pesan status tombol "Minta tambahan waktu".
 *
 * Aturan: setiap kegagalan harus menjelaskan **apa yang terjadi** dan apa yang bisa
 * dilakukan anak. Pesan "Gagal" telanjang membuat anak mengira ia salah.
 */
class RequestStatusTextTest {

    @Test
    fun `belum menekan tombol berarti tidak ada pesan`() {
        assertNull(requestStatusText(RequestState.IDLE))
    }

    @Test
    fun `setiap keadaan selain idle punya pesan`() {
        val semua = RequestState.entries.filter { it != RequestState.IDLE }
        semua.forEach { state ->
            val pesan = requestStatusText(state)
            assertTrue("$state harus punya pesan", !pesan.isNullOrBlank())
        }
    }

    @Test
    fun `pesan terkirim menjelaskan langkah berikutnya`() {
        val pesan = requestStatusText(RequestState.SENT).orEmpty()
        assertTrue(pesan.contains("terkirim", ignoreCase = true))
        assertTrue(pesan.contains("orang tua", ignoreCase = true))
    }

    @Test
    fun `pesan offline menyebut internet, bukan menyalahkan anak`() {
        val pesan = requestStatusText(RequestState.OFFLINE).orEmpty()
        assertTrue(pesan.contains("internet", ignoreCase = true))
        // Bahasa untuk anak: sapaan "ya", suasana menenangkan (DESIGN.md §6).
        assertTrue(pesan.contains("ya"))
    }

    @Test
    fun `pesan belum terhubung menyebut HP orang tua`() {
        val pesan = requestStatusText(RequestState.NOT_PAIRED).orEmpty()
        assertTrue(pesan.contains("orang tua", ignoreCase = true))
    }

    @Test
    fun `tidak ada pesan yang membocorkan istilah teknis`() {
        RequestState.entries.forEach { state ->
            val pesan = requestStatusText(state).orEmpty().lowercase()
            listOf("exception", "http", "500", "timeout", "null", "pairing", "child_id")
                .forEach { istilah ->
                    assertEquals(
                        "pesan $state membocorkan '$istilah'",
                        false,
                        pesan.contains(istilah),
                    )
                }
        }
    }
}
