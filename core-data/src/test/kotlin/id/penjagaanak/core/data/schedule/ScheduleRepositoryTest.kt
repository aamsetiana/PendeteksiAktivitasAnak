package id.penjagaanak.core.data.schedule

import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AccessRequestsResponse
import id.penjagaanak.core.data.remote.AppRuleUpdate
import id.penjagaanak.core.data.remote.ChildDto
import id.penjagaanak.core.data.remote.ChildrenResponse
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
import id.penjagaanak.core.data.remote.ScheduleDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tab Jadwal orang tua: batas total harian + jadwal (API.md §2).
 *
 * **Risiko bila salah:** orang tua mengira sudah menetapkan batas total padahal
 * yang tersimpan adalah angka lain — anak lalu bebas memakai HP sepuasnya, atau
 * justru terkunci dengan angka yang tidak pernah dipilih. Server menolak nilai di
 * luar 1..1440, jadi kedua jalur ini harus cocok dengan kontrak itu.
 */
class ScheduleRepositoryTest {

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
        val limitDikirim = mutableListOf<Pair<String, DailyLimitUpdate>>()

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
        ): PolicyVersionResponse = throw UnsupportedOperationException()

        override suspend fun setDailyLimit(
            childId: String,
            body: DailyLimitUpdate,
        ): PolicyVersionResponse {
            limitDikirim += childId to body
            return PolicyVersionResponse(policyVersion = 2)
        }
    }

    private fun repo(api: FakeApi, token: String? = "token-orangtua") =
        DefaultScheduleRepository(api, FakeSessionStore(token))

    @Test
    fun `batas total tersimpan dibaca dalam menit`() = runTest {
        val api = FakeApi(onPolicy = { PolicyResponse(policyVersion = 3, dailyLimitMin = 120) })

        val hasil = repo(api).settings("child-1")

        assertTrue(hasil is LoadResult.Success)
        assertEquals(120, (hasil as LoadResult.Success).data.dailyLimitMin)
    }

    @Test
    fun `batas total yang belum ditetapkan menjadi null, bukan nol`() = runTest {
        // `null` = orang tua belum menetapkan. Angka bawaan di sini akan membuat
        // layar menampilkan batas yang tidak pernah dipilih orang tua (L8).
        val api = FakeApi(onPolicy = { PolicyResponse(policyVersion = 3, dailyLimitMin = null) })

        val hasil = repo(api).settings("child-1") as LoadResult.Success

        assertNull(hasil.data.dailyLimitMin)
    }

    @Test
    fun `batas total nol atau negatif dari server diabaikan`() = runTest {
        // Batas 0 menit akan mengunci semua aplikasi sepanjang hari.
        val nol = FakeApi(onPolicy = { PolicyResponse(policyVersion = 3, dailyLimitMin = 0) })
        val negatif = FakeApi(onPolicy = { PolicyResponse(policyVersion = 3, dailyLimitMin = -30) })

        assertNull((repo(nol).settings("c") as LoadResult.Success).data.dailyLimitMin)
        assertNull((repo(negatif).settings("c") as LoadResult.Success).data.dailyLimitMin)
    }

    @Test
    fun `jadwal dari server dipetakan dengan hari ISO dan jam tanpa detik`() = runTest {
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    schedules = listOf(
                        ScheduleDto(
                            id = "s1",
                            name = "Jam belajar",
                            days = listOf(1, 2, 3, 4, 5),
                            startTime = "14:00:00",
                            endTime = "16:00:00",
                            mode = "allow_only",
                            allowedPackages = listOf("com.duolingo"),
                        ),
                    ),
                )
            },
        )

        val jadwal = (repo(api).settings("child-1") as LoadResult.Success).data.schedules.single()

        assertEquals("Jam belajar", jadwal.name)
        assertEquals(setOf(1, 2, 3, 4, 5), jadwal.days)
        assertEquals("14:00", jadwal.startTime)
        assertEquals("16:00", jadwal.endTime)
        assertEquals(ScheduleMode.HanyaYangDiizinkan, jadwal.mode)
        assertEquals(listOf("com.duolingo"), jadwal.allowedPackages)
    }

    @Test
    fun `jadwal rusak dilewati, bukan ditampilkan sebagai aturan`() = runTest {
        // Menampilkan jadwal yang tidak akan pernah ditegakkan HP anak adalah
        // janji palsu (Larangan L8).
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    schedules = listOf(
                        ScheduleDto(id = "ok", days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                        ScheduleDto(id = null, days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                        ScheduleDto(id = "mode-aneh", days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "bebas"),
                        ScheduleDto(id = "tanpa-hari", days = emptyList(), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                    ),
                )
            },
        )

        val hasil = (repo(api).settings("child-1") as LoadResult.Success).data

        assertEquals(listOf("ok"), hasil.schedules.map { it.id })
    }

    @Test
    fun `simpan batas total mengirim menitnya ke server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).setDailyLimit("child-1", 120)

        assertTrue(hasil is LoadResult.Success)
        assertEquals("child-1" to DailyLimitUpdate(dailyLimitMin = 120), api.limitDikirim.single())
    }

    @Test
    fun `hapus batas total mengirim null sehingga server menyimpannya kosong`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).setDailyLimit("child-1", null)

        assertTrue(hasil is LoadResult.Success)
        assertNull(api.limitDikirim.single().second.dailyLimitMin)
    }

    @Test
    fun `batas di luar 1 sampai 1440 ditolak sebelum dikirim`() = runTest {
        val api = FakeApi()
        val r = repo(api)

        listOf(0, -5, 1441).forEach { menit ->
            val hasil = r.setDailyLimit("child-1", menit)
            assertTrue("menit $menit seharusnya ditolak", hasil is LoadResult.Failure)
        }
        assertTrue("tidak boleh ada yang terkirim", api.limitDikirim.isEmpty())
    }

    @Test
    fun `tanpa sesi orang tua tidak ada permintaan ke server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).setDailyLimit("child-1", 60)

        assertTrue(hasil is LoadResult.Failure)
        assertTrue(api.limitDikirim.isEmpty())
    }
}
