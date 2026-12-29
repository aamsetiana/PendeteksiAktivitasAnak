package id.penjagaanak.parent.privasi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.consent.ConsentRecord
import id.penjagaanak.core.data.consent.ConsentStatus
import id.penjagaanak.core.data.consent.PrivacyConsentRepository
import id.penjagaanak.core.data.consent.PrivacyPolicy
import id.penjagaanak.core.data.home.LoadResult
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan layar "Privasi & persetujuan". */
data class PrivacyUiState(
    val loading: Boolean = true,
    /**
     * Riwayat persetujuan menurut server. `null` = belum berhasil dimuat.
     *
     * **Jangan** dianggap kosong saat `null`: "belum tahu" dan "belum pernah
     * menyetujui" adalah dua keadaan berbeda (Larangan L8).
     */
    val status: ConsentStatus? = null,
    /** Pesan galat pemuatan; `null` bila tidak ada. */
    val error: String? = null,
    /** Sedang mencatat persetujuan ke server. */
    val recording: Boolean = false,
    /** Pesan singkat setelah tindakan (mis. "Persetujuan tercatat."). */
    val notice: String? = null,
) {
    /** Versi teks kebijakan yang ditampilkan aplikasi ini. */
    val policyVersion: String = PrivacyPolicy.VERSION

    /**
     * Versi aplikasi ini sudah tercatat untuk akun ini?
     *
     * `false` juga saat data belum dimuat — lebih baik menampilkan "memuat" atau
     * tombol setujui daripada mengklaim sudah tercatat.
     */
    val recordedForAppVersion: Boolean
        get() = status?.recordedForAppVersion == true

    /** Riwayat untuk ditampilkan, terbaru dulu (urutan dari server). */
    val history: List<ConsentRecord>
        get() = status?.consents.orEmpty()
}

/**
 * ViewModel layar "Privasi & persetujuan" (tab Lainnya, `desain/ui/orangtua-lainnya.png`).
 *
 * **Mengapa layar ini ada:** UU PDP memberi orang tua hak melihat dasar
 * pemrosesan data anaknya. Menyembunyikan catatan persetujuan di server berarti
 * orang tua tidak bisa memeriksa apa yang sudah ia setujui dan kapan.
 */
@HiltViewModel
class PrivacyViewModel @Inject constructor(
    private val repository: PrivacyConsentRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PrivacyUiState())
    val state: StateFlow<PrivacyUiState> = _state.asStateFlow()

    /** Muat ulang riwayat dari server. Dipanggil saat layar ini dibuka. */
    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch { load() }
    }

    /**
     * Mulai dari keadaan kosong lalu muat ulang.
     *
     * Dipanggil setiap layar ini **dibuka** (bukan setiap resume): ViewModel
     * hidup selama Activity, jadi tanpa pengosongan, orang tua yang baru masuk
     * di perangkat yang sama sempat melihat riwayat persetujuan akun sebelumnya —
     * data orang lain yang tampil sebagai miliknya.
     */
    fun startFresh() {
        _state.value = PrivacyUiState()
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        when (val result = repository.status()) {
            is LoadResult.Success -> _state.update {
                it.copy(loading = false, status = result.data, error = null)
            }
            is LoadResult.Failure -> _state.update {
                it.copy(loading = false, error = result.message)
            }
        }
    }

    /**
     * Catat persetujuan untuk versi kebijakan yang sedang ditampilkan.
     *
     * Dipakai saat riwayat server belum memuat versi aplikasi ini (mis. akun
     * lama yang setuju sebelum pencatatan ada, atau setelah teks kebijakan
     * berubah). Setelah berhasil, riwayat dimuat ulang dari server — bukan
     * ditambah sendiri di klien — supaya waktu yang tampil adalah waktu yang
     * benar-benar dicatat server.
     */
    fun recordConsent() {
        if (_state.value.recording) return
        _state.update { it.copy(recording = true, error = null, notice = null) }
        viewModelScope.launch {
            when (val result = repository.record()) {
                is LoadResult.Success -> {
                    _state.update { it.copy(recording = false, notice = "Persetujuan tercatat.") }
                    refresh()
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(recording = false, error = result.message)
                }
            }
        }
    }
}


