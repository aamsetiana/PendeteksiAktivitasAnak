package id.penjagaanak.child.protection

import javax.inject.Inject
import javax.inject.Singleton

/** Mode kode yang diverifikasi pada layar proteksi anti-hapus. */
enum class PinGateMode {
    PIN,
    OTP,
}

/** Hasil verifikasi PIN atau OTP sekali pakai. */
sealed interface PinVerificationResult {
    data object Verified : PinVerificationResult
    data class Invalid(val remainingAttempts: Int) : PinVerificationResult
    data class LockedOut(
        val remainingMs: Long,
        val lockoutLevel: Int,
        val escalated: Boolean,
    ) : PinVerificationResult

    data object NotConfigured : PinVerificationResult
    data object MalformedInput : PinVerificationResult
}

/** Ringkasan status kunci PIN untuk UI dan deteksi eskalasi tamper. */
data class PinGateStatus(
    val pinConfigured: Boolean,
    val otpAvailable: Boolean,
    val failedAttempts: Int,
    val remainingAttempts: Int,
    val lockedRemainingMs: Long,
    val lockoutLevel: Int,
    val escalated: Boolean,
)

/**
 * Pengelola verifikasi PIN/OTP beserta lockout persisten dan eskalasi.
 *
 * TODO(fase-5): `PinGateScreen`/`PinGateViewModel` belum dibuka dari layar mana
 * pun, dan `setPin()` belum dipanggil alur pendaftaran orang tua — jadi PIN
 * belum pernah terpasang di perangkat nyata. Pemanggil yang dituju: layar
 * pengaturan keamanan launcher (ROADMAP Fase 5: "Device Admin + layar PIN +
 * lockout").
 */
interface PinGateManager {
    fun status(): PinGateStatus
    fun setPin(pin: String): Boolean
    fun registerOtp(otp: String, expiresAtEpochMs: Long): Boolean
    fun verify(code: String, mode: PinGateMode): PinVerificationResult
}

