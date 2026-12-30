package id.penjagaanak.child.protection

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pengujian state dan hitung mundur lockout di [PinGateViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PinGateViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private inner class FakePinClock(
        private val baseWallMs: Long = 1_767_000_000_000L,
        private val baseElapsedMs: Long = 100_000L,
    ) : PinClock {
        override fun nowMs(): Long = baseWallMs + dispatcher.scheduler.currentTime
        override fun elapsedRealtimeMs(): Long = baseElapsedMs + dispatcher.scheduler.currentTime
    }

    private class InMemoryPinStore : PinStore {
        var pin: PinHashRecord? = null
        var otp: OtpRecord? = null
        var lockout: LockoutState = LockoutState()

        override fun loadPinHash(): PinHashRecord? = pin
        override fun savePinHash(record: PinHashRecord) {
            pin = record
        }

        override fun clearPinHash() {
            pin = null
        }

        override fun loadOtp(): OtpRecord? = otp
        override fun saveOtp(record: OtpRecord) {
            otp = record
        }

        override fun clearOtp() {
            otp = null
        }

        override fun loadLockout(): LockoutState = lockout
        override fun saveLockout(state: LockoutState) {
            lockout = state
        }
    }

    private val fastHasher = Pbkdf2PinHasher(iterations = Pbkdf2PinHasher.MIN_ITERATIONS)

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private fun newManager(
        configurePin: String? = "135790",
        clock: FakePinClock = FakePinClock(),
    ): Pair<DefaultPinGateManager, FakePinClock> {
        val store = InMemoryPinStore()
        val manager = DefaultPinGateManager(store, fastHasher, clock)
        if (configurePin != null) {
            manager.setPin(configurePin)
        }
        return manager to clock
    }

    @Test
    fun `onCodeChanged hanya menyimpan digit maksimal enam karakter`() {
        val (manager) = newManager()
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        vm.onCodeChanged("12a34 5678")
        assertEquals("123456", vm.state.value.code)
    }

    @Test
    fun `PIN benar membuka kunci dan mengosongkan input`() = runTest(dispatcher) {
        val (manager) = newManager("246810")
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        vm.onCodeChanged("246810")
        vm.submit()
        advanceUntilIdle()

        assertTrue(vm.state.value.isUnlocked)
        assertEquals("", vm.state.value.code)
        assertNull(vm.state.value.errorMessage)
    }

    @Test
    fun `PIN salah mengosongkan input, mengurangi sisa percobaan, dan memberi pesan jelas`() = runTest(dispatcher) {
        val (manager) = newManager("246810")
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        vm.onCodeChanged("000000")
        vm.submit()
        advanceUntilIdle()

        assertFalse(vm.state.value.isUnlocked)
        assertEquals("", vm.state.value.code)
        assertEquals(4, vm.state.value.remainingAttempts)
        assertTrue(vm.state.value.errorMessage!!.contains("4"))
    }

    @Test
    fun `lockout 15 menit menghitung mundur sampai selesai tanpa loop tak berujung`() = runTest(dispatcher) {
        val clock = FakePinClock()
        val (manager) = newManager("246810", clock)
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        repeat(5) {
            vm.onCodeChanged("000000")
            vm.submit()
            runCurrent()
        }

        assertEquals(15 * 60_000L, vm.state.value.lockedRemainingMs)
        assertEquals(1, vm.state.value.lockoutLevel)

        // Majukan waktu virtual 1 menit lalu periksa sisa turun.
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(14 * 60_000L, vm.state.value.lockedRemainingMs)

        // Majukan sisa 14 menit agar countdown berhenti bersih.
        advanceTimeBy(14 * 60_000L)
        runCurrent()
        assertEquals(0L, vm.state.value.lockedRemainingMs)
    }

    @Test
    fun `selectMode mengosongkan input dan pesan galat tetapi mempertahankan status lockout`() = runTest(dispatcher) {
        val clock = FakePinClock()
        val (manager) = newManager("246810", clock)
        manager.registerOtp("654321", clock.nowMs() + 10 * 60_000L)
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        repeat(5) {
            vm.onCodeChanged("000000")
            vm.submit()
            runCurrent()
        }
        assertTrue(vm.state.value.lockedRemainingMs > 0L)

        vm.onCodeChanged("123")
        vm.selectMode(PinGateMode.OTP)

        assertEquals(PinGateMode.OTP, vm.state.value.mode)
        assertEquals("", vm.state.value.code)
        assertNull(vm.state.value.errorMessage)
        assertTrue("lockout tidak boleh hilang saat ganti mode", vm.state.value.lockedRemainingMs > 0L)
    }

    @Test
    fun `tanpa PIN terkonfigurasi layar tetap terkunci`() = runTest(dispatcher) {
        val (manager) = newManager(configurePin = null)
        val vm = PinGateViewModel(manager, verifyDispatcher = dispatcher)

        assertFalse(vm.state.value.pinConfigured)
        vm.onCodeChanged("123456")
        vm.submit()
        advanceUntilIdle()

        assertFalse(vm.state.value.isUnlocked)
    }

    @Test
    fun `formatLockoutRemaining tidak memuat em dash`() {
        assertEquals("15 menit", formatLockoutRemaining(15 * 60_000L))
        assertEquals("14 menit 30 detik", formatLockoutRemaining(14 * 60_000L + 30_000L))
        assertEquals("45 detik", formatLockoutRemaining(45_000L))
        assertFalse(formatLockoutRemaining(15 * 60_000L).contains('\u2014'))
    }
}
