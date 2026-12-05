package id.penjagaanak.parent.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.pairing.ChildProfile
import id.penjagaanak.core.data.pairing.PairingCode
import id.penjagaanak.core.data.pairing.ParentPairingRepository
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan layar "Hubungkan HP anak". */
data class PairingUiState(
    val loading: Boolean = true,
    /** Profil anak yang sudah ada. Kosong = perlu dibuat dulu. */
    val children: List<ChildProfile> = emptyList(),
    val selectedChildId: String? = null,
    /** Kode aktif; `null` = belum dibuat. */
    val code: PairingCode? = null,
    val creatingCode: Boolean = false,
    /** Sisa detik sebelum kode kedaluwarsa; `0` = sudah lewat. */
    val secondsLeft: Long = 0,
    val error: String? = null,
    /** Nama anak untuk formulir pembuatan profil. */
    val newChildName: String = "",
    val creatingChild: Boolean = false,
) {
    val needsChild: Boolean get() = !loading && children.isEmpty()

    /** Kode masih bisa dipakai? */
    val codeUsable: Boolean get() = code != null && secondsLeft > 0
}

/**
 * ViewModel layar pairing orang tua.
 *
 * Hitungan mundur dijalankan di sini, bukan di layar, supaya status "kedaluwarsa"
 * tetap benar meski layar sempat diputar ulang (rekomposisi). Waktu acuan diambil
 * dari `expires_at` server — bukan dari durasi tetap di klien.
 */
@HiltViewModel
class PairingViewModel @Inject constructor(
    private val repository: ParentPairingRepository,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PairingUiState())
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    /**
     * Pekerjaan hitung mundur yang sedang berjalan.
     *
     * Disimpan agar bisa dibatalkan saat kode baru dibuat. Tanpa pembatalan, dua
     * hitung mundur berjalan bersamaan: yang lama menimpa `secondsLeft` dengan
     * sisa waktu kode **lama**, sehingga kode baru langsung tampak kedaluwarsa.
     */
    private var countdownJob: Job? = null

    /**
     * Apakah daftar anak perlu dimuat ulang.
     *
     * Diset lagi setelah "Keluar" karena state sudah dikosongkan. Tanpa ini,
     * orang tua berikutnya melihat layar kosong tanpa pernah memuat datanya.
     */
    private var needsReload = true

    /**
     * Muat data saat layar tampil.
     *
     * Dipanggil layar (bukan dari `init`) supaya daftar anak diambil saat tab ini
     * benar-benar dibuka, dan diambil ulang setelah "Keluar" mengosongkan state.
     */
    fun ensureLoaded() {
        if (!needsReload) return
        needsReload = false
        loadChildren()
    }

    fun loadChildren() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.children()) {
                is LoadResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        children = result.data,
                        selectedChildId = it.selectedChildId
                            ?: result.data.firstOrNull()?.id,
                    )
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(loading = false, error = result.message)
                }
            }
        }
    }

    fun onNewChildNameChange(value: String) {
        _state.update { it.copy(newChildName = value, error = null) }
    }

    fun createChild() {
        val name = _state.value.newChildName.trim()
        if (name.isEmpty() || _state.value.creatingChild) return

        _state.update { it.copy(creatingChild = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.createChild(name, birthYear = null)) {
                is LoadResult.Success -> {
                    _state.update {
                        it.copy(
                            creatingChild = false,
                            newChildName = "",
                            children = it.children + result.data,
                            selectedChildId = result.data.id,
                        )
                    }
                    createCode()
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(creatingChild = false, error = result.message)
                }
            }
        }
    }

    fun selectChild(childId: String) {
        _state.update { it.copy(selectedChildId = childId, code = null, secondsLeft = 0) }
    }

    fun createCode() {
        val childId = _state.value.selectedChildId ?: return
        if (_state.value.creatingCode) return

        _state.update { it.copy(creatingCode = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.createCode(childId)) {
                is LoadResult.Success -> {
                    _state.update {
                        it.copy(
                            creatingCode = false,
                            code = result.data,
                            secondsLeft = remainingSeconds(result.data),
                        )
                    }
                    startCountdown(result.data)
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(creatingCode = false, error = result.message)
                }
            }
        }
    }

    /**
     * Hitung mundur sampai kode kedaluwarsa.
     *
     * Berhenti sendiri saat mencapai nol: terus menampilkan kode yang sudah mati
     * membuat orang tua mengetik kode yang pasti ditolak.
     */
    private fun startCountdown(code: PairingCode) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (true) {
                val sisa = remainingSeconds(code)
                _state.update { it.copy(secondsLeft = sisa) }
                if (sisa <= 0) break
                delay(1_000)
            }
        }
    }

    /**
     * Keluar dari akun orang tua. Sesi lokal dihapus; aturan di server tetap.
     *
     * `suspend` agar layar induk bisa berpindah **setelah** sesi benar-benar
     * terhapus. Sebelumnya fungsi ini meluncurkan coroutine tanpa ditunggu,
     * sehingga `MainActivity` sempat membaca sesi yang masih ada dan langsung
     * memantulkan pengguna kembali ke Beranda.
     *
     * State layar ikut dikosongkan: ViewModel ini hidup selama Activity, jadi
     * tanpa pengosongan, orang tua berikutnya melihat daftar anak dan kode pairing
     * milik akun sebelumnya.
     */
    suspend fun signOut() {
        authRepository.signOut()
        countdownJob?.cancel()
        needsReload = true
        _state.value = PairingUiState()
    }

    private fun remainingSeconds(code: PairingCode): Long {
        val expires = runCatching { Instant.parse(code.expiresAtIso) }.getOrNull()
            ?: return 0
        return Duration.between(Instant.now(), expires).seconds.coerceAtLeast(0)
    }
}
