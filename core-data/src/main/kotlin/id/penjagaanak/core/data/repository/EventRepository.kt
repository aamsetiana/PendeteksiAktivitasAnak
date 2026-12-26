package id.penjagaanak.core.data.repository

import id.penjagaanak.core.data.local.EventQueueDao
import id.penjagaanak.core.data.local.EventQueueEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Menyimpan event ke antrian lokal secara aman (dengan event_id unik). */
interface EventRepository {
    fun pendingCount(): Flow<Int>

    /**
     * Antrikan satu sesi pemakaian aplikasi.
     *
     * @param localDay tanggal lokal perangkat (`YYYY-MM-DD`) saat pemakaian
     *   terjadi. Diteruskan ke server agar laporan dikelompokkan memakai hari
     *   **anak**, bukan tanggal UTC. `null` = tidak diketahui (server memakai
     *   perkiraan UTC).
     */
    suspend fun enqueueApp(
        packageName: String,
        action: String,
        durationMs: Long,
        tsEpochMs: Long,
        localDay: String? = null,
    )

    suspend fun enqueueWeb(domain: String, action: String, tsEpochMs: Long)
    suspend fun pendingBatch(limit: Int = 200): List<EventQueueEntity>
    suspend fun markSent(ids: List<String>)
}

@Singleton
class RoomEventRepository @Inject constructor(
    private val dao: EventQueueDao,
) : EventRepository {

    override fun pendingCount(): Flow<Int> = dao.pendingCount()

    override suspend fun enqueueApp(
        packageName: String,
        action: String,
        durationMs: Long,
        tsEpochMs: Long,
        localDay: String?,
    ) {
        dao.enqueue(
            EventQueueEntity(
                eventId = UUID.randomUUID().toString(),
                tsEpochMs = tsEpochMs,
                type = "app",
                target = packageName,
                action = action,
                durationMs = durationMs,
                localDay = localDay,
            ),
        )
    }

    override suspend fun enqueueWeb(domain: String, action: String, tsEpochMs: Long) {
        dao.enqueue(
            EventQueueEntity(
                eventId = UUID.randomUUID().toString(),
                tsEpochMs = tsEpochMs,
                type = "web",
                target = domain,
                action = action,
                durationMs = 0,
            ),
        )
    }

    override suspend fun pendingBatch(limit: Int): List<EventQueueEntity> = dao.pending(limit)
    override suspend fun markSent(ids: List<String>) = dao.markSent(ids)
}
