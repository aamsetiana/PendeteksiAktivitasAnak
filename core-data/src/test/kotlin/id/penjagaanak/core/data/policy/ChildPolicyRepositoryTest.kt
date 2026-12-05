package id.penjagaanak.core.data.policy

import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.local.PolicySnapshotEntity
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.EventsBatchRequest
import id.penjagaanak.core.data.remote.HeartbeatRequest
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.PairRedeemResponse
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.PolicyResponse
import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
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

/**
 * Sumber aturan di HP anak.
 *
 * **Risiko bila salah:** aturan orang tua berhenti sampai tanpa galat, atau
 * perangkat jatuh ke daftar awal bawaan sehingga aplikasi yang sudah diblokir
 * orang tua bisa dibuka lagi. Keduanya diuji di sini.
 */
class ChildPolicyRepositoryTest {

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

    private class FakeDao(initial: PolicySnapshotEntity? = null) : PolicySnapshotDao {
        var saved: PolicySnapshotEntity? = initial

        override suspend fun save(snapshot: PolicySnapshotEntity) {
            saved = snapshot
        }

        override suspend fun get(childId: String): PolicySnapshotEntity? =
            saved?.takeIf { it.childId == childId }

        override fun observe(childId: String): Flow<PolicySnapshotEntity?> =
            MutableStateFlow(saved?.takeIf { it.childId == childId })
    }

    private class FakeApi(
        private val onPolicy: () -> PolicyResponse,
    ) : ChildApi {
        var policyCalls = 0

        override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse =
            throw UnsupportedOperationException()

        override suspend fun policy(since: Int): PolicyResponse {
            policyCalls++
            return onPolicy()
        }

        override suspend fun sendEvents(body: EventsBatchRequest) =
            throw UnsupportedOperationException()

        override suspend fun heartbeat(body: HeartbeatRequest) =
            throw UnsupportedOperationException()

        override suspend fun requestAccess(body: AccessRequestCreate) =
            throw UnsupportedOperationException()
    }

    private class FakeRefresher(private val ok: Boolean) : DeviceTokenRefresher {
        var calls = 0
        override suspend fun refreshIfNeeded(): Boolean {
            calls++
            return ok
        }
    }

    private suspend fun storePaired(): FakeDeviceStore {
        val store = FakeDeviceStore()
        store.setSession(DeviceSession(accessToken = "token", childId = "child-1"))
        return store
    }

    /** Aturan yang jelas berbeda dari daftar awal, agar mudah dibedakan. */
    private fun rulesDariServer() = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appRules = mapOf("com.contoh.boleh" to RuleStatus.ALLOWED),
    )

    private fun snapshotTersimpan() = PolicySnapshotEntity(
        childId = "child-1",
        version = 5,
        rulesJson = PolicySnapshotCodec.encode(rulesDariServer()),
        updatedAtEpochMs = 1L,
    )

    @Test
    fun `hubungan dicabut tidak memakai simpanan yang membeku`() = runTest {
        val dao = FakeDao(snapshotTersimpan())
        val api = FakeApi { error("tidak boleh dipanggil") }
        val repo = DefaultChildPolicyRepository(api, storePaired(), dao, FakeRefresher(ok = false))

        val result = repo.activePolicy(refresh = true)

        // Simpanan sengaja TIDAK dipakai: aturan yang membeku membuat perangkat
        // tampak terlindungi padahal orang tua sudah tidak mengatur HP ini.
        assertTrue(result is LoadResult.Failure)
        assertEquals(0, api.policyCalls)
    }

    @Test
    fun `token kedaluwarsa tanpa simpanan menjelaskan perlu pairing ulang`() = runTest {
        val repo = DefaultChildPolicyRepository(
            FakeApi { error("tidak boleh dipanggil") },
            storePaired(),
            FakeDao(),
            FakeRefresher(ok = false),
        )

        val result = repo.activePolicy(refresh = true)

        assertTrue(result is LoadResult.Failure)
        val pesan = (result as LoadResult.Failure).message
        // Pesan harus menyebut tindakan yang bisa dilakukan orang tua.
        assertTrue(pesan.contains("menghubungkan ulang"))
    }

    @Test
    fun `token masih berlaku memuat aturan baru dari server`() = runTest {
        val dao = FakeDao()
        val api = FakeApi {
            PolicyResponse(policyVersion = 7)
        }
        val refresher = FakeRefresher(ok = true)
        val repo = DefaultChildPolicyRepository(api, storePaired(), dao, refresher)

        val result = repo.activePolicy(refresh = true)

        assertTrue(result is LoadResult.Success)
        assertEquals(1, refresher.calls)
        assertEquals(1, api.policyCalls)
        // Aturan yang diterima langsung disimpan, supaya perangkat tetap punya
        // aturan terakhir saat offline.
        assertEquals(7, dao.saved?.version)
    }

    @Test
    fun `server menolak token perangkat tidak memakai simpanan`() = runTest {
        val dao = FakeDao(snapshotTersimpan())
        val api = FakeApi {
            throw retrofit2.HttpException(
                retrofit2.Response.error<Any>(
                    401,
                    "{}".toResponseBody("application/json".toMediaType()),
                ),
            )
        }
        val store = storePaired()
        val repo = DefaultChildPolicyRepository(api, store, dao, FakeRefresher(ok = true))

        val result = repo.activePolicy(refresh = true)

        // Hubungan dicabut dari HP orang tua. Memakai aturan tersimpan akan
        // menampilkan perlindungan yang sudah tidak berlaku.
        assertTrue(result is LoadResult.Failure)
        assertTrue((result as LoadResult.Failure).message.contains("menghubungkan ulang"))
        // Sesi perangkat ikut dihapus: keadaan "tidak terhubung" harus terlihat di
        // seluruh aplikasi, bukan hanya di launcher.
        assertNull(store.session())
    }

    @Test
    fun `offline memakai simpanan terakhir`() = runTest {
        val repo = DefaultChildPolicyRepository(
            FakeApi { throw java.io.IOException("no network") },
            storePaired(),
            FakeDao(snapshotTersimpan()),
            FakeRefresher(ok = true),
        )

        val result = repo.activePolicy(refresh = true)

        assertTrue(result is LoadResult.Success)
        val policy = (result as LoadResult.Success).data
        assertEquals(5, policy.version)
        assertTrue(policy.isFromServer)
    }

    @Test
    fun `belum pairing tidak memanggil server`() = runTest {
        val api = FakeApi { error("tidak boleh dipanggil") }
        val refresher = FakeRefresher(ok = true)
        val repo = DefaultChildPolicyRepository(api, FakeDeviceStore(), FakeDao(), refresher)

        val result = repo.activePolicy(refresh = true)

        assertTrue(result is LoadResult.Failure)
        assertFalse((result as LoadResult.Failure).message.isBlank())
        assertEquals(0, api.policyCalls)
        assertEquals(0, refresher.calls)
    }
}
