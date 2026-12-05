package id.penjagaanak.core.data.auth

import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import javax.inject.Inject
import javax.inject.Singleton
import retrofit2.HttpException

/**
 * Penyegar token perangkat anak.
 *
 * **Mengapa ini ada:** `pair-redeem` memberi *access token* Supabase yang berumur
 * ±1 jam. Tanpa penyegaran, setelah satu jam `GET /policy` dijawab 401 dan aturan
 * orang tua **berhenti sampai** ke HP anak — tanpa galat yang terlihat, karena
 * launcher diam-diam memakai simpanan terakhir. Perangkat tampak terlindungi
 * padahal aturannya membeku.
 *
 * Perangkat memakai endpoint refresh yang sama dengan orang tua (`token?grant_type=
 * refresh_token`). Yang berbeda hanya sumber token: sesi perangkat, bukan sesi
 * pengguna.
 */
interface DeviceTokenRefresher {
    /**
     * Pastikan token perangkat siap dipakai.
     *
     * `true` = token masih berlaku atau berhasil diperbarui.
     * `false` = perangkat harus pairing ulang (refresh token ditolak/dicabut).
     */
    suspend fun refreshIfNeeded(): Boolean
}

@Singleton
class DefaultDeviceTokenRefresher @Inject constructor(
    private val api: SupabaseAuthApi,
    private val store: DeviceSessionStore,
) : DeviceTokenRefresher {

    override suspend fun refreshIfNeeded(): Boolean {
        val session = store.session() ?: return false
        if (!session.isExpired()) return true

        val refreshToken = session.refreshToken
        if (refreshToken.isNullOrBlank()) {
            // Tidak ada cara memperbarui: perangkat harus pairing ulang. Sesi
            // dihapus agar launcher menampilkan keadaan yang bisa ditindaklanjuti,
            // bukan 401 berulang yang membingungkan.
            store.clear()
            return false
        }

        return runCatching { api.refresh(RefreshGrant(refreshToken)) }
            .fold(
                onSuccess = { response ->
                    val baru = response.toSession()
                    if (baru == null) {
                        store.clear()
                        false
                    } else {
                        store.setSession(
                            DeviceSession(
                                accessToken = baru.accessToken,
                                refreshToken = baru.refreshToken ?: refreshToken,
                                expiresAtEpochMs = baru.expiresAtEpochMs,
                                // ID anak tidak ikut di respons refresh; dipertahankan
                                // dari sesi lama karena snapshot aturan memakainya.
                                childId = session.childId,
                                // ID perangkat juga tidak ikut di respons refresh.
                                // Tanpa dipertahankan, heartbeat setelah satu jam
                                // menjawab "belum pairing" dan `last_seen` di server
                                // membeku — perangkat yang hidup tampak mati.
                                deviceId = session.deviceId,
                            ),
                        )
                        true
                    }
                },
                onFailure = { error ->
                    if (error is HttpException && error.code() in 400..499) {
                        // Refresh ditolak (dicabut/kedaluwarsa) → perangkat memang
                        // tidak terhubung lagi.
                        store.clear()
                        false
                    } else {
                        // Offline: token lama masih dipakai; server yang menilai.
                        // Menghapus sesi di sini akan memaksa pairing ulang hanya
                        // karena HP sedang tidak ada internet.
                        true
                    }
                },
            )
    }
}
