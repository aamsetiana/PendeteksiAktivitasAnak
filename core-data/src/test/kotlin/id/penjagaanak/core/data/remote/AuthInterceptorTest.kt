package id.penjagaanak.core.data.remote

import id.penjagaanak.core.data.local.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Header otorisasi pada permintaan keluar.
 *
 * **Risiko nyata bila salah:** token tersimpan tetapi tidak pernah dikirim.
 * Aplikasi lalu menampilkan 401 seolah pengguna belum masuk, padahal token ada —
 * persis bug yang membuat `GET /policy` tidak pernah berhasil di tab Aplikasi.
 *
 * Test memakai server HTTP sungguhan ([MockWebServer]) karena yang diperiksa
 * adalah kabelnya, bukan kode panggilan: header harus benar-benar sampai.
 */
class AuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient

    private class FakeSessionStore(var value: String?) : SessionStore {
        override val token: Flow<String?> = flowOf(value)
        override fun current(): String? = value
        override suspend fun setToken(token: String?) {
            value = token
        }

        override suspend fun clear() {
            value = null
        }
    }

    @Before
    fun siapkan() {
        server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.start()
    }

    @After
    fun bersihkan() {
        server.shutdown()
    }

    private fun klien(store: SessionStore) = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(store))
        .build()

    private fun kirim(store: SessionStore) {
        client = klien(store)
        client.newCall(
            Request.Builder().url(server.url("/policy")).build(),
        ).execute().close()
    }

    @Test
    fun `token dikirim sebagai Bearer`() {
        kirim(FakeSessionStore("token-abc"))

        val request = server.takeRequest()
        assertEquals("Bearer token-abc", request.getHeader("Authorization"))
    }

    @Test
    fun `tanpa token header tidak ditambahkan`() {
        kirim(FakeSessionStore(null))

        val request = server.takeRequest()
        // Jangan pernah mengirim "Bearer " kosong: server bisa menganggapnya
        // kredensial rusak, bukan permintaan tanpa sesi.
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun `token berisi spasi saja dianggap belum masuk`() {
        kirim(FakeSessionStore("   "))

        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `token dibaca saat permintaan dikirim, bukan saat klien dibuat`() {
        // Pengguna bisa masuk setelah aplikasi berjalan; klien yang sama harus
        // ikut memakai token baru tanpa perlu dibuat ulang.
        val store = FakeSessionStore(null)
        val klien = klien(store)

        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        klien.newCall(Request.Builder().url(server.url("/a")).build()).execute().close()
        assertNull(server.takeRequest().getHeader("Authorization"))

        store.value = "token-baru"
        klien.newCall(Request.Builder().url(server.url("/b")).build()).execute().close()
        assertEquals("Bearer token-baru", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `token diperbarui tidak menumpuk menjadi dua header`() {
        val store = FakeSessionStore("token-lama")
        val klien = klien(store)

        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        klien.newCall(Request.Builder().url(server.url("/a")).build()).execute().close()
        store.value = "token-baru"
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        klien.newCall(Request.Builder().url(server.url("/b")).build()).execute().close()

        assertEquals("Bearer token-lama", server.takeRequest().getHeader("Authorization"))
        val kedua = server.takeRequest()
        assertEquals("Bearer token-baru", kedua.getHeader("Authorization"))
        assertEquals(1, kedua.headers.values("Authorization").size)
    }
}
