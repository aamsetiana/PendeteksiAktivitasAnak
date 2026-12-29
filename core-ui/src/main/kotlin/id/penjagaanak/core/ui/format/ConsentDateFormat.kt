package id.penjagaanak.core.ui.format

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Tanggal persetujuan kebijakan privasi dalam bahasa Indonesia.
 *
 * **Mengapa tanggalnya ditampilkan utuh, bukan "3 hari lalu":** catatan
 * persetujuan adalah bukti kepatuhan (UU PDP). Yang ditanyakan pengawas atau
 * orang tua sendiri adalah *kapan tepatnya* ia menyetujui — "beberapa hari lalu"
 * tidak menjawab itu. Bandingkan dengan `LastSeenFormat`, yang justru memilih
 * bentuk relatif karena dipakai untuk menilai kesegaran laporan perangkat.
 *
 * **Mengapa `null` bisa dikembalikan:** nilai yang tidak bisa diurai tidak boleh
 * ditebak. Pemanggil lalu tidak menampilkan tanggal apa pun — lebih baik diam
 * daripada menampilkan waktu karangan (Larangan L8).
 */
object ConsentDateFormat {

    private val FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))

    /**
     * @param iso waktu ISO-8601 dari server (`2026-12-29T10:00:00Z`), boleh `null`.
     * @param zone zona tampilan; disuntik agar test tidak bergantung zona mesin.
     */
    fun label(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String? {
        val waktu = parse(iso) ?: return null
        return FORMAT.format(waktu.atZone(zone))
    }

    private fun parse(iso: String?): Instant? {
        val teks = iso?.trim()
        if (teks.isNullOrEmpty()) return null
        return runCatching { OffsetDateTime.parse(teks).toInstant() }
            .recoverCatching { Instant.parse(teks) }
            .getOrNull()
    }
}