@Singleton
class DefaultPinGateManager @Inject constructor(
    private val store: PinStore,
    private val hasher: PinHasher,
    private val clock: PinClock,
) : PinGateManager {

    private val lock = Any()

    override fun status(): PinGateStatus = synchronized(lock) {
        val nowWall = clock.nowMs()
        val nowElapsed = clock.elapsedRealtimeMs()
        val lockout = store.loadLockout()
        val remainingLockMs = computeRemainingLockMs(lockout, nowWall, nowElapsed)
        val otp = store.loadOtp()
        val otpValid = otp != null && otp.expiresAtEpochMs > nowWall

        PinGateStatus(
            pinConfigured = store.loadPinHash() != null,
            otpAvailable = otpValid,
            failedAttempts = lockout.failedAttempts,
            remainingAttempts = (MAX_ATTEMPTS - lockout.failedAttempts).coerceAtLeast(0),
            lockedRemainingMs = remainingLockMs,
            lockoutLevel = lockout.lockoutLevel,
            escalated = lockout.lockoutLevel >= ESCALATION_LEVEL,
        )
    }

    override fun setPin(pin: String): Boolean = synchronized(lock) {
        val hashed = hasher.hash(pin) ?: return false
        store.savePinHash(hashed)
        // `PinStore.savePinHash` tidak bisa memberi sinyal gagal (mis. AndroidKeyStore
        // terkunci sehingga enkripsi gagal diam-diam). Tanpa membaca balik, pemanggil
        // diberi tahu "PIN tersimpan" padahal layar proteksi masih memakai PIN lama
        // atau belum punya PIN sama sekali. Perbandingan penuh dipakai agar rekaman
        // lama yang tertinggal tidak dianggap sebagai keberhasilan.
        store.loadPinHash() == hashed
    }

    override fun registerOtp(otp: String, expiresAtEpochMs: Long): Boolean = synchronized(lock) {
        if (expiresAtEpochMs <= clock.nowMs()) return false
        val hashed = hasher.hash(otp) ?: return false
        val record = OtpRecord(hash = hashed, expiresAtEpochMs = expiresAtEpochMs)
        store.saveOtp(record)
        // Sama seperti [setPin]: OTP yang gagal tersimpan tidak boleh dilaporkan
        // berhasil, kalau tidak orang tua mengira kode darurat sudah aktif.
        store.loadOtp() == record
    }

    override fun verify(code: String, mode: PinGateMode): PinVerificationResult = synchronized(lock) {
        val nowWall = clock.nowMs()
        val nowElapsed = clock.elapsedRealtimeMs()
        val currentLockout = store.loadLockout()

        // Selalu periksa lockout LEBIH DULU sebelum menghitung PBKDF2 atau membuka kunci.
        val remainingLockMs = computeRemainingLockMs(currentLockout, nowWall, nowElapsed)
        if (remainingLockMs > 0L) {
            return@synchronized PinVerificationResult.LockedOut(
                remainingMs = remainingLockMs,
                lockoutLevel = currentLockout.lockoutLevel,
                escalated = currentLockout.lockoutLevel >= ESCALATION_LEVEL,
            )
        }

        if (!Pbkdf2PinHasher.isValidSixDigitCode(code)) {
            return@synchronized PinVerificationResult.MalformedInput
        }

        val matches = when (mode) {
            PinGateMode.PIN -> {
                val pinRecord = store.loadPinHash() ?: return@synchronized PinVerificationResult.NotConfigured
                hasher.verify(code, pinRecord)
            }

            PinGateMode.OTP -> {
                val otpRecord = store.loadOtp() ?: return@synchronized PinVerificationResult.NotConfigured
                if (otpRecord.expiresAtEpochMs <= nowWall) {
                    store.clearOtp()
                    false
                } else {
                    hasher.verify(code, otpRecord.hash)
                }
            }
        }

        if (matches) {
            if (mode == PinGateMode.OTP) {
                store.clearOtp()
            }
            store.saveLockout(LockoutState())
            return@synchronized PinVerificationResult.Verified
        }

        val nextAttempts = currentLockout.failedAttempts + 1
        if (nextAttempts >= MAX_ATTEMPTS) {
            val nextLevel = (currentLockout.lockoutLevel + 1).coerceAtMost(LOCKOUT_DURATIONS_MS.size)
            val durationMs = LOCKOUT_DURATIONS_MS[nextLevel - 1]
            val lockedState = LockoutState(
                failedAttempts = 0,
                lockoutLevel = nextLevel,
                lockedUntilEpochMs = nowWall + durationMs,
                lockedUntilElapsedMs = nowElapsed + durationMs,
            )
            store.saveLockout(lockedState)
            return@synchronized PinVerificationResult.LockedOut(
                remainingMs = durationMs,
                lockoutLevel = nextLevel,
                escalated = nextLevel >= ESCALATION_LEVEL,
            )
        }

        store.saveLockout(
            currentLockout.copy(
                failedAttempts = nextAttempts,
                lockedUntilEpochMs = 0L,
                lockedUntilElapsedMs = 0L,
            ),
        )
        PinVerificationResult.Invalid(remainingAttempts = MAX_ATTEMPTS - nextAttempts)
    }

    private fun computeRemainingLockMs(
        state: LockoutState,
        nowWall: Long,
        nowElapsed: Long,
    ): Long {
        if (state.lockedUntilEpochMs <= 0L && state.lockedUntilElapsedMs <= 0L) return 0L

        val wallRemaining = (state.lockedUntilEpochMs - nowWall).coerceAtLeast(0L)
        val sameBootPlausible = state.lockedUntilElapsedMs > 0L &&
            nowElapsed <= state.lockedUntilElapsedMs + MAX_LOCKOUT_MS &&
            state.lockedUntilElapsedMs - nowElapsed <= MAX_LOCKOUT_MS
        val monotonicRemaining = if (sameBootPlausible) {
            (state.lockedUntilElapsedMs - nowElapsed).coerceAtLeast(0L)
        } else {
            0L
        }

        return maxOf(wallRemaining, monotonicRemaining)
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        const val ESCALATION_LEVEL = 3
        val LOCKOUT_DURATIONS_MS: List<Long> = listOf(
            15 * 60_000L,
            30 * 60_000L,
            60 * 60_000L,
        )
        private const val MAX_LOCKOUT_MS = 60 * 60_000L
    }
}
