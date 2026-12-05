package id.penjagaanak.core.data.pairing

import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.auth.AuthResult
import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.DeviceInfo
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.PairRedeemResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * Penukaran kode pairing di HP anak.
 *
 * **Risiko bila salah:** perangkat tampak terhubung padahal tidak (aturan orang
 * tua tidak pernah sampai), atau kode yang salah diterima sehingga HP anak
 * terhubung ke akun yang salah.
 *
 * Server dipalsukan di tingkat antarmuka karena yang diuji adalah logika
 * penerjemahan hasil — bukan kabelnya (kabel sudah diuji di `AuthRepositoryTest`).
 */
class ChildPairingRepositoryTest {

    private class FakeDeviceStore : DeviceSessionStore {
        var stored: DeviceSession? = null
            private set
        private val tokenFlow = MutableStateFlow<String?>(null)
        override val token: Flow<String?> = tokenFlow
        override val isPaired: Flow<Boolean> = tokenFlow.map { !it.isNullOrBlank() }
        override fun current(): String? = stored?.accessToken
        override fun childId(): String? = stored?.childId
        override fun session(): DeviceSession? = stored
        override suspend fun setToken(token: String?, childId: String?) {
            setSession(token?.let { DeviceSession(accessToken = it, childId = childId) })
        }

        override suspend fun setSession(session: DeviceSession?) {
            stored = session
            tokenFlow.value = session?.accessToken
        }

        override suspend fun clear() {
            setSession(null)
        }
    }

    private class FakeAuth : AuthRepository {
        var signedOut = false
        override fun isSignedIn(): Boolean = false
        override suspend fun signIn(email: String, password: String): AuthResult =
            AuthResult.Failure("tidak dipakai")

        override suspend fun signUp(email: String, password: String): AuthResult =
            AuthResult.Failure("tidak dipakai")

        override suspend fun refreshIfNeeded(): Boolean = false
        override suspend fun signOut() {
            signedOut = true
        }
    }

    private class FakeApi(
        private val onRedeem: (PairRedeemRequest) -> PairRedeemResponse,
    ) : ChildApi {
        var lastRequest: PairRedeemRequest? = null
        override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse {
            lastRequest = body
            return onRedeem(body)
        }

        override suspend fun policy(since: Int) = throw UnsupportedOperationException()
        override suspend fun sendEvents(body: id.penjagaanak.core.data.remote.EventsBatchRequest) =
            throw UnsupportedOperationException()

        override suspend fun heartbeat(body: id.penjagaanak.core.data.remote.HeartbeatRequest) =
            throw UnsupportedOperationException()

        override suspend fun requestAccess(
            body: id.penjagaanak.core.data.remote.AccessRequestCreate,
        ) = throw UnsupportedOperationException()
    }

    private val device = DeviceInfo(model = "Redmi Note 12", agentVersion = "0.1.0", android = 34)

    private fun httpError(code: Int) = HttpException(
        Response.error<Any>(code, "{}".toResponseBody("application/json".toMediaType())),
    )

    @Test
    fun `kode benar menyimpan token dan child id`() = runTest {
        val store = FakeDeviceStore()
        val api = FakeApi {
            PairRedeemResponse(
                deviceId = "d1",
                deviceToken = "token-perangkat",
                childId = "anak-1",
                policyVersion = 1,
            )
        }
        val repo = DefaultChildPairingRepository(api, store, FakeAuth())

        val result = repo.redeem("483920", device)

        assertTrue(result is LoadResult.Success)
        assertEquals("token-perangkat", store.current())
        // child_id wajib ikut tersimpan: ia kunci snapshot aturan, dan mengurainya
        // dari token pernah membuat perangkat dianggap belum pairing.
        assertEquals("anak-1", store.childId())
        assertTrue(repo.isPaired())
    }

    @Test
    fun `refresh token dan kedaluwarsa ikut disimpan saat pairing`() = runTest {
        val store = FakeDeviceStore()
        val api = FakeApi {
            PairRedeemResponse(
                deviceId = "d1",
                deviceToken = "token-perangkat",
                childId = "anak-1",
                policyVersion = 1,
                refreshToken = "refresh-anak",
                expiresInSeconds = 3600,
            )
        }
        val repo = DefaultChildPairingRepository(api, store, FakeAuth())

        repo.redeem("483920", device)

        // Token dari `pair-redeem` berumur ±1 jam. Tanpa refresh token, aturan
        // orang tua berhenti sampai ke HP anak setelah satu jam — tanpa galat.
        val sesi = store.session()
        assertEquals("refresh-anak", sesi?.refreshToken)
        assertTrue((sesi?.expiresAtEpochMs ?: 0L) > System.currentTimeMillis())
    }

