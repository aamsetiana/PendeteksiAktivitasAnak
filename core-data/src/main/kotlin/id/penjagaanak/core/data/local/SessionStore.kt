package id.penjagaanak.core.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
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
 * Token **tidak pernah** dicetak ke log (dijaga `TokenLogGuardTest`).
 */
interface SessionStore {
    /** Token Bearer, atau `null` bila belum masuk. */
    val token: Flow<String?>

    /** Ambil sekali (untuk header permintaan). */
    fun current(): String?

    suspend fun setToken(token: String?)

    suspend fun clear()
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

    override fun current(): String? = read().also { cache.value = it }

    override suspend fun setToken(token: String?) {
        val trimmed = token?.trim()?.takeIf { it.isNotEmpty() }
        prefs?.edit()?.apply {
            if (trimmed == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, trimmed)
        // commit() bukan apply(): token harus benar-benar tertulis sebelum proses
        // bisa berhenti. Dengan apply(), penulisan bisa hilang dan pengguna
        // melihat "belum masuk" padahal token baru saja disimpan.
        }?.commit()
        cache.value = trimmed
    }

    override suspend fun clear() {
        prefs?.edit()?.clear()?.commit()
        cache.value = null
    }

    private fun read(): String? = runCatching {
        prefs?.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
    }.onFailure {
        android.util.Log.e(TAG, "Gagal membaca token sesi", it)
    }.getOrNull()

    private companion object {
        const val TAG = "SessionStore"
        const val FILE_NAME = "sesi_orangtua_terenkripsi"
        const val KEY_TOKEN = "access_token"
    }
}
