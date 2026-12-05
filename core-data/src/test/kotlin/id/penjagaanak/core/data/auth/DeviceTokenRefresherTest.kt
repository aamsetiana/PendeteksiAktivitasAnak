package id.penjagaanak.core.data.auth

import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Penyegaran token perangkat anak.
 *
 * **Mengapa penting:** token dari `pair-redeem` adalah access token Supabase yang
 * berumur ±1 jam. Bila penyegaran salah, aturan orang tua **berhenti sampai** ke
 * HP anak tanpa galat yang terlihat — perangkat tampak terlindungi padahal
 * aturannya membeku. Dua kesalahan yang paling berbahaya diuji di sini: menghapus
 * sesi hanya karena HP sedang offline, dan membiarkan token mati dipakai.
 */
class DeviceTokenRefresherTest {

    private lateinit var server: MockWebServer
    private lateinit var store: FakeDeviceStore
    private lateinit var refresher: DefaultDeviceTokenRefresher

    /** Penyimpanan sesi perangkat di memori — cukup untuk menguji alur. */
    private class FakeDeviceStore : DeviceSessionStore {
        private val tokenFlow = MutableStateFlow<String?>(null)
        var stored: DeviceSession? = null
            private set

        override val token: Flow<String?> = tokenFlow
        override val isPaired: Flow<Boolean> = tokenFlow.map { !it.isNullOrBlank() }
        override fun current(): String? = tokenFlow.value
        override fun childId(): String? = stored?.childId
        override fun session(): DeviceSession? = stored

        override suspend fun setToken(token: String?, childId: String?) {
            setSession(token?.let { DeviceSession(accessToken = it, childId = childId) })
        }

        override suspend fun setSession(session: DeviceSession?) {
            stored = session
            tokenFlow.value = session?.accessToken
        }

        override suspend fun clear() = setSession(null)
    }

    @Before
    fun siapkan() {
        server = MockWebServer()
        server.start()
        store = FakeDeviceStore()
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SupabaseAuthApi::class.java)
        refresher = DefaultDeviceTokenRefresher(api, store)
    }

    @After
    fun bersihkan() {
        server.shutdown()
    }

    private fun sesiKedaluwarsa(refresh: String? = "refresh-anak") = DeviceSession(
        accessToken = "token-lama",
        refreshToken = refresh,
        expiresAtEpochMs = System.currentTimeMillis() - 1_000L,
        childId = "child-1",
    )

    private fun responsRefresh() = MockResponse().setResponseCode(200).setBody(
        """{"access_token":"token-baru","refresh_token":"refresh-baru","expires_in":3600,
           "token_type":"bearer","user":{"id":"u1"}}""",
    )

    @Test
    fun `token yang masih berlaku tidak menyentuh jaringan`() = runTest {
        store.setSession(
            DeviceSession(
                accessToken = "token-aktif",
                refreshToken = "refresh-anak",
                expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                childId = "child-1",
            ),
        )

        assertTrue(refresher.refreshIfNeeded())

        assertEquals(0, server.requestCount)
        assertEquals("token-aktif", store.current())
    }

    @Test
    fun `token kedaluwarsa diperbarui dan id anak dipertahankan`() = runTest {
        store.setSession(sesiKedaluwarsa())
        server.enqueue(responsRefresh())

        assertTrue(refresher.refreshIfNeeded())

        assertEquals("token-baru", store.current())
        assertEquals("refresh-baru", store.stored?.refreshToken)
        // ID anak tidak ikut di respons refresh. Bila hilang, snapshot aturan tidak
        // bisa ditemukan lagi dan launcher memakai aturan paling ketat.
        assertEquals("child-1", store.stored?.childId)
    }

    @Test
    fun `respons refresh tanpa access token dianggap gagal`() = runTest {
        store.setSession(sesiKedaluwarsa())
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"token_type":"bearer"}"""))

        assertFalse(refresher.refreshIfNeeded())

        // Token mati tidak boleh dipertahankan: perangkat harus pairing ulang dan
        // menampilkan keadaan yang bisa ditindaklanjuti.
        assertNull(store.session())
    }

    @Test
    fun `refresh ditolak server menghapus sesi`() = runTest {
        store.setSession(sesiKedaluwarsa())
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":"invalid_grant","error_description":"Invalid Refresh Token"}""",
            ),
        )

        assertFalse(refresher.refreshIfNeeded())

        assertNull(store.session())
    }

    @Test
    fun `offline tidak menghapus sesi`() = runTest {
        store.setSession(sesiKedaluwarsa())
        server.shutdown()

        assertTrue(refresher.refreshIfNeeded())

        // HP hanya sedang tidak ada internet. Menghapus sesi di sini akan memaksa
        // pairing ulang padahal perangkat masih terhubung.
        assertEquals("token-lama", store.current())
    }

    @Test
    fun `tanpa refresh token sesi dihapus`() = runTest {
        store.setSession(sesiKedaluwarsa(refresh = null))

        assertFalse(refresher.refreshIfNeeded())

        assertNull(store.session())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `belum pairing tidak dianggap berhasil`() = runTest {
        assertFalse(refresher.refreshIfNeeded())
        assertEquals(0, server.requestCount)
    }
}
