package id.penjagaanak.parent.jadwal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan satu bagian data tab Jadwal. */
sealed interface ScheduleSection<out T> {
    data object Loading : ScheduleSection<Nothing>

    /** Berhasil dimuat; [data] boleh `null` = belum ada data. */
    data class Ready<T>(val data: T?) : ScheduleSection<T>

    data class Failed(val message: String) : ScheduleSection<Nothing>
}

data class ScheduleUiState(
    val childId: String? = null,
    val childName: String? = null,
    val settings: ScheduleSection<ScheduleSettings> = ScheduleSection.Loading,
    /** `true` selagi batas total disimpan — tombol dikunci agar tidak dobel. */
    val savingLimit: Boolean = false,
    /** Dialog pengaturan batas total; `null` = tertutup. */
    val limitDialog: LimitDialog? = null,
    val notice: String? = null,
) {
    /** Isi dialog batas total harian. */
    data class LimitDialog(
        /** Batas tersimpan dalam menit; `null` = belum ditetapkan. */
        val currentLimitMin: Int?,
    )
}

/**
 * ViewModel tab Jadwal.
 *
 * Batas total harian dibaca dari snapshot `/policy` yang sama dengan yang dipakai
 * HP anak, jadi angka di layar ini adalah angka yang benar-benar ditegakkan.
 */
@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val repository: ScheduleRepository,
    private val homeRepository: HomeRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            homeRepository.profile.collect { profile -> onProfile(profile) }
        }
    }

    private fun onProfile(profile: ParentProfile) {
        val gantiAnak = profile.childId != _state.value.childId
        // "Keluar" menghapus profil lokal; aturan akun sebelumnya tidak boleh
        // tetap tampil untuk orang tua berikutnya.
        if (profile.childId.isNullOrBlank() && _state.value.childId != null) {
            _state.value = ScheduleUiState()
            return
        }
        _state.update { it.copy(childId = profile.childId, childName = profile.childName) }
        if (gantiAnak) {
            val childId = profile.childId
            if (childId.isNullOrBlank()) {
                _state.update { it.copy(settings = ScheduleSection.Ready(null)) }
            } else {
                load(childId)
            }
        }
    }

    /** Muat ulang batas & jadwal. Aman dipanggil berkali-kali. */
    fun refresh() {
        _state.value.childId?.let { load(it) }
    }

    private fun load(childId: String) {
        // Data yang sudah tampil dipertahankan agar layar tidak berkedip menjadi
        // spinner setiap kali kembali aktif.
        _state.update { current ->
            if (current.settings is ScheduleSection.Ready) current
            else current.copy(settings = ScheduleSection.Loading)
        }
        viewModelScope.launch {
            val result = repository.settings(childId)
            _state.update {
                it.copy(
                    settings = when (result) {
                        is LoadResult.Success -> ScheduleSection.Ready(result.data)
                        is LoadResult.Failure -> ScheduleSection.Failed(result.message)
                    },
                )
            }
        }
    }

    fun openLimitDialog() {
        val current = (_state.value.settings as? ScheduleSection.Ready)?.data
        _state.update {
            it.copy(limitDialog = ScheduleUiState.LimitDialog(currentLimitMin = current?.dailyLimitMin))
        }
    }

    fun dismissLimitDialog() {
        if (_state.value.savingLimit) return
        _state.update { it.copy(limitDialog = null) }
    }

    /**
     * Simpan batas total semua aplikasi.
     *
     * @param minutes `null` = hapus batas total.
     *
     * Perubahan optimistis lalu dikembalikan bila server menolak, supaya layar
     * tidak pernah menampilkan batas yang tidak tersimpan.
     */
    fun setDailyLimit(minutes: Int?) {
        val childId = _state.value.childId ?: return
        if (_state.value.savingLimit) return

        val lama = (_state.value.settings as? ScheduleSection.Ready)?.data
        _state.update { current ->
            current.copy(
                savingLimit = true,
                settings = current.settings.withDailyLimit(minutes),
            )
        }

        viewModelScope.launch {
            when (val result = repository.setDailyLimit(childId, minutes)) {
                is LoadResult.Success -> _state.update {
                    it.copy(
                        savingLimit = false,
                        limitDialog = null,
                        notice = if (minutes == null) {
                            "Batas waktu harian dihapus."
                        } else {
                            "Batas waktu harian ${minutes} menit per hari."
                        },
                    )
                }
                is LoadResult.Failure -> _state.update { current ->
                    current.copy(
                        savingLimit = false,
                        settings = if (lama == null) current.settings
                        else ScheduleSection.Ready(lama),
                        // Dialog tetap terbuka agar orang tua melihat pesannya
                        // dan bisa memperbaiki angkanya.
                        limitDialog = current.limitDialog,
                        notice = result.message,
                    )
                }
            }
        }
    }

    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}

/** Salin keadaan dengan batas total diganti; aman untuk bagian yang belum siap. */
internal fun ScheduleSection<ScheduleSettings>.withDailyLimit(
    minutes: Int?,
): ScheduleSection<ScheduleSettings> = when (this) {
    is ScheduleSection.Ready -> ScheduleSection.Ready(
        data?.copy(dailyLimitMin = minutes),
    )
    else -> this
}
