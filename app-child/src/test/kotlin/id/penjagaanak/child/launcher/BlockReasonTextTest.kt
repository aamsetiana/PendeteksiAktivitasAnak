package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.ReasonCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Teks layar blokir per sebab.
 *
 * **Risiko bila salah:** anak yang aplikasinya diblokir orang tua membaca "waktu
 * bermain habis" lalu menunggu sampai besok untuk hal yang tidak akan berubah —
 * dan orang tua dikira sudah mengatur batas waktu yang tidak pernah ia atur
 * (Larangan L8). Sebab yang berbeda wajib berbunyi berbeda.
 */
class BlockReasonTextTest {

    @Test
    fun `batas waktu habis menyebut waktu, bukan aturan orang tua`() {
        val teks = blockReasonText(ReasonCode.DAILY_LIMIT_REACHED)

        assertTrue(teks.title.contains("Waktu bermain habis"))
        assertTrue(teks.reason.contains("hari ini sudah habis"))
    }

    @Test
    fun `diblokir orang tua tidak menyebut waktu habis`() {
        val teks = blockReasonText(ReasonCode.APP_RULE_BLOCK)

        assertTrue(teks.title.contains("dikunci"))
        assertTrue(teks.reason.contains("belum mengizinkan"))
        // Inilah bug lama: semua sebab memakai judul "Waktu bermain habis".
        assertFalse(teks.title.contains("habis"))
    }

    @Test
    fun `jadwal aktif menyebut jam belajar`() {
        val teks = blockReasonText(ReasonCode.SCHEDULE_BLOCK)

        assertTrue(teks.title.contains("jam belajar", ignoreCase = true))
        assertFalse(teks.title.contains("habis", ignoreCase = true))
    }

    @Test
    fun `setiap sebab punya judul yang tidak kosong`() {
        // Alasan "boleh" tetap harus punya teks yang masuk akal bila layar blokir
        // sampai dipanggil karena data yang tidak sinkron.
        ReasonCode.entries.forEach { reason ->
            val teks = blockReasonText(reason)
            assertTrue("judul kosong untuk $reason", teks.title.isNotBlank())
            assertTrue("sebab kosong untuk $reason", teks.reason.isNotBlank())
        }
    }
}
