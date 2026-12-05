package id.penjagaanak.core.ui.format

/**
 * Pemformatan durasi untuk antarmuka berbahasa Indonesia.
 *
 * Aturan (`DESIGN.md` §2): singkat, tanpa spasi berlebih, dan **tidak** memakai
 * angka nol di depan. Contoh: 600_000 ms → `10m`, 6_000_000 ms → `1j 40m`.
 */
object DurationFormat {

    /**
     * Format ringkas: `0m`, `45m`, `1j`, `2j 05m`.
     * Menit selalu dua digit bila ada jam, agar lebarnya stabil di daftar.
     */
    fun short(millis: Long): String {
        val totalMinutes = (millis.coerceAtLeast(0) / 60_000)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0L -> "${minutes}m"
            minutes == 0L -> "${hours}j"
            else -> "${hours}j ${minutes.toString().padStart(2, '0')}m"
        }
    }

    /**
     * Kalimat durasi dengan detik: `45 detik`, `1 menit 15 detik`, `1 jam 2 menit`.
     *
     * Dipakai saat selisih kecil **menentukan** sesuatu — mis. batas 1 menit yang
     * sudah terpakai 75 detik. [spoken] membulatkan ke bawah sehingga keduanya
     * tampil "1 menit", dan anak membaca angka yang tampak tidak melewati batas.
     */
    fun precise(millis: Long): String {
        val totalSeconds = millis.coerceAtLeast(0) / 1_000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours jam $minutes menit"
            hours > 0 -> "$hours jam"
            minutes > 0 && seconds > 0 -> "$minutes menit $seconds detik"
            minutes > 0 -> "$minutes menit"
            else -> "$seconds detik"
        }
    }

    /** Kalimat durasi lengkap: `52 menit`, `1 jam 5 menit`, `2 jam`. */
    fun spoken(millis: Long): String {
        val totalMinutes = (millis.coerceAtLeast(0) / 60_000)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0L -> "$minutes menit"
            minutes == 0L -> "$hours jam"
            else -> "$hours jam $minutes menit"
        }
    }
}
