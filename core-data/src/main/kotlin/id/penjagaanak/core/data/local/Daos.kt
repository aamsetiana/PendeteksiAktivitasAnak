package id.penjagaanak.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PolicySnapshotDao {
    @Upsert
    suspend fun save(snapshot: PolicySnapshotEntity)

    @Query("SELECT * FROM policy_snapshot WHERE childId = :childId LIMIT 1")
    suspend fun get(childId: String): PolicySnapshotEntity?

    @Query("SELECT * FROM policy_snapshot WHERE childId = :childId LIMIT 1")
    fun observe(childId: String): Flow<PolicySnapshotEntity?>
}

@Dao
interface EventQueueDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(event: EventQueueEntity)

    @Query("SELECT * FROM event_queue WHERE sent = 0 ORDER BY tsEpochMs ASC LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<EventQueueEntity>

    @Query("UPDATE event_queue SET sent = 1 WHERE eventId IN (:ids)")
    suspend fun markSent(ids: List<String>)

    @Query("DELETE FROM event_queue WHERE sent = 1 AND tsEpochMs < :cutoffEpochMs")
    suspend fun purgeSentBefore(cutoffEpochMs: Long)

    @Query("SELECT COUNT(*) FROM event_queue WHERE sent = 0")
    fun pendingCount(): Flow<Int>
}
