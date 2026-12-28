package id.penjagaanak.parent.jadwal

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Label hari di tab Jadwal.
 *
 * **Mengapa diuji:** hari dari server berupa angka ISO (1..7). Salah menerjemahkan
 * berarti orang tua membaca "Senin–Jumat" untuk jadwal yang sebenarnya berlaku
 * Sabtu–Minggu, lalu mengira HP anak terkunci di jam yang salah.
 */
class ScheduleDaysLabelTest {

    @Test
    fun `tujuh hari disebut setiap hari`() {
        assertEquals("Setiap hari", scheduleDaysLabel((1..7).toSet()))
    }

    @Test
    fun `rentang berurutan ditulis ringkas`() {
        assertEquals("Sen–Jum", scheduleDaysLabel(setOf(1, 2, 3, 4, 5)))
        assertEquals("Sab–Min", scheduleDaysLabel(setOf(6, 7)))
    }

    @Test
    fun `hari tidak berurutan disebut satu per satu`() {
        assertEquals("Sen, Rab, Jum", scheduleDaysLabel(setOf(1, 3, 5)))
    }

    @Test
    fun `urutan masukan tidak mempengaruhi hasil`() {
        assertEquals(
            scheduleDaysLabel(setOf(5, 1, 3)),
            scheduleDaysLabel(setOf(1, 3, 5)),
        )
    }

    @Test
    fun `tanpa hari tidak dikarang menjadi setiap hari`() {
        assertEquals("Tanpa hari", scheduleDaysLabel(emptySet()))
    }
}
