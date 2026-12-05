package id.penjagaanak.core.data.remote

import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.SessionStore
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Menambahkan header `Authorization: Bearer <token>` ke setiap permintaan.
 *
 * **Mengapa ini ada:** token sesi yang tersimpan tetapi tidak dikirim sama saja
 * dengan belum masuk — server menolak dengan 401 dan layar menampilkan galat
 * yang membingungkan. Sebelum ini, `OkHttpClient` tidak punya interceptor apa
 * pun, sehingga `SessionStore` hanya menjadi hiasan.
 *
 * Token dibaca **saat permintaan dikirim**, bukan saat klien dibuat: pengguna
 * bisa masuk setelah aplikasi berjalan, dan token bisa diperbarui.
 *
 * Catatan keamanan: token **tidak** dicatat ke log, dan header tidak ditambahkan
 * bila token kosong (jangan mengirim `Bearer ` kosong).
 */
class AuthInterceptor(
    private val sessionStore: SessionStore,
    private val deviceSessionStore: DeviceSessionStore? = null,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = token()
        if (token.isNullOrBlank()) return chain.proceed(request)

        return chain.proceed(
            request.newBuilder()
                .header("Authorization", "Bearer $token")
                .build(),
        )
    }

    /**
     * Token yang tersedia, bila ada.
     *
     * Aplikasi orang tua dan aplikasi anak berbagi modul jaringan ini, tetapi
     * memakai jenis sesi berbeda: orang tua punya sesi pengguna, anak punya token
     * perangkat hasil pairing. Keduanya diperiksa supaya satu implementasi cukup
     * untuk dua aplikasi — tanpa cabang "aplikasi mana ini" di lapisan jaringan.
     */
    private fun token(): String? =
        sessionStore.current()?.takeIf { it.isNotBlank() }
            ?: deviceSessionStore?.current()?.takeIf { it.isNotBlank() }
}
