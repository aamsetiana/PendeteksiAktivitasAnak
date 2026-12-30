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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Integrasi panduan merek HP di [OnboardingViewModel] (PRD FR-03 AC2).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingVendorGuideTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeChecker : PermissionChecker {
        override fun usageAccess(): Boolean = true
        override fun notifications(): Boolean = true
        override fun batteryOptimizationIgnored(): Boolean = false
    }

    private class FakeOpener : PermissionSettingsOpener {
        override fun open(kind: PermissionKind): Boolean = true
    }

    private class FakeVendorDetector(
        private val vendor: DeviceVendor,
    ) : DeviceVendorDetector {
        override fun detect(): DeviceVendor = vendor
    }

    private class FakeVendorOpener(
        var result: VendorOpenResult = VendorOpenResult.OPENED_VENDOR_SCREEN,
    ) : VendorGuideOpener {
        val openedVendors = mutableListOf<DeviceVendor>()
        override fun open(guide: VendorBatteryGuide): VendorOpenResult {
            openedVendors += guide.vendor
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
    fun `keadaan awal otomatis mendeteksi merek perangkat dan memuat panduannya`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(
            checker = FakeChecker(),
            opener = FakeOpener(),
            vendorDetector = FakeVendorDetector(DeviceVendor.XIAOMI),
            vendorOpener = FakeVendorOpener(),
        )
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(DeviceVendor.XIAOMI, state.detectedVendor)
        assertEquals(DeviceVendor.XIAOMI, state.selectedVendor)
        assertEquals(DeviceVendor.XIAOMI, state.vendorGuide.vendor)
        assertNull(state.vendorOpenResult)
    }

    @Test
    fun `selectVendor mengganti panduan aktif dan menghapus hasil buka sebelumnya`() = runTest(dispatcher) {
        val opener = FakeVendorOpener(VendorOpenResult.OPENED_SYSTEM_FALLBACK)
        val vm = OnboardingViewModel(
            checker = FakeChecker(),
            opener = FakeOpener(),
            vendorDetector = FakeVendorDetector(DeviceVendor.OPPO),
            vendorOpener = opener,
        )
        advanceUntilIdle()

        vm.openVendorSettings()
        assertEquals(VendorOpenResult.OPENED_SYSTEM_FALLBACK, vm.state.value.vendorOpenResult)

        vm.selectVendor(DeviceVendor.SAMSUNG)

        val state = vm.state.value
        assertEquals(DeviceVendor.OPPO, state.detectedVendor)
        assertEquals(DeviceVendor.SAMSUNG, state.selectedVendor)
        assertEquals(DeviceVendor.SAMSUNG, state.vendorGuide.vendor)
        assertNull(state.vendorOpenResult)
    }

    @Test
    fun `openVendorSettings meneruskan panduan yang dipilih dan menyimpan hasilnya`() = runTest(dispatcher) {
        val opener = FakeVendorOpener(VendorOpenResult.OPENED_VENDOR_SCREEN)
        val vm = OnboardingViewModel(
            checker = FakeChecker(),
            opener = FakeOpener(),
            vendorDetector = FakeVendorDetector(DeviceVendor.VIVO),
            vendorOpener = opener,
        )
        advanceUntilIdle()

        vm.openVendorSettings()
        assertEquals(listOf(DeviceVendor.VIVO), opener.openedVendors)
        assertEquals(VendorOpenResult.OPENED_VENDOR_SCREEN, vm.state.value.vendorOpenResult)

        opener.result = VendorOpenResult.FAILED
        vm.selectVendor(DeviceVendor.HUAWEI)
        vm.openVendorSettings()

        assertEquals(listOf(DeviceVendor.VIVO, DeviceVendor.HUAWEI), opener.openedVendors)
        assertEquals(VendorOpenResult.FAILED, vm.state.value.vendorOpenResult)
    }
}
