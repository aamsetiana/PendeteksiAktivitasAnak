package id.penjagaanak.core.data.remote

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
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = sessionStore.current()
        if (token.isNullOrBlank()) return chain.proceed(request)

        return chain.proceed(
            request.newBuilder()
                .header("Authorization", "Bearer $token")
                .build(),
        )
    }
}
