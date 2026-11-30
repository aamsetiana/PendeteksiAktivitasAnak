package id.penjagaanak.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [PolicySnapshotEntity::class, EventQueueEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PenjagaDatabase : RoomDatabase() {
    abstract fun policySnapshotDao(): PolicySnapshotDao
    abstract fun eventQueueDao(): EventQueueDao
}
