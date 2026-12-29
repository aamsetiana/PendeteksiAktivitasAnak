package id.penjagaanak.core.ui.format

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tanggal persetujuan kebijakan privasi.
 *
 * **Risiko bila salah:** catatan kepatuhan menampilkan tanggal yang salah, atau
 * mengarang tanggal saat server mengirim nilai yang tidak terbaca (Larangan L8).
 */
class ConsentDateFormatTest {

    // Zona disuntik: hasil tidak boleh bergantung zona mesin (CI UTC vs WIB).
    private val wib = ZoneId.of("Asia/Jakarta")

    @Test
    fun `waktu UTC ditampilkan dalam tanggal dan jam lokal`() {
        // 10:00 UTC = 17.00 WIB di hari yang sama.
        assertEquals(
            "29 Desember 2026, 17.00",
            ConsentDateFormat.label("2026-12-29T10:00:00Z", wib),
        )
    }

    @Test
    fun `pergeseran hari mengikuti zona tampilan`() {
        // 20:00 UTC = 03.00 WIB keesokan harinya.
        assertEquals(
            "30 Desember 2026, 03.00",
            ConsentDateFormat.label("2026-12-29T20:00:00Z", wib),
        )
    }

    @Test
    fun `nilai kosong atau rusak tidak menghasilkan tanggal karangan`() {
        assertNull(ConsentDateFormat.label(null, wib))
        assertNull(ConsentDateFormat.label("", wib))
        assertNull(ConsentDateFormat.label("bukan-tanggal", wib))
    }

    @Test
    fun `format dengan offset juga diterima`() {
        // Server Supabase mengirim `+00:00`, bukan hanya `Z`.
        assertEquals(
            "29 Desember 2026, 17.00",
            ConsentDateFormat.label("2026-12-29T10:00:00+00:00", wib),
        )
    }
}
