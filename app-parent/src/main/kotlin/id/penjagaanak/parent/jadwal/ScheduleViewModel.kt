package id.penjagaanak.parent.jadwal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleDraft
import id.penjagaanak.core.data.schedule.ScheduleMode
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
import id.penjagaanak.core.data.schedule.validate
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
    /** Dialog tambah/ubah jadwal; `null` = tertutup. */
    val scheduleDialog: ScheduleDialog? = null,
    /** `true` selagi jadwal disimpan (tambah/ubah/hapus) — tombol dikunci. */
    val savingSchedule: Boolean = false,
    /** `id` jadwal yang sakelarnya sedang disimpan. */
    val togglingScheduleId: String? = null,
    val notice: String? = null,
) {
    /** Isi dialog batas total harian. */
    data class LimitDialog(
        /** Batas tersimpan dalam menit; `null` = belum ditetapkan. */
        val currentLimitMin: Int?,
    )

    /**
     * Isi dialog jadwal.
     *
     * [editing] `null` = membuat jadwal baru. Saat mengubah, [editing] adalah
     * jadwal yang sedang disunting supaya `id`-nya ikut terkirim ke `PUT`.
     */
    data class ScheduleDialog(
        val editing: ParentSchedule? = null,
        val name: String = "",
        val days: Set<Int> = DEFAULT_DAYS,
        val startTime: String = DEFAULT_START,
        val endTime: String = DEFAULT_END,
        val mode: ScheduleMode = ScheduleMode.KunciSemua,
        val allowedPackages: Set<String> = emptySet(),
    ) {
        companion object {
            /** Bawaan jadwal baru: Senin–Jumat, jam belajar 18.00–20.00. */
            val DEFAULT_DAYS = setOf(1, 2, 3, 4, 5)
            const val DEFAULT_START = "18:00"
            const val DEFAULT_END = "20:00"
        }
    }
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

    // ---------------------------------------------------------------------
    //  Jadwal (FR-08) — tambah, ubah, sakelar, hapus
    // ---------------------------------------------------------------------

    /** Buka dialog jadwal baru. */
    fun openNewScheduleDialog() {
        if (_state.value.savingSchedule) return
        _state.update { it.copy(scheduleDialog = ScheduleUiState.ScheduleDialog()) }
    }

    /** Buka dialog untuk menyunting jadwal yang sudah ada. */
    fun openEditScheduleDialog(schedule: ParentSchedule) {
        if (_state.value.savingSchedule) return
        _state.update {
            it.copy(
                scheduleDialog = ScheduleUiState.ScheduleDialog(
                    editing = schedule,
                    name = schedule.name,
                    days = schedule.days,
                    startTime = schedule.startTime,
                    endTime = schedule.endTime,
                    mode = schedule.mode,
                    allowedPackages = schedule.allowedPackages.toSet(),
                ),
            )
        }
    }

    fun dismissScheduleDialog() {
        if (_state.value.savingSchedule) return
        _state.update { it.copy(scheduleDialog = null) }
    }

    /** Salin dialog dengan satu isian diganti; dipakai layar saat mengetik. */
    fun updateScheduleDialog(ubah: (ScheduleUiState.ScheduleDialog) -> ScheduleUiState.ScheduleDialog) {
        val dialog = _state.value.scheduleDialog ?: return
        _state.update { it.copy(scheduleDialog = ubah(dialog)) }
    }

    /**
     * Simpan dialog jadwal: `POST` bila baru, `PUT` bila menyunting.
     *
     * Daftar jadwal tidak diubah optimistis seperti batas total: jadwal baru
     * mendapat `id` dari server, dan menampilkan baris tanpa `id` berarti
     * sakelar serta tombol hapusnya tidak bisa bekerja. Dialog tetap terbuka
     * selama permintaan berjalan dan bila server menolak, supaya isian orang tua
     * tidak hilang.
     */
    fun saveSchedule() {
        val childId = _state.value.childId ?: return
        if (_state.value.savingSchedule) return
        val dialog = _state.value.scheduleDialog ?: return

        val draft = ScheduleDraft(
            name = dialog.name,
            days = dialog.days,
            startTime = dialog.startTime,
            endTime = dialog.endTime,
            mode = dialog.mode,
            allowedPackages = dialog.allowedPackages.toList(),
            // Jadwal yang disunting mempertahankan sakelarnya; jadwal baru aktif.
            enabled = dialog.editing?.enabled ?: true,
        )
        draft.validate()?.let { pesan ->
            // Tidak dikirim: kesalahan isian bukan kegagalan jaringan. Pesannya
            // ditampilkan di dialog, bukan sebagai notice halaman.
            _state.update { it.copy(notice = pesan) }
            return
        }

        val editing = dialog.editing
        _state.update { it.copy(savingSchedule = true) }

        viewModelScope.launch {
            val result = if (editing == null) {
                repository.createSchedule(childId, draft)
            } else {
                repository.updateSchedule(editing.id, draft)
            }
            when (result) {
                is LoadResult.Success -> _state.update { current ->
                    val lama = (current.settings as? ScheduleSection.Ready)?.data
                    val daftar = if (editing == null) {
                        lama?.schedules.orEmpty() + result.data
                    } else {
                        lama?.schedules.orEmpty().map {
                            if (it.id == result.data.id) result.data else it
                        }
                    }
                    current.copy(
                        savingSchedule = false,
                        scheduleDialog = null,
                        settings = current.settings.withSchedules(daftar),
                        notice = if (editing == null) {
                            "Jadwal \"${result.data.name}\" ditambahkan."
                        } else {
                            "Jadwal \"${result.data.name}\" diperbarui."
                        },
                    )
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(
                        savingSchedule = false,
                        // Dialog tetap terbuka agar isian tidak hilang.
                        notice = result.message,
                    )
                }
            }
        }
    }

    /**
     * Nyalakan/matikan satu jadwal.
     *
     * Perubahan optimistis lalu dikembalikan bila server menolak: sakelar yang
     * tetap menyala padahal jadwalnya tidak ditegakkan adalah janji palsu
     * (Larangan L8).
     */
    fun setScheduleEnabled(schedule: ParentSchedule, enabled: Boolean) {
        val childId = _state.value.childId ?: return
        if (_state.value.togglingScheduleId != null || _state.value.savingSchedule) return

        val lama = schedule
        val baru = schedule.copy(enabled = enabled)
        _state.update { current ->
            current.copy(
                togglingScheduleId = schedule.id,
                settings = current.settings.withSchedule(schedule.id) { baru },
            )
        }

        viewModelScope.launch {
            val result = repository.updateSchedule(
                scheduleId = schedule.id,
                draft = baru.toDraft(),
            )
            when (result) {
                is LoadResult.Success -> _state.update {
                    it.copy(
                        togglingScheduleId = null,
                        notice = if (enabled) {
                            "Jadwal \"${schedule.name}\" dinyalakan."
                        } else {
                            "Jadwal \"${schedule.name}\" dimatikan."
                        },
                    )
                }
                is LoadResult.Failure -> _state.update { current ->
                    current.copy(
                        togglingScheduleId = null,
                        settings = current.settings.withSchedule(schedule.id) { lama },
                        notice = result.message,
                    )
                }
            }
        }
    }

    /** Hapus satu jadwal. */
    fun deleteSchedule(schedule: ParentSchedule) {
        val childId = _state.value.childId ?: return
        if (_state.value.savingSchedule) return

        _state.update { it.copy(savingSchedule = true) }

        viewModelScope.launch {
            when (val result = repository.deleteSchedule(schedule.id)) {
                is LoadResult.Success -> _state.update { current ->
                    val sisa = (current.settings as? ScheduleSection.Ready)?.data
                        ?.schedules.orEmpty()
                        .filterNot { it.id == schedule.id }
                    current.copy(
                        savingSchedule = false,
                        scheduleDialog = null,
                        settings = current.settings.withSchedules(sisa),
                        notice = "Jadwal \"${schedule.name}\" dihapus.",
                    )
                }
                is LoadResult.Failure -> _state.update {
                    it.copy(savingSchedule = false, notice = result.message)
                }
            }
        }
    }
}

