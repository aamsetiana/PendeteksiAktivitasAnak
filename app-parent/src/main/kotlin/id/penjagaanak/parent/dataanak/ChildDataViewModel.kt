package id.penjagaanak.parent.dataanak

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.pairing.ChildProfile
import id.penjagaanak.core.data.pairing.ParentPairingRepository
import id.penjagaanak.core.data.privacy.ChildDataDeletion
import id.penjagaanak.core.data.privacy.ChildDataExport
import id.penjagaanak.core.data.privacy.ChildDataRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan layar "Data anak" (FR-15). */
data class ChildDataUiState(
    val loading: Boolean = true,
    val children: List<ChildProfile> = emptyList(),
    val selectedChildId: String? = null,
    val exporting: Boolean = false,
    val deleting: Boolean = false,
    /**
     * Berkas ekspor yang siap disimpan, `null` bila belum ada.
     *
     * Dibawa sebagai state (bukan disimpan langsung oleh ViewModel) karena
     * penulisan berkas butuh `ContentResolver` milik layar; ViewModel tidak
     * memegang `Context`.
     */
    val pendingExport: ChildDataExport? = null,
    /** Hasil penghapusan terakhir, untuk ditampilkan apa adanya. */
    val lastDeletion: ChildDataDeletion? = null,
    val error: String? = null,
    val notice: String? = null,
) {
    val selectedChild: ChildProfile?
        get() = children.firstOrNull { it.id == selectedChildId }

    /** Ada anak yang bisa dipilih untuk diekspor/dihapus? */
    val hasChildren: Boolean get() = children.isNotEmpty()

    /** Semua tindakan terkunci selama satu tindakan berjalan. */
    val busy: Boolean get() = exporting || deleting
}

/**
 * ViewModel layar "Data anak" — hak subjek data (FR-15, UU PDP No. 27/2022).
 *
 * **Mengapa ekspor dan hapus ada di satu layar:** keduanya hak yang sama atas
 * data yang sama. Orang tua yang mencari "data anak saya" harus menemukan
 * keduanya di tempat yang sama, bukan menebak bahwa hapus ada di layar lain.
 */
@HiltViewModel
class ChildDataViewModel @Inject constructor(
    private val pairingRepository: ParentPairingRepository,
    private val dataRepository: ChildDataRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ChildDataUiState())
    val state: StateFlow<ChildDataUiState> = _state.asStateFlow()

    /**
     * Mulai dari keadaan kosong lalu muat daftar anak.
     *
     * Dipanggil setiap layar **dibuka**: daftar anak bisa berubah dari perangkat
     * lain, dan state lama bisa memuat anak milik akun sebelumnya setelah ganti
     * akun (ViewModel hidup selama Activity).
     */
    fun startFresh() {
        _state.value = ChildDataUiState()
        load()
    }

    private fun load() {
        viewModelScope.launch {
            when (val result = pairingRepository.children()) {
                is LoadResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        children = result.data,
                        // Anak yang dipilih bisa saja sudah dihapus; jangan
                        // menyisakan pilihan yang tidak ada di daftar.
                        selectedChildId = it.selectedChildId
                            ?.takeIf { id -> result.data.any { c -> c.id == id } }
                            ?: result.data.firstOrNull()?.id,
                    )
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(loading = false, error = result.message)
                }
            }
        }
    }

    fun selectChild(childId: String) {
        _state.update {
            it.copy(
                selectedChildId = childId,
                error = null,
                notice = null,
                // Angka penghapusan milik anak sebelumnya tidak boleh terbaca
                // sebagai milik anak yang baru dipilih.
                lastDeletion = null,
            )
        }
    }

    /** Siapkan berkas ekspor untuk anak terpilih (FR-15 AC1). */
    fun export() {
        val anak = _state.value.selectedChild ?: return
        if (_state.value.busy) return

        _state.update { it.copy(exporting = true, error = null, notice = null) }
        viewModelScope.launch {
            when (val result = dataRepository.export(anak.id, anak.name)) {
                is LoadResult.Success -> _state.update {
                    it.copy(exporting = false, pendingExport = result.data)
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(exporting = false, error = result.message)
                }
            }
        }
    }

    /**
     * Layar selesai menulis berkas ekspor.
     *
     * @param saved `false` bila orang tua membatalkan pemilih berkas atau
     *   penulisan gagal — pesannya berbeda, dan keduanya tidak boleh disebut
     *   "berhasil".
     */
    fun exportFinished(saved: Boolean) {
        _state.update {
            it.copy(
                pendingExport = null,
                notice = if (saved) "Berkas ekspor tersimpan." else null,
                error = if (saved) null else "Ekspor dibatalkan — tidak ada berkas yang disimpan.",
            )
        }
    }

    /** Hapus permanen seluruh data anak terpilih (FR-15 AC2). */
    fun delete() {
        val anak = _state.value.selectedChild ?: return
        if (_state.value.busy) return

        _state.update { it.copy(deleting = true, error = null, notice = null) }
        viewModelScope.launch {
            when (val result = dataRepository.delete(anak.id)) {
                is LoadResult.Success -> {
                    val deletion = result.data
                    // Daftar dimuat ulang dari server, bukan dihapus sendiri di
                    // klien: angka dan sisa anak harus yang benar-benar tercatat.
                    load()
                    _state.update {
                        it.copy(
                            deleting = false,
                            lastDeletion = deletion,
                            notice = if (deletion.fullyComplete) {
                                "Data \"${anak.name}\" dihapus permanen."
                            } else {
                                // Token perangkat yang masih hidup adalah risiko
                                // nyata; menyembunyikannya membuat orang tua
                                // mengira penghapusan tuntas (Larangan L8).
                                "Data \"${anak.name}\" dihapus, tetapi " +
                                    "${deletion.deviceAccountsFailed} akun perangkat " +
                                    "gagal dihapus. Hubungi dukungan sebelum menjual " +
                                    "atau menghibahkan HP anak."
                            },
                        )
                    }
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(deleting = false, error = result.message)
                }
            }
        }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null, error = null) }
    }
}
