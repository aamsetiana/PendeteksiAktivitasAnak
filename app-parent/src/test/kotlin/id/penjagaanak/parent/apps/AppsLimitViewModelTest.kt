package id.penjagaanak.parent.apps

import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import id.penjagaanak.core.data.apps.AppRulesRepository
import id.penjagaanak.core.data.home.ChildDeviceStatus
import id.penjagaanak.core.data.home.DailyActivity
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.data.local.ParentProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pengaturan batas harian per aplikasi dari tab Aplikasi.
 *
 * **Risiko bila salah:** dialog tertutup seolah batas tersimpan padahal server
 * menolak — anak lalu bebas memakai aplikasi tanpa batas. Sebaliknya, dialog yang
 * menutup saat gagal membuat orang tua kehilangan angka yang baru diisi.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppsLimitViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private val youtube = AppRule(
        packageName = "com.google.android.youtube",
        label = "YouTube",
        status = AppRuleStatus.Diizinkan,
    )

    private class FakeRulesRepository(
        private val initial: List<AppRule>,
        private val onSetLimit: (String, Int?) -> LoadResult<AppRule>,
    ) : AppRulesRepository {
        var setLimitCalls = mutableListOf<Pair<String, Int?>>()

        override suspend fun rules(childId: String): LoadResult<List<AppRule>> =
            LoadResult.Success(initial)

        override suspend fun setStatus(
            childId: String,
            packageName: String,
            status: AppRuleStatus,
        ): LoadResult<AppRule> = LoadResult.Failure("tidak dipakai di test ini")

        override suspend fun setLimit(
            childId: String,
            packageName: String,
            limitMinutes: Int?,
        ): LoadResult<AppRule> {
            setLimitCalls += packageName to limitMinutes
            return onSetLimit(packageName, limitMinutes)
        }
    }

    private class FakeHomeRepository : HomeRepository {
        override val profile: Flow<ParentProfile> =
            MutableStateFlow(ParentProfile(childId = "child-1", childName = "Aisyah"))

        override suspend fun pendingRequests(): LoadResult<List<PendingRequest>> =
            LoadResult.Success(emptyList())

        override suspend fun dailyActivity(
            childId: String,
            day: String,
        ): LoadResult<DailyActivity?> = LoadResult.Success(null)

        override suspend fun deviceStatus(childId: String): LoadResult<ChildDeviceStatus?> =
            LoadResult.Success(null)

        override suspend fun decide(
            requestId: String,
            approve: Boolean,
            grantMinutes: Int?,
        ): LoadResult<Unit> = LoadResult.Success(Unit)
    }

    private fun viewModel(repo: FakeRulesRepository): AppsViewModel {
        val vm = AppsViewModel(repo, FakeHomeRepository())
        return vm
    }

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    @Test
    fun `batas tersimpan menutup dialog dan memperbarui baris`() = runTest {
        val repo = FakeRulesRepository(listOf(youtube)) { _, menit ->
            LoadResult.Success(youtube.copy(status = AppRuleStatus.Dibatasi, dailyLimitMin = menit))
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.openLimitDialog(youtube)
        assertNotNull(vm.state.value.limitDialog)
        assertEquals("YouTube", vm.state.value.limitDialog?.appName)

        vm.setLimit(youtube, 60)
        advanceUntilIdle()

        assertNull("dialog ditutup setelah berhasil", vm.state.value.limitDialog)
        assertNull(vm.state.value.savingPackage)
        val baris = (vm.state.value.rules as AppsSection.Ready).data.orEmpty().single()
        assertEquals(AppRuleStatus.Dibatasi, baris.status)
        assertEquals(60, baris.dailyLimitMin)
        assertEquals("Diizinkan · 1 jam/hari", ruleNote(baris))
    }

    @Test
    fun `penolakan server mengembalikan baris dan membiarkan dialog terbuka`() = runTest {
        val repo = FakeRulesRepository(listOf(youtube)) { _, _ ->
            LoadResult.Failure("Batas harian harus antara 1 dan 1440 menit.")
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.openLimitDialog(youtube)
        vm.setLimit(youtube, 60)
        advanceUntilIdle()

        // Baris tidak boleh menampilkan batas yang tidak tersimpan.
        val baris = (vm.state.value.rules as AppsSection.Ready).data.orEmpty().single()
        assertEquals(AppRuleStatus.Diizinkan, baris.status)
        assertNull(baris.dailyLimitMin)
        // Dialog tetap terbuka supaya angka bisa diperbaiki.
        assertNotNull(vm.state.value.limitDialog)
        assertEquals("Batas harian harus antara 1 dan 1440 menit.", vm.state.value.notice)
        assertNull(vm.state.value.savingPackage)
    }

    @Test
    fun `menghapus batas mengirim null dan mengembalikan status diizinkan`() = runTest {
        val dibatasi = youtube.copy(status = AppRuleStatus.Dibatasi, dailyLimitMin = 60)
        val repo = FakeRulesRepository(listOf(dibatasi)) { _, menit ->
            LoadResult.Success(youtube.copy(dailyLimitMin = menit))
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.openLimitDialog(dibatasi)
        vm.setLimit(dibatasi, null)
        advanceUntilIdle()

        assertEquals(listOf("com.google.android.youtube" to null), repo.setLimitCalls)
        val baris = (vm.state.value.rules as AppsSection.Ready).data.orEmpty().single()
        assertEquals(AppRuleStatus.Diizinkan, baris.status)
        assertNull(baris.dailyLimitMin)
        assertNull(vm.state.value.limitDialog)
    }

    @Test
    fun `dialog memuat batas tersimpan sebagai isian awal`() = runTest {
        val dibatasi = youtube.copy(status = AppRuleStatus.Dibatasi, dailyLimitMin = 45)
        val repo = FakeRulesRepository(listOf(dibatasi)) { _, menit ->
            LoadResult.Success(dibatasi.copy(dailyLimitMin = menit))
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.openLimitDialog(dibatasi)

        assertEquals(45, vm.state.value.limitDialog?.currentLimitMin)
    }

    @Test
    fun `dialog tidak ditutup saat permintaan masih berjalan`() = runTest {
        val repo = FakeRulesRepository(listOf(youtube)) { _, menit ->
            LoadResult.Success(youtube.copy(status = AppRuleStatus.Dibatasi, dailyLimitMin = menit))
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.openLimitDialog(youtube)
        vm.setLimit(youtube, 30)
        // Sebelum coroutine selesai, penyimpanan sedang berjalan.
        assertEquals("com.google.android.youtube", vm.state.value.savingPackage)
        vm.dismissLimitDialog()
        assertNotNull("dialog tidak boleh hilang di tengah penyimpanan", vm.state.value.limitDialog)
        advanceUntilIdle()
        assertNull(vm.state.value.limitDialog)
    }

    @Test
    fun `perubahan kedua diabaikan selama penyimpanan berjalan`() = runTest {
        val repo = FakeRulesRepository(listOf(youtube)) { _, menit ->
            LoadResult.Success(youtube.copy(status = AppRuleStatus.Dibatasi, dailyLimitMin = menit))
        }
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        vm.setLimit(youtube, 15)
        vm.setLimit(youtube, 60)
        advanceUntilIdle()

        // Permintaan kedua tidak dikirim: tanpa penjagaan, jawaban yang datang
        // belakangan bisa menimpa batas yang baru saja disimpan.
        assertEquals(1, repo.setLimitCalls.size)
        assertEquals(15, repo.setLimitCalls.single().second)
        assertTrue(vm.state.value.notice?.contains("15 menit") == true)
    }
}
