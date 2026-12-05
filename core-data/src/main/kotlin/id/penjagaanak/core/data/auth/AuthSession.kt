package id.penjagaanak.core.data.auth

/**
 * Sesi orang tua hasil masuk ke Supabase Auth.
 *
 * **Mengapa kedaluwarsa ikut disimpan:** token Supabase berumur ±1 jam. Bila
 * hanya token yang disimpan, aplikasi tampak berfungsi saat diuji lalu tiba-tiba
 * menjawab 401 satu jam kemudian — pengguna melihat "Anda belum masuk" padahal
 * baru saja masuk. Dengan menyimpan `refreshToken` dan waktu kedaluwarsa, sesi
 * bisa diperbarui tanpa meminta sandi lagi.
 */
data class AuthSession(
    val accessToken: String,
    val refreshToken: String? = null,
    /**
     * Waktu kedaluwarsa (epoch ms). `0` = tidak diketahui.
     *
     * Bila tidak diketahui, sesi **tidak** dianggap kedaluwarsa lebih awal —
     * menebak terlalu agresif membuat aplikasi memanggil refresh terus-menerus.
     */
    val expiresAtEpochMs: Long = 0L,
) {
    /**
     * Apakah token perlu diperbarui sebelum dipakai?
     *
     * [skewMs] sengaja ada: token yang tinggal beberapa detik lagi akan
     * kedaluwarsa saat permintaan sedang berjalan, dan hasilnya 401 meski
     * pemeriksaan di perangkat lolos.
     */
    fun isExpired(nowMs: Long = System.currentTimeMillis(), skewMs: Long = DEFAULT_SKEW_MS): Boolean {
        if (expiresAtEpochMs <= 0L) return false
        return nowMs >= expiresAtEpochMs - skewMs
    }

    companion object {
        /** Perbarui 60 detik lebih awal agar tidak kedaluwarsa di tengah permintaan. */
        const val DEFAULT_SKEW_MS: Long = 60_000L
    }
}
