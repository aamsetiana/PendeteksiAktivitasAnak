package id.penjagaanak.parent.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.auth.AuthResult
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Mode layar masuk. */
enum class AuthMode { MASUK, DAFTAR }

/** Keadaan layar masuk/daftar. */
data class SignInUiState(
    val mode: AuthMode = AuthMode.MASUK,
    val email: String = "",
    val password: String = "",
    val consent: Boolean = false,
    val submitting: Boolean = false,
    /** Pesan galat yang bisa ditindaklanjuti; `null` bila tidak ada. */
    val error: String? = null,
    /** Pesan sukses yang bukan galat (mis. "periksa email Anda"). */
    val notice: String? = null,
    /** `true` setelah masuk berhasil — layar induk beralih ke isi aplikasi. */
    val signedIn: Boolean = false,
) {
    /**
     * Tombol aktif hanya bila isian masuk akal.
     *
     * Persetujuan privasi wajib (PRD FR-01 AC3): tanpa itu, tombol tetap mati.
     * Validasi panjang sandi tidak dilakukan di sini agar pesannya bisa lebih
     * spesifik dari repository.
     */
    val canSubmit: Boolean
        get() = !submitting && email.isNotBlank() && password.isNotBlank() && consent
}

/**
 * ViewModel layar masuk.
 *
 * **Tidak menyimpan token sendiri:** sesi ditulis oleh `AuthRepository` ke
 * `SessionStore` (terenkripsi). ViewModel hanya melaporkan hasilnya.
 */
@HiltViewModel
class SignInViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SignInUiState(signedIn = authRepository.isSignedIn()),
    )
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) {
        _state.update { it.copy(email = value, error = null, notice = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, error = null, notice = null) }
    }

    fun onConsentChange(value: Boolean) {
        _state.update { it.copy(consent = value, error = null) }
    }

    fun switchMode(mode: AuthMode) {
        _state.update { it.copy(mode = mode, error = null, notice = null) }
    }

    /**
     * Kembalikan layar ke keadaan awal saat ditampilkan.
     *
     * Dipanggil setiap layar masuk muncul. Setelah "Keluar", state lama masih
     * menyimpan email dan **centang persetujuan** dari sesi sebelumnya; bila
     * dibiarkan, orang yang memakai perangkat ini berikutnya dianggap sudah
     * menyetujui kebijakan privasi padahal ia belum pernah membacanya.
     * `signedIn` juga dibaca ulang dari penyimpanan agar tidak tertinggal `true`.
     */
    fun reset() {
        _state.value = SignInUiState(signedIn = authRepository.isSignedIn())
    }

    fun submit(onSuccess: () -> Unit = {}) {
        val current = _state.value
        if (!current.canSubmit) return

        _state.update { it.copy(submitting = true, error = null, notice = null, signedIn = false) }
        viewModelScope.launch {
            val result = when (current.mode) {
                AuthMode.MASUK -> authRepository.signIn(current.email, current.password)
                AuthMode.DAFTAR -> authRepository.signUp(current.email, current.password)
            }
            _state.update { state ->
                when (result) {
                    is AuthResult.Success -> state.copy(
                        submitting = false,
                        signedIn = true,
                        // Sandi tidak disimpan di state setelah dipakai.
                        password = "",
                    )
                    AuthResult.NeedsEmailConfirmation -> state.copy(
                        submitting = false,
                        mode = AuthMode.MASUK,
                        password = "",
                        notice = "Akun dibuat. Periksa email Anda untuk konfirmasi, " +
                            "lalu masuk.",
                    )
                    is AuthResult.Failure -> state.copy(
                        submitting = false,
                        error = result.message,
                    )
                }
            }
            // Berpindah layar hanya bila operasi **ini** berhasil. Callback dipanggil
            // di sini, bukan lewat `LaunchedEffect(state.signedIn)`, karena state
            // `signedIn` bisa tertinggal `true` dari sesi sebelumnya setelah keluar.
            if (result is AuthResult.Success) onSuccess()
        }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}
