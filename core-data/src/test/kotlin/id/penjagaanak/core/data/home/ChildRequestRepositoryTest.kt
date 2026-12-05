package id.penjagaanak.core.data.home

import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.AccessRequestCreated
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.EventsBatchRequest
import id.penjagaanak.core.data.remote.EventsBatchResponse
import id.penjagaanak.core.data.remote.HeartbeatRequest
import id.penjagaanak.core.data.remote.HeartbeatResponse
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.PairRedeemResponse
import id.penjagaanak.core.data.remote.PolicyResponse
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Permintaan izin dari HP anak (FR-07).
 *
 * **Bug yang dijaga test ini:** `child_id` dulu dibaca dari `ProfileStore`, yang
 * hanya diisi di HP orang tua. Akibatnya setiap permintaan dari HP anak yang
 * sudah pairing dijawab "HP ini belum terhubung ke HP orang tua" — anak tidak
 * pernah bisa meminta izin, dan orang tua tidak pernah menerima permintaan.
 */
class ChildRequestRepositoryTest {

    private val childId = "child-1"

    private class FakeDeviceStore(private val session: DeviceSession?) : DeviceSessionStore {
        override val token: Flow<String?> = flowOf(session?.accessToken)
        override val isPaired: Flow<Boolean> = flowOf(session != null)
        override fun current(): String? = session?.accessToken
        override fun childId(): String? = session?.childId
        override fun session(): DeviceSession? = session
        override suspend fun setToken(token: String?, childId: String?) = Unit
        override suspend fun clear() = Unit
    }

    private class RecordingApi(
        private val response: (AccessRequestCreate) -> AccessRequestCreated,
    ) : ChildApi {
        val dikirim = mutableListOf<AccessRequestCreate>()

        override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse =
            throw UnsupportedOperationException()

        override suspend fun policy(since: Int): PolicyResponse =
            throw UnsupportedOperationException()

        override suspend fun sendEvents(body: EventsBatchRequest): EventsBatchResponse =
            throw UnsupportedOperationException()

        override suspend fun heartbeat(body: HeartbeatRequest): HeartbeatResponse =
            throw UnsupportedOperationException()

        override suspend fun requestAccess(body: AccessRequestCreate): AccessRequestCreated {
            dikirim += body
            return response(body)
        }
    }

    private fun sesiAnak(childId: String? = "child-1") = DeviceSession(
        accessToken = "token-uji-anak",
        childId = childId,
    )

    @Test
    fun `permintaan memakai child_id dari sesi perangkat hasil pairing`() = runTest {
        val api = RecordingApi { AccessRequestCreated(requestId = "req-1", status = "pending") }
        val repo = DefaultChildRequestRepository(api, FakeDeviceStore(sesiAnak()))

        val hasil = repo.requestExtraTime(reason = "mau main", targetPackage = "com.mojang.minecraftpe")

        assertTrue(hasil is RequestAccessResult.Sent)
        assertEquals(childId, api.dikirim.single().childId)
    }

    @Test
    fun `permintaan tambahan waktu memakai target_type time`() = runTest {
        val api = RecordingApi { AccessRequestCreated(requestId = "req-2", status = "pending") }
        val repo = DefaultChildRequestRepository(api, FakeDeviceStore(sesiAnak()))

        repo.requestExtraTime(reason = "waktu habis")

        val body = api.dikirim.single()
        // Memakai "app" akan membuat server menulis app_rules bernama
        // "waktu-bermain" yang tidak cocok dengan paket apa pun.
        assertEquals("time", body.targetType)
    }

    @Test
    fun `tanpa sesi perangkat permintaan tidak dikirim`() = runTest {
        val api = RecordingApi { AccessRequestCreated(requestId = "req-3", status = "pending") }
        val repo = DefaultChildRequestRepository(api, FakeDeviceStore(null))

        val hasil = repo.requestExtraTime(reason = "mau main")

        assertEquals(RequestAccessResult.NotPaired, hasil)
        assertTrue(api.dikirim.isEmpty())
    }

    @Test
    fun `sesi tanpa child_id tidak dianggap terhubung`() = runTest {
        val api = RecordingApi { AccessRequestCreated(requestId = "req-4", status = "pending") }
        val repo = DefaultChildRequestRepository(api, FakeDeviceStore(sesiAnak(childId = null)))

        assertEquals(RequestAccessResult.NotPaired, repo.requestExtraTime(reason = null))
        assertTrue(api.dikirim.isEmpty())
    }

    @Test
    fun `gangguan jaringan dilaporkan sebagai offline, bukan terkirim`() = runTest {
        val api = object : ChildApi {
            override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse =
                throw UnsupportedOperationException()

            override suspend fun policy(since: Int): PolicyResponse =
                throw UnsupportedOperationException()

            override suspend fun sendEvents(body: EventsBatchRequest): EventsBatchResponse =
                throw UnsupportedOperationException()

            override suspend fun heartbeat(body: HeartbeatRequest): HeartbeatResponse =
                throw UnsupportedOperationException()

            override suspend fun requestAccess(body: AccessRequestCreate): AccessRequestCreated =
                throw IOException("jaringan putus")
        }
        val repo = DefaultChildRequestRepository(api, FakeDeviceStore(sesiAnak()))

        // "Terkirim" palsu berbahaya: anak menunggu jawaban yang tidak akan datang.
        assertEquals(RequestAccessResult.Offline, repo.requestExtraTime(reason = "mau main"))
    }
}