    @Test
    fun `server lama tanpa refresh token tetap bisa pairing`() = runTest {
        val store = FakeDeviceStore()
        val api = FakeApi {
            // Server versi lama: tidak mengirim refresh_token/expires_in.
            PairRedeemResponse("d1", "token-perangkat", "anak-1", 1)
        }
        val repo = DefaultChildPairingRepository(api, store, FakeAuth())

        val result = repo.redeem("483920", device)

        assertTrue(result is LoadResult.Success)
        assertNull(store.session()?.refreshToken)
        // 0 = kedaluwarsa tidak diketahui; sesi tidak dianggap kedaluwarsa lebih awal.
        assertEquals(0L, store.session()?.expiresAtEpochMs)
    }

    @Test
    fun `spasi dan strip di kode diabaikan`() = runTest {
        val store = FakeDeviceStore()
        val api = FakeApi {
            PairRedeemResponse("d1", "t", "anak-1", 1)
        }
        val repo = DefaultChildPairingRepository(api, store, FakeAuth())

        repo.redeem(" 483-920 ", device)

        // Orang tua sering menyalin kode dengan tanda hubung.
        assertEquals("483920", api.lastRequest?.code)
    }

    @Test
    fun `kode kurang dari enam angka ditolak tanpa memanggil server`() = runTest {
        val store = FakeDeviceStore()
        val api = FakeApi { error("tidak boleh dipanggil") }
        val repo = DefaultChildPairingRepository(api, store, FakeAuth())

        val result = repo.redeem("4839", device)

        assertTrue(result is LoadResult.Failure)
        assertTrue((result as LoadResult.Failure).message.contains("6 angka"))
        assertNull(api.lastRequest)
        assertFalse(repo.isPaired())
    }

    @Test
    fun `kode tidak ditemukan dijelaskan`() = runTest {
        val repo = DefaultChildPairingRepository(
            FakeApi { throw httpError(404) },
            FakeDeviceStore(),
            FakeAuth(),
        )

        val result = repo.redeem("483920", device)

        assertTrue((result as LoadResult.Failure).message.contains("tidak ditemukan"))
    }

    @Test
    fun `kode sudah dipakai dibedakan dari kode kedaluwarsa`() = runTest {
        val dipakai = DefaultChildPairingRepository(
            FakeApi { throw httpError(409) },
            FakeDeviceStore(),
            FakeAuth(),
        )
        val kedaluwarsa = DefaultChildPairingRepository(
            FakeApi { throw httpError(410) },
            FakeDeviceStore(),
            FakeAuth(),
        )

        val pesanDipakai = (dipakai.redeem("483920", device) as LoadResult.Failure).message
        val pesanKedaluwarsa = (kedaluwarsa.redeem("483920", device) as LoadResult.Failure).message

        // Tindakan orang tua berbeda, jadi pesannya harus berbeda.
        assertTrue(pesanDipakai.contains("sudah dipakai"))
        assertTrue(pesanKedaluwarsa.contains("kedaluwarsa"))
    }

    @Test
    fun `offline dijelaskan sebagai masalah koneksi`() = runTest {
        val repo = DefaultChildPairingRepository(
            FakeApi { throw java.io.IOException("no network") },
            FakeDeviceStore(),
            FakeAuth(),
        )

        val result = repo.redeem("483920", device)

        assertTrue((result as LoadResult.Failure).message.contains("koneksi"))
    }

    @Test
    fun `galat tidak meninggalkan sesi setengah jadi`() = runTest {
        val store = FakeDeviceStore()
        val repo = DefaultChildPairingRepository(
            FakeApi { throw httpError(500) },
            store,
            FakeAuth(),
        )

        repo.redeem("483920", device)

        // Penting: token tidak boleh tersimpan sebagian. Perangkat yang "setengah
        // pairing" akan memakai aturan kosong dan mengunci semua aplikasi.
        assertNull(store.current())
        assertNull(store.childId())
    }

    @Test
    fun `putuskan pairing membersihkan token`() = runTest {
        val store = FakeDeviceStore()
        store.setToken("token", "anak-1")
        val auth = FakeAuth()
        val repo = DefaultChildPairingRepository(FakeApi { error("tidak dipakai") }, store, auth)

        repo.unpair()

        assertNull(store.current())
        assertNull(store.childId())
        assertFalse(repo.isPaired())
        assertTrue(auth.signedOut)
    }
}
