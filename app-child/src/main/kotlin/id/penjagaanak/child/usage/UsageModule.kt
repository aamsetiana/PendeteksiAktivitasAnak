package id.penjagaanak.child.usage

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * Nama paket aplikasi ini sendiri.
 *
 * Di-inject sebagai nilai, bukan dibaca dari `Context` di dalam kolektor, supaya
 * aturan "waktu memandangi launcher bukan waktu bermain" bisa diuji tanpa
 * perangkat Android.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SelfPackageName

/**
 * Pengikatan DI untuk pembaca pemakaian.
 *
 * Dipisah dari `core-data` karena `UsageStatsManager` dan `AppOpsManager` hanya
 * ada di perangkat — sama seperti `LauncherModule`.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class UsageModule {

    @Binds
    @Singleton
    abstract fun bindUsageAccess(impl: AndroidUsageAccess): UsageAccess

    @Binds
    @Singleton
    abstract fun bindUsageStatsReader(impl: AndroidUsageStatsReader): UsageStatsReader

    @Binds
    @Singleton
    abstract fun bindUsageCursorStore(impl: PrefsUsageCursorStore): UsageCursorStore

    @Binds
    @Singleton
    abstract fun bindUsageStatsCollector(impl: DefaultUsageStatsCollector): UsageStatsCollector

    companion object {
        @Provides
        @Singleton
        @SelfPackageName
        fun provideSelfPackageName(@ApplicationContext context: Context): String =
            context.packageName
    }
}
