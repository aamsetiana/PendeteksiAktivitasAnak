package id.penjagaanak.core.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Kontrak Supabase Auth (GoTrue) yang dipakai aplikasi orang tua.
 *
 * Hanya tiga operasi yang dibutuhkan Fase 1: masuk, daftar, dan memperbarui token.
 * Semua endpoint menerima header `apikey` berisi anon key — itu bukan rahasia
 * server, dan RLS tetap yang menentukan apa yang boleh dibaca.
 *
 * Catatan: **tidak** memakai `Authorization: Bearer` untuk masuk/daftar, karena
 * belum ada sesi. Untuk refresh, token lama dikirim di body sesuai kontrak GoTrue.
 */
interface SupabaseAuthApi {

    @retrofit2.http.POST("token?grant_type=password")
    suspend fun signInWithPassword(
        @retrofit2.http.Body body: PasswordGrant,
    ): AuthTokenResponse

    @retrofit2.http.POST("signup")
    suspend fun signUp(
        @retrofit2.http.Body body: SignUpRequest,
    ): AuthTokenResponse

    @retrofit2.http.POST("token?grant_type=refresh_token")
    suspend fun refresh(
        @retrofit2.http.Body body: RefreshGrant,
    ): AuthTokenResponse
}

@Serializable
data class PasswordGrant(
    val email: String,
    val password: String,
)

@Serializable
data class SignUpRequest(
    val email: String,
    val password: String,
)

@Serializable
data class RefreshGrant(
    @SerialName("refresh_token") val refreshToken: String,
)

/**
 * Respons token Supabase.
 *
 * Saat pendaftaran dengan konfirmasi email aktif, Supabase mengembalikan user
 * tanpa `access_token`. Karena itu semua field sesi bersifat opsional — pemanggil
 * harus memeriksa apakah sesi benar-benar terbentuk.
 */
@Serializable
data class AuthTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Long? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val user: AuthUser? = null,
) {
    /** Sesi dari respons ini, atau `null` bila server tidak memberi token. */
    fun toSession(nowMs: Long = System.currentTimeMillis()): AuthSession? {
        val access = accessToken?.takeIf { it.isNotBlank() } ?: return null
        val expiresIn = expiresInSeconds?.takeIf { it > 0 }
        return AuthSession(
            accessToken = access,
            refreshToken = refreshToken?.takeIf { it.isNotBlank() },
            expiresAtEpochMs = expiresIn?.let { nowMs + it * 1000L } ?: 0L,
        )
    }
}

@Serializable
data class AuthUser(
    val id: String? = null,
    val email: String? = null,
)

/**
 * Galat Supabase Auth dalam bentuk yang bisa ditampilkan.
 *
 * GoTrue membalas `{"error":"invalid_grant","error_description":"..."}` atau
 * `{"code":400,"msg":"..."}` tergantung versi. Keduanya dibaca supaya pengguna
 * mendapat penjelasan yang benar, bukan "terjadi kesalahan".
 */
@Serializable
data class AuthErrorBody(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
)
