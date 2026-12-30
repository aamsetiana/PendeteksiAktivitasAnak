package id.penjagaanak.child.protection

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.usage.UsageClock
import javax.inject.Singleton

/**
 * Pengikatan DI untuk waktu tepercaya (`ADR/006-trusted-time.md`).
 *
 * `UsageClock` sengaja memakai `@TrustedClock` agar tidak bentrok dengan binding
 * `SystemUsageClock` tanpa qualifier di `core-data/RepositoryModule.kt`.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProtectionTimeModule {

    @Binds
    @Singleton
    abstract fun bindMonotonicClock(impl: AndroidMonotonicClock): MonotonicClock

    @Binds
    @Singleton
    abstract fun bindTrustedTimeStore(impl: PrefsTrustedTimeStore): TrustedTimeStore

    @Binds
    @Singleton
    abstract fun bindTrustedTimeTracker(impl: DefaultTrustedTimeTracker): TrustedTimeTracker

    @Binds
    @Singleton
    @TrustedClock
    abstract fun bindTrustedUsageClock(impl: TrustedTimeUsageClock): UsageClock

    companion object {
        @Provides
        @Singleton
        fun provideTrustedTimeThresholds(): TrustedTimeThresholds = TrustedTimeThresholds()
    }
}
