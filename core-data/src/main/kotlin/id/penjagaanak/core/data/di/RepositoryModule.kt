package id.penjagaanak.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.apps.AppRulesRepository
import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.auth.DefaultAuthRepository
import id.penjagaanak.core.data.auth.DefaultDeviceTokenRefresher
import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.policy.ChildPolicyRepository
import id.penjagaanak.core.data.policy.DefaultChildPolicyRepository
import id.penjagaanak.core.data.apps.DefaultAppRulesRepository
import id.penjagaanak.core.data.consent.DefaultPrivacyConsentRepository
import id.penjagaanak.core.data.consent.PrivacyConsentRepository
import id.penjagaanak.core.data.home.DefaultHomeRepository
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.heartbeat.AndroidDeviceStatusSource
import id.penjagaanak.core.data.heartbeat.DefaultDeviceHeartbeat
import id.penjagaanak.core.data.heartbeat.DeviceStatusSource
import id.penjagaanak.core.data.heartbeat.DeviceHeartbeat
import id.penjagaanak.core.data.home.DefaultChildRequestRepository
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.pairing.DefaultChildPairingRepository
import id.penjagaanak.core.data.pairing.DefaultParentPairingRepository
import id.penjagaanak.core.data.pairing.ParentPairingRepository
import id.penjagaanak.core.data.privacy.ChildDataRepository
import id.penjagaanak.core.data.privacy.DefaultChildDataRepository
import id.penjagaanak.core.data.repository.DefaultEventUploader
import id.penjagaanak.core.data.repository.EventRepository
import id.penjagaanak.core.data.repository.EventUploader
import id.penjagaanak.core.data.repository.RoomEventRepository
import id.penjagaanak.core.data.schedule.DefaultScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.usage.RoomUsageTracker
import id.penjagaanak.core.data.usage.SystemUsageClock
import id.penjagaanak.core.data.usage.UsageClock
import id.penjagaanak.core.data.usage.UsageTracker
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindEventRepository(impl: RoomEventRepository): EventRepository

    @Binds
    @Singleton
    abstract fun bindEventUploader(impl: DefaultEventUploader): EventUploader

    @Binds
    @Singleton
    abstract fun bindHomeRepository(impl: DefaultHomeRepository): HomeRepository

    @Binds
    @Singleton
    abstract fun bindUsageTracker(impl: RoomUsageTracker): UsageTracker

    @Binds
    @Singleton
    abstract fun bindUsageClock(impl: SystemUsageClock): UsageClock

    @Binds
    @Singleton
    abstract fun bindChildRequestRepository(impl: DefaultChildRequestRepository): ChildRequestRepository

    @Binds
    @Singleton
    abstract fun bindAppRulesRepository(impl: DefaultAppRulesRepository): AppRulesRepository

    @Binds
    @Singleton
    abstract fun bindChildPolicyRepository(impl: DefaultChildPolicyRepository): ChildPolicyRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: DefaultAuthRepository): AuthRepository

    @Binds
    @Singleton
    abstract fun bindDeviceTokenRefresher(
        impl: DefaultDeviceTokenRefresher,
    ): DeviceTokenRefresher

    @Binds
    @Singleton
    abstract fun bindParentPairingRepository(
        impl: DefaultParentPairingRepository,
    ): ParentPairingRepository

    @Binds
    @Singleton
    abstract fun bindDeviceHeartbeat(impl: DefaultDeviceHeartbeat): DeviceHeartbeat

    @Binds
    @Singleton
    abstract fun bindDeviceStatusSource(impl: AndroidDeviceStatusSource): DeviceStatusSource

    @Binds
    @Singleton
    abstract fun bindChildPairingRepository(
        impl: DefaultChildPairingRepository,
    ): ChildPairingRepository

    @Binds
    @Singleton
    abstract fun bindScheduleRepository(
        impl: DefaultScheduleRepository,
    ): ScheduleRepository

    @Binds
    @Singleton
    abstract fun bindPrivacyConsentRepository(
        impl: DefaultPrivacyConsentRepository,
    ): PrivacyConsentRepository

    @Binds
    @Singleton
    abstract fun bindChildDataRepository(
        impl: DefaultChildDataRepository,
    ): ChildDataRepository
}
