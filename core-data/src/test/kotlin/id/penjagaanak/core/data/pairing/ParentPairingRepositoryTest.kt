package id.penjagaanak.core.data.pairing

import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AppRuleUpdate
import id.penjagaanak.core.data.remote.AccessRequestsResponse
import id.penjagaanak.core.data.remote.ChildDto
import id.penjagaanak.core.data.remote.ChildrenResponse
import id.penjagaanak.core.data.remote.ChildDataDeleteResponse
import id.penjagaanak.core.data.remote.ConsentRecordResponse
import id.penjagaanak.core.data.remote.ConsentRequest
import id.penjagaanak.core.data.remote.ConsentStatusResponse
import id.penjagaanak.core.data.remote.CreateChildRequest
import id.penjagaanak.core.data.remote.DailyLimitUpdate
import id.penjagaanak.core.data.remote.DailyReportResponse
import id.penjagaanak.core.data.remote.DecisionRequest
import id.penjagaanak.core.data.remote.DecisionResponse
import id.penjagaanak.core.data.remote.PairCreateRequest
import id.penjagaanak.core.data.remote.PairCreateResponse
import id.penjagaanak.core.data.remote.ParentApi
import id.penjagaanak.core.data.remote.PolicyResponse
import id.penjagaanak.core.data.remote.PolicyVersionResponse
import id.penjagaanak.core.data.remote.ScheduleUpdate
import id.penjagaanak.core.data.remote.ScheduleWriteResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * Sumber data pairing di sisi orang tua.
 *
 * **Risiko bila salah:** orang tua membuat kode pairing untuk anak yang bukan
 * miliknya, atau kode dibuat tanpa sesi sehingga server menolak dan layar hanya
 * menampilkan galat tanpa penjelasan. Juga: profil lokal tidak terisi sehingga
 * Beranda terus menampilkan "belum terhubung" padahal anaknya sudah ada di server.
 */
class ParentPairingRepositoryTest {

    private class FakeSessionStore(initial: String?) : SessionStore {
        private var stored: String? = initial
        override val token: Flow<String?> = MutableStateFlow(initial)
        override fun current(): String? = stored
        override suspend fun setToken(token: String?) {
            stored = token
        }

        override suspend fun clear() {
            stored = null
        }

        override fun session(): AuthSession? = stored?.let { AuthSession(it) }
    }

    private class FakeProfileStore(var stored: ParentProfile = ParentProfile()) : ProfileStore {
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

    /** Hanya tiga endpoint pairing yang dipakai; sisanya tidak boleh tersentuh. */
    private class FakeApi(
        var onChildren: () -> ChildrenResponse = { ChildrenResponse() },
        var onCreateChild: (CreateChildRequest) -> ChildDto = {
            throw UnsupportedOperationException("createChild tidak dipakai")
        },
        var onCreatePairing: (PairCreateRequest) -> PairCreateResponse = {
            throw UnsupportedOperationException("createPairing tidak dipakai")
        },
    ) : ParentApi {
        var lastCreateChild: CreateChildRequest? = null
        var lastPairRequest: PairCreateRequest? = null
        var childrenCalls = 0

        override suspend fun children(): ChildrenResponse {
            childrenCalls++
            return onChildren()
        }

        override suspend fun createChild(body: CreateChildRequest): ChildDto {
            lastCreateChild = body
            return onCreateChild(body)
        }

        override suspend fun createPairing(body: PairCreateRequest): PairCreateResponse {
            lastPairRequest = body
            return onCreatePairing(body)
        }

        override suspend fun accessRequests(status: String): AccessRequestsResponse =
            throw UnsupportedOperationException()

        override suspend fun decide(id: String, body: DecisionRequest): DecisionResponse =
            throw UnsupportedOperationException()

        override suspend fun dailyReport(
            childId: String,
            from: String,
            to: String,
        ): DailyReportResponse = throw UnsupportedOperationException()

        override suspend fun policy(childId: String, since: Int): PolicyResponse =
            throw UnsupportedOperationException()

        override suspend fun upsertAppRule(
            childId: String,
            rules: List<AppRuleUpdate>,
        ): PolicyVersionResponse = throw UnsupportedOperationException()

        override suspend fun setDailyLimit(
            childId: String,
            body: DailyLimitUpdate,
        ): PolicyVersionResponse = throw UnsupportedOperationException()

        override suspend fun createSchedule(
            childId: String,
            body: ScheduleUpdate,
        ): ScheduleWriteResponse = throw UnsupportedOperationException()

        override suspend fun updateSchedule(
            id: String,
            body: ScheduleUpdate,
        ): ScheduleWriteResponse = throw UnsupportedOperationException()

        override suspend fun deleteSchedule(id: String): ScheduleWriteResponse =
            throw UnsupportedOperationException()

        override suspend fun consentStatus(): ConsentStatusResponse =
            throw UnsupportedOperationException()

        override suspend fun recordConsent(body: ConsentRequest): ConsentRecordResponse =
            throw UnsupportedOperationException()

        override suspend fun childDataExport(childId: String): ResponseBody =
            throw UnsupportedOperationException()

        override suspend fun deleteChildData(childId: String): ChildDataDeleteResponse =
            throw UnsupportedOperationException()
    }

    private fun httpError(code: Int) = HttpException(
        Response.error<Any>(code, "{}".toResponseBody("application/json".toMediaType())),
    )

    private fun repo(
        api: FakeApi,
        session: FakeSessionStore = FakeSessionStore("token-orangtua"),
        profile: FakeProfileStore = FakeProfileStore(),
    ) = DefaultParentPairingRepository(api, session, profile)

