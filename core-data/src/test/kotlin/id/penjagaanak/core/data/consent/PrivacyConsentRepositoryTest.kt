package id.penjagaanak.core.data.consent

import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AccessRequestsResponse
import id.penjagaanak.core.data.remote.AppRuleUpdate
import id.penjagaanak.core.data.remote.ChildDto
import id.penjagaanak.core.data.remote.ChildrenResponse
import id.penjagaanak.core.data.remote.ChildDataDeleteResponse
import id.penjagaanak.core.data.remote.ConsentEntry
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Persetujuan privasi orang tua di server (FR-01 AC2, API.md §6a).
 *
 * **Risiko bila salah:** aplikasi menyatakan persetujuan "tercatat" padahal
 * server tidak pernah menerimanya — dasar pemrosesan data anak menurut UU PDP
 * tidak ada buktinya, dan orang tua mengira sudah aman. Karena itu kegagalan
 * harus dilaporkan apa adanya, dan tanpa sesi tidak boleh ada permintaan.
 */
class PrivacyConsentRepositoryTest {

    private class FakeSessionStore(private val stored: String?) : SessionStore {
        override val token: Flow<String?> = MutableStateFlow(stored)
        override fun current(): String? = stored
        override suspend fun setToken(token: String?) = Unit
        override suspend fun clear() = Unit
        override fun session(): AuthSession? = stored?.let { AuthSession(it) }
    }

    private class FakeApi(
        var onRecord: (ConsentRequest) -> ConsentRecordResponse = {
            ConsentRecordResponse(
                policyVersion = it.policyVersion,
                consentedAt = "2026-12-29T10:00:00Z",
                currentPolicyVersion = PrivacyPolicy.VERSION,
            )
        },
        var onStatus: () -> ConsentStatusResponse = {
            ConsentStatusResponse(currentPolicyVersion = PrivacyPolicy.VERSION)
        },
    ) : ParentApi {
        val dicatat = mutableListOf<ConsentRequest>()
        var statusCalls = 0

        override suspend fun consentStatus(): ConsentStatusResponse {
            statusCalls++
            return onStatus()
        }

        override suspend fun recordConsent(body: ConsentRequest): ConsentRecordResponse {
            dicatat += body
            return onRecord(body)
        }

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

        override suspend fun childDataExport(childId: String): ResponseBody =
            throw UnsupportedOperationException()

        override suspend fun deleteChildData(childId: String): ChildDataDeleteResponse =
            throw UnsupportedOperationException()
    }

    private fun repo(api: FakeApi, token: String? = "token-orangtua") =
        DefaultPrivacyConsentRepository(api, FakeSessionStore(token))

    @Test
    fun `mencatat persetujuan mengirim versi kebijakan aplikasi`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).record()

        assertTrue(hasil is LoadResult.Success)
        // Versi yang dikirim adalah versi teks yang ditampilkan aplikasi — bukan
        // angka karangan. Server menolak menyimpannya bila berbeda dari yang
        // dibaca orang tua.
        assertEquals(PrivacyPolicy.VERSION, api.dicatat.single().policyVersion)
        assertEquals("1", (hasil as LoadResult.Success).data.policyVersion)
        assertEquals("2026-12-29T10:00:00Z", hasil.data.consentedAtIso)
    }

    @Test
    fun `tanpa sesi tidak memanggil server dan menjelaskan sebabnya`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).record()

        assertTrue(hasil is LoadResult.Failure)
        assertTrue((hasil as LoadResult.Failure).message.contains("belum masuk"))
        assertEquals(0, api.dicatat.size)
    }

    @Test
    fun `gagal jaringan menyatakan persetujuan belum tersimpan`() = runTest {
        val api = FakeApi(onRecord = { throw java.io.IOException("putus") })

        val hasil = repo(api).record()

        // Kalimatnya harus menyebut "belum tersimpan": pengguna perlu tahu
        // persetujuannya belum tercatat, bukan mengira sudah beres (L8).
        assertTrue(hasil is LoadResult.Failure)
        val pesan = (hasil as LoadResult.Failure).message
        assertTrue("pesan: $pesan", pesan.contains("belum tersimpan"))
        assertTrue("pesan: $pesan", pesan.contains("koneksi"))
    }

    @Test
    fun `penolakan server tidak diklaim sebagai berhasil`() = runTest {
        val api = FakeApi(
            onRecord = {
                throw retrofit2.HttpException(
                    retrofit2.Response.error<Any>(
                        400,
                        okhttp3.ResponseBody.create(null, "{}"),
                    ),
                )
            },
        )

        val hasil = repo(api).record()

        assertTrue(hasil is LoadResult.Failure)
        assertTrue((hasil as LoadResult.Failure).message.contains("belum tersimpan"))
    }

    @Test
    fun `riwayat kosong berarti belum pernah tercatat`() = runTest {
        val api = FakeApi(onStatus = { ConsentStatusResponse(consents = emptyList()) })

        val hasil = repo(api).status()

        assertTrue(hasil is LoadResult.Success)
        val status = (hasil as LoadResult.Success).data
        assertTrue(status.consents.isEmpty())
        // Jangan pernah menyimpulkan "sudah setuju" dari daftar kosong.
        assertFalse(status.recordedForAppVersion)
    }

    @Test
    fun `riwayat memuat versi dan waktu persetujuan`() = runTest {
        val api = FakeApi(
            onStatus = {
                ConsentStatusResponse(
                    currentPolicyVersion = "1",
                    consents = listOf(
                        ConsentEntry(policyVersion = "1", consentedAt = "2026-12-29T10:00:00Z"),
                        ConsentEntry(policyVersion = "0.9", consentedAt = "2026-01-02T03:04:05Z"),
                    ),
                )
            },
        )

        val hasil = repo(api).status()

        val status = (hasil as LoadResult.Success).data
        assertEquals(2, status.consents.size)
        assertEquals("1", status.consents.first().policyVersion)
        assertEquals("2026-12-29T10:00:00Z", status.consents.first().consentedAtIso)
        assertEquals("1", status.serverPolicyVersion)
        assertTrue(status.recordedForAppVersion)
    }

    @Test
    fun `persetujuan versi lama tidak dianggap berlaku untuk versi aplikasi sekarang`() = runTest {
        val api = FakeApi(
            onStatus = {
                ConsentStatusResponse(
                    currentPolicyVersion = "2",
                    consents = listOf(
                        ConsentEntry(policyVersion = "0.9", consentedAt = "2026-01-02T03:04:05Z"),
                    ),
                )
            },
        )

        val status = (repo(api).status() as LoadResult.Success).data

        // Orang tua pernah menyetujui teks versi 0.9, bukan teks yang sekarang
        // ditampilkan aplikasi. Menyebutnya "sudah setuju" adalah klaim palsu.
        assertFalse(status.recordedForAppVersion)
    }

    @Test
    fun `tanpa sesi riwayat tidak diminta ke server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).status()

        assertTrue(hasil is LoadResult.Failure)
        assertEquals(0, api.statusCalls)
    }
}