/** Salin keadaan dengan daftar jadwal diganti; aman untuk bagian yang belum siap. */
internal fun ScheduleSection<ScheduleSettings>.withSchedules(
    schedules: List<ParentSchedule>,
): ScheduleSection<ScheduleSettings> = when (this) {
    is ScheduleSection.Ready -> ScheduleSection.Ready(data?.copy(schedules = schedules))
    else -> this
}

/** Salin keadaan dengan satu jadwal diganti; aman untuk bagian yang belum siap. */
internal fun ScheduleSection<ScheduleSettings>.withSchedule(
    scheduleId: String,
    ubah: (ParentSchedule) -> ParentSchedule,
): ScheduleSection<ScheduleSettings> = when (this) {
    is ScheduleSection.Ready -> ScheduleSection.Ready(
        data?.copy(schedules = data.schedules.map { if (it.id == scheduleId) ubah(it) else it }),
    )
    else -> this
}

/** Bentuk draf dari jadwal tersimpan — dipakai sakelar agar PUT mengirim lengkap. */
internal fun ParentSchedule.toDraft() = ScheduleDraft(
    name = name,
    days = days,
    startTime = startTime,
    endTime = endTime,
    mode = mode,
    allowedPackages = allowedPackages,
    enabled = enabled,
)

/** Salin keadaan dengan batas total diganti; aman untuk bagian yang belum siap. */
internal fun ScheduleSection<ScheduleSettings>.withDailyLimit(
    minutes: Int?,
): ScheduleSection<ScheduleSettings> = when (this) {
    is ScheduleSection.Ready -> ScheduleSection.Ready(
        data?.copy(dailyLimitMin = minutes),
    )
    else -> this
}
