package id.penjagaanak.parent.jadwal

import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleMode
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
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
    ) : ScheduleRepository {
        val disimpan = mutableListOf<Int?>()

        override suspend fun settings(childId: String): LoadResult<ScheduleSettings> =
            LoadResult.Success(settings)

        override suspend fun setDailyLimit(childId: String, minutes: Int?): LoadResult<Unit> {
            disimpan += minutes
            if (simpan is LoadResult.Success) settings = settings.copy(dailyLimitMin = minutes)
            return simpan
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
        }
        val vm = ScheduleViewModel(repo, FakeHome())
        advanceUntilIdle()

        val section = vm.state.value.settings
        assertTrue(section is ScheduleSection.Failed)
        assertEquals("Tidak dapat terhubung ke server.", (section as ScheduleSection.Failed).message)
    }
}
