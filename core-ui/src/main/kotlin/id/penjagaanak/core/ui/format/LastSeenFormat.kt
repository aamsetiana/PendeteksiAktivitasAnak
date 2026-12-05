package id.penjagaanak.core.ui.format

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Kalimat "kapan terakhir HP anak melapor".
 *
 * **Mengapa bukan "terakhir terlihat":** aplikasi ini tidak memantau layar anak
 * (non-goal `ADR-008`). Yang benar-benar diketahui adalah kapan perangkat terakhir
 * mengirim laporan ke server. Menyebutnya "terlihat" akan menyiratkan pengawasan
 * yang tidak ada.
 *
 * **Mengapa `null` bisa dikembalikan:** server versi lama tidak mengirim field ini,
 * dan nilai yang tidak bisa diurai tidak boleh ditebak. Pemanggil lalu tidak
 * menampilkan baris apa pun — lebih baik diam daripada menampilkan waktu karangan
 * (Larangan L8).
 */
object LastSeenFormat {

    /** Batas umur laporan yang masih disebut "baru saja". */
    private const val FRESH_SECONDS = 120L

    /** Setelah ini, angka hari berhenti bertambah agar tidak jadi "412 hari lalu". */
    private const val MAX_DAYS = 7L

    /**
     * @param iso waktu ISO-8601 dari server (`2026-12-05T14:32:05Z`), boleh `null`.
     * @return kalimat siap tampil, atau `null` bila waktunya tidak diketahui.
     */
    fun relativeLabel(iso: String?, now: Instant = Instant.now()): String? {
        val waktu = parse(iso) ?: return null
        val detik = Duration.between(waktu, now).seconds

        // Jam perangkat bisa lebih lambat dari server; waktu "di masa depan"
        // bukan alasan menampilkan angka negatif.
        if (detik < FRESH_SECONDS) return "Baru saja"

        val menit = detik / 60
        if (menit < 60) return "$menit menit lalu"

        val jam = menit / 60
        if (jam < 24) return "$jam jam lalu"

        val hari = jam / 24
        return if (hari >= MAX_DAYS) "Lebih dari seminggu lalu" else "$hari hari lalu"
    }

    /**
     * `true` bila laporan terakhir sudah lebih tua dari [thresholdMinutes].
     *
     * Ambang ini sama dengan yang dipakai cron server untuk menandai perangkat
     * offline (`0004_cron_jobs.sql`: 45 menit), supaya HP orang tua dan server
     * tidak saling bertentangan.
     */
    fun isStale(
        iso: String?,
        now: Instant = Instant.now(),
        thresholdMinutes: Long = 45L,
    ): Boolean {
        val waktu = parse(iso) ?: return false
        return Duration.between(waktu, now).toMinutes() > thresholdMinutes
    }

    private fun parse(iso: String?): Instant? {
        val teks = iso?.trim()
        if (teks.isNullOrEmpty()) return null
        return runCatching { OffsetDateTime.parse(teks).toInstant() }
            .recoverCatching { Instant.parse(teks) }
            .getOrNull()
    }
}
