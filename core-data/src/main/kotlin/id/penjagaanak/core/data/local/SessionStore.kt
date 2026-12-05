package id.penjagaanak.core.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import id.penjagaanak.core.data.auth.AuthSession
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Penyimpanan token sesi orang tua.
 *
 * **Mengapa terpisah dari [ProfileStore]:** profil (nama panggilan, ID anak) bukan
 * rahasia dan disimpan di DataStore biasa. Token sesi adalah kredensial — bila
 * perangkat hilang, token itu bisa dipakai memantau anak. Karena itu token
 * disimpan **terenkripsi** (`EncryptedSharedPreferences`, kunci di Android
 * Keystore) sesuai `SECURITY-PRIVACY.md` §T9.
 *
 * Token **tidak pernah** dicetak ke log.
 */
interface SessionStore {
    /** Token Bearer, atau `null` bila belum masuk. */
    val token: Flow<String?>

    /** Ambil sekali (untuk header permintaan). */
    fun current(): String?

    suspend fun setToken(token: String?)

    suspend fun clear()

    /**
     * Sesi lengkap (token + refresh + kedaluwarsa).
     *
     * Implementasi bawaan menurunkan sesi dari token saja, supaya penyimpanan
     * sederhana (mis. tiruan di test) tetap memenuhi kontrak. Penyimpanan
     * sungguhan menimpanya agar refresh token ikut tersimpan.
     */
    fun session(): AuthSession? = current()?.takeIf { it.isNotBlank() }?.let { AuthSession(it) }

    /** Simpan sesi lengkap. Implementasi bawaan hanya menyimpan token akses. */
    suspend fun setSession(session: AuthSession?) {
        setToken(session?.accessToken)
    }
}

@Singleton
class EncryptedSessionStore @Inject constructor(
    private val context: Context,
) : SessionStore {

    private val cache = MutableStateFlow<String?>(null)

    private val prefs by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.onFailure {
            // Jangan diam: kegagalan enkripsi membuat semua penyimpanan token hilang.
            android.util.Log.e(TAG, "EncryptedSharedPreferences gagal dibuat", it)
        }.getOrNull()
    }

    override val token: Flow<String?> = cache.asStateFlow()

    override fun current(): String? = read(KEY_TOKEN).also { cache.value = it }

    override suspend fun setToken(token: String?) {
        setSession(token?.trim()?.takeIf { it.isNotEmpty() }?.let { AuthSession(it) })
    }

    override fun session(): AuthSession? {
        val access = read(KEY_TOKEN) ?: return null
        cache.value = access
        return AuthSession(
            accessToken = access,
            refreshToken = read(KEY_REFRESH),
            expiresAtEpochMs = read(KEY_EXPIRES)?.toLongOrNull() ?: 0L,
        )
    }

    override suspend fun setSession(session: AuthSession?) {
        // commit() bukan apply(): token harus benar-benar tertulis sebelum proses
        // bisa berhenti. Dengan apply(), penulisan bisa hilang dan pengguna
        // melihat "belum masuk" padahal token baru saja disimpan.
        prefs?.edit()?.apply {
            if (session == null) {
                remove(KEY_TOKEN)
                remove(KEY_REFRESH)
                remove(KEY_EXPIRES)
            } else {
                putString(KEY_TOKEN, session.accessToken)
                val refresh = session.refreshToken?.takeIf { it.isNotBlank() }
                if (refresh == null) remove(KEY_REFRESH) else putString(KEY_REFRESH, refresh)
                if (session.expiresAtEpochMs > 0L) {
                    putString(KEY_EXPIRES, session.expiresAtEpochMs.toString())
                } else {
                    remove(KEY_EXPIRES)
                }
            }
        }?.commit()
        cache.value = session?.accessToken
    }

    override suspend fun clear() {
        prefs?.edit()?.clear()?.commit()
        cache.value = null
    }

    private fun read(key: String): String? = runCatching {
        prefs?.getString(key, null)?.takeIf { it.isNotBlank() }
    }.onFailure {
        android.util.Log.e(TAG, "Gagal membaca data sesi", it)
    }.getOrNull()

    private companion object {
        const val TAG = "SessionStore"
        const val FILE_NAME = "sesi_orangtua_terenkripsi"
        const val KEY_TOKEN = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
    }
}
