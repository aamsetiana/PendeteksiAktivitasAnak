package id.penjagaanak.child.filter

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** Pengikatan DI untuk pemuatan dan sinkronisasi blocklist filter web lokal. */
@Module
@InstallIn(SingletonComponent::class)
abstract class FilterModule {

    @Binds
    @Singleton
    abstract fun bindBundledBlocklistSource(
        impl: AssetBlocklistSource,
    ): BundledBlocklistSource

    @Binds
    @Singleton
    abstract fun bindBlocklistRemoteFetcher(
        impl: HttpBlocklistRemoteFetcher,
    ): BlocklistRemoteFetcher

    @Binds
    @Singleton
    abstract fun bindBlocklistSyncConfig(
        impl: DefaultBlocklistSyncConfig,
    ): BlocklistSyncConfig

    @Binds
    @Singleton
    abstract fun bindBlocklistRepository(
        impl: DefaultBlocklistRepository,
    ): BlocklistRepository

    companion object {
        @Provides
        @Singleton
        fun provideBlocklistCacheStore(
            @ApplicationContext context: Context,
        ): BlocklistCacheStore = FileBlocklistCacheStore(File(context.filesDir, "blocklist"))
    }
}
