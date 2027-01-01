package id.penjagaanak.child.protection

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Antrean sinyal tamper persisten dengan deduplikasi cooldown dan batas kapasitas
 * berprioritas (`RANCANGAN.md` §3.4, `PRD.md` FR-12).
 */
class TamperSignalQueueTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `enqueue dan pembacaan ulang persisten lintas instance`() {
        val file = File(tempFolder.newFolder("q1"), "tamper_signals.tsv")
        val queue1 = FileTamperSignalQueue(file)

        val signal = queue1.enqueueIfAllowed(
            type = TamperSignalType.USAGE_ACCESS_REVOKED,
            severity = TamperSeverity.CRITICAL,
            detail = "Izin Akses penggunaan dicabut",
            nowMs = 1_000_000L,
            cooldownMs = 15 * 60_000L,
        )
        assertNotNull(signal)

        val queue2 = FileTamperSignalQueue(file)
        val pending = queue2.pending()
        assertEquals(1, pending.size)
        assertEquals(signal, pending.single())
    }

    @Test
    fun `deduplikasi menahan jenis sama dalam cooldown tetapi mengizinkan setelah lewat atau jenis berbeda`() {
        val file = File(tempFolder.newFolder("q2"), "tamper_signals.tsv")
        val queue = FileTamperSignalQueue(file)
        val cooldown = 15 * 60_000L

        assertNotNull(
            queue.enqueueIfAllowed(
                TamperSignalType.USAGE_ACCESS_REVOKED,
                TamperSeverity.CRITICAL,
                "awal",
                nowMs = 10_000L,
                cooldownMs = cooldown,
            ),
        )
        // Jenis sama dalam masa cooldown -> ditahan.
        assertNull(
            queue.enqueueIfAllowed(
                TamperSignalType.USAGE_ACCESS_REVOKED,
                TamperSeverity.CRITICAL,
                "ulang",
                nowMs = 10_000L + 5 * 60_000L,
                cooldownMs = cooldown,
            ),
        )
        // Jenis berbeda -> tetap masuk.
        assertNotNull(
            queue.enqueueIfAllowed(
                TamperSignalType.VPN_REVOKED,
                TamperSeverity.CRITICAL,
                "vpn mati",
                nowMs = 10_000L + 5 * 60_000L,
                cooldownMs = cooldown,
            ),
        )
        // Setelah cooldown lewat -> jenis lama boleh masuk lagi.
        assertNotNull(
            queue.enqueueIfAllowed(
                TamperSignalType.USAGE_ACCESS_REVOKED,
                TamperSeverity.CRITICAL,
                "setelah cooldown",
                nowMs = 10_000L + cooldown,
                cooldownMs = cooldown,
            ),
        )
        assertEquals(3, queue.pending().size)
    }

    @Test
    fun `recordRecovered menghapus cooldown agar pencabutan ulang langsung tercatat`() {
        val file = File(tempFolder.newFolder("q3"), "tamper_signals.tsv")
        val queue = FileTamperSignalQueue(file)
        val cooldown = 15 * 60_000L

        assertNotNull(
            queue.enqueueIfAllowed(
                TamperSignalType.USAGE_ACCESS_REVOKED,
                TamperSeverity.CRITICAL,
                "cabut 1",
                nowMs = 10_000L,
                cooldownMs = cooldown,
            ),
        )
        queue.recordRecovered(TamperSignalType.USAGE_ACCESS_REVOKED)

        assertNotNull(
            queue.enqueueIfAllowed(
                TamperSignalType.USAGE_ACCESS_REVOKED,
                TamperSeverity.CRITICAL,
                "cabut 2",
                nowMs = 12_000L,
                cooldownMs = cooldown,
            ),
        )
        assertEquals(2, queue.pending().size)
    }

    @Test
    fun `markSent hanya menghapus ID yang cocok`() {
        val file = File(tempFolder.newFolder("q4"), "tamper_signals.tsv")
        val queue = FileTamperSignalQueue(file)

        val s1 = queue.enqueueIfAllowed(
            TamperSignalType.USAGE_ACCESS_REVOKED,
            TamperSeverity.CRITICAL,
            "d1",
            nowMs = 1_000L,
            cooldownMs = 0L,
        )!!
        val s2 = queue.enqueueIfAllowed(
            TamperSignalType.NOTIFICATIONS_DISABLED,
            TamperSeverity.WARNING,
            "d2",
            nowMs = 2_000L,
            cooldownMs = 0L,
        )!!

        queue.markSent(listOf(s1.id))
        val remaining = queue.pending()
        assertEquals(1, remaining.size)
        assertEquals(s2.id, remaining.single().id)
    }

    @Test
    fun `batas kapasitas membuang WARNING tertua sebelum membuang CRITICAL`() {
        val file = File(tempFolder.newFolder("q5"), "tamper_signals.tsv")
        val queue = FileTamperSignalQueue(file, maxSize = 3)

        val warn1 = queue.enqueueIfAllowed(
            TamperSignalType.NOTIFICATIONS_DISABLED,
            TamperSeverity.WARNING,
            "w1",
            nowMs = 1_000L,
            cooldownMs = 0L,
        )!!
        val crit1 = queue.enqueueIfAllowed(
            TamperSignalType.VPN_REVOKED,
            TamperSeverity.CRITICAL,
            "c1",
            nowMs = 2_000L,
            cooldownMs = 0L,
        )!!
        val warn2 = queue.enqueueIfAllowed(
            TamperSignalType.ACCESSIBILITY_DISABLED,
            TamperSeverity.WARNING,
            "w2",
            nowMs = 3_000L,
            cooldownMs = 0L,
        )!!
        val crit2 = queue.enqueueIfAllowed(
            TamperSignalType.DEVICE_ADMIN_DISABLED,
            TamperSeverity.CRITICAL,
            "c2",
            nowMs = 4_000L,
            cooldownMs = 0L,
        )!!

        val ids = queue.pending().map { it.id }
        assertEquals(3, ids.size)
        assertTrue("WARNING tertua harus dibuang lebih dulu", warn1.id !in ids)
        assertTrue(crit1.id in ids)
        assertTrue(warn2.id in ids)
        assertTrue(crit2.id in ids)
    }

    @Test
    fun `berkas antrean rusak jatuh aman ke daftar kosong tanpa melempar`() {
        val file = File(tempFolder.newFolder("q6"), "tamper_signals.tsv")
        file.writeText("baris\trusak\ttidak\tlengkap\nTIPE_ANEH\tCRITICAL\t123\tdetail\n")

        val queue = FileTamperSignalQueue(file)
        assertTrue(queue.pending().isEmpty())
    }
}
