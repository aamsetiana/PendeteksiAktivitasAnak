package id.penjagaanak.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.BuildConfig
import id.penjagaanak.core.data.auth.SupabaseAuthApi
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Klien untuk Supabase Auth.
 *
 * **Mengapa terpisah dari [NetworkModule]:** permintaan auth memakai header
 * `apikey` (anon key) dan **tidak** memakai `Authorization: Bearer` milik
 * pengguna. Bila memakai klien yang sama, `AuthInterceptor` akan menempelkan
 * token lama ke permintaan masuk — dan Supabase menolak login yang membawa sesi
 * kedaluwarsa. Dua klien mencegah percampuran itu.
 *
 * Anon key adalah kunci **publik** (aman ada di APK); yang membatasi akses
 * adalah RLS di server. Service role key tidak pernah masuk aplikasi.
 */
@Module
@InstallIn(SingletonComponent::class)
object AuthNetworkModule {

    @Provides
    @Singleton
    @AuthHttpClient
    fun provideAuthOkHttp(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            // BASIC hanya mencatat method/URL/status — tidak pernah body, karena
            // body permintaan berisi email dan kata sandi.
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .addInterceptor(apikeyInterceptor())
            .addInterceptor(logging)
            .build()
    }

    /**
     * Menambahkan `apikey` bila tersedia.
     *
     * Bila anon key belum diisi (build tanpa konfigurasi Supabase), header tidak
     * ditambahkan sama sekali — server akan menolak, dan lapisan UI menampilkan
     * pesan bahwa login belum dikonfigurasi. Mengirim string kosong akan
     * menghasilkan galat yang lebih membingungkan.
     */
    private fun apikeyInterceptor(): Interceptor = Interceptor { chain ->
        val key = BuildConfig.SUPABASE_ANON_KEY
        if (key.isBlank()) {
            chain.proceed(chain.request())
        } else {
            chain.proceed(
                chain.request().newBuilder().header("apikey", key).build(),
            )
        }
    }

    @Provides
    @Singleton
    @AuthRetrofit
    fun provideAuthRetrofit(
        @AuthHttpClient client: OkHttpClient,
        json: Json,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.AUTH_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideSupabaseAuthApi(@AuthRetrofit retrofit: Retrofit): SupabaseAuthApi =
        retrofit.create(SupabaseAuthApi::class.java)
}
