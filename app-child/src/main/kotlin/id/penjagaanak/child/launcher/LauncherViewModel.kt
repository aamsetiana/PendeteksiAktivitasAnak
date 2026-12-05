package id.penjagaanak.child.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.home.RequestAccessResult
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.policy.ChildPolicyRepository
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.policy.strictestRules
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.TimeGrant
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

/**
 * Asal aturan yang berlaku di perangkat ini.
 *
 * `LocalDefault` berarti launcher memakai daftar awal bawaan karena aturan dari
 * orang tua belum pernah diterima — bukan berarti "tidak ada aturan".
 */
enum class PolicySource {
    Unknown,
    Server,
    OfflineCache,
    LocalDefault,

    /**
     * Hubungan dengan akun orang tua sudah tidak berlaku (token perangkat ditolak
     * server). Berbeda dari [LocalDefault]: di sini perangkat **pernah** terhubung,
     * jadi memakai daftar awal bawaan akan membuka aplikasi yang mungkin sudah
     * diblokir orang tua. Karena itu tidak ada aplikasi yang ditampilkan.
     */
    PairingExpired,
}

data class LauncherUiState(
    val childName: String? = null,
    val dateLabel: String = "",
    val apps: List<LauncherApp> = emptyList(),
    val usageTodayMs: Long = 0,
    val dailyLimitMs: Long = DEFAULT_DAILY_LIMIT_MS,
    val requestState: RequestState = RequestState.IDLE,
    /** Terisi bila aplikasi belum pernah memuat daftar (mis. izin tidak ada). */
    val appsLoadFailed: Boolean = false,
    /**
     * Asal aturan yang sedang dipakai. Ditampilkan kepada orang tua agar tidak
     * mengira aturan dari server sudah berlaku padahal belum pernah diterima.
     */
    val policySource: PolicySource = PolicySource.Unknown,
    /** Versi aturan dari server; 0 = belum pernah menerima. */
    val policyVersion: Int = 0,
    /**
     * `true` bila [dailyLimitMs] adalah nilai bawaan aplikasi.
     *
     * Batas harian belum bisa diatur orang tua (Fase 3). Tanpa penanda ini, layar
     * anak menampilkan "1 jam tersisa" seolah itu keputusan orang tua — klaim yang
     * belum benar (Larangan L8).
     */
    val dailyLimitIsDefault: Boolean = true,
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
    private val policyRepository: ChildPolicyRepository,
    private val pairingRepository: ChildPairingRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LauncherUiState(dateLabel = todayLabel()))
    val state: StateFlow<LauncherUiState> = _state.asStateFlow()

    /** Aturan yang sedang berlaku. Awalnya paling ketat sampai server menjawab. */
    private var rules: PolicyRules = strictestRules()
    private var grants: List<TimeGrant> = emptyList()

    init {
        observeUsage()
        observeProfile()
        loadPolicyThenApps()
    }

    /**
     * Ambil aturan dari server, lalu saring aplikasi.
     *
     * Urutan ini penting: menyaring lebih dulu dengan aturan bawaan akan
     * menampilkan aplikasi yang sebenarnya sudah diblokir orang tua, lalu
     * menghilangkannya sekejap kemudian.
     */
    private fun loadPolicyThenApps() {
        viewModelScope.launch {
            when (val result = policyRepository.activePolicy(refresh = true)) {
                is LoadResult.Success -> {
                    rules = result.data.rules
                    grants = result.data.grants
                    _state.update {
                        it.copy(
                            policySource = if (result.data.isFromServer) {
                                PolicySource.Server
                            } else {
                                PolicySource.OfflineCache
                            },
                            policyVersion = result.data.version,
                        )
                    }
                }
                is LoadResult.Failure -> {
                    grants = emptyList()
                    if (pairingRepository.isPaired()) {
                        // Belum pernah menerima aturan, tetapi perangkat masih
                        // terhubung: pakai daftar awal, dan katakan terus terang
                        // bahwa sumbernya bukan dari orang tua.
                        rules = LauncherFilter.defaultRules()
                        _state.update { it.copy(policySource = PolicySource.LocalDefault) }
                    } else {
                        // Token perangkat ditolak server. Memakai daftar awal bawaan
                        // di sini akan membuka aplikasi yang mungkin sudah diblokir
                        // orang tua — jadi tidak ada yang dibuka sampai HP ini
                        // dihubungkan ulang.
                        rules = strictestRules()
                        _state.update { it.copy(policySource = PolicySource.PairingExpired) }
                    }
                }
            }
            loadApps()
        }
    }

    private fun loadApps() {
        val installed = appsReader.launchable()
        val allowed = LauncherFilter.allowed(installed, rules = rules, grants = grants)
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

    /**
     * Muat ulang aturan lalu aplikasi (dipanggil saat resume).
     *
     * Orang tua bisa mengubah aturan kapan saja; tanpa memuat ulang, perubahan itu
     * baru terlihat setelah aplikasi dibuka dari awal.
     */
    fun refresh() {
        _state.update { it.copy(dateLabel = todayLabel()) }
        loadPolicyThenApps()
    }

    private fun todayLabel(): String =
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("id", "ID")))
}
