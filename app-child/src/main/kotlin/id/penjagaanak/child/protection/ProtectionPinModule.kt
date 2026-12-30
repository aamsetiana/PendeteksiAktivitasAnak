package id.penjagaanak.child.protection

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Pengikatan DI untuk gerbang PIN anti-hapus (`PRD.md` FR-11 AC2, `RANCANGAN.md` §3.4). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProtectionPinModule {

    @Binds
    @Singleton
    abstract fun bindPinClock(impl: SystemPinClock): PinClock

    @Binds
    @Singleton
    abstract fun bindPinStore(impl: EncryptedPinStore): PinStore

    @Binds
    @Singleton
    abstract fun bindPinGateManager(impl: DefaultPinGateManager): PinGateManager

    companion object {
        @Provides
        @Singleton
        fun providePinHasher(): PinHasher = Pbkdf2PinHasher()
    }
}
