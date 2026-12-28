package id.penjagaanak.parent.jadwal

import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleDraft
import id.penjagaanak.core.data.schedule.ScheduleMode
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
import id.penjagaanak.core.data.schedule.toParentSchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tab Jadwal: batas total harian yang diubah orang tua.
 *
 * **Risiko bila salah:** layar menampilkan batas yang tidak pernah tersimpan
 * (perubahan optimistis tidak dikembalikan), atau orang tua melihat angka karangan
 * saat server belum pernah menerima batas (Larangan L8).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private class FakeHome(private val childId: String? = "child-1") : HomeRepository {
        override val profile: Flow<ParentProfile> = flowOf(
            ParentProfile(childId = childId, childName = "Aisyah"),
        )

        override suspend fun pendingRequests(): LoadResult<List<id.penjagaanak.core.data.home.PendingRequest>> =
            LoadResult.Success(emptyList())

        override suspend fun dailyActivity(
            childId: String,
            day: String,
        ): LoadResult<id.penjagaanak.core.data.home.DailyActivity?> = LoadResult.Success(null)

        override suspend fun deviceStatus(
            childId: String,
        ): LoadResult<id.penjagaanak.core.data.home.ChildDeviceStatus?> = LoadResult.Success(null)

        override suspend fun decide(
            requestId: String,
            approve: Boolean,
            grantMinutes: Int?,
        ): LoadResult<Unit> = LoadResult.Success(Unit)
    }

    private class FakeRepo(
        var settings: ScheduleSettings = ScheduleSettings(dailyLimitMin = null, schedules = emptyList()),
        var simpan: LoadResult<Unit> = LoadResult.Success(Unit),
        var simpanJadwal: LoadResult<Unit> = LoadResult.Success(Unit),
    ) : ScheduleRepository {
        val disimpan = mutableListOf<Int?>()
        val jadwalDibuat = mutableListOf<ScheduleDraft>()
        val jadwalDiubah = mutableListOf<Pair<String, ScheduleDraft>>()
        val jadwalDihapus = mutableListOf<String>()

        override suspend fun settings(childId: String): LoadResult<ScheduleSettings> =
            LoadResult.Success(settings)

        override suspend fun setDailyLimit(childId: String, minutes: Int?): LoadResult<Unit> {
            disimpan += minutes
            if (simpan is LoadResult.Success) settings = settings.copy(dailyLimitMin = minutes)
            return simpan
        }

        override suspend fun createSchedule(
            childId: String,
            draft: ScheduleDraft,
        ): LoadResult<ParentSchedule> {
            jadwalDibuat += draft
            val gagal = simpanJadwal
            if (gagal is LoadResult.Failure) return gagal
            val baru = draft.toParentSchedule("baru-1")
            settings = settings.copy(schedules = settings.schedules + baru)
            return LoadResult.Success(baru)
        }

        override suspend fun updateSchedule(
            scheduleId: String,
            draft: ScheduleDraft,
        ): LoadResult<ParentSchedule> {
            jadwalDiubah += scheduleId to draft
            val gagal = simpanJadwal
            if (gagal is LoadResult.Failure) return gagal
            val baru = draft.toParentSchedule(scheduleId)
            settings = settings.copy(
                schedules = settings.schedules.map { if (it.id == scheduleId) baru else it },
            )
            return LoadResult.Success(baru)
        }

        override suspend fun deleteSchedule(scheduleId: String): LoadResult<Unit> {
            jadwalDihapus += scheduleId
            val gagal = simpanJadwal
            if (gagal is LoadResult.Failure) return gagal
            settings = settings.copy(schedules = settings.schedules.filterNot { it.id == scheduleId })
            return LoadResult.Success(Unit)
        }
    }

    private fun buatViewModel(repo: FakeRepo) = ScheduleViewModel(repo, FakeHome())

    @Test
    fun `batas total tersimpan ditampilkan apa adanya`() = runTest {
        val vm = buatViewModel(FakeRepo(ScheduleSettings(dailyLimitMin = 120, schedules = emptyList())))
        advanceUntilIdle()

        val section = vm.state.value.settings as ScheduleSection.Ready
        assertEquals(120, section.data?.dailyLimitMin)
        assertEquals("Aisyah", vm.state.value.childName)
    }

    @Test
    fun `belum ada batas total berarti null, bukan angka bawaan`() = runTest {
        val vm = buatViewModel(FakeRepo())
        advanceUntilIdle()

        val section = vm.state.value.settings as ScheduleSection.Ready
        assertNull(section.data?.dailyLimitMin)
    }

    @Test
    fun `menyimpan batas memperbarui layar dan menutup dialog`() = runTest {
        val repo = FakeRepo()
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openLimitDialog()
        vm.setDailyLimit(120)
        advanceUntilIdle()

        assertEquals(listOf<Int?>(120), repo.disimpan)
        val section = vm.state.value.settings as ScheduleSection.Ready
        assertEquals(120, section.data?.dailyLimitMin)
        assertNull(vm.state.value.limitDialog)
        assertTrue(vm.state.value.notice!!.contains("120"))
    }

    @Test
    fun `server menolak - batas dikembalikan ke angka sebenarnya`() = runTest {
        // Perubahan optimistis tidak boleh bertahan: orang tua akan mengira batas
        // 60 menit sudah berlaku padahal server menolaknya.
        val repo = FakeRepo(
            settings = ScheduleSettings(dailyLimitMin = 120, schedules = emptyList()),
            simpan = LoadResult.Failure("Data belum dapat dimuat. Coba lagi nanti."),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openLimitDialog()
        vm.setDailyLimit(60)
        advanceUntilIdle()

        val section = vm.state.value.settings as ScheduleSection.Ready
        assertEquals(120, section.data?.dailyLimitMin)
        // Dialog tetap terbuka supaya orang tua bisa memperbaiki angkanya.
        assertEquals(120, vm.state.value.limitDialog?.currentLimitMin)
        assertEquals("Data belum dapat dimuat. Coba lagi nanti.", vm.state.value.notice)
    }

    @Test
    fun `menghapus batas mengirim null`() = runTest {
        val repo = FakeRepo(ScheduleSettings(dailyLimitMin = 60, schedules = emptyList()))
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openLimitDialog()
        vm.setDailyLimit(null)
        advanceUntilIdle()

        assertEquals(listOf<Int?>(null), repo.disimpan)
        assertNull((vm.state.value.settings as ScheduleSection.Ready).data?.dailyLimitMin)
    }

    @Test
    fun `jadwal dari server diteruskan ke layar`() = runTest {
        val repo = FakeRepo(
            ScheduleSettings(
                dailyLimitMin = null,
                schedules = listOf(
                    ParentSchedule(
                        id = "s1",
                        name = "Jam belajar",
                        days = setOf(1, 2, 3, 4, 5),
                        startTime = "14:00",
                        endTime = "16:00",
                        mode = ScheduleMode.KunciSemua,
                    ),
                ),
            ),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        val section = vm.state.value.settings as ScheduleSection.Ready
        assertEquals(listOf("Jam belajar"), section.data?.schedules?.map { it.name })
    }

    @Test
    fun `galat muat ditampilkan sebagai gagal, bukan daftar kosong`() = runTest {
        // "Belum ada jadwal" dan "gagal memuat" adalah dua hal berbeda.
        val repo = object : ScheduleRepository {
            override suspend fun settings(childId: String): LoadResult<ScheduleSettings> =
                LoadResult.Failure("Tidak dapat terhubung ke server.")

            override suspend fun setDailyLimit(childId: String, minutes: Int?): LoadResult<Unit> =
                LoadResult.Success(Unit)

            override suspend fun createSchedule(
                childId: String,
                draft: ScheduleDraft,
            ): LoadResult<ParentSchedule> = throw UnsupportedOperationException()

            override suspend fun updateSchedule(
                scheduleId: String,
                draft: ScheduleDraft,
            ): LoadResult<ParentSchedule> = throw UnsupportedOperationException()

            override suspend fun deleteSchedule(scheduleId: String): LoadResult<Unit> =
                throw UnsupportedOperationException()
        }
        val vm = ScheduleViewModel(repo, FakeHome())
        advanceUntilIdle()

        val section = vm.state.value.settings
        assertTrue(section is ScheduleSection.Failed)
        assertEquals("Tidak dapat terhubung ke server.", (section as ScheduleSection.Failed).message)
    }

    // ---------------------------------------------------------------------
    //  Jadwal: tambah, ubah, sakelar, hapus (FR-08)
    // ---------------------------------------------------------------------

    private fun jadwal(
        id: String = "s1",
        name: String = "Jam belajar",
        enabled: Boolean = true,
    ) = ParentSchedule(
        id = id,
        name = name,
        days = setOf(1, 2, 3, 4, 5),
        startTime = "18:00",
        endTime = "20:00",
        mode = ScheduleMode.KunciSemua,
        enabled = enabled,
    )

    @Test
    fun `dialog jadwal baru terisi bawaan yang masuk akal`() = runTest {
        val vm = buatViewModel(FakeRepo())
        advanceUntilIdle()

        vm.openNewScheduleDialog()

        val dialog = vm.state.value.scheduleDialog!!
        assertNull(dialog.editing)
        assertEquals(setOf(1, 2, 3, 4, 5), dialog.days)
        assertEquals("18:00", dialog.startTime)
        assertEquals("20:00", dialog.endTime)
        assertEquals(ScheduleMode.KunciSemua, dialog.mode)
        // Nama sengaja kosong: mengarang nama ("Jadwal") berarti menyimpan
        // jadwal yang tidak pernah dinamai orang tua (Larangan L8).
        assertEquals("", dialog.name)
    }

    @Test
    fun `jadwal baru tanpa nama tidak bisa disimpan`() = runTest {
        val repo = FakeRepo()
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openNewScheduleDialog()
        vm.saveSchedule()
        advanceUntilIdle()

        assertTrue("nama kosong tidak boleh terkirim", repo.jadwalDibuat.isEmpty())
        assertTrue(vm.state.value.scheduleDialog != null)
    }

    @Test
    fun `menyimpan jadwal baru menambahkannya ke daftar dan menutup dialog`() = runTest {
        val repo = FakeRepo()
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openNewScheduleDialog()
        vm.updateScheduleDialog { it.copy(name = "Jam tidur", startTime = "20:30", endTime = "06:00") }
        vm.saveSchedule()
        advanceUntilIdle()

        val dikirim = repo.jadwalDibuat.single()
        assertEquals("Jam tidur", dikirim.name)
        assertEquals("20:30", dikirim.startTime)
        assertEquals("06:00", dikirim.endTime)
        assertNull(vm.state.value.scheduleDialog)
        val section = vm.state.value.settings as ScheduleSection.Ready
        assertEquals(listOf("Jam tidur"), section.data?.schedules?.map { it.name })
        assertEquals("baru-1", section.data?.schedules?.single()?.id)
        assertTrue(vm.state.value.notice!!.contains("Jam tidur"))
    }

    @Test
    fun `menyunting jadwal mengirim id-nya dan mengganti baris yang sama`() = runTest {
        val repo = FakeRepo(
            ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal())),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openEditScheduleDialog(jadwal())
        vm.updateScheduleDialog { it.copy(name = "Jam belajar sore") }
        vm.saveSchedule()
        advanceUntilIdle()

        val (id, draf) = repo.jadwalDiubah.single()
        assertEquals("s1", id)
        assertEquals("Jam belajar sore", draf.name)
        val daftar = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules.orEmpty()
        assertEquals(1, daftar.size)
        assertEquals("Jam belajar sore", daftar.single().name)
    }

    @Test
    fun `draf tidak sah tidak dikirim ke server dan dialog tetap terbuka`() = runTest {
        // Menutup dialog padahal isiannya ditolak berarti orang tua kehilangan
        // yang sudah diketik dan mengira jadwalnya tersimpan.
        val repo = FakeRepo()
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openNewScheduleDialog()
        vm.updateScheduleDialog { it.copy(name = "  ") }
        vm.saveSchedule()
        advanceUntilIdle()

        assertTrue(repo.jadwalDibuat.isEmpty())
        assertTrue(vm.state.value.scheduleDialog != null)
        assertTrue(vm.state.value.notice!!.contains("Nama"))
    }

    @Test
    fun `server menolak - dialog tetap terbuka dan daftar tidak berubah`() = runTest {
        val repo = FakeRepo(
            settings = ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal())),
            simpanJadwal = LoadResult.Failure("Tidak dapat terhubung ke server."),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openNewScheduleDialog()
        vm.updateScheduleDialog { it.copy(name = "Jam tidur") }
        vm.saveSchedule()
        advanceUntilIdle()

        assertTrue(vm.state.value.scheduleDialog != null)
        assertEquals("Tidak dapat terhubung ke server.", vm.state.value.notice)
        val daftar = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules.orEmpty()
        assertEquals(listOf("s1"), daftar.map { it.id })
    }

    @Test
    fun `mematikan sakelar mengirim enabled false dan memperbarui layar`() = runTest {
        val repo = FakeRepo(
            ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal())),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.setScheduleEnabled(jadwal(), enabled = false)
        advanceUntilIdle()

        val (id, draf) = repo.jadwalDiubah.single()
        assertEquals("s1", id)
        assertTrue("sakelar nonaktif harus dikirim", !draf.enabled)
        val baris = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules?.single()
        assertEquals(false, baris?.enabled)
        assertNull(vm.state.value.togglingScheduleId)
    }

    @Test
    fun `sakelar dikembalikan bila server menolak`() = runTest {
        // Sakelar yang tetap mati padahal server menolak membuat orang tua
        // mengira jadwal sudah tidak berlaku — padahal masih ditegakkan (L8).
        val repo = FakeRepo(
            settings = ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal())),
            simpanJadwal = LoadResult.Failure("Tidak dapat terhubung ke server."),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.setScheduleEnabled(jadwal(), enabled = false)
        advanceUntilIdle()

        val baris = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules?.single()
        assertEquals(true, baris?.enabled)
        assertEquals("Tidak dapat terhubung ke server.", vm.state.value.notice)
    }

    @Test
    fun `menghapus jadwal membuangnya dari daftar dan menutup dialog`() = runTest {
        val repo = FakeRepo(
            ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal(), jadwal(id = "s2"))),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openEditScheduleDialog(jadwal())
        vm.deleteSchedule(jadwal())
        advanceUntilIdle()

        assertEquals(listOf("s1"), repo.jadwalDihapus)
        assertNull(vm.state.value.scheduleDialog)
        val daftar = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules.orEmpty()
        assertEquals(listOf("s2"), daftar.map { it.id })
    }

    @Test
    fun `menghapus jadwal yang ditolak server tidak membuangnya dari daftar`() = runTest {
        val repo = FakeRepo(
            settings = ScheduleSettings(dailyLimitMin = null, schedules = listOf(jadwal())),
            simpanJadwal = LoadResult.Failure("Tidak dapat terhubung ke server."),
        )
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.deleteSchedule(jadwal())
        advanceUntilIdle()

        val daftar = (vm.state.value.settings as ScheduleSection.Ready).data?.schedules.orEmpty()
        assertEquals(listOf("s1"), daftar.map { it.id })
        assertEquals("Tidak dapat terhubung ke server.", vm.state.value.notice)
    }

    @Test
    fun `mode allow_only tanpa aplikasi ditolak sebelum dikirim`() = runTest {
        val repo = FakeRepo()
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openNewScheduleDialog()
        vm.updateScheduleDialog {
            it.copy(mode = ScheduleMode.HanyaYangDiizinkan, allowedPackages = emptySet())
        }
        vm.saveSchedule()
        advanceUntilIdle()

        assertTrue("allow_only tanpa paket mengunci semua aplikasi", repo.jadwalDibuat.isEmpty())
        assertTrue(vm.state.value.scheduleDialog != null)
    }

    @Test
    fun `menyunting jadwal mempertahankan sakelar yang sedang mati`() = runTest {
        // Menyunting nama jadwal yang sengaja dimatikan tidak boleh menyalakannya
        // kembali diam-diam.
        val mati = jadwal(enabled = false)
        val repo = FakeRepo(ScheduleSettings(dailyLimitMin = null, schedules = listOf(mati)))
        val vm = buatViewModel(repo)
        advanceUntilIdle()

        vm.openEditScheduleDialog(mati)
        vm.updateScheduleDialog { it.copy(name = "Jam belajar (libur)") }
        vm.saveSchedule()
        advanceUntilIdle()

        assertEquals(false, repo.jadwalDibuat.firstOrNull()?.enabled ?: repo.jadwalDiubah.single().second.enabled)
    }
}
