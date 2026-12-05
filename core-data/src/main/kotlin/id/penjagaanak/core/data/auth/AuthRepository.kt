package id.penjagaanak.core.data.auth

import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/** Hasil satu operasi otentikasi. */
sealed interface AuthResult {
    /** Berhasil; sesi sudah tersimpan di [SessionStore]. */
    data class Success(val session: AuthSession) : AuthResult

    /**
     * Pendaftaran berhasil, tetapi akun menunggu konfirmasi email.
     *
     * Dibedakan dari [Success] karena pengguna **belum** bisa memakai aplikasi:
     * menampilkan "berhasil masuk" akan menyesatkan.
     */
    data object NeedsEmailConfirmation : AuthResult

    /** Gagal dengan pesan yang sudah layak ditampilkan ke pengguna. */
    data class Failure(val message: String) : AuthResult
}

/**
 * Otentikasi orang tua.
 *
 * **Mengapa dipisah dari repository lain:** hanya kelas ini yang menyentuh token
 * masuk. Repository lain cukup membaca [SessionStore]; dengan begitu aturan
 * "token hanya ditulis di satu tempat" bisa diperiksa.
 *
 * Pesan galat sengaja dibedakan per kasus. "Email atau sandi salah" dan
 * "server tidak dapat dihubungi" adalah dua masalah berbeda dengan tindakan
 * berbeda pula; menyatukannya menjadi "gagal masuk" membuat orang tua mencoba
 * hal yang salah berulang kali.
 */
interface AuthRepository {
    /** Apakah ada sesi tersimpan (belum tentu masih valid). */
    fun isSignedIn(): Boolean

    suspend fun signIn(email: String, password: String): AuthResult

    suspend fun signUp(email: String, password: String): AuthResult

    /** Perbarui token bila sudah/tidak lama kedaluwarsa. `true` bila sesi siap dipakai. */
    suspend fun refreshIfNeeded(): Boolean

    suspend fun signOut()
}

