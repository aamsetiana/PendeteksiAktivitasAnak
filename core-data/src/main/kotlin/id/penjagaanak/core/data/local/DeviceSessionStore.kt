package id.penjagaanak.core.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/**
 * Penyimpanan token perangkat anak (hasil pairing).
 *
 * **Mengapa terenkripsi:** token ini memberi akses ke aturan dan laporan anak.
 * Bila HP anak hilang atau di-root, token teks biasa bisa dipakai pihak lain untuk
 * membaca data anak. Disimpan dengan `EncryptedSharedPreferences` (kunci di
 * Android Keystore), sama seperti token orang tua (`SECURITY-PRIVACY.md` §T9).
 *
 * Token **tidak pernah** dicetak ke log.
 */
interface DeviceSessionStore {
    /** Token Bearer perangkat, atau `null` bila belum pairing. */
    val token: Flow<String?>

    /** Apakah perangkat sudah terhubung ke akun orang tua? */
    val isPaired: Flow<Boolean>

    fun current(): String?

    /**
     * ID anak yang terhubung, disimpan bersama token saat pairing.
     *
     * Disimpan eksplisit, bukan diurai dari isi JWT: format token adalah urusan
     * server, dan mengandalkannya membuat aplikasi rusak diam-diam bila bentuk
     * token berubah.
     */
    fun childId(): String?

    suspend fun setToken(token: String?, childId: String?)

    suspend fun clear()
}

@Singleton
class EncryptedDeviceSessionStore @Inject constructor(
    private val context: Context,
) : DeviceSessionStore {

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
            // Jangan diam: kegagalan enkripsi membuat token hilang dan perangkat
            // tampak "belum pairing" padahal sudah.
            android.util.Log.e(TAG, "EncryptedSharedPreferences perangkat gagal dibuat", it)
        }.getOrNull()
    }

    override val token: Flow<String?> = cache.asStateFlow()

    override val isPaired: Flow<Boolean> = cache.asStateFlow().map { !it.isNullOrBlank() }

    override fun current(): String? = read().also { cache.value = it }

    override fun childId(): String? = runCatching {
        prefs?.getString(KEY_CHILD, null)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    override suspend fun setToken(token: String?, childId: String?) {
        val trimmed = token?.trim()?.takeIf { it.isNotEmpty() }
        // commit(), bukan apply(): token harus benar-benar tertulis sebelum proses
        // bisa berhenti. Dengan apply(), penulisan bisa hilang dan perangkat
        // meminta pairing ulang padahal baru saja berhasil.
        prefs?.edit()?.apply {
            if (trimmed == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, trimmed)
            val id = childId?.trim()
            if (id.isNullOrEmpty()) remove(KEY_CHILD) else putString(KEY_CHILD, id)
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
        android.util.Log.e(TAG, "Gagal membaca token perangkat", it)
    }.getOrNull()

    private companion object {
        const val TAG = "DeviceSessionStore"
        const val FILE_NAME = "sesi_perangkat_terenkripsi"
        const val KEY_TOKEN = "device_token"
        const val KEY_CHILD = "child_id"
    }
}
