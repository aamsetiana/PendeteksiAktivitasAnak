package id.penjagaanak.core.data.schedule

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
import id.penjagaanak.core.data.remote.ScheduleDto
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
        val jadwalDibuat = mutableListOf<Pair<String, ScheduleUpdate>>()
        val jadwalDiubah = mutableListOf<Pair<String, ScheduleUpdate>>()
        val jadwalDihapus = mutableListOf<String>()
        var gagalSimpanJadwal = false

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

        override suspend fun createSchedule(
            childId: String,
            body: ScheduleUpdate,
        ): ScheduleWriteResponse {
            jadwalDibuat += childId to body
            if (gagalSimpanJadwal) throw java.io.IOException("gagal")
            return ScheduleWriteResponse(id = "jadwal-baru", policyVersion = 3)
        }

        override suspend fun updateSchedule(
            id: String,
            body: ScheduleUpdate,
        ): ScheduleWriteResponse {
            jadwalDiubah += id to body
            if (gagalSimpanJadwal) throw java.io.IOException("gagal")
            return ScheduleWriteResponse(id = id, policyVersion = 4)
        }

        override suspend fun deleteSchedule(id: String): ScheduleWriteResponse {
            jadwalDihapus += id
            if (gagalSimpanJadwal) throw java.io.IOException("gagal")
            return ScheduleWriteResponse(id = id, policyVersion = 5)
        }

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

    // ---------------------------------------------------------------------
    //  Jadwal: tambah, ubah, hapus (API.md §2)
    // ---------------------------------------------------------------------

    private fun draf(
        name: String = "Jam belajar",
        days: Set<Int> = setOf(1, 2, 3, 4, 5),
        start: String = "18:00",
        end: String = "20:00",
        mode: ScheduleMode = ScheduleMode.KunciSemua,
        packages: List<String> = emptyList(),
        enabled: Boolean = true,
    ) = ScheduleDraft(
        name = name,
        days = days,
        startTime = start,
        endTime = end,
        mode = mode,
        allowedPackages = packages,
        enabled = enabled,
    )

    @Test
    fun `membuat jadwal mengirim keadaan lengkap dan mengembalikan id dari server`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).createSchedule("child-1", draf()) as LoadResult.Success

        val (childId, body) = api.jadwalDibuat.single()
        assertEquals("child-1", childId)
        assertEquals("Jam belajar", body.name)
        assertEquals(listOf(1, 2, 3, 4, 5), body.days)
        assertEquals("18:00", body.startTime)
        assertEquals("20:00", body.endTime)
        assertEquals("lock_all", body.mode)
        assertTrue(body.enabled)
        // `id` berasal dari server, bukan dikarang klien — sakelar dan tombol
        // hapus bergantung pada nilai ini.
        assertEquals("jadwal-baru", hasil.data.id)
    }

    @Test
    fun `hari dikirim terurut dan tanpa duplikat`() = runTest {
        val api = FakeApi()

        repo(api).createSchedule("child-1", draf(days = setOf(5, 1, 3, 1)))

        assertEquals(listOf(1, 3, 5), api.jadwalDibuat.single().second.days)
    }

    @Test
    fun `mode allow_only mengirim daftar paketnya`() = runTest {
        val api = FakeApi()

        repo(api).createSchedule(
            "child-1",
            draf(mode = ScheduleMode.HanyaYangDiizinkan, packages = listOf("com.duolingo")),
        )

        val body = api.jadwalDibuat.single().second
        assertEquals("allow_only", body.mode)
        assertEquals(listOf("com.duolingo"), body.allowedPackages)
    }

    @Test
    fun `mode lock_all tidak pernah mengirim daftar paket`() = runTest {
        // `lock_all` mengunci semua aplikasi; allowlist tidak akan dibaca
        // PolicyEngine, jadi mengirimnya = aturan yang tidak pernah berjalan (L8).
        val api = FakeApi()

        repo(api).createSchedule("child-1", draf(mode = ScheduleMode.KunciSemua))

        assertEquals(emptyList<String>(), api.jadwalDibuat.single().second.allowedPackages)
    }

    @Test
    fun `draf tidak sah ditolak sebelum dikirim ke server`() = runTest {
        val api = FakeApi()
        val r = repo(api)

        // Nama kosong, tanpa hari, jam bukan HH:MM, dan allow_only tanpa paket.
        listOf(
            draf(name = "  "),
            draf(days = emptySet()),
            draf(start = "25:00"),
            draf(end = "7 malam"),
            draf(mode = ScheduleMode.HanyaYangDiizinkan, packages = emptyList()),
        ).forEachIndexed { i, d ->
            val hasil = r.createSchedule("child-1", d)
            assertTrue("draf #$i seharusnya ditolak", hasil is LoadResult.Failure)
        }
        assertTrue("tidak boleh ada yang terkirim", api.jadwalDibuat.isEmpty())
    }

    @Test
    fun `jam di luar 00 sampai 23 ditolak`() = runTest {
        val api = FakeApi()
        val r = repo(api)

        listOf("24:00", "12:60", "9:00", "09:0", "09:00:00").forEach { jam ->
            val hasil = r.createSchedule("child-1", draf(start = jam))
            assertTrue("jam $jam seharusnya ditolak", hasil is LoadResult.Failure)
        }
        assertTrue(api.jadwalDibuat.isEmpty())
    }

    @Test
    fun `menyunting jadwal mengirim id dan keadaan lengkap`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).updateSchedule(
            "s1",
            draf(name = "Jam tidur", start = "20:30", end = "06:00", enabled = false),
        ) as LoadResult.Success

        val (id, body) = api.jadwalDiubah.single()
        assertEquals("s1", id)
        assertEquals("Jam tidur", body.name)
        assertEquals("20:30", body.startTime)
        assertEquals("06:00", body.endTime)
        assertTrue("sakelar nonaktif harus ikut terkirim", !body.enabled)
        assertEquals("s1", hasil.data.id)
        assertTrue(!hasil.data.enabled)
    }

    @Test
    fun `menghapus jadwal memanggil DELETE dengan id yang benar`() = runTest {
        val api = FakeApi()

        val hasil = repo(api).deleteSchedule("s1")

        assertTrue(hasil is LoadResult.Success)
        assertEquals(listOf("s1"), api.jadwalDihapus)
    }

    @Test
    fun `kegagalan jaringan saat menulis jadwal menjadi Failure, bukan Success`() = runTest {
        // Tanpa ini, layar akan menampilkan jadwal yang sebenarnya tidak tersimpan.
        val api = FakeApi().apply { gagalSimpanJadwal = true }
        val r = repo(api)

        assertTrue(r.createSchedule("child-1", draf()) is LoadResult.Failure)
        assertTrue(r.updateSchedule("s1", draf()) is LoadResult.Failure)
        assertTrue(r.deleteSchedule("s1") is LoadResult.Failure)
    }

    @Test
    fun `tanpa sesi orang tua jadwal tidak ditulis ke server`() = runTest {
        val api = FakeApi()
        val r = repo(api, token = null)

        assertTrue(r.createSchedule("child-1", draf()) is LoadResult.Failure)
        assertTrue(r.updateSchedule("s1", draf()) is LoadResult.Failure)
        assertTrue(r.deleteSchedule("s1") is LoadResult.Failure)
        assertTrue(api.jadwalDibuat.isEmpty())
        assertTrue(api.jadwalDiubah.isEmpty())
        assertTrue(api.jadwalDihapus.isEmpty())
    }

    @Test
    fun `jadwal nonaktif dari server dibaca sebagai nonaktif`() = runTest {
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    schedules = listOf(
                        ScheduleDto(
                            id = "s1",
                            name = "Jam tidur",
                            days = listOf(6, 7),
                            startTime = "20:30",
                            endTime = "06:00",
                            mode = "lock_all",
                            enabled = false,
                        ),
                    ),
                )
            },
        )

        val jadwal = (repo(api).settings("child-1") as LoadResult.Success).data.schedules.single()

        assertTrue("sakelar nonaktif harus terbaca apa adanya", !jadwal.enabled)
    }

    @Test
    fun `server lama tanpa field enabled dibaca sebagai jadwal aktif`() = runTest {
        // Menafsirkan `null` sebagai nonaktif akan membebaskan anak dari jadwal
        // yang masih diinginkan orang tua.
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    schedules = listOf(
                        ScheduleDto(
                            id = "s1",
                            name = "Jam belajar",
                            days = listOf(1),
                            startTime = "18:00",
                            endTime = "20:00",
                            mode = "lock_all",
                        ),
                    ),
                )
            },
        )

        val jadwal = (repo(api).settings("child-1") as LoadResult.Success).data.schedules.single()

        assertTrue(jadwal.enabled)
    }

    @Test
    fun `aplikasi yang diizinkan tersedia untuk allowlist jadwal`() = runTest {
        val api = FakeApi(
            onPolicy = {
                PolicyResponse(
                    policyVersion = 3,
                    appRules = listOf(
                        AppRuleDto(packageName = "com.duolingo", appLabel = "Duolingo", status = "allowed"),
                        AppRuleDto(packageName = "com.game.x", appLabel = "Game", status = "blocked"),
                        AppRuleDto(packageName = "com.sosmed", status = "limited", dailyLimitMin = 30),
                    ),
                )
            },
        )

        val apps = (repo(api).settings("child-1") as LoadResult.Success).data.allowedApps

        // Hanya aplikasi `allowed`: paket terblokir yang masuk allowlist jadwal
        // akan terbuka selama jadwal berlaku (jadwal diperiksa lebih dulu).
        assertEquals(listOf("com.duolingo"), apps.map { it.packageName })
        assertEquals("Duolingo", apps.single().label)
    }
}
