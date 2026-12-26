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
    val action: String,        // "session" | "block" | "close"
    val durationMs: Long,
    val sent: Boolean = false,
    /**
     * Tanggal lokal perangkat (`YYYY-MM-DD`) saat event terjadi.
     *
     * Dikirim ke server sebagai `local_day` karena **hanya perangkat** yang tahu
     * zona waktunya. Tanpa ini server mengelompokkan laporan memakai tanggal UTC:
     * pemakaian 00:00–07:00 WIB akan tampil di hari kemarin.
     *
     * `null` untuk baris lama dari sebelum kolom ini ada — server memakai tanggal
     * UTC sebagai perkiraan.
     */
    val localDay: String? = null,
)
