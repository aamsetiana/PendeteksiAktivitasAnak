package id.penjagaanak.child.onboarding

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Pengikatan DI untuk pemeriksaan izin & penanda onboarding. */
@Module
@InstallIn(SingletonComponent::class)
abstract class OnboardingModule {

    @Binds
    @Singleton
    abstract fun bindPermissionChecker(impl: AndroidPermissionChecker): PermissionChecker

    @Binds
    @Singleton
    abstract fun bindPermissionSettingsOpener(
        impl: AndroidPermissionSettingsOpener,
    ): PermissionSettingsOpener

    @Binds
    @Singleton
    abstract fun bindOnboardingStore(impl: PrefsOnboardingStore): OnboardingStore

    @Binds
    @Singleton
    abstract fun bindDeviceVendorDetector(
        impl: AndroidDeviceVendorDetector,
    ): DeviceVendorDetector

    @Binds
    @Singleton
    abstract fun bindVendorGuideOpener(
        impl: AndroidVendorGuideOpener,
    ): VendorGuideOpener
}
