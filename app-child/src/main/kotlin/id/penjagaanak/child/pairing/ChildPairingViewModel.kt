package id.penjagaanak.child.pairing

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.remote.DeviceInfo
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan layar pairing HP anak. */
data class ChildPairingUiState(
    val paired: Boolean = false,
    val code: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
) {
    val canSubmit: Boolean get() = !submitting && code.length == 6
}

/**
 * ViewModel pairing HP anak (PRD FR-02 AC2).
 *
 * Setelah berhasil, layar induk berpindah ke launcher. Aturan diambil dari server
 * oleh `ChildPolicyRepository` — layar ini tidak menyentuh aturan sama sekali.
 */
@HiltViewModel
class ChildPairingViewModel @Inject constructor(
    private val repository: ChildPairingRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ChildPairingUiState(paired = repository.isPaired()),
    )
    val state: StateFlow<ChildPairingUiState> = _state.asStateFlow()

    /**
     * Kosongkan isian dan pesan galat saat layar pairing muncul.
     *
     * ViewModel hidup selama Activity, jadi kode dari percobaan sebelumnya masih
     * tersimpan. Menampilkannya lagi membuat orang tua mengira kode lama itu masih
     * berlaku padahal kode sekali pakai.
     */
    fun reset() {
        _state.value = ChildPairingUiState(paired = repository.isPaired())
    }

    fun onCodeChange(value: String) {
        _state.update { it.copy(code = value, error = null) }
    }

    fun submit(onPaired: () -> Unit = {}) {
        val current = _state.value
        if (!current.canSubmit) return

        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val result = repository.redeem(
                code = current.code,
                device = DeviceInfo(
                    model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    agentVersion = id.penjagaanak.child.BuildConfig.VERSION_NAME,
                    android = Build.VERSION.SDK_INT,
                ),
            )
            _state.update {
                when (result) {
                    is LoadResult.Success -> it.copy(submitting = false, paired = true)
                    is LoadResult.Failure -> it.copy(
                        submitting = false,
                        // Kode dibersihkan agar orang tua langsung bisa mengetik
                        // ulang tanpa harus menghapus enam angka.
                        code = "",
                        error = result.message,
                    )
                }
            }
            // Hanya hasil **percobaan ini** yang memindahkan layar.
            if (result is LoadResult.Success) onPaired()
        }
    }
}
