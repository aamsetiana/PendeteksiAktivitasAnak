package id.penjagaanak.core.data.privacy

import id.penjagaanak.core.data.auth.AuthSession
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AccessRequestsResponse
import id.penjagaanak.core.data.remote.AppRuleUpdate
import id.penjagaanak.core.data.remote.ChildDataDeleteResponse
import id.penjagaanak.core.data.remote.ChildDto
import id.penjagaanak.core.data.remote.ChildrenResponse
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
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hak subjek data orang tua: ekspor & hapus permanen data anak (FR-15).
 *
 * **Risiko bila salah:** orang tua mengira data anaknya sudah diekspor atau
 * sudah dihapus padahal permintaannya gagal — ia berhenti mengulang dan data
 * anak tetap tersimpan. Sebaliknya, berkas yang bukan JSON diserahkan sebagai
 * "ekspor" membuat orang tua membaca berkas kosong sebagai datanya.
 */
class ChildDataRepositoryTest {

    private class FakeSessionStore(private val stored: String?) : SessionStore {
        override val token: Flow<String?> = MutableStateFlow(stored)
        override fun current(): String? = stored
        override suspend fun setToken(token: String?) = Unit
        override suspend fun clear() = Unit
        override fun session(): AuthSession? = stored?.let { AuthSession(it) }
    }

    private class FakeProfileStore(var stored: ParentProfile = ParentProfile()) : ProfileStore {
        override val profile: Flow<ParentProfile> = MutableStateFlow(stored)
        override suspend fun setDisplayName(name: String?) = Unit
        override suspend fun setChild(childId: String?, childName: String?) {
            stored = stored.copy(childId = childId, childName = childName)
        }

        override suspend fun clear() {
            stored = ParentProfile()
        }
    }

    private class FakeApi(
        var onExport: (String) -> ResponseBody = {
            """{"child":{"id":"$it"},"format_version":1}"""
                .toResponseBody("application/json".toMediaType())
        },
        var onDelete: (String) -> ChildDataDeleteResponse = {
            ChildDataDeleteResponse(
                deleted = JsonObject(mapOf("app_rules" to JsonPrimitive(3), "devices" to JsonPrimitive(1))),
                deviceAccountsDeleted = 1,
                deviceAccountsFailed = 0,
            )
        },
    ) : ParentApi {
        var exportCalls = 0
        var deleteCalls = 0
        var lastExportedChild: String? = null
        var lastDeletedChild: String? = null

        override suspend fun childDataExport(childId: String): ResponseBody {
            exportCalls++
            lastExportedChild = childId
            return onExport(childId)
        }

        override suspend fun deleteChildData(childId: String): ChildDataDeleteResponse {
            deleteCalls++
            lastDeletedChild = childId
            return onDelete(childId)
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
        override suspend fun consentStatus(): ConsentStatusResponse =
            throw UnsupportedOperationException()
        override suspend fun recordConsent(body: ConsentRequest): ConsentRecordResponse =
            throw UnsupportedOperationException()
    }

    private fun repo(
        api: FakeApi,
        token: String? = "token-orangtua",
        profileStore: FakeProfileStore = FakeProfileStore(),
    ) = DefaultChildDataRepository(api, FakeSessionStore(token), profileStore)

    @Test
    fun `ekspor mengirim child_id dan mengembalikan isi apa adanya`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).export("anak-1", "Aisyah")

