package id.penjagaanak.core.data.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.local.DailyUsageDao
import id.penjagaanak.core.data.local.EventQueueDao
import id.penjagaanak.core.data.local.PenjagaDatabase
import id.penjagaanak.core.data.local.PenjagaMigrations
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.local.DataStoreProfileStore
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.EncryptedDeviceSessionStore
import id.penjagaanak.core.data.local.EncryptedSessionStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.local.ProfileStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Singleton
    @Provides
    fun provideDatabase(@ApplicationContext context: Context): PenjagaDatabase =
        Room.databaseBuilder(context, PenjagaDatabase::class.java, "penjaga.db")
            .addMigrations(*PenjagaMigrations.ALL)
            .build()

    @Provides fun providePolicySnapshotDao(db: PenjagaDatabase): PolicySnapshotDao = db.policySnapshotDao()
    @Provides fun provideEventQueueDao(db: PenjagaDatabase): EventQueueDao = db.eventQueueDao()
    @Provides fun provideDailyUsageDao(db: PenjagaDatabase): DailyUsageDao = db.dailyUsageDao()

    @Singleton
    @Provides
    fun provideProfileStore(@ApplicationContext context: Context): ProfileStore =
        DataStoreProfileStore(context)

    @Provides
    @Singleton
    fun provideSessionStore(@ApplicationContext context: Context): SessionStore =
        EncryptedSessionStore(context)

    @Provides
    @Singleton
    fun provideDeviceSessionStore(@ApplicationContext context: Context): DeviceSessionStore =
        EncryptedDeviceSessionStore(context)
}
