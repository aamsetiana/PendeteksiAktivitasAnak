package id.penjagaanak.core.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Snapshot aturan terakhir yang diterapkan (untuk kerja offline). */
@Entity(tableName = "policy_snapshot")
data class PolicySnapshotEntity(
    @PrimaryKey val childId: String,
    val version: Int,
    val rulesJson: String,
    val updatedAtEpochMs: Long,
)

/** Antrian event yang belum terkirim ke server. */
@Entity(tableName = "event_queue")
data class EventQueueEntity(
    @PrimaryKey val eventId: String,
    val tsEpochMs: Long,
    val type: String,          // "app" | "web"
    val target: String,        // packageName atau domain
    val action: String,        // "open" | "block" | "close"
    val durationMs: Long,
    val sent: Boolean = false,
)