        assertTrue(hasil is LoadResult.Success)
        val data = (hasil as LoadResult.Success).data
        assertEquals("anak-1", api.lastExportedChild)
        // Isi JSON tidak diubah: DTO akan membuang field yang belum dikenal
        // aplikasi versi ini, dan berkas ekspor harus lengkap.
        assertTrue(data.json.contains("\"format_version\":1"))
    }

    @Test
    fun `ekspor tanpa sesi tidak memanggil server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).export("anak-1", "Aisyah")

        assertEquals(0, api.exportCalls)
        assertTrue(hasil is LoadResult.Failure)
    }

    @Test
    fun `gagal jaringan saat ekspor menyatakan belum berhasil`() = runTest {
        val api = FakeApi(onExport = { throw IOException("putus") })

        val hasil = repo(api).export("anak-1", "Aisyah")

        val pesan = (hasil as LoadResult.Failure).message
        assertTrue("harus menyebut belum berhasil: $pesan", pesan.contains("belum berhasil"))
    }

    @Test
    fun `respons kosong atau bukan JSON tidak dianggap berkas ekspor`() = runTest {
        val api = FakeApi(onExport = { "".toResponseBody("application/json".toMediaType()) })

        val hasil = repo(api).export("anak-1", "Aisyah")

        // Orang tua yang menerima berkas kosong akan mengira datanya memang kosong.
        assertTrue(hasil is LoadResult.Failure)
    }

    @Test
    fun `hapus mengirim child_id dan melaporkan jumlah baris`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).delete("anak-1")

        val data = (hasil as LoadResult.Success).data
        assertEquals("anak-1", api.lastDeletedChild)
        assertEquals(4, data.totalRows)
        assertEquals(1, data.deviceAccountsDeleted)
        assertTrue(data.fullyComplete)
    }

    @Test
    fun `hapus mengosongkan profil lokal yang menunjuk anak terhapus`() = runTest {
        val profileStore = FakeProfileStore(ParentProfile(childId = "anak-1", childName = "Aisyah"))

        repo(FakeApi(), profileStore = profileStore).delete("anak-1")

        // Tanpa pengosongan, Beranda terus meminta laporan untuk anak yang sudah
        // tidak ada dan menampilkan galat yang tidak bisa dijelaskan.
        assertEquals(null, profileStore.stored.childId)
        assertEquals(null, profileStore.stored.childName)
    }

    @Test
    fun `hapus yang gagal tidak mengosongkan profil lokal`() = runTest {
        val profileStore = FakeProfileStore(ParentProfile(childId = "anak-1", childName = "Aisyah"))
        val api = FakeApi(onDelete = { throw IOException("putus") })

        val hasil = repo(api, profileStore = profileStore).delete("anak-1")

        assertTrue(hasil is LoadResult.Failure)
        // Data anak masih ada di server; profil lokalnya juga harus tetap ada.
        assertEquals("anak-1", profileStore.stored.childId)
    }

    @Test
    fun `gagal jaringan saat hapus tidak menyebut sudah terhapus`() = runTest {
        val api = FakeApi(onDelete = { throw IOException("putus") })

        val hasil = repo(api).delete("anak-1")

        val pesan = (hasil as LoadResult.Failure).message
        assertTrue("harus menyebut belum terhapus: $pesan", pesan.contains("belum terhapus"))
        assertFalse("tidak boleh mengklaim berhasil: $pesan", pesan.contains("sudah terhapus"))
    }

    @Test
    fun `akun perangkat yang gagal dihapus membuat penghapusan tidak tuntas`() = runTest {
        val api = FakeApi(
            onDelete = {
                ChildDataDeleteResponse(
                    deleted = JsonObject(emptyMap()),
                    deviceAccountsDeleted = 0,
                    deviceAccountsFailed = 1,
                )
            },
        )

        val data = (repo(api).delete("anak-1") as LoadResult.Success).data

        // Token perangkat yang sudah bocor masih bisa diperbarui — layar harus
        // menyebutkannya, bukan mengklaim penghapusan tuntas (Larangan L8).
        assertFalse(data.fullyComplete)
        assertEquals(1, data.deviceAccountsFailed)
    }

    @Test
    fun `hapus tanpa sesi tidak memanggil server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api, token = null).delete("anak-1")

        assertEquals(0, api.deleteCalls)
        assertTrue(hasil is LoadResult.Failure)
    }

    @Test
    fun `nama berkas ekspor memuat nama anak dan tanggal`() {
        assertEquals(
            "penjaga-anak-aisyah-2026-12-29.json",
            ExportFileName.of("Aisyah", "2026-12-29"),
        )
    }

    @Test
    fun `nama anak dengan garis miring tidak keluar dari folder tujuan`() {
        val nama = ExportFileName.of("../../etc/passwd", "2026-12-29")

        // Nama anak berasal dari isian orang tua; `../` tidak boleh menjadi path.
        assertFalse(nama.contains(".."))
        assertFalse(nama.contains("/"))
        assertEquals("penjaga-anak-etc-passwd-2026-12-29.json", nama)
    }

    @Test
    fun `nama anak kosong menghasilkan nama berkas tanpa bagian nama`() {
        assertEquals("penjaga-anak-2026-12-29.json", ExportFileName.of("   ", "2026-12-29"))
        assertEquals("penjaga-anak-2026-12-29.json", ExportFileName.of(null, "2026-12-29"))
    }
}
