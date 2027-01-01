package id.penjagaanak.child.protection

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** Pengikatan DI untuk `TamperGuard` dan antrean sinyal lokal (`PRD.md` FR-12). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProtectionGuardModule {

    @Binds
    @Singleton
    abstract fun bindProtectionSignalProbes(
        impl: AndroidProtectionSignalProbes,
    ): ProtectionSignalProbes

    @Binds
    @Singleton
    abstract fun bindTamperGuard(impl: DefaultTamperGuard): TamperGuard

    companion object {
        @Provides
        @Singleton
        fun provideTamperPolicyConfig(): TamperPolicyConfig = TamperPolicyConfig()

        @Provides
        @Singleton
        fun provideTamperSignalQueue(
            @ApplicationContext context: Context,
        ): TamperSignalQueue = FileTamperSignalQueue(
            File(context.filesDir, "protection/tamper_signals.tsv"),
        )
    }
}
