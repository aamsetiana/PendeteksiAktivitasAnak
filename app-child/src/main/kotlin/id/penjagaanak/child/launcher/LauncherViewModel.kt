package id.penjagaanak.child.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.home.RequestAccessResult
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.usage.UsageTracker
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Status tombol "Minta tambahan waktu". */
enum class RequestState { IDLE, SENDING, SENT, NOT_PAIRED, OFFLINE, FAILED }

data class LauncherUiState(
    val childName: String? = null,
    val dateLabel: String = "",
    val apps: List<LauncherApp> = emptyList(),
    val usageTodayMs: Long = 0,
    val dailyLimitMs: Long = DEFAULT_DAILY_LIMIT_MS,
    val requestState: RequestState = RequestState.IDLE,
    /** Terisi bila aplikasi belum pernah memuat daftar (mis. izin tidak ada). */
    val appsLoadFailed: Boolean = false,
) {
    val remainingMs: Long get() = (dailyLimitMs - usageTodayMs).coerceAtLeast(0)

    companion object {
        /** Batas harian sementara sampai kebijakan dari orang tua tersedia (Fase 3). */
        const val DEFAULT_DAILY_LIMIT_MS: Long = 60 * 60_000L
    }
}

/**
 * ViewModel launcher anak.
 *
 * Semua angka berasal dari perangkat sendiri ([UsageTracker]) — tidak ada nilai
 * contoh. Batas harian memakai nilai bawaan sampai kebijakan sinkron tersedia,
 * dan keadaan itu ditampilkan apa adanya kepada orang tua melalui kode, bukan
 * disembunyikan.
 */
@HiltViewModel
class LauncherViewModel @Inject constructor(
    private val appsReader: InstalledAppsReader,
    private val usageTracker: UsageTracker,
    private val profileStore: ProfileStore,
    private val requestRepository: ChildRequestRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LauncherUiState(dateLabel = todayLabel()))
    val state: StateFlow<LauncherUiState> = _state.asStateFlow()

    init {
        loadApps()
        observeUsage()
        observeProfile()
    }

    private fun loadApps() {
        val installed = appsReader.launchable()
        val allowed = LauncherFilter.allowed(installed)
        _state.update {
            it.copy(
                apps = allowed,
                // Daftar kosong padahal perangkat punya aplikasi = kemungkinan izin
                // belum aktif. Tampilkan pesan yang bisa ditindaklanjuti.
                appsLoadFailed = installed.isEmpty(),
            )
        }
    }

    private fun observeUsage() {
        viewModelScope.launch {
            usageTracker.todayTotal().collect { total ->
                _state.update { it.copy(usageTodayMs = total) }
            }
        }
    }

    private fun observeProfile() {
        viewModelScope.launch {
            profileStore.profile.collect { profile ->
                _state.update { it.copy(childName = profile.childName) }
            }
        }
    }

    /** Kirim permintaan tambahan waktu ke orang tua (FR-07). */
    fun requestMoreTime() {
        if (_state.value.requestState == RequestState.SENDING) return
        _state.update { it.copy(requestState = RequestState.SENDING) }
        viewModelScope.launch {
            val result = requestRepository.requestExtraTime(reason = "Minta tambahan waktu bermain")
            _state.update {
                it.copy(
                    requestState = when (result) {
                        is RequestAccessResult.Sent -> RequestState.SENT
                        RequestAccessResult.NotPaired -> RequestState.NOT_PAIRED
                        RequestAccessResult.Offline -> RequestState.OFFLINE
                        is RequestAccessResult.Failed -> RequestState.FAILED
                    },
                )
            }
        }
    }

    /** Muat ulang setelah orang tua mengubah kebijakan (dipanggil saat resume). */
    fun refresh() {
        loadApps()
        _state.update { it.copy(dateLabel = todayLabel()) }
    }

    private fun todayLabel(): String =
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("id", "ID")))
}
