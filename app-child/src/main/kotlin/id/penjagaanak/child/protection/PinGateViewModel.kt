package id.penjagaanak.child.protection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keadaan layar verifikasi PIN/OTP anti-hapus (`PRD.md` FR-11 AC2, `RANCANGAN.md` §3.4). */
data class PinGateUiState(
    val mode: PinGateMode = PinGateMode.PIN,
    val code: String = "",
    val pinConfigured: Boolean = false,
    val otpAvailable: Boolean = false,
    val remainingAttempts: Int = DefaultPinGateManager.MAX_ATTEMPTS,
    val lockedRemainingMs: Long = 0L,
    val lockoutLevel: Int = 0,
    val escalated: Boolean = false,
    val isVerifying: Boolean = false,
    val isUnlocked: Boolean = false,
    val errorMessage: String? = null,
) {
    val isLockedOut: Boolean get() = lockedRemainingMs > 0L
    val canSubmit: Boolean
        get() = !isVerifying &&
            !isLockedOut &&
            code.length == Pbkdf2PinHasher.PIN_LENGTH &&
            (if (mode == PinGateMode.PIN) pinConfigured else otpAvailable)
}

@HiltViewModel
class PinGateViewModel @Inject constructor(
    private val manager: PinGateManager,
) : ViewModel() {

    private var verifyDispatcher: CoroutineDispatcher = Dispatchers.Default

    constructor(
        manager: PinGateManager,
        verifyDispatcher: CoroutineDispatcher,
    ) : this(manager = manager) {
        this.verifyDispatcher = verifyDispatcher
    }

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<PinGateUiState> = _state.asStateFlow()

    private var countdownJob: Job? = null

    init {
        if (_state.value.lockedRemainingMs > 0L) {
            startLockoutCountdown()
        }
    }

    fun onCodeChanged(raw: String) {
        if (_state.value.isVerifying || _state.value.isLockedOut) return
        val sanitized = raw.filter { it in '0'..'9' }.take(Pbkdf2PinHasher.PIN_LENGTH)
        _state.update {
            it.copy(
                code = sanitized,
                errorMessage = if (sanitized.isNotEmpty()) null else it.errorMessage,
            )
        }
    }

    fun selectMode(mode: PinGateMode) {
        val status = manager.status()
        _state.update {
            it.copy(
                mode = mode,
                code = "",
                errorMessage = null,
                pinConfigured = status.pinConfigured,
                otpAvailable = status.otpAvailable,
                remainingAttempts = status.remainingAttempts,
                lockedRemainingMs = status.lockedRemainingMs,
                lockoutLevel = status.lockoutLevel,
                escalated = status.escalated,
            )
        }
    }

    fun refreshStatus() {
        val status = manager.status()
        _state.update {
            it.copy(
                pinConfigured = status.pinConfigured,
                otpAvailable = status.otpAvailable,
                remainingAttempts = status.remainingAttempts,
                lockedRemainingMs = status.lockedRemainingMs,
                lockoutLevel = status.lockoutLevel,
                escalated = status.escalated,
            )
        }
        if (status.lockedRemainingMs > 0L) {
            startLockoutCountdown()
        } else {
            stopCountdown()
        }
    }

    fun submit() {
        val snapshot = _state.value
        if (snapshot.isVerifying || snapshot.isUnlocked) return
        if (snapshot.isLockedOut) return

        val submittedCode = snapshot.code
        val submittedMode = snapshot.mode
        _state.update { it.copy(isVerifying = true, errorMessage = null) }

        viewModelScope.launch {
            val result = withContext(verifyDispatcher) {
                manager.verify(submittedCode, submittedMode)
            }
            val updatedStatus = manager.status()
            when (result) {
                PinVerificationResult.Verified -> {
                    stopCountdown()
                    _state.update {
                        it.copy(
                            code = "",
                            isVerifying = false,
                            isUnlocked = true,
                            errorMessage = null,
                            pinConfigured = updatedStatus.pinConfigured,
                            otpAvailable = updatedStatus.otpAvailable,
                            remainingAttempts = updatedStatus.remainingAttempts,
                            lockedRemainingMs = 0L,
                            lockoutLevel = 0,
                            escalated = false,
                        )
                    }
                }

                is PinVerificationResult.Invalid -> {
                    val label = if (submittedMode == PinGateMode.PIN) "PIN" else "Kode OTP"
                    _state.update {
                        it.copy(
                            code = "",
                            isVerifying = false,
                            pinConfigured = updatedStatus.pinConfigured,
                            otpAvailable = updatedStatus.otpAvailable,
                            remainingAttempts = result.remainingAttempts,
                            errorMessage = "$label belum cocok. Sisa percobaan: ${result.remainingAttempts} kali.",
                        )
                    }
                }

                is PinVerificationResult.LockedOut -> {
                    _state.update {
                        it.copy(
                            code = "",
                            isVerifying = false,
                            pinConfigured = updatedStatus.pinConfigured,
                            otpAvailable = updatedStatus.otpAvailable,
                            remainingAttempts = 0,
                            lockedRemainingMs = result.remainingMs,
                            lockoutLevel = result.lockoutLevel,
                            escalated = result.escalated,
                            errorMessage = null,
                        )
                    }
                    startLockoutCountdown()
                }

                PinVerificationResult.NotConfigured -> {
                    _state.update {
                        it.copy(
                            code = "",
                            isVerifying = false,
                            pinConfigured = updatedStatus.pinConfigured,
                            otpAvailable = updatedStatus.otpAvailable,
                            errorMessage = if (submittedMode == PinGateMode.PIN) {
                                "PIN orang tua belum diatur di perangkat ini."
                            } else {
                                "Kode OTP belum tersedia atau sudah kedaluwarsa."
                            },
                        )
                    }
                }

                PinVerificationResult.MalformedInput -> {
                    _state.update {
                        it.copy(
                            isVerifying = false,
                            errorMessage = "Masukkan tepat 6 angka.",
                        )
                    }
                }
            }
        }
    }

    private fun buildInitialState(): PinGateUiState {
        val status = manager.status()
        return PinGateUiState(
            pinConfigured = status.pinConfigured,
            otpAvailable = status.otpAvailable,
            remainingAttempts = status.remainingAttempts,
            lockedRemainingMs = status.lockedRemainingMs,
            lockoutLevel = status.lockoutLevel,
            escalated = status.escalated,
        )
    }

    private fun startLockoutCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val remaining = manager.status().lockedRemainingMs
                if (remaining <= 0L) {
                    val refreshed = manager.status()
                    _state.update {
                        it.copy(
                            lockedRemainingMs = 0L,
                            remainingAttempts = refreshed.remainingAttempts,
                            lockoutLevel = refreshed.lockoutLevel,
                            escalated = refreshed.escalated,
                        )
                    }
                    break
                }
                _state.update { it.copy(lockedRemainingMs = remaining) }
                delay(COUNTDOWN_TICK_MS.coerceAtMost(remaining))
            }
        }
    }

    private fun stopCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }

    override fun onCleared() {
        stopCountdown()
        super.onCleared()
    }

    private companion object {
        const val COUNTDOWN_TICK_MS = 1_000L
    }
}

/** Format sisa jeda lockout dalam bahasa Indonesia tanpa em dash. */
internal fun formatLockoutRemaining(ms: Long): String {
    if (ms <= 0L) return "0 detik"
    val totalSeconds = (ms + 999L) / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return when {
        minutes > 0L && seconds > 0L -> "$minutes menit $seconds detik"
        minutes > 0L -> "$minutes menit"
        else -> "$seconds detik"
    }
}
