package id.penjagaanak.core.data.repository

import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.EventQueueEntity
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.EventItem
import id.penjagaanak.core.data.remote.EventsBatchRequest
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Hasil satu kali kirim antrian event ke server. */
sealed interface EventUploadResult {
    /** Ada event terkirim; [accepted] diterima server, [policyVersion] versi aturan terkini. */
    data class Sent(val accepted: Int, val duplicates: Int, val policyVersion: Int) : EventUploadResult

    /** Antrian kosong — tidak ada yang perlu dikirim. */
    data object Empty : EventUploadResult

    /** Belum pairing: tidak ada identitas perangkat. */
    data object NotPaired : EventUploadResult

    /** Tidak ada jaringan; event **tetap** di antrian. */
    data object Offline : EventUploadResult

    /** Token ditolak (mis. hubungan dicabut). Event tidak dihapus dari antrian. */
    data object Rejected : EventUploadResult
}

/**
 * Mengirim antrian event perangkat anak ke `POST /events/batch` (API.md §3).
 *
 * **Mengapa terpisah dari [EventRepository]:** repository hanya menyimpan ke
 * antrian lokal; pengiriman butuh jaringan, token, dan versi aturan. Memisahkannya
 * membuat penyimpanan tetap bisa diuji tanpa server.
 *
 * Prinsip: **at-least-once**. Event baru ditandai terkirim setelah server menjawab
 * 2xx. Bila jaringan gagal, antrian tidak disentuh sehingga tidak ada data anak
 * yang hilang. Server melakukan dedup lewat `event_id` (ADR-004), jadi pengiriman
 * ulang aman.
 */
interface EventUploader {
    /**
     * Kirim satu batch (maksimal [BATCH_LIMIT] event).
     *
     * @return hasil pengiriman; tidak pernah melempar.
     */
    suspend fun uploadPending(): EventUploadResult

    companion object {
        /**
         * Batas event per permintaan.
         *
         * Server menolak array lebih dari 500 (`events-batch/index.ts`); 200
         * memberi ruang aman sekaligus menjaga ukuran permintaan tetap kecil di
         * jaringan HP yang lambat.
         */
        const val BATCH_LIMIT: Int = 200
    }
}

@Singleton
class DefaultEventUploader @Inject constructor(
    private val repository: EventRepository,
    private val api: ChildApi,
    private val sessionStore: DeviceSessionStore,
    private val snapshotDao: PolicySnapshotDao,
    private val tokenRefresher: DeviceTokenRefresher,
) : EventUploader {

    /**
     * Pengunci satu putaran kirim.
     *
     * Worker periodik dan pemicu saat aplikasi dibuka bisa berjalan bersamaan.
     * Tanpa kunci, dua permintaan mengirim event yang sama dan — lebih buruk —
     * yang pertama menandai terkirim sementara yang kedua masih memakainya.
     */
    private val mutex = Mutex()

    override suspend fun uploadPending(): EventUploadResult = mutex.withLock {
        val session = sessionStore.session() ?: return EventUploadResult.NotPaired
        val deviceId = session.deviceId?.takeIf { it.isNotBlank() }
            ?: return EventUploadResult.NotPaired
        val childId = session.childId?.takeIf { it.isNotBlank() }
            ?: return EventUploadResult.NotPaired

        val pending = repository.pendingBatch(EventUploader.BATCH_LIMIT)
        if (pending.isEmpty()) return EventUploadResult.Empty

        // Token perangkat berumur ±1 jam. Pengiriman bisa terjadi dari worker saat
        // launcher tidak terbuka, jadi tidak ada yang menyegarkan token lebih dulu.
        if (!tokenRefresher.refreshIfNeeded()) return EventUploadResult.Rejected

        val appliedVersion = runCatching { snapshotDao.get(childId)?.version }.getOrNull() ?: 0

        return try {
            val response = api.sendEvents(
                EventsBatchRequest(
                    deviceId = deviceId,
                    policyVersion = appliedVersion,
                    events = pending.map { it.toItem() },
                ),
            )
            // Baru setelah server menjawab: tandai terkirim. Menandai lebih dulu
            // berarti event hilang bila permintaan gagal di tengah jalan.
            repository.markSent(pending.map { it.eventId })
            EventUploadResult.Sent(
                accepted = response.accepted,
                duplicates = response.duplicates,
                policyVersion = response.policyVersion,
            )
        } catch (e: IOException) {
            EventUploadResult.Offline
        } catch (e: retrofit2.HttpException) {
            EventUploadResult.Rejected
        } catch (e: Exception) {
            EventUploadResult.Rejected
        }
    }

    /**
     * Antrian lokal → bentuk JSON yang diterima server.
     *
     * `ts` dikirim ISO-8601 UTC karena kolom `app_events.ts` bertipe `timestamptz`
     * dan Edge Function memasukkannya apa adanya. `package_name` (bukan
     * `package`) mengikuti kolom tabel; lihat [EventItem].
     */
    private fun EventQueueEntity.toItem(): EventItem = EventItem(
        eventId = eventId,
        ts = Instant.ofEpochMilli(tsEpochMs).toString(),
        type = type,
        packageName = if (type == TYPE_APP) target else null,
        domain = if (type == TYPE_WEB) target else null,
        action = action,
        durationMs = if (type == TYPE_APP) durationMs else null,
        localDay = localDay,
    )

    private companion object {
        const val TYPE_APP = "app"
        const val TYPE_WEB = "web"
    }
}
