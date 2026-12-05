package id.penjagaanak.parent.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.AppUsage
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.ui.format.LastSeenFormat
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan satu bagian data (permintaan izin atau aktivitas). */
sealed interface Section<out T> {
    /** Sedang dimuat. */
    data object Loading : Section<Nothing>

    /** Berhasil dimuat; [data] boleh `null` yang berarti "belum ada data". */
    data class Ready<T>(val data: T?) : Section<T>

    /** Gagal dimuat — ditampilkan sebagai galat dengan tombol coba lagi. */
    data class Failed(val message: String) : Section<Nothing>
}

/** Keadaan layar Beranda. */
data class HomeUiState(
    val greetingName: String? = null,
    val childId: String? = null,
    /**
     * Profil anak sudah ada. **Bukan** berarti HP anak sudah terhubung — untuk itu
     * lihat [pairedDeviceCount].
     */
    val isPaired: Boolean = false,
    /**
     * Jumlah HP anak yang benar-benar sudah pairing ke profil ini.
     *
     * `null` = belum diketahui (server belum menjawab atau belum mendukung field
     * ini). Dibedakan dari `0` supaya layar tidak menyimpulkan "belum terhubung"
     * dari ketiadaan data.
     */
    val pairedDeviceCount: Int? = null,
    /**
     * Waktu laporan terakhir dari HP anak (ISO-8601), `null` bila belum pernah.
     *
     * Diisi oleh heartbeat perangkat. Ditampilkan sebagai "terakhir melapor",
     * **bukan** "terakhir terlihat" — aplikasi ini tidak memantau layar anak
     * (`ADR-008`).
     */
    val lastSeenAt: String? = null,
    /**
     * Laporan terakhir sudah lebih tua dari ambang offline server (45 menit).
     *
     * Dihitung dari [lastSeenAt]; `false` bila waktunya tidak diketahui — ketiadaan
     * data bukan bukti perangkat mati.
     */
    val lastSeenIsStale: Boolean = false,
    val requests: Section<List<PendingRequest>> = Section.Loading,
    val activity: Section<List<AppUsage>> = Section.Loading,
    val decidingRequestId: String? = null,
    /** Pesan singkat sekali tampil (mis. hasil keputusan izin). */
    val notice: String? = null,
) {
    /**
     * Perlindungan benar-benar berjalan?
     *
     * Hanya `true` bila ada HP anak yang sudah pairing **dan** perangkatnya masih
     * melapor. Perangkat yang berhenti melapor lebih dari ambang offline server
     * (45 menit) tidak boleh disebut "terlindungi": aturan memang tersimpan di HP
     * anak, tetapi tidak ada bukti perangkatnya masih hidup dan menjalankannya.
     * Menampilkan kartu hijau untuk HP yang mati/dimatikan adalah klaim kosong
     * (Larangan L8).
     */
    val isProtectionActive: Boolean
        get() = (pairedDeviceCount ?: 0) > 0 && !lastSeenIsStale
}

