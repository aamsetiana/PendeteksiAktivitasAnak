package id.penjagaanak.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.apps.AppRulesRepository
import id.penjagaanak.core.data.policy.ChildPolicyRepository
import id.penjagaanak.core.data.policy.DefaultChildPolicyRepository
import id.penjagaanak.core.data.apps.DefaultAppRulesRepository
import id.penjagaanak.core.data.home.DefaultHomeRepository
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.home.DefaultChildRequestRepository
import id.penjagaanak.core.data.repository.EventRepository
import id.penjagaanak.core.data.repository.RoomEventRepository
import id.penjagaanak.core.data.usage.RoomUsageTracker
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
    abstract fun bindHomeRepository(impl: DefaultHomeRepository): HomeRepository

    @Binds
    @Singleton
    abstract fun bindUsageTracker(impl: RoomUsageTracker): UsageTracker

    @Binds
    @Singleton
    abstract fun bindChildRequestRepository(impl: DefaultChildRequestRepository): ChildRequestRepository

    @Binds
    @Singleton
    abstract fun bindAppRulesRepository(impl: DefaultAppRulesRepository): AppRulesRepository

    @Binds
    @Singleton
    abstract fun bindChildPolicyRepository(impl: DefaultChildPolicyRepository): ChildPolicyRepository
}
