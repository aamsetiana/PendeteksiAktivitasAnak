package id.penjagaanak.parent.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import id.penjagaanak.core.data.apps.AppRulesRepository
import id.penjagaanak.core.data.apps.displayName
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.data.home.appRequests
import id.penjagaanak.core.data.local.ParentProfile
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Keadaan daftar di tab Aplikasi.
 *
 * `Ready(null)` berarti **server menjawab, tetapi belum ada aturan apa pun** —
 * bukan galat. Bedanya penting: yang pertama menampilkan "Semua aplikasi terkunci",
 * yang kedua menampilkan tombol coba lagi.
 */
sealed interface AppsSection<out T> {
    data object Loading : AppsSection<Nothing>

    data class Ready<T>(val data: T?) : AppsSection<T>

    data class Failed(val message: String) : AppsSection<Nothing>
}

data class AppsUiState(
    val childId: String? = null,
    val childName: String? = null,
    val rules: AppsSection<List<AppRule>> = AppsSection.Loading,
    /** Permintaan izin untuk aplikasi tertentu (`target_type = app`). */
    val requests: AppsSection<List<PendingRequest>> = AppsSection.Loading,
    /** Paket yang sedang disimpan — sakelarnya dikunci sementara. */
    val savingPackage: String? = null,
    val decidingRequestId: String? = null,
    val notice: String? = null,
)

/**
 * ViewModel tab Aplikasi.
 *
 * Dua bagian: permintaan izin dari anak (agar orang tua bisa memutuskan di sini
 * juga, bukan hanya di Beranda) dan aturan per aplikasi.
 */
@HiltViewModel
class AppsViewModel @Inject constructor(
    private val rulesRepository: AppRulesRepository,
    private val homeRepository: HomeRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AppsUiState())
    val state: StateFlow<AppsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            homeRepository.profile.collect { profile -> onProfile(profile) }
        }
        loadRequests()
    }

    private fun onProfile(profile: ParentProfile) {
        val gantiAnak = profile.childId != _state.value.childId
        // "Keluar" menghapus profil lokal; permintaan izin akun sebelumnya tidak
        // boleh tetap tampil untuk orang tua berikutnya.
        if (profile.childId.isNullOrBlank() && _state.value.childId != null) {
            _state.value = AppsUiState()
            return
        }
        _state.update { it.copy(childId = profile.childId, childName = profile.childName) }
        if (gantiAnak) {
            val childId = profile.childId
            if (childId.isNullOrBlank()) {
                // Belum pairing: tidak ada anak, jadi tidak ada aturan.
                _state.update { it.copy(rules = AppsSection.Ready(null)) }
            } else {
                loadRules(childId)
            }
        }
    }

    /**
     * Muat ulang aturan dan permintaan. Aman dipanggil berkali-kali.
     *
     * Dipanggil saat layar kembali aktif: aturan bisa berubah dari perangkat lain,
     * dan permintaan izin baru bisa masuk saat orang tua sedang di aplikasi lain.
     */
    fun refresh() {
        _state.value.childId?.let { loadRules(it) }
        loadRequests()
    }

    private fun loadRules(childId: String) {
        // Data yang sudah tampil dipertahankan agar daftar tidak berkedip menjadi
        // spinner setiap kali layar kembali aktif.
        _state.update { current ->
            if (current.rules is AppsSection.Ready) current else current.copy(rules = AppsSection.Loading)
        }
        viewModelScope.launch {
            val result = rulesRepository.rules(childId)
            _state.update {
                it.copy(
                    rules = when (result) {
                        is LoadResult.Success -> AppsSection.Ready(result.data)
                        is LoadResult.Failure -> AppsSection.Failed(result.message)
                    },
                )
            }
        }
    }

    private fun loadRequests() {
        _state.update { current ->
            if (current.requests is AppsSection.Ready) current else current.copy(requests = AppsSection.Loading)
        }
        viewModelScope.launch {
            val result = homeRepository.pendingRequests()
            _state.update {
                it.copy(
                    requests = when (result) {
                        is LoadResult.Success ->
                            // Hanya permintaan yang menyangkut aplikasi; domain dan
                            // tambahan waktu diputuskan dari Beranda.
                            AppsSection.Ready(result.data.appRequests())
                        is LoadResult.Failure -> AppsSection.Failed(result.message)
                    },
                )
            }
        }
    }

    /**
     * Izinkan atau blokir satu aplikasi.
     *
     * Perubahan **optimistis**, lalu dikembalikan bila server menolak. Tanpa
     * pengembalian, layar akan menampilkan aturan yang sebenarnya tidak tersimpan.
     */
    fun setAllowed(rule: AppRule, allowed: Boolean) {
        val childId = _state.value.childId ?: return
        if (_state.value.savingPackage != null) return

        val statusBaru = if (allowed) AppRuleStatus.Diizinkan else AppRuleStatus.Diblokir
        val lama = rule.status
        _state.update { current ->
            current.copy(
                savingPackage = rule.packageName,
                rules = current.rules.withStatus(rule.packageName, statusBaru),
            )
        }

        viewModelScope.launch {
            when (val result = rulesRepository.setStatus(childId, rule.packageName, statusBaru)) {
                is LoadResult.Success -> _state.update {
                    it.copy(
                        savingPackage = null,
                        notice = if (allowed) {
                            "${rule.displayName()} diizinkan."
                        } else {
                            "${rule.displayName()} diblokir."
                        },
                    )
                }
                is LoadResult.Failure -> _state.update { current ->
                    // Kembalikan sakelar ke keadaan sebenarnya.
                    current.copy(
                        savingPackage = null,
                        rules = current.rules.withStatus(rule.packageName, lama),
                        notice = result.message,
                    )
                }
            }
        }
    }

    /** Putuskan permintaan izin aplikasi dari anak (FR-07). */
    fun decide(request: PendingRequest, approve: Boolean) {
        if (_state.value.decidingRequestId != null) return
        _state.update { it.copy(decidingRequestId = request.id) }
        viewModelScope.launch {
            when (val result = homeRepository.decide(request.id, approve, grantMinutes = 15)) {
                is LoadResult.Success -> {
                    _state.update { current ->
                        val sisa = (current.requests as? AppsSection.Ready)?.data.orEmpty()
                            .filterNot { it.id == request.id }
                        current.copy(
                            requests = AppsSection.Ready(sisa),
                            decidingRequestId = null,
                            notice = if (approve) "Izin diberikan." else "Permintaan ditolak.",
                        )
                    }
                    // Aplikasi yang baru diizinkan harus muncul di daftar aturan.
                    _state.value.childId?.let { loadRules(it) }
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(decidingRequestId = null, notice = result.message)
                }
            }
        }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}


/** Salin daftar dengan status satu paket diganti; aman untuk bagian yang belum siap. */
internal fun AppsSection<List<AppRule>>.withStatus(
    packageName: String,
    status: AppRuleStatus,
): AppsSection<List<AppRule>> = when (this) {
    is AppsSection.Ready -> AppsSection.Ready(
        data?.map { if (it.packageName == packageName) it.copy(status = status) else it },
    )
    else -> this
}
