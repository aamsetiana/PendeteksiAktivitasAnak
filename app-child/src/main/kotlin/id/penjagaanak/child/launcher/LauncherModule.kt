package id.penjagaanak.child.launcher

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Pengikatan DI untuk launcher anak.
 *
 * Dipisah dari `core-data` karena pembaca aplikasi memakai `PackageManager`
 * perangkat dan hanya relevan di aplikasi anak.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class LauncherModule {

    @Binds
    @Singleton
    abstract fun bindInstalledAppsReader(impl: PackageManagerAppsReader): InstalledAppsReader
}
