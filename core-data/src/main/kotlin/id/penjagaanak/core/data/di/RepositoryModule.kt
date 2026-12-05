package id.penjagaanak.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.home.DefaultHomeRepository
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.repository.EventRepository
import id.penjagaanak.core.data.repository.RoomEventRepository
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
}
