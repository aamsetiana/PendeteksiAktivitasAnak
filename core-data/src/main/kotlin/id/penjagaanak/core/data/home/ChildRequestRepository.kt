package id.penjagaanak.core.data.home

import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.ChildApi
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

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
    suspend fun requestExtraTime(reason: String?, targetPackage: String? = null): RequestAccessResult
}

@Singleton
class DefaultChildRequestRepository @Inject constructor(
    private val api: ChildApi,
    private val profileStore: ProfileStore,
) : ChildRequestRepository {

    override suspend fun requestExtraTime(
        reason: String?,
        targetPackage: String?,
    ): RequestAccessResult {
        val childId = profileStore.profile.first().childId
        if (childId.isNullOrBlank()) return RequestAccessResult.NotPaired

        return try {
            val created = api.requestAccess(
                AccessRequestCreate(
                    childId = childId,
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
        /** Target untuk "tambahan waktu bermain" (bukan aplikasi tertentu). */
        const val GENERAL_TARGET = "waktu-bermain"
    }
}
