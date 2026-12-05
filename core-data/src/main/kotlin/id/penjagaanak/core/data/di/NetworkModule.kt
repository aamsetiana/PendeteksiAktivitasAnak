package id.penjagaanak.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.BuildConfig
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AuthInterceptor
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Penanda base URL API (dapat diganti di test). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApiBaseUrl

/**
 * Penanda klien HTTP untuk Supabase Auth.
 *
 * Diperlukan karena aplikasi punya **dua** klien: satu untuk API aplikasi (dengan
 * `Authorization: Bearer` milik pengguna) dan satu untuk auth (hanya `apikey`).
 * Tanpa qualifier, Hilt menolak karena `OkHttpClient` terikat dua kali.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthHttpClient

/** Penanda `Retrofit` untuk Supabase Auth (lihat [AuthHttpClient]). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthRetrofit

/**
 * Penyedia jaringan.
 *
 * Base URL diambil dari `API_BASE_URL` (default: `https://example.invalid/`,
 * sengaja tidak valid agar tidak ada panggilan tak sengaja ke server nyata).
 * Isi lewat `local.properties`/CI saat Supabase sudah dideploy.
 *
 * Logging HTTP hanya aktif di build debug dan **tidak** mencatat isi body
 * (SECURITY-PRIVACY.md: jangan mencatat data anak).
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    @ApiBaseUrl
    fun provideBaseUrl(): String = BuildConfig.API_BASE_URL

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttp(
        sessionStore: SessionStore,
        deviceSessionStore: DeviceSessionStore,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            // Token sesi dikirim sebagai Bearer. Tanpa ini, semua endpoint yang
            // butuh sesi orang tua akan menjawab 401 meski pengguna sudah masuk.
            .addInterceptor(AuthInterceptor(sessionStore, deviceSessionStore))
            .addInterceptor(logging)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        @ApiBaseUrl baseUrl: String,
        client: OkHttpClient,
        json: Json,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideParentApi(retrofit: Retrofit): ParentApi = retrofit.create(ParentApi::class.java)

    @Provides
    @Singleton
    fun provideChildApi(retrofit: Retrofit): ChildApi = retrofit.create(ChildApi::class.java)
}