@Singleton
class DefaultAuthRepository @Inject constructor(
    private val api: SupabaseAuthApi,
    private val sessionStore: SessionStore,
    private val profileStore: ProfileStore,
    private val json: Json,
) : AuthRepository {

    /**
     * Apakah aplikasi sudah punya anon key.
     *
     * Disuntik lewat konstruktor kedua (bukan dibaca langsung di tempat pakai)
     * supaya bisa diuji tanpa build varian: unit test tidak membawa anon key
     * sungguhan, dan tanpa ini semua test login berhenti di "belum dikonfigurasi".
     * Tidak dijadikan parameter `@Inject` karena Hilt tidak bisa menyediakan
     * `Function0<Boolean>`.
     */
    private var isConfigured: () -> Boolean = {
        id.penjagaanak.core.data.BuildConfig.SUPABASE_ANON_KEY.isNotBlank()
    }

    /** Konstruktor untuk unit test: menentukan sendiri status konfigurasi. */
    internal constructor(
        api: SupabaseAuthApi,
        sessionStore: SessionStore,
        profileStore: ProfileStore,
        json: Json,
        isConfigured: () -> Boolean,
    ) : this(api, sessionStore, profileStore, json) {
        this.isConfigured = isConfigured
    }

    override fun isSignedIn(): Boolean = !sessionStore.current().isNullOrBlank()

    override suspend fun signIn(email: String, password: String): AuthResult {
        val cleanEmail = email.trim()
        val validation = validate(cleanEmail, password)
        if (validation != null) return AuthResult.Failure(validation)
        if (!isConfigured()) return AuthResult.Failure(NOT_CONFIGURED)

        return runCatching { api.signInWithPassword(PasswordGrant(cleanEmail, password)) }
            .fold(
                onSuccess = { response -> store(response, fallback = "Email atau sandi salah.") },
                onFailure = { AuthResult.Failure(it.toAuthMessage()) },
            )
    }

    override suspend fun signUp(email: String, password: String): AuthResult {
        val cleanEmail = email.trim()
        val validation = validate(cleanEmail, password)
        if (validation != null) return AuthResult.Failure(validation)
        if (!isConfigured()) return AuthResult.Failure(NOT_CONFIGURED)

        return runCatching { api.signUp(SignUpRequest(cleanEmail, password)) }
            .fold(
                onSuccess = { response ->
                    val session = response.toSession()
                    if (session == null) {
                        // Konfirmasi email aktif: belum ada sesi, dan itu bukan galat.
                        AuthResult.NeedsEmailConfirmation
                    } else {
                        sessionStore.setSession(session)
                        AuthResult.Success(session)
                    }
                },
                onFailure = { AuthResult.Failure(it.toAuthMessage()) },
            )
    }

    override suspend fun refreshIfNeeded(): Boolean {
        val session = sessionStore.session() ?: return false
        if (!session.isExpired()) return true

        val refreshToken = session.refreshToken ?: run {
            // Tidak bisa diperbarui: hapus agar layar menampilkan "belum masuk",
            // bukan galat 401 berulang yang membingungkan.
            sessionStore.clear()
            return false
        }

        return runCatching { api.refresh(RefreshGrant(refreshToken)) }
            .fold(
                onSuccess = { response ->
                    val baru = response.toSession()
                    if (baru == null) {
                        sessionStore.clear()
                        false
                    } else {
                        sessionStore.setSession(baru)
                        true
                    }
                },
                onFailure = {
                    // Refresh ditolak (token dicabut/kedaluwarsa) → sesi memang
                    // tidak berlaku lagi. Galat jaringan **tidak** menghapus sesi:
                    // pengguna hanya sedang offline, bukan keluar.
                    if (it.isAuthRejection()) {
                        sessionStore.clear()
                        false
                    } else {
                        // Offline: token lama masih dipakai; server yang menilai.
                        true
                    }
                },
            )
    }

    override suspend fun signOut() {
        sessionStore.clear()
        // Profil anak lokal ikut dihapus. Tanpa ini, orang tua berikutnya yang
        // masuk di perangkat yang sama melihat nama anak dan status "terhubung"
        // milik akun sebelumnya — data orang lain yang tampil sebagai miliknya.
        profileStore.clear()
    }

    private suspend fun store(response: AuthTokenResponse, fallback: String): AuthResult {
        val session = response.toSession()
            ?: return AuthResult.Failure(fallback)
        sessionStore.setSession(session)
        return AuthResult.Success(session)
    }

    /**
     * Validasi sebelum memanggil server.
     *
     * Dilakukan lokal agar kesalahan sepele (email kosong, sandi terlalu pendek)
     * tidak menghabiskan jatah rate limit Supabase.
     */
    private fun validate(email: String, password: String): String? = when {
        email.isEmpty() -> "Email belum diisi."
        !email.contains('@') || email.startsWith('@') || email.endsWith('@') ->
            "Format email belum benar."
        password.length < MIN_PASSWORD_LENGTH ->
            "Kata sandi minimal $MIN_PASSWORD_LENGTH karakter."
        else -> null
    }

    /**
     * Terjemahkan galat HTTP Supabase menjadi kalimat yang bisa ditindaklanjuti.
     *
     * Kode yang dibedakan: 400/422 (kredensial salah atau email sudah dipakai),
     * 429 (terlalu banyak percobaan), dan galat jaringan. Sandi **tidak** pernah
     * dimasukkan ke pesan maupun log.
     */
    private fun Throwable.toAuthMessage(): String {
        if (this !is HttpException) {
            return "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
        }
        val body = runCatching { response()?.errorBody()?.string() }.getOrNull()
        val parsed = body?.let {
            runCatching { json.decodeFromString(AuthErrorBody.serializer(), it) }.getOrNull()
        }
        val code = parsed?.errorCode ?: parsed?.error

        return when {
            code == "invalid_credentials" || code == "invalid_grant" ->
                "Email atau sandi salah."
            code == "user_already_exists" || code == "email_exists" ->
                "Email ini sudah terdaftar. Coba masuk."
            code == "weak_password" ->
                "Kata sandi terlalu lemah. Gunakan minimal $MIN_PASSWORD_LENGTH karakter."
            code == "email_not_confirmed" ->
                "Email belum dikonfirmasi. Periksa kotak masuk Anda."
            code == "over_email_send_rate_limit" || this.code() == 429 ->
                "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi."
            this.code() == 400 || this.code() == 422 ->
                // Pesan server dipakai bila ada: biasanya lebih spesifik daripada
                // tebakan kita, dan tidak memuat sandi.
                parsed?.errorDescription ?: parsed?.msg ?: "Email atau sandi tidak diterima."
            this.code() == 401 -> "Email atau sandi salah."
            else -> "Server menolak permintaan masuk. Coba lagi nanti."
        }
    }

    /** Apakah kegagalan berarti token benar-benar tidak berlaku lagi? */
    private fun Throwable.isAuthRejection(): Boolean = this is HttpException && code() in 400..499

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val NOT_CONFIGURED =
            "Aplikasi ini belum diatur untuk terhubung ke server. " +
                "Hubungi pembuat aplikasi."
    }
}
