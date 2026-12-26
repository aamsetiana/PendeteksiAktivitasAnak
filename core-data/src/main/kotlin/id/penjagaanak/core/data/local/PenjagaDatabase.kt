package id.penjagaanak.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [PolicySnapshotEntity::class, EventQueueEntity::class, DailyUsageEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class PenjagaDatabase : RoomDatabase() {
    abstract fun policySnapshotDao(): PolicySnapshotDao
    abstract fun eventQueueDao(): EventQueueDao
    abstract fun dailyUsageDao(): DailyUsageDao
}
