package id.penjagaanak.child.onboarding

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Layar onboarding izin (FR-03).
 *
 * **Risiko bila salah:** izin yang wajib dianggap opsional membuat launcher
 * berjalan tanpa sumber pemakaian (angka "0 menit" palsu — Larangan L8), atau
 * sebaliknya izin opsional dijadikan syarat sehingga anak terkunci dari launcher
 * hanya karena merek HP-nya tidak punya layar pengaturan baterai.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeChecker(
        var usage: Boolean = false,
        var notifications: Boolean = false,
        var battery: Boolean = false,
    ) : PermissionChecker {
        override fun usageAccess(): Boolean = usage
        override fun notifications(): Boolean = notifications
        override fun batteryOptimizationIgnored(): Boolean = battery
    }

    private class FakeOpener : PermissionSettingsOpener {
        val opened = mutableListOf<PermissionKind>()
        var result: Boolean = true
        override fun open(kind: PermissionKind): Boolean {
            opened += kind
            return result
        }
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
    fun `hanya akses penggunaan yang wajib`() = runTest(dispatcher) {
        assertTrue(PermissionKind.USAGE_ACCESS.isRequired())
        // Notifikasi dan optimasi baterai membuat pencatatan lebih andal, tetapi
        // aplikasi tetap berfungsi tanpanya. Menjadikannya syarat akan mengunci
        // anak dari launcher di HP yang tidak punya layar pengaturan tersebut.
        assertFalse(PermissionKind.NOTIFICATIONS.isRequired())
        assertFalse(PermissionKind.BATTERY.isRequired())
    }

    @Test
    fun `semua izin dibaca saat layar dibuka`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            checker = FakeChecker(usage = false, notifications = true, battery = false),
            opener = FakeOpener(),
        )
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(PermissionKind.entries, state.permissions.map { it.kind })
        assertEquals(
            mapOf(
                PermissionKind.USAGE_ACCESS to false,
                PermissionKind.NOTIFICATIONS to true,
                PermissionKind.BATTERY to false,
            ),
            state.permissions.associate { it.kind to it.granted },
        )
    }

    @Test
    fun `izin opsional yang belum ada tidak menahan dari launcher`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            checker = FakeChecker(usage = true, notifications = false, battery = false),
            opener = FakeOpener(),
        )
        advanceUntilIdle()

        assertTrue(
            "izin opsional yang ditolak tidak boleh menahan anak dari launcher",
            vm.state.value.allRequiredGranted,
        )
    }

    @Test
    fun `tanpa akses penggunaan syarat belum terpenuhi`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            checker = FakeChecker(usage = false, notifications = true, battery = true),
            opener = FakeOpener(),
        )
        advanceUntilIdle()

        assertFalse(
            "tanpa Akses penggunaan durasi pemakaian tidak bisa diukur",
            vm.state.value.allRequiredGranted,
        )
    }

    @Test
    fun `izin yang baru diberikan di Pengaturan langsung terbaca setelah refresh`() = runTest(dispatcher) {
        val checker = FakeChecker(usage = false)
        val vm = OnboardingViewModel(checker = checker, opener = FakeOpener())
        advanceUntilIdle()
        assertFalse(vm.state.value.allRequiredGranted)

        // Orang tua memberi izin lewat layar Pengaturan sistem lalu kembali.
        checker.usage = true
        vm.refresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.allRequiredGranted)
    }

    @Test
    fun `tombol Atur membuka pengaturan untuk izin yang ditekan`() = runTest(dispatcher) {
        val opener = FakeOpener()
        val vm = OnboardingViewModel(checker = FakeChecker(), opener = opener)
        advanceUntilIdle()

        vm.openSettings(PermissionKind.USAGE_ACCESS)

        assertEquals(listOf(PermissionKind.USAGE_ACCESS), opener.opened)
    }

    @Test
    fun `setiap izin punya judul dan penjelasan yang bisa dibaca orang tua`() {
        PermissionKind.entries.forEach { kind ->
            val info = kind.info()
            assertTrue("${kind.name} tanpa judul", info.title.isNotBlank())
            assertTrue("${kind.name} tanpa penjelasan", info.explanation.isNotBlank())
        }
        // Penjelasan harus menyebut akibatnya, bukan nama teknis izinnya.
        assertTrue(PermissionKind.USAGE_ACCESS.info().explanation.contains("aplikasi", ignoreCase = true))
    }
}