    @Test
    fun `tanpa sesi tidak memanggil server dan menjelaskan sebabnya`() = runTest {
        val api = FakeApi()
        val result = repo(api, session = FakeSessionStore(null)).children()

        // Pesan harus memberi tahu langkah berikutnya, bukan "terjadi kesalahan".
        assertTrue(result is LoadResult.Failure)
        assertTrue((result as LoadResult.Failure).message.contains("belum masuk"))
        assertEquals(0, api.childrenCalls)
    }

    @Test
    fun `daftar anak kosong berarti belum ada profil, bukan galat`() = runTest {
        val result = repo(FakeApi(onChildren = { ChildrenResponse(emptyList()) })).children()

        assertTrue(result is LoadResult.Success)
        assertEquals(emptyList<ChildProfile>(), (result as LoadResult.Success).data)
    }

    @Test
    fun `profil lokal terisi dari server bila masih kosong`() = runTest {
        val profile = FakeProfileStore()
        val api = FakeApi(
            onChildren = {
                ChildrenResponse(listOf(ChildDto(id = "child-1", name = "Aisyah")))
            },
        )

        repo(api, profile = profile).children()

        // Tanpa ini, orang tua yang masuk di perangkat baru melihat "Belum
        // terhubung" padahal anaknya sudah ada di server.
        assertEquals("child-1", profile.stored.childId)
        assertEquals("Aisyah", profile.stored.childName)
    }

    @Test
    fun `profil lokal yang sudah terisi tidak ditimpa`() = runTest {
        val profile = FakeProfileStore(ParentProfile(childId = "child-2", childName = "Budi"))
        val api = FakeApi(
            onChildren = {
                ChildrenResponse(listOf(ChildDto(id = "child-1", name = "Aisyah")))
            },
        )

        repo(api, profile = profile).children()

        // Perangkat ini sudah terhubung ke anak tertentu; memilih anak pertama
        // dari server akan memindahkan Beranda ke anak yang salah.
        assertEquals("child-2", profile.stored.childId)
    }

    @Test
    fun `nama anak kosong dari server diganti sebutan netral`() = runTest {
        val api = FakeApi(
            onChildren = { ChildrenResponse(listOf(ChildDto(id = "child-1", name = "   "))) },
        )

        val result = repo(api).children()

        // Layar tidak boleh menampilkan nama kosong atau "null".
        val anak = (result as LoadResult.Success).data.single()
        assertEquals("Anak", anak.name)
    }

    @Test
    fun `membuat profil anak menyimpan ke profil lokal`() = runTest {
        val profile = FakeProfileStore()
        val api = FakeApi(
            onCreateChild = { ChildDto(id = "child-9", name = "Aisyah", ageProfile = "sd_awal") },
        )

        val result = repo(api, profile = profile).createChild("Aisyah", 2016)

        assertTrue(result is LoadResult.Success)
        assertEquals("child-9", profile.stored.childId)
        assertEquals(2016, api.lastCreateChild?.birthYear)
    }

    @Test
    fun `nama anak kosong ditolak tanpa memanggil server`() = runTest {
        val api = FakeApi()

        val result = repo(api).createChild("   ", null)

        assertTrue(result is LoadResult.Failure)
        assertTrue((result as LoadResult.Failure).message.contains("Nama anak"))
        assertNull(api.lastCreateChild)
    }

    @Test
    fun `nama anak dirapikan sebelum dikirim`() = runTest {
        val api = FakeApi(onCreateChild = { ChildDto(id = "child-9", name = "Aisyah") })

        repo(api).createChild("  Aisyah  ", null)

        // Spasi di ujung akan tampil sebagai nama yang "aneh" di semua layar.
        assertEquals("Aisyah", api.lastCreateChild?.name)
    }

    @Test
    fun `kode pairing dibuat untuk anak yang dipilih`() = runTest {
        val api = FakeApi(
            onCreatePairing = {
                PairCreateResponse(
                    code = "483920",
                    qrPayload = "penjagaanak://pair?code=483920",
                    expiresAt = "2026-12-05T10:00:00Z",
                )
            },
        )

        val result = repo(api).createCode("child-1")

        val kode = (result as LoadResult.Success).data
        assertEquals("483920", kode.code)
        // `expires_at` diteruskan apa adanya: layar yang menghitung sisa waktunya.
        assertEquals("2026-12-05T10:00:00Z", kode.expiresAtIso)
        assertEquals("child-1", api.lastPairRequest?.childId)
    }

    @Test
    fun `membuat kode tanpa anak dipilih ditolak`() = runTest {
        val api = FakeApi()

        val result = repo(api).createCode("")

        assertTrue(result is LoadResult.Failure)
        assertNull(api.lastPairRequest)
    }

    @Test
    fun `offline dijelaskan sebagai masalah koneksi`() = runTest {
        val api = FakeApi(onCreatePairing = { throw java.io.IOException("no network") })

        val result = repo(api).createCode("child-1")

        assertTrue(result is LoadResult.Failure)
        assertTrue((result as LoadResult.Failure).message.contains("koneksi"))
    }

    @Test
    fun `galat server tidak membocorkan detail teknis`() = runTest {
        val api = FakeApi(onChildren = { throw httpError(500) })

        val result = repo(api).children()

        assertTrue(result is LoadResult.Failure)
        val pesan = (result as LoadResult.Failure).message
        assertTrue(pesan.contains("Coba lagi"))
        // Jangan tampilkan "HTTP 500" atau jejak tumpukan ke orang tua.
        assertTrue(!pesan.contains("500"))
    }
}