/**
 * ViewModel Beranda orang tua.
 *
 * Prinsip: **tidak pernah** mengarang angka. Bila data belum ada, state
 * `Section.Ready(null)` dan layar menampilkan keadaan kosong; bila gagal,
 * `Section.Failed` dengan pesan ramah. (Larangan L8)
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HomeRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        // Hanya berlangganan profil. Pemuatan data dilakukan saat layar benar-benar
        // tampil (`refresh()` dari `HomeScreen`), supaya status perangkat ikut
        // diperbarui ketika orang tua kembali ke aplikasi setelah mempairing HP anak.
        viewModelScope.launch {
            repository.profile.collect { profile -> onProfile(profile) }
        }
    }

    private fun onProfile(profile: ParentProfile) {
        val wasPaired = _state.value.isPaired
        // Anak yang dipilih bisa hilang karena "Keluar" (profil lokal dihapus).
        // Data akun sebelumnya harus dibuang, bukan dibiarkan tampil: orang tua
        // berikutnya akan melihat permintaan izin dan aktivitas milik akun lain.
        val signedOut = profile.childId.isNullOrBlank() && _state.value.childId != null
        _state.update {
            if (signedOut) {
                HomeUiState(greetingName = profile.displayName)
            } else {
                it.copy(
                    greetingName = profile.displayName,
                    childId = profile.childId,
                    isPaired = profile.isPaired,
                )
            }
        }
        if (signedOut) {
            lastLoadedChildId = null
            return
        }
        // Muat aktivitas bila baru saja terhubung atau ID anak berubah.
        if (profile.isPaired && (!wasPaired || profile.childId != lastLoadedChildId)) {
            loadActivity()
            loadDeviceStatus()
        }
    }

    private var lastLoadedChildId: String? = null

    /**
     * Muat ulang semua bagian. Aman dipanggil berkali-kali (mis. tombol coba lagi,
     * atau setiap layar kembali aktif).
     *
     * Data yang sudah tampil **tidak** dikembalikan ke keadaan memuat: memuat ulang
     * saat resume akan membuat daftar berkedip menjadi spinner setiap kali orang
     * tua kembali dari aplikasi lain. Hanya bagian yang belum punya data yang
     * menampilkan keadaan memuat.
     */
    fun refresh() {
        loadRequests()
        loadActivity()
        loadDeviceStatus()
    }

    /**
     * Periksa apakah HP anak benar-benar sudah terhubung.
     *
     * Kartu status tidak boleh mengatakan "terlindungi" hanya karena profil anak
     * ada: tanpa perangkat, tidak ada aturan yang ditegakkan (Larangan L8).
     */
    private fun loadDeviceStatus() {
        val childId = _state.value.childId
        if (childId.isNullOrBlank()) {
            _state.update {
                it.copy(pairedDeviceCount = null, lastSeenAt = null, lastSeenIsStale = false)
            }
            return
        }
        viewModelScope.launch {
            when (val result = repository.deviceStatus(childId)) {
                is LoadResult.Success -> _state.update {
                    val lastSeen = result.data?.lastSeenAt
                    it.copy(
                        pairedDeviceCount = result.data?.deviceCount,
                        lastSeenAt = lastSeen,
                        // Perangkat yang berhenti melapor lebih dari ambang offline
                        // server tidak boleh disebut "terlindungi": aturan mungkin
                        // masih tersimpan, tetapi tidak ada bukti HP-nya hidup.
                        lastSeenIsStale = LastSeenFormat.isStale(lastSeen),
                    )
                }
                // Gagal memuat: biarkan `null` (tidak diketahui). Kartu lalu memakai
                // kalimat yang tidak mengklaim apa pun.
                is LoadResult.Failure -> Unit
            }
        }
    }

    private fun loadRequests() {
        // Pertahankan data yang sudah tampil agar daftar tidak berkedip saat resume.
        _state.update { current ->
            if (current.requests is Section.Ready) current else current.copy(requests = Section.Loading)
        }
        viewModelScope.launch {
            val result = repository.pendingRequests()
            _state.update {
                it.copy(
                    requests = when (result) {
                        is LoadResult.Success -> Section.Ready(result.data)
                        is LoadResult.Failure -> Section.Failed(result.message)
                    },
                )
            }
        }
    }

    private fun loadActivity() {
        val childId = _state.value.childId
        _state.update { current ->
            if (current.activity is Section.Ready) current else current.copy(activity = Section.Loading)
        }
        viewModelScope.launch {
            if (childId.isNullOrBlank()) {
                // Belum pairing: tidak ada anak untuk dilaporkan.
                _state.update { it.copy(activity = Section.Ready(null)) }
                return@launch
            }
            lastLoadedChildId = childId
            val today = LocalDate.now(ZoneId.systemDefault()).toString()
            val result = repository.dailyActivity(childId = childId, day = today)
            _state.update {
                it.copy(
                    activity = when (result) {
                        is LoadResult.Success -> Section.Ready(result.data?.byApp)
                        is LoadResult.Failure -> Section.Failed(result.message)
                    },
                )
            }
        }
    }

    /**
     * Putuskan satu permintaan izin.
     *
     * [grantMinutes] hanya dipakai bila disetujui; `null` = sampai batas harian.
     */
    fun decide(request: PendingRequest, approve: Boolean, grantMinutes: Int? = 15) {
        if (_state.value.decidingRequestId != null) return
        _state.update { it.copy(decidingRequestId = request.id) }
        viewModelScope.launch {
            when (val result = repository.decide(request.id, approve, grantMinutes)) {
                is LoadResult.Success -> {
                    // Hapus dari daftar tanpa memuat ulang seluruh layar.
                    _state.update { current ->
                        val remaining = when (val section = current.requests) {
                            is Section.Ready -> section.data.orEmpty().filterNot { it.id == request.id }
                            else -> emptyList()
                        }
                        current.copy(
                            requests = Section.Ready(remaining),
                            decidingRequestId = null,
                            notice = if (approve) "Izin diberikan." else "Permintaan ditolak.",
                        )
                    }
                }
                is LoadResult.Failure -> {
                    _state.update {
                        it.copy(decidingRequestId = null, notice = result.message)
                    }
                }
            }
        }
    }

    /** Tandai pemberitahuan sudah dibaca agar tidak tampil lagi. */
    fun noticeShown() {
        _state.update { it.copy(notice = null) }
    }
}
