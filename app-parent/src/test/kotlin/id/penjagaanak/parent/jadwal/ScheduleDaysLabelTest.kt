package id.penjagaanak.parent.jadwal

import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleMode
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

    @Test
    fun `ringkasan jadwal memuat hari dan rentang jam`() {
        val jadwal = ParentSchedule(
            id = "s1",
            name = "Jam belajar",
            days = setOf(1, 2, 3, 4, 5),
            startTime = "14:00",
            endTime = "16:00",
            mode = ScheduleMode.KunciSemua,
        )

        assertEquals("Sen–Jum · 14:00–16:00", scheduleSummary(jadwal))
    }

    @Test
    fun `inisial hari satu huruf untuk chip`() {
        // Chip di desain hanya memuat satu huruf; "Sen" dan "Sab" sama-sama "S",
        // jadi urutannya harus konsisten dengan hari ISO.
        assertEquals(listOf("S", "S", "R", "K", "J", "S", "M"), (1..7).map { dayInitial(it) })
    }

    @Test
    fun `mengetuk hari menambah atau membuangnya`() {
        assertEquals(setOf(1, 2), toggleDay(setOf(1), 2))
        assertEquals(setOf(2), toggleDay(setOf(1, 2), 1))
    }

    @Test
    fun `mode jadwal disebut dalam kalimat`() {
        assertEquals("Semua aplikasi dikunci", scheduleModeLabel(ScheduleMode.KunciSemua))
        assertEquals(
            "Hanya aplikasi yang diizinkan",
            scheduleModeLabel(ScheduleMode.HanyaYangDiizinkan),
        )
    }
}
