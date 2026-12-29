package id.penjagaanak.core.data.apps

import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AccessRequestsResponse
import id.penjagaanak.core.data.remote.AppRuleDto
import id.penjagaanak.core.data.remote.AppRuleUpdate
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
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan aplikasi dari sisi orang tua (API.md §2, `PUT /policy/app-rules`).
 *
 * **Risiko bila salah:** orang tua mengira sudah menetapkan batas harian padahal
 * yang terkirim ke server adalah aturan lain — anak lalu bebas memakai aplikasi
 * tanpa batas, atau justru terkunci dengan angka yang tidak pernah dipilih.
 * Server menolak `limited` tanpa angka (dan menolak angka pada status lain),
 * jadi kedua jalur di sini harus cocok dengan kontrak itu.
 */
class AppRulesRepositoryTest {

    private class FakeSessionStore(private val stored: String?) : SessionStore {
        override val token: Flow<String?> = MutableStateFlow(stored)
        override fun current(): String? = stored
        override suspend fun setToken(token: String?) = Unit
        override suspend fun clear() = Unit
        override fun session(): AuthSession? = stored?.let { AuthSession(it) }
    }

    private class FakeApi(
        private val onPolicy: () -> PolicyResponse = { PolicyResponse(policyVersion = 1) },
    ) : ParentApi {
        val dikirim = mutableListOf<Pair<String, List<AppRuleUpdate>>>()

        override suspend fun children(): ChildrenResponse = throw UnsupportedOperationException()

        override suspend fun createChild(body: CreateChildRequest): ChildDto =
            throw UnsupportedOperationException()

        override suspend fun createPairing(body: PairCreateRequest): PairCreateResponse =
            throw UnsupportedOperationException()

        override suspend fun accessRequests(status: String): AccessRequestsResponse =
            throw UnsupportedOperationException()

        override suspend fun decide(id: String, body: DecisionRequest): DecisionResponse =
            throw UnsupportedOperationException()

        override suspend fun dailyReport(
            childId: String,
            from: String,
            to: String,
        ): DailyReportResponse = throw UnsupportedOperationException()

        override suspend fun policy(childId: String, since: Int): PolicyResponse = onPolicy()

        override suspend fun upsertAppRule(
            childId: String,
            rules: List<AppRuleUpdate>,
        ): PolicyVersionResponse {
            dikirim += childId to rules
            return PolicyVersionResponse(policyVersion = 2)
        }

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

    private fun repo(api: FakeApi, token: String? = "token-orangtua") =
        DefaultAppRulesRepository(api, FakeSessionStore(token))

    @Test
    fun `batas harian dikirim sebagai limited beserta menitnya`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).setLimit("child-1", "com.google.android.youtube", 60)

        assertTrue(hasil is LoadResult.Success)
        val body = api.dikirim.single().second.single()
        assertEquals("com.google.android.youtube", body.packageName)
        // `limited` tanpa `daily_limit_min` ditolak server; keduanya satu paket.
        assertEquals("limited", body.status)
        assertEquals(60, body.dailyLimitMin)
        assertEquals(AppRuleStatus.Dibatasi, (hasil as LoadResult.Success).data.status)
        assertEquals(60, hasil.data.dailyLimitMin)
    }

    @Test
    fun `menghapus batas mengirim allowed tanpa angka`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).setLimit("child-1", "com.google.android.youtube", null)

        assertTrue(hasil is LoadResult.Success)
        val body = api.dikirim.single().second.single()
        // `allowed` + `daily_limit_min` ditolak server (400); batas dihapus dengan
        // mengirim status allowed tanpa angka.
        assertEquals("allowed", body.status)
        assertNull(body.dailyLimitMin)
        assertEquals(AppRuleStatus.Diizinkan, (hasil as LoadResult.Success).data.status)
        assertNull((hasil as LoadResult.Success).data.dailyLimitMin)
    }

    @Test
    fun `batas di luar rentang ditolak tanpa memanggil server`() = runTest {
        val api = FakeApi()
        val repo = repo(api)

        // 0 menit bukan "tanpa batas" — itu aplikasi yang tidak bisa dibuka sama
        // sekali. Menafsirkannya diam-diam akan mengunci aplikasi.
        listOf(0, -5, AppRulesRepository.MAX_DAILY_LIMIT_MIN + 1).forEach { menit ->
            val hasil = repo.setLimit("child-1", "com.game.x", menit)
            assertTrue("menit $menit harus ditolak", hasil is LoadResult.Failure)
        }
        assertTrue("tidak boleh ada permintaan ke server", api.dikirim.isEmpty())
    }

    @Test
    fun `batas tepat di ujung rentang diterima`() = runTest {
        val api = FakeApi()
        val repo = repo(api)

        assertTrue(repo.setLimit("child-1", "com.game.x", 1) is LoadResult.Success)
        assertTrue(
            repo.setLimit("child-1", "com.game.x", AppRulesRepository.MAX_DAILY_LIMIT_MIN) is
                LoadResult.Success,
        )
        assertEquals(
            listOf(1, AppRulesRepository.MAX_DAILY_LIMIT_MIN),
            api.dikirim.map { it.second.single().dailyLimitMin },
        )
    }

    @Test
    fun `status dibatasi tidak bisa dikirim tanpa angka`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).setStatus("child-1", "com.game.x", AppRuleStatus.Dibatasi)

        // Server menolak `limited` tanpa `daily_limit_min`. Mengarang angka
        // (mis. 60) berarti menetapkan batas yang tidak pernah dipilih orang tua.
        assertTrue(hasil is LoadResult.Failure)
        assertTrue((hasil as LoadResult.Failure).message.contains("menit"))
        assertTrue(api.dikirim.isEmpty())
    }

    @Test
    fun `mengizinkan atau memblokir mengirim angka batas kosong`() = runTest {
        val api = FakeApi()
        val repo = repo(api)

        repo.setStatus("child-1", "com.game.x", AppRuleStatus.Diizinkan)
        repo.setStatus("child-1", "com.game.x", AppRuleStatus.Diblokir)

        // Server menolak `daily_limit_min` pada status selain `limited`.
        api.dikirim.forEach { (_, rules) ->
            val body = rules.single()
            assertNull(body.dailyLimitMin)
        }
        assertEquals(listOf("allowed", "blocked"), api.dikirim.map { it.second.single().status })
    }

    @Test
    fun `tanpa sesi tidak memanggil server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).setLimit("child-1", "com.game.x", 30)

        assertTrue(hasil is LoadResult.Failure)
        assertTrue(api.dikirim.isEmpty())
    }

    @Test
    fun `aturan dari server membawa batas menitnya`() = runTest {
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    appRules = listOf(
                        AppRuleDto(
                            packageName = "com.google.android.youtube",
                            appLabel = "YouTube",
                            status = "limited",
                            dailyLimitMin = 90,
                        ),
                        AppRuleDto(
                            packageName = "com.whatsapp",
                            appLabel = "WhatsApp",
                            status = "allowed",
                        ),
                    ),
                )
            },
        )

        val hasil = repo(api).rules("child-1")

        val data = (hasil as LoadResult.Success).data
        assertEquals(90, data.first { it.packageName == "com.google.android.youtube" }.dailyLimitMin)
        assertNull(data.first { it.packageName == "com.whatsapp" }.dailyLimitMin)
    }
}
