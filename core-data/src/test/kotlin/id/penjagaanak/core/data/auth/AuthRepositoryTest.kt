package id.penjagaanak.core.data.auth

import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Masuk, daftar, dan perbarui token terhadap Supabase Auth.
 *
 * **Mengapa memakai server tiruan sungguhan:** yang diuji adalah kabelnya —
 * path endpoint, bentuk body, dan cara galat diterjemahkan. Kesalahan path
 * (`/token` vs `/auth/v1/token`) tidak akan terlihat pada unit test yang
 * memalsukan repository.
 */
class AuthRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: DefaultAuthRepository
    private lateinit var store: FakeSessionStore
    private lateinit var apiTersedia: SupabaseAuthApi

    /** Penyimpanan sesi di memori — cukup untuk menguji alur, tanpa Android. */
    private class FakeSessionStore : SessionStore {
        private val flow = MutableStateFlow<AuthSession?>(null)
        override val token: Flow<String?> = flow.map { it?.accessToken }
        override fun current(): String? = flow.value?.accessToken
        override suspend fun setToken(token: String?) {
            flow.value = token?.let { AuthSession(it) }
        }

        override suspend fun clear() {
            flow.value = null
        }

        override fun session(): AuthSession? = flow.value
        override suspend fun setSession(session: AuthSession?) {
            flow.value = session
        }
    }

    /** Profil anak di memori; dipakai memastikan "Keluar" tidak menyisakan data. */
    private class FakeProfileStore : ProfileStore {
        var stored = ParentProfile()
        override val profile: Flow<ParentProfile> = MutableStateFlow(stored)

        override suspend fun setDisplayName(name: String?) {
            stored = stored.copy(displayName = name)
        }

        override suspend fun setChild(childId: String?, childName: String?) {
            stored = stored.copy(childId = childId, childName = childName)
        }

        override suspend fun clear() {
            stored = ParentProfile()
        }
    }

    private lateinit var profileStore: FakeProfileStore

    @Before
    fun siapkan() {
        server = MockWebServer()
        server.start()
        store = FakeSessionStore()
        profileStore = FakeProfileStore()
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SupabaseAuthApi::class.java)
        // Unit test tidak membawa anon key sungguhan; tanpa ini semua test login
        // akan berhenti di "belum dikonfigurasi".
        repository = DefaultAuthRepository(api, store, profileStore, json, isConfigured = { true })
        apiTersedia = api
    }

    @After
    fun bersihkan() {
        server.shutdown()
    }

    private fun responsLogin(
        access: String = "access-abc",
        refresh: String = "refresh-xyz",
        expiresIn: Long = 3600,
    ) = MockResponse().setResponseCode(200).setBody(
        """{"access_token":"$access","refresh_token":"$refresh","expires_in":$expiresIn,
           "token_type":"bearer","user":{"id":"u1","email":"a@contoh.id"}}""",
    )

    @Test
    fun `masuk berhasil menyimpan sesi lengkap`() = runTest {
        server.enqueue(responsLogin())

        val result = repository.signIn("a@contoh.id", "sandi-panjang")

        assertTrue(result is AuthResult.Success)
        val sesi = store.session()
        assertEquals("access-abc", sesi?.accessToken)
        // Refresh token wajib tersimpan; tanpa itu sesi mati setelah 1 jam dan
        // pengguna dipaksa masuk ulang.
        assertEquals("refresh-xyz", sesi?.refreshToken)
        assertTrue((sesi?.expiresAtEpochMs ?: 0) > System.currentTimeMillis())
    }

    @Test
    fun `permintaan masuk memakai endpoint dan body yang benar`() = runTest {
        server.enqueue(responsLogin())

        repository.signIn("  a@contoh.id  ", "sandi-panjang")

        val request = server.takeRequest()
        assertEquals("/token?grant_type=password", request.path)
        val body = request.body.readUtf8()
        // Email dirapikan (spasi dibuang) agar tidak ditolak server.
        assertTrue(body.contains("\"email\":\"a@contoh.id\""))
        assertTrue(body.contains("\"password\":\"sandi-panjang\""))
    }

    @Test
    fun `email tidak valid ditolak tanpa memanggil server`() = runTest {
        val result = repository.signIn("bukan-email", "sandi-panjang")

        assertTrue(result is AuthResult.Failure)
        assertEquals("Format email belum benar.", (result as AuthResult.Failure).message)
        // Tidak ada permintaan: jatah rate limit server tidak terpakai untuk
        // kesalahan yang bisa diketahui di perangkat.
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `sandi terlalu pendek ditolak tanpa memanggil server`() = runTest {
        val result = repository.signIn("a@contoh.id", "pendek")

        assertTrue(result is AuthResult.Failure)
        assertTrue((result as AuthResult.Failure).message.contains("minimal 8"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `kredensial salah menghasilkan pesan yang tepat`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":"invalid_grant","error_description":"Invalid login credentials"}""",
            ),
        )

        val result = repository.signIn("a@contoh.id", "sandi-salah-panjang")

        assertEquals(
            "Email atau sandi salah.",
            (result as AuthResult.Failure).message,
        )
    }

    @Test
    fun `terlalu banyak percobaan dijelaskan apa adanya`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(429).setBody(
                """{"error_code":"over_email_send_rate_limit","msg":"too many"}""",
            ),
        )

        val result = repository.signIn("a@contoh.id", "sandi-panjang")

        assertTrue((result as AuthResult.Failure).message.contains("Terlalu banyak"))
    }

    @Test
    fun `sandi tidak pernah muncul di pesan galat`() = runTest {
        // Pesan galat ditampilkan di layar dan bisa ikut terkirim ke log/crash.
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"internal"}"""))

        val result = repository.signIn("a@contoh.id", "sandi-rahasia-123")

        val pesan = (result as AuthResult.Failure).message
        assertFalse(pesan.contains("sandi-rahasia-123"))
    }

    @Test
    fun `daftar tanpa sesi melaporkan perlu konfirmasi email`() = runTest {
        // Supabase membalas user tanpa access_token saat konfirmasi email aktif.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"user":{"id":"u1","email":"a@contoh.id"}}""",
            ),
        )

        val result = repository.signUp("a@contoh.id", "sandi-panjang")

        // Penting: bukan Success. Pengguna belum bisa memakai aplikasi.
        assertEquals(AuthResult.NeedsEmailConfirmation, result)
        assertNull(store.session())
    }

    @Test
    fun `email sudah terdaftar dijelaskan`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(422).setBody(
                """{"error_code":"user_already_exists","msg":"User already registered"}""",
            ),
        )

        val result = repository.signUp("a@contoh.id", "sandi-panjang")

        assertTrue((result as AuthResult.Failure).message.contains("sudah terdaftar"))
    }

    @Test
    fun `token kedaluwarsa diperbarui otomatis`() = runTest {
        store.setSession(
            AuthSession(
                accessToken = "lama",
                refreshToken = "refresh-lama",
                expiresAtEpochMs = System.currentTimeMillis() - 1000,
            ),
        )
        server.enqueue(responsLogin(access = "baru", refresh = "refresh-baru"))

        val valid = repository.refreshIfNeeded()

        assertTrue(valid)
        assertEquals("baru", store.session()?.accessToken)
        assertEquals("/token?grant_type=refresh_token", server.takeRequest().path)
    }

    @Test
    fun `token yang masih berlaku tidak memicu refresh`() = runTest {
        store.setSession(
            AuthSession(
                accessToken = "masih-ok",
                refreshToken = "r",
                expiresAtEpochMs = System.currentTimeMillis() + 30 * 60_000L,
            ),
        )

        assertTrue(repository.refreshIfNeeded())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `refresh ditolak menghapus sesi`() = runTest {
        store.setSession(
            AuthSession(
                accessToken = "lama",
                refreshToken = "refresh-dicabut",
                expiresAtEpochMs = System.currentTimeMillis() - 1000,
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""),
        )

        assertFalse(repository.refreshIfNeeded())
        // Sesi dihapus agar layar menampilkan "belum masuk", bukan galat berulang.
        assertNull(store.session())
    }

    @Test
    fun `offline saat refresh tidak menghapus sesi`() = runTest {
        store.setSession(
            AuthSession(
                accessToken = "lama",
                refreshToken = "r",
                expiresAtEpochMs = System.currentTimeMillis() - 1000,
            ),
        )
        server.shutdown() // jaringan mati

        val valid = repository.refreshIfNeeded()

        // Pengguna hanya sedang offline, bukan keluar. Menghapus sesi di sini akan
        // memaksa masuk ulang padahal token lama mungkin masih diterima.
        assertTrue(valid)
        assertNotNull(store.session())
    }

    @Test
    fun `sesi tanpa refresh token dan kedaluwarsa dihapus`() = runTest {
        store.setSession(
            AuthSession(
                accessToken = "lama",
                refreshToken = null,
                expiresAtEpochMs = System.currentTimeMillis() - 1000,
            ),
        )

        assertFalse(repository.refreshIfNeeded())
        assertNull(store.session())
    }

    @Test
    fun `keluar menghapus sesi`() = runTest {
        store.setSession(AuthSession("token", "r", 0))

        repository.signOut()

        assertNull(store.session())
        assertFalse(repository.isSignedIn())
    }

    @Test
    fun `keluar juga menghapus profil anak lokal`() = runTest {
        store.setSession(AuthSession("token", "r", 0))
        profileStore.setChild("child-1", "Aisyah")

        repository.signOut()

        // Tanpa ini, orang tua berikutnya yang masuk di perangkat yang sama melihat
        // nama anak dan status "terhubung" milik akun sebelumnya — data orang lain
        // yang tampil sebagai miliknya.
        assertNull(profileStore.stored.childId)
        assertNull(profileStore.stored.childName)
    }

    @Test
    fun `tanpa anon key dijelaskan sebagai belum dikonfigurasi`() = runTest {
        val belumDiatur = DefaultAuthRepository(
            apiTersedia,
            store,
            profileStore,
            Json { ignoreUnknownKeys = true },
            isConfigured = { false },
        )

        val result = belumDiatur.signIn("a@contoh.id", "sandi-panjang")

        // Bukan galat jaringan: pengguna tidak boleh disuruh memeriksa internet
        // untuk masalah yang ada di sisi build aplikasi.
        assertTrue((result as AuthResult.Failure).message.contains("belum diatur"))
        assertEquals(0, server.requestCount)
        assertNull(store.session())
    }
}
