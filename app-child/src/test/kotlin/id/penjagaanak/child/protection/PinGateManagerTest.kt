package id.penjagaanak.child.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifikasi PIN/OTP anti-hapus beserta lockout persisten tahan manipulasi jam
 * dan eskalasi bertingkat (`PRD.md` FR-11 AC2, `RANCANGAN.md` §3.4).
 */
class PinGateManagerTest {

    private class FakePinClock(
        var wallMs: Long = 1_767_000_000_000L,
        var elapsedMs: Long = 500_000L,
    ) : PinClock {
        override fun nowMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs

        fun advanceBoth(ms: Long) {
            wallMs += ms
            elapsedMs += ms
        }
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

    private fun newManager(
        store: InMemoryPinStore = InMemoryPinStore(),
        clock: FakePinClock = FakePinClock(),
    ) = DefaultPinGateManager(
        store = store,
        hasher = fastHasher,
        clock = clock,
    )

    @Test
    fun `tanpa PIN maupun OTP manager gagal tertutup NotConfigured`() {
        val manager = newManager()
        assertFalse(manager.status().pinConfigured)
        assertEquals(PinVerificationResult.NotConfigured, manager.verify("123456", PinGateMode.PIN))
        assertEquals(PinVerificationResult.NotConfigured, manager.verify("123456", PinGateMode.OTP))
    }

    @Test
    fun `lima kali salah mengunci 15 menit dan menolak bahkan PIN yang benar`() {
        val store = InMemoryPinStore()
        val clock = FakePinClock()
        val manager = newManager(store, clock)
        assertTrue(manager.setPin("246810"))

        assertEquals(PinVerificationResult.Invalid(4), manager.verify("000000", PinGateMode.PIN))
        assertEquals(PinVerificationResult.Invalid(3), manager.verify("111111", PinGateMode.PIN))
        assertEquals(PinVerificationResult.Invalid(2), manager.verify("222222", PinGateMode.PIN))
        assertEquals(PinVerificationResult.Invalid(1), manager.verify("333333", PinGateMode.PIN))

        val locked = manager.verify("444444", PinGateMode.PIN)
        assertEquals(
            PinVerificationResult.LockedOut(
                remainingMs = 15 * 60_000L,
                lockoutLevel = 1,
                escalated = false,
            ),
            locked,
        )

        // Bahkan PIN benar wajib ditolak selama masa lockout aktif.
        val duringLockout = manager.verify("246810", PinGateMode.PIN)
        assertTrue(duringLockout is PinVerificationResult.LockedOut)

        // Lockout bertahan meski instance manager dibuat ulang (mis. proses dimatikan).
        val recreated = newManager(store, clock)
        assertTrue(recreated.verify("246810", PinGateMode.PIN) is PinVerificationResult.LockedOut)

        // Memajukan jam dinding 1 jam tanpa elapsedRealtime tidak boleh melewati lockout.
        clock.wallMs += 60 * 60_000L
        assertTrue(recreated.verify("246810", PinGateMode.PIN) is PinVerificationResult.LockedOut)

        // Setelah 15 menit monotonik lewat, PIN benar membuka dan mereset hitungan.
        clock.elapsedMs += 15 * 60_000L
        assertEquals(PinVerificationResult.Verified, recreated.verify("246810", PinGateMode.PIN))
        assertEquals(0, recreated.status().failedAttempts)
        assertEquals(0, recreated.status().lockoutLevel)
    }

    @Test
    fun `eskalasi lockout naik dari 15 menit ke 30 menit lalu 60 menit dengan flag escalated`() {
        val store = InMemoryPinStore()
        val clock = FakePinClock()
        val manager = newManager(store, clock)
        assertTrue(manager.setPin("998877"))

        // Siklus 1 -> 15 menit
        repeat(5) { manager.verify("000000", PinGateMode.PIN) }
        assertEquals(1, manager.status().lockoutLevel)
        assertFalse(manager.status().escalated)
        clock.advanceBoth(15 * 60_000L)

        // Siklus 2 -> 30 menit
        repeat(4) { manager.verify("000000", PinGateMode.PIN) }
        val cycle2 = manager.verify("000000", PinGateMode.PIN)
        assertEquals(
            PinVerificationResult.LockedOut(
                remainingMs = 30 * 60_000L,
                lockoutLevel = 2,
                escalated = false,
            ),
            cycle2,
        )
        clock.advanceBoth(30 * 60_000L)

        // Siklus 3 -> 60 menit + eskalasi
        repeat(4) { manager.verify("000000", PinGateMode.PIN) }
        val cycle3 = manager.verify("000000", PinGateMode.PIN)
        assertEquals(
            PinVerificationResult.LockedOut(
                remainingMs = 60 * 60_000L,
                lockoutLevel = 3,
                escalated = true,
            ),
            cycle3,
        )
    }

    @Test
    fun `OTP sekali pakai langsung hangus setelah dipakai dan OTP kedaluwarsa dihitung gagal`() {
        val store = InMemoryPinStore()
        val clock = FakePinClock()
        val manager = newManager(store, clock)
        assertTrue(manager.registerOtp("654321", expiresAtEpochMs = clock.wallMs + 10 * 60_000L))
        assertTrue(manager.status().otpAvailable)

        assertEquals(PinVerificationResult.Verified, manager.verify("654321", PinGateMode.OTP))
        assertFalse("OTP tidak boleh bisa dipakai ulang", manager.status().otpAvailable)
        assertEquals(PinVerificationResult.NotConfigured, manager.verify("654321", PinGateMode.OTP))

        // OTP baru lalu dibiarkan kedaluwarsa -> gagal dan menambah hitungan salah.
        assertTrue(manager.registerOtp("112233", expiresAtEpochMs = clock.wallMs + 60_000L))
        clock.advanceBoth(61_000L)
        assertEquals(PinVerificationResult.Invalid(4), manager.verify("112233", PinGateMode.OTP))
    }

    @Test
    fun `berpindah antara PIN dan OTP memakai penghitung percobaan yang sama`() {
        val store = InMemoryPinStore()
        val clock = FakePinClock()
        val manager = newManager(store, clock)
        assertTrue(manager.setPin("121212"))
        assertTrue(manager.registerOtp("343434", expiresAtEpochMs = clock.wallMs + 10 * 60_000L))

        assertEquals(PinVerificationResult.Invalid(4), manager.verify("000000", PinGateMode.PIN))
        assertEquals(PinVerificationResult.Invalid(3), manager.verify("000000", PinGateMode.OTP))
        assertEquals(PinVerificationResult.Invalid(2), manager.verify("000000", PinGateMode.PIN))
        assertEquals(PinVerificationResult.Invalid(1), manager.verify("000000", PinGateMode.OTP))
        assertTrue(manager.verify("000000", PinGateMode.PIN) is PinVerificationResult.LockedOut)
    }

    @Test
    fun `masukan format rusak mengembalikan MalformedInput tanpa menaikkan hitungan gagal`() {
        val manager = newManager()
        assertTrue(manager.setPin("121212"))

        assertEquals(PinVerificationResult.MalformedInput, manager.verify("12ab", PinGateMode.PIN))
        assertEquals(0, manager.status().failedAttempts)
    }

    @Test
    fun `setPin dan registerOtp gagal tertutup saat penyimpanan gagal menulis`() {
        // `EncryptedPinStore` menelan kegagalan enkripsi (AndroidKeyStore terkunci)
        // tanpa sinyal. Tanpa verifikasi baca-balik, manager melaporkan "berhasil"
        // padahal PIN/OTP tidak pernah tersimpan — layar proteksi jadi tanpa kunci.
        val store = object : PinStore {
            override fun loadPinHash(): PinHashRecord? = null
            override fun savePinHash(record: PinHashRecord) = Unit
            override fun clearPinHash() = Unit
            override fun loadOtp(): OtpRecord? = null
            override fun saveOtp(record: OtpRecord) = Unit
            override fun clearOtp() = Unit
            override fun loadLockout(): LockoutState = LockoutState()
            override fun saveLockout(state: LockoutState) = Unit
        }
        val clock = FakePinClock()
        val manager = DefaultPinGateManager(store = store, hasher = fastHasher, clock = clock)

        assertFalse("PIN yang gagal tersimpan tidak boleh dilaporkan berhasil", manager.setPin("246810"))
        assertFalse(manager.status().pinConfigured)
        assertFalse(
            "OTP yang gagal tersimpan tidak boleh dilaporkan berhasil",
            manager.registerOtp("654321", clock.wallMs + 10 * 60_000L),
        )
        assertFalse(manager.status().otpAvailable)
    }

    @Test
    fun `setPin tidak menganggap rekaman lama sebagai penyimpanan berhasil`() {
        // Penyimpanan yang gagal menimpa tetapi masih memuat PIN lama tidak boleh
        // dilaporkan sukses: orang tua mengira PIN baru aktif padahal yang berlaku lama.
        val store = InMemoryPinStore()
        val manager = newManager(store)
        assertTrue(manager.setPin("111111"))
        val lama = store.pin

        val storeMembeku = object : PinStore by store {
            override fun savePinHash(record: PinHashRecord) = Unit
        }
        val managerMembeku = DefaultPinGateManager(
            store = storeMembeku,
            hasher = fastHasher,
            clock = FakePinClock(),
        )
        assertFalse(managerMembeku.setPin("222222"))
        assertEquals(lama, store.pin)
    }
}
