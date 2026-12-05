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
 * Sesi perangkat anak hasil pairing.
 *
 * **Mengapa kedaluwarsa dan refresh token ikut disimpan:** `pair-redeem` memberi
 * *access token* Supabase yang berumur ±1 jam. Tanpa refresh token, setelah satu
 * jam `GET /policy` dijawab 401 dan aturan orang tua **berhenti sampai** ke HP
 * anak — tanpa galat yang terlihat, karena launcher diam-diam memakai simpanan
 * terakhir. Perangkat tampak terlindungi padahal aturannya membeku.
 */
data class DeviceSession(
    val accessToken: String,
    val refreshToken: String? = null,
    /** Waktu kedaluwarsa (epoch ms). `0` = tidak diketahui. */
    val expiresAtEpochMs: Long = 0L,
    /** ID anak yang terhubung, disimpan bersama token saat pairing. */
    val childId: String? = null,
    /**
     * ID perangkat di server, diberikan `pair-redeem`.
     *
     * Disimpan supaya heartbeat bisa menyebut perangkat yang mana. Server tetap
     * menentukan identitas dari token (body tidak dipercaya), tetapi mengirim ID
     * yang benar membuat log dan penelusuran tidak menyesatkan.
     */
    val deviceId: String? = null,
) {
    /**
     * Apakah token perlu diperbarui sebelum dipakai?
     *
     * [skewMs] mencegah token kedaluwarsa di tengah permintaan. Bila waktu
     * kedaluwarsa tidak diketahui, sesi **tidak** dianggap kedaluwarsa lebih awal:
     * menebak terlalu agresif membuat perangkat memanggil refresh terus-menerus.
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

    /** Sesi lengkap (token + refresh + kedaluwarsa). */
    fun session(): DeviceSession?

    suspend fun setToken(token: String?, childId: String?)

    /**
     * Simpan sesi lengkap.
     *
     * Implementasi bawaan hanya menyimpan token agar penyimpanan sederhana (mis.
     * tiruan di test) tetap memenuhi kontrak; penyimpanan sungguhan menimpanya.
     */
    suspend fun setSession(session: DeviceSession?) {
        setToken(session?.accessToken, session?.childId)
    }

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

    override fun current(): String? = read(KEY_TOKEN).also { cache.value = it }

    override fun childId(): String? = read(KEY_CHILD)

    override fun session(): DeviceSession? {
        val access = read(KEY_TOKEN) ?: return null
        cache.value = access
        return DeviceSession(
            accessToken = access,
            refreshToken = read(KEY_REFRESH),
            expiresAtEpochMs = read(KEY_EXPIRES)?.toLongOrNull() ?: 0L,
            childId = read(KEY_CHILD),
            deviceId = read(KEY_DEVICE),
        )
    }

    override suspend fun setToken(token: String?, childId: String?) {
        setSession(
            token?.trim()?.takeIf { it.isNotEmpty() }?.let {
                DeviceSession(accessToken = it, childId = childId)
            },
        )
    }

    override suspend fun setSession(session: DeviceSession?) {
        // commit(), bukan apply(): token harus benar-benar tertulis sebelum proses
        // bisa berhenti. Dengan apply(), penulisan bisa hilang dan perangkat
        // meminta pairing ulang padahal baru saja berhasil.
        prefs?.edit()?.apply {
            if (session == null) {
                remove(KEY_TOKEN)
                remove(KEY_REFRESH)
                remove(KEY_EXPIRES)
                remove(KEY_CHILD)
                remove(KEY_DEVICE)
            } else {
                putString(KEY_TOKEN, session.accessToken)
                val refresh = session.refreshToken?.takeIf { it.isNotBlank() }
                if (refresh == null) remove(KEY_REFRESH) else putString(KEY_REFRESH, refresh)
                if (session.expiresAtEpochMs > 0L) {
                    putString(KEY_EXPIRES, session.expiresAtEpochMs.toString())
                } else {
                    remove(KEY_EXPIRES)
                }
                val id = session.childId?.trim()
                if (id.isNullOrEmpty()) remove(KEY_CHILD) else putString(KEY_CHILD, id)
                val perangkat = session.deviceId?.trim()
                if (perangkat.isNullOrEmpty()) {
                    remove(KEY_DEVICE)
                } else {
                    putString(KEY_DEVICE, perangkat)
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
        android.util.Log.e(TAG, "Gagal membaca data sesi perangkat", it)
    }.getOrNull()

    private companion object {
        const val TAG = "DeviceSessionStore"
        const val FILE_NAME = "sesi_perangkat_terenkripsi"
        const val KEY_TOKEN = "device_token"
        const val KEY_REFRESH = "device_refresh_token"
        const val KEY_EXPIRES = "device_expires_at"
        const val KEY_CHILD = "child_id"
        const val KEY_DEVICE = "device_id"
    }
}
