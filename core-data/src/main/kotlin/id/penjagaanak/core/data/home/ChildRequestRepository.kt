package id.penjagaanak.core.data.home

import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.policy.EXTRA_TIME_TARGET
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Hasil mengirim permintaan izin dari perangkat anak. */
sealed interface RequestAccessResult {
    data class Sent(val requestId: String) : RequestAccessResult

    /** Belum pairing — tidak ada `child_id` sehingga permintaan tidak bisa dikirim. */
    data object NotPaired : RequestAccessResult

    /** Tidak ada jaringan. Permintaan **tidak** dianggap terkirim. */
    data object Offline : RequestAccessResult

    data class Failed(val message: String) : RequestAccessResult
}

/** Kontrak sisi anak untuk meminta tambahan waktu (FR-07). */
interface ChildRequestRepository {
    /**
     * Minta tambahan waktu.
     *
     * @param targetPackage aplikasi tertentu, atau `null` untuk waktu bermain
     *   secara umum. Yang kedua memakai `target_type = "time"` — **bukan** `app` —
     *   agar tidak diperlakukan sebagai nama paket oleh server.
     */
    suspend fun requestExtraTime(reason: String?, targetPackage: String? = null): RequestAccessResult
}

@Singleton
class DefaultChildRequestRepository @Inject constructor(
    private val api: ChildApi,
    private val deviceSessionStore: DeviceSessionStore,
) : ChildRequestRepository {

    override suspend fun requestExtraTime(
        reason: String?,
        targetPackage: String?,
    ): RequestAccessResult {
        // `child_id` dibaca dari sesi perangkat hasil pairing — **bukan** dari
        // ProfileStore. ProfileStore hanya diisi di HP orang tua; memakainya di
        // sini membuat setiap permintaan dari HP anak dijawab "belum terhubung"
        // padahal perangkatnya sudah pairing.
        val childId = deviceSessionStore.session()?.childId
        if (childId.isNullOrBlank()) return RequestAccessResult.NotPaired

        return try {
            val created = api.requestAccess(
                AccessRequestCreate(
                    childId = childId,
                    // Waktu bermain bukan aplikasi: jenis target harus jujur.
                    targetType = if (targetPackage == null) TARGET_TYPE_TIME else TARGET_TYPE_APP,
                    target = targetPackage ?: GENERAL_TARGET,
                    reason = reason,
                ),
            )
            RequestAccessResult.Sent(created.requestId)
        } catch (e: IOException) {
            RequestAccessResult.Offline
        } catch (e: Exception) {
            RequestAccessResult.Failed("Permintaan belum terkirim. Coba lagi nanti.")
        }
    }

    private companion object {
        /**
         * Target untuk "tambahan waktu bermain" (bukan aplikasi tertentu).
         *
         * Diambil dari `core-policy` agar nilainya **satu sumber** dengan yang
         * dicocokkan `PolicyEngine`. Pernah keduanya berbeda sehingga izin tambahan
         * waktu yang disetujui orang tua tidak pernah membuka apa pun.
         */
        val GENERAL_TARGET = EXTRA_TIME_TARGET
        const val TARGET_TYPE_TIME = "time"
        const val TARGET_TYPE_APP = "app"
    }
}
