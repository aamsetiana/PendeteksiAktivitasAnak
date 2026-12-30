package id.penjagaanak.child.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.penjagaanak.core.data.heartbeat.DeviceHeartbeat
import id.penjagaanak.core.data.heartbeat.HeartbeatResult
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.RequestAccessResult
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.policy.ChildPolicyRepository
import id.penjagaanak.core.data.policy.strictestRules
import id.penjagaanak.core.data.usage.UsageClock
import id.penjagaanak.core.data.usage.UsageTracker
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

/** Aplikasi yang sedang diblokir, beserta sebabnya (FR-06). */
data class BlockedApp(
    val packageName: String,
    val label: String,
    val title: String,
    val reason: String,
    /**
     * Batas waktu yang membuat aplikasi ini terkunci, `null` bila sebabnya bukan
     * batas waktu (mis. diblokir orang tua atau jadwal).
     *
     * Disimpan di sini, bukan dibaca dari state launcher, karena state itu memuat
     * batas harian **perangkat** dan total pemakaian **semua aplikasi** — bukan
     * angka yang menentukan aplikasi ini terkunci.
     */
    val limitMs: Long? = null,
    /** Pemakaian yang dibandingkan dengan [limitMs]; hanya bermakna bila [limitMs] ada. */
    val usageMs: Long = 0L,
    /**
     * `true` bila [limitMs] adalah batas **total semua aplikasi** (bukan batas
     * aplikasi ini). Layar blokir menyebut "Batas semua aplikasi" agar anak dan
     * orang tua tidak mengira aplikasi ini punya batas sendiri.
     */
    val limitIsTotal: Boolean = false,
)

data class LauncherUiState(
    val childName: String? = null,
    val dateLabel: String = "",
    /** Ikon yang tampil. Aplikasi `LIMITED` yang waktunya habis tetap tampil. */
    val apps: List<LauncherApp> = emptyList(),
    /** Paket yang sedang terkunci dan sebabnya; `null` = tidak ada layar blokir. */
    val blocked: BlockedApp? = null,
    /**
     * Paket yang **baru saja** diizinkan orang tua dan menunggu dibuka.
     *
     * Layar blokir bisa sedang tampil saat orang tua menyetujui permintaan. Tanpa
     * jalan ini, izin sudah masuk tetapi anak tetap melihat "sedang dikunci" dan
     * mengira permintaannya tidak pernah dibaca — ia harus keluar layar dan menekan
     * ikon lagi untuk tahu.
     *
     * Dibuka lewat `LaunchedEffect` di layar, lalu dikosongkan (`consumeOpenRequest`),
     * supaya tidak membuka aplikasi berulang setiap kali layar digambar ulang.
     */
    val openRequested: String? = null,
    val usageTodayMs: Long = 0,
    /**
     * Batas pemakaian **total semua aplikasi** per hari dari orang tua; `null` =
     * orang tua belum menetapkannya.
     *
     * **Mengapa boleh `null`:** angka bawaan di sisi klien berarti launcher
     * menampilkan "1 jam tersisa" untuk batas yang tidak pernah dipilih orang tua
     * — dan angka itu tidak pernah ditegakkan (Larangan L8). Tanpa batas, layar
     * hanya menyebut pemakaian apa adanya.
     */
    val dailyLimitMs: Long? = null,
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
    /** Jadwal yang sedang aktif saat ini agar anak paham alasan aturan berlaku. */
    val activeSchedule: ActiveScheduleInfo? = null,
) {
    /** Sisa waktu bermain; `null` bila orang tua belum menetapkan batas total. */
    val remainingMs: Long?
        get() = dailyLimitMs?.let { (it - usageTodayMs).coerceAtLeast(0) }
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
    private val heartbeat: DeviceHeartbeat,
    private val clock: UsageClock,
) : ViewModel() {

    private val _state = MutableStateFlow(LauncherUiState(dateLabel = todayLabel()))
    val state: StateFlow<LauncherUiState> = _state.asStateFlow()

    /** Aturan yang sedang berlaku. Awalnya paling ketat sampai server menjawab. */
    private var rules: PolicyRules = strictestRules()
    private var grants: List<TimeGrant> = emptyList()

    /**
     * Pemakaian per aplikasi hari ini.
     *
     * Disimpan terpisah dari state karena dipakai saat mengevaluasi ikon yang
     * ditekan — bukan hanya saat menggambar daftar.
     */
    private var usageByPackage: Map<String, Long> = emptyMap()

    /**
     * Daftar aplikasi terpasang, dibaca sekali.
     *
     * `PackageManager` dipanggil ulang setiap kali pemakaian berubah bila tidak
     * disimpan — dan itu terjadi terus-menerus selama anak memakai HP.
     */
    private var installedApps: List<LauncherApp>? = null

    /** Tugas polling aturan; `null` = tidak sedang berjalan. */
    private var pollJob: Job? = null

    /**
     * Tugas yang menunggu saat grant terdekat habis.
     *
     * Dipisah dari [pollJob] karena artinya berbeda: polling menarik aturan dari
     * server (bisa gagal karena jaringan), sedangkan ini murni soal waktu dan
     * harus tetap berjalan walau jaringan sedang putus.
     */
    private var grantExpiryJob: Job? = null

    /**
     * Tugas satu kali jalan yang menyegarkan indikator dan daftar aplikasi tepat
     * saat jadwal mulai atau berakhir, juga saat jaringan sedang putus.
     */
    private var scheduleBoundaryJob: Job? = null

    /**
     * Pengunci satu putaran muat aturan.
     *
     * Resume layar dan polling bisa memicu muat aturan bersamaan. Tanpa kunci,
     * dua permintaan berjalan paralel dan jawaban yang datang terakhir — bisa
     * yang paling lama — menimpa aturan yang lebih baru.
     */
    private val loadMutex = Mutex()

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
            loadPolicyOnce()
            // Laporan dikirim **setelah** aturan tersimpan, bukan di dalam
            // `loadPolicyOnce`: `applied_policy_version` dibaca dari snapshot, dan
            // mengirim lebih dulu membuat laporan berkata "0 aturan, perlindungan
            // mati" padahal aturan baru saja diterapkan. Karena laporan dibatasi
            // 10 menit, angka salah itu akan bertahan lama di HP orang tua.
            reportHeartbeat()
        }
    }

    /**
     * Satu putaran: ambil aturan, lalu saring aplikasi.
     *
     * **Mengapa `suspend`, bukan langsung meluncurkan coroutine:** polling memanggil
     * ini berulang tiap beberapa detik. Bila tiap panggilan meluncurkan coroutine
     * sendiri, permintaan bisa menumpuk saat jaringan lambat — dan jawaban lama
     * yang datang belakangan bisa menimpa aturan yang lebih baru.
     */
    private suspend fun loadPolicyOnce() = loadMutex.withLock {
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
                        // Batas total berasal dari aturan orang tua — bukan angka
                        // bawaan. `null` berarti belum ditetapkan dan ditampilkan
                        // apa adanya.
                        dailyLimitMs = result.data.rules.dailyLimitMs,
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
                    _state.update {
                        it.copy(
                            policySource = PolicySource.LocalDefault,
                            // Daftar awal tidak memuat batas total: jangan mengarang.
                            dailyLimitMs = null,
                        )
                    }
                } else {
                    // Token perangkat ditolak server. Memakai daftar awal bawaan
                    // di sini akan membuka aplikasi yang mungkin sudah diblokir
                    // orang tua — jadi tidak ada yang dibuka sampai HP ini
                    // dihubungkan ulang.
                    rules = strictestRules()
                    _state.update {
                        it.copy(
                            policySource = PolicySource.PairingExpired,
                            dailyLimitMs = null,
                        )
                    }
                }
            }
        }
        scheduleGrantExpiry()
        scheduleNextScheduleBoundary()
        loadApps()
        refreshBlockedApp()
    }

    /**
     * Saring ulang ikon tepat saat grant terdekat habis.
     *
     * **Mengapa perlu timer, bukan hanya menunggu polling:** polling aturan
     * berjeda 5 detik dan bisa gagal saat jaringan putus, sedangkan grant punya
     * batas waktu mutlak. Tanpa timer ini, ikon yang izinnya sudah habis masih
     * tampak bisa dibuka sampai polling berikutnya berhasil (FR-07 AC3).
     *
     * Timer ini hanya menyegarkan tampilan; penegakan sebenarnya ada di
     * [openApp], yang mengevaluasi grant pada saat ikon ditekan.
     *
     * Satu kali jalan, bukan loop: bila jam perangkat dimundurkan sehingga grant
     * ternyata masih berlaku, pemuatan aturan berikutnya (tiap 5 detik) akan
     * menjadwalkan ulang timer ini dengan sisa waktu yang benar.
     */
    private fun scheduleGrantExpiry() {
        grantExpiryJob?.cancel()
        val nowMs = clock.nowMs()
        val nextExpiryMs = grants
            .map { it.expiresAt.toEpochMilli() }
            .filter { it > nowMs }
            .minOrNull()
            ?: return

        grantExpiryJob = viewModelScope.launch {
            // Minimal 1 ms: `delay(0)` akan langsung bangun tanpa jeda bila jam
            // perangkat tepat di detik kedaluwarsa.
            delay((nextExpiryMs - nowMs).coerceAtLeast(1L))
            loadApps()
            refreshBlockedApp()
        }
    }

    /**
     * Segarkan indikator jadwal dan daftar ikon tepat saat jadwal mulai atau berakhir.
     *
     * Satu kali jalan (bukan loop) agar tidak memicu pengulangan tanpa batas pada
     * coroutine test yang memakai waktu virtual; pemuatan aturan berikutnya akan
     * menjadwalkan ulang batas selanjutnya.
     */
    private fun scheduleNextScheduleBoundary() {
        scheduleBoundaryJob?.cancel()
        val delayMs = ActiveScheduleResolver.nextBoundaryDelayMs(
            schedules = rules.schedules,
            now = now(),
            zone = clock.zone(),
        ) ?: return

        scheduleBoundaryJob = viewModelScope.launch {
            delay(delayMs)
            loadApps()
            refreshBlockedApp()
        }
    }

    /** Waktu sekarang menurut [clock]; satu-satunya sumber waktu di kelas ini. */
    private fun now(): Instant = Instant.ofEpochMilli(clock.nowMs())

    /**
     * Lapor diri ke server bahwa perangkat ini masih hidup.
     *
     * **Mengapa di sini:** launcher adalah satu-satunya tempat di HP anak yang
     * pasti berjalan selama perangkat dipakai, dan ia sudah menarik aturan tiap
     * 5 detik — jadi tidak perlu WorkManager yang belum ada. Tanpa laporan,
     * `last_seen` di server membeku di waktu pairing dan cron server menandai
     * perangkat hidup sebagai offline.
     *
     * Frekuensi dibatasi di [DeviceHeartbeat] (10 menit), bukan di sini, agar
     * pemanggilan tiap 5 detik tidak membebani jaringan.
     */
    private suspend fun reportHeartbeat() {
        when (val result = heartbeat.send()) {
            is HeartbeatResult.Sent -> {
                // Server memberi tahu versi aturan terkini. Bila lebih baru dari
                // yang sedang dipakai, tarik sekarang juga — laporan ini jadi
                // pemicu, sama seperti `policy_version` di respons `/events/batch`
                // (API.md §3).
                if (result.policyVersion > _state.value.policyVersion) {
                    loadPolicyOnce()
                }
            }
            // Ditolak server: hubungan mungkin sudah dicabut. Aturan tetap ditarik
            // lewat jalur biasa, yang menangani 401 secara eksplisit.
            HeartbeatResult.Rejected,
            HeartbeatResult.NotPaired,
            HeartbeatResult.Offline,
            HeartbeatResult.Throttled,
            -> Unit
        }
    }

    /**
     * Evaluasi ulang aplikasi yang sedang tampil di layar blokir.
     *
     * Dipanggil setiap aturan dimuat ulang (termasuk polling tiap 5 detik). Bila
     * orang tua menyetujui permintaan, layar blokir harus hilang sendiri dan
     * aplikasinya terbuka — bukan menunggu anak menekan ikon lagi.
     */
    private fun refreshBlockedApp() {
        val blocked = _state.value.blocked ?: return
        val result = LauncherFilter.evaluate(
            packageName = blocked.packageName,
            rules = rules,
            grants = grants,
            usageTodayMs = usageByPackage[blocked.packageName] ?: 0L,
            totalUsageTodayMs = _state.value.usageTodayMs,
            now = now(),
            zone = clock.zone(),
        )

        if (result.decision == id.penjagaanak.core.policy.Decision.BLOCK) {
            // Masih terkunci, tetapi sebabnya bisa berubah (mis. izin sementara
            // kedaluwarsa lalu menjadi "waktu bermain habis"). Judul yang basi
            // membuat anak salah paham.
            val text = blockReasonText(result.reason)
            val waktu = blockedTimeFacts(
                reason = result.reason,
                packageName = blocked.packageName,
                rules = rules,
                usageByPackage = usageByPackage,
                totalUsageTodayMs = _state.value.usageTodayMs,
            )
            val baru = blocked.copy(
                title = text.title,
                reason = text.reason,
                limitMs = waktu.limitMs,
                usageMs = waktu.usageMs,
                limitIsTotal = waktu.limitIsTotal,
            )
            if (baru != blocked) {
                _state.update { it.copy(blocked = baru) }
            }
            return
        }

        // Sudah boleh: tutup layar blokir, catat pemakaian, lalu minta layar
        // membuka aplikasinya.
        viewModelScope.launch {
            runCatching {
                usageTracker.reportForeground(blocked.packageName, System.currentTimeMillis())
            }
        }
        _state.update {
            it.copy(
                blocked = null,
                requestState = RequestState.IDLE,
                openRequested = blocked.packageName,
            )
        }
    }

    /** Layar sudah membuka aplikasi yang diminta; kosongkan agar tidak berulang. */
    fun consumeOpenRequest() {
        _state.update { it.copy(openRequested = null) }
    }

    private fun loadApps() {
        val currentNow = now()
        val currentZone = clock.zone()
        val installed = installedApps ?: appsReader.launchable().also { installedApps = it }
        val entries = LauncherFilter.entries(
            installed = installed,
            rules = rules,
            grants = grants,
            usageByPackage = usageByPackage,
            totalUsageTodayMs = _state.value.usageTodayMs,
            now = currentNow,
            zone = currentZone,
        )
        val activeSchedule = ActiveScheduleResolver.resolve(rules, currentNow, currentZone)
        _state.update {
            it.copy(
                // Aplikasi LIMITED yang waktunya habis tetap tampil supaya anak
                // bisa melihat sebabnya dan meminta tambahan waktu (FR-06/FR-07).
                apps = entries.map { entry -> entry.app },
                // Daftar kosong padahal perangkat punya aplikasi = kemungkinan izin
                // belum aktif. Tampilkan pesan yang bisa ditindaklanjuti.
                appsLoadFailed = installed.isEmpty(),
                activeSchedule = activeSchedule,
            )
        }
    }

    /**
     * Anak menekan satu ikon.
     *
     * Keputusan diambil **saat ditekan**, bukan dari daftar yang sudah digambar:
     * aturan bisa berubah (atau waktu bisa habis) setelah layar digambar, dan
     * membuka aplikasi dari daftar lama berarti aturan orang tua tidak ditegakkan.
     *
     * Bila terkunci, layar blokir ditampilkan dengan sebab yang sebenarnya; bila
     * boleh, [onOpen] dipanggil dan pemakaian mulai dicatat.
     */
    fun openApp(packageName: String, label: String, onOpen: (String) -> Unit) {
        val result = LauncherFilter.evaluate(
            packageName = packageName,
            rules = rules,
            grants = grants,
            usageTodayMs = usageByPackage[packageName] ?: 0L,
            totalUsageTodayMs = _state.value.usageTodayMs,
            now = now(),
            zone = clock.zone(),
        )

        if (result.decision == id.penjagaanak.core.policy.Decision.BLOCK) {
            val text = blockReasonText(result.reason)
            val waktu = blockedTimeFacts(
                reason = result.reason,
                packageName = packageName,
                rules = rules,
                usageByPackage = usageByPackage,
                totalUsageTodayMs = _state.value.usageTodayMs,
            )
            _state.update {
                it.copy(
                    blocked = BlockedApp(
                        packageName = packageName,
                        label = label,
                        title = text.title,
                        reason = text.reason,
                        // Angka yang benar-benar membuat ikon ini terkunci.
                        limitMs = waktu.limitMs,
                        usageMs = waktu.usageMs,
                        limitIsTotal = waktu.limitIsTotal,
                    ),
                    // Kabar permintaan milik aplikasi sebelumnya tidak boleh ikut
                    // tampil: anak akan membaca "sudah terkirim" untuk aplikasi
                    // yang belum pernah ia mintakan izin.
                    requestState = RequestState.IDLE,
                )
            }
            return
        }

        // Catat pemakaian sebelum aplikasi dibuka. Tanpa ini, "waktu bermain
        // terpakai" selalu 0 menit: batas waktu tidak pernah tercapai dan orang
        // tua melihat angka yang tidak nyata (Larangan L8).
        viewModelScope.launch {
            runCatching { usageTracker.reportForeground(packageName, System.currentTimeMillis()) }
        }
        onOpen(packageName)
    }

    /** Tutup layar blokir dan kembali ke launcher (FR-06 AC3). */
    fun dismissBlock() {
        _state.update { it.copy(blocked = null, requestState = RequestState.IDLE) }
        // Aturan atau waktu bisa berubah selama layar blokir tampil.
        loadApps()
    }

    private fun observeUsage() {
        viewModelScope.launch {
            usageTracker.todayTotal().collect { total ->
                _state.update {
                    it.copy(
                        usageTodayMs = total,
                        // Tanggal di header ikut diperbarui. Tanpa ini launcher yang
                        // dibiarkan menyala semalaman masih menulis "Sabtu" padahal
                        // harinya sudah Minggu — dan "waktu bermain terpakai" yang
                        // kembali ke nol tampak seperti kesalahan.
                        dateLabel = todayLabel(),
                    )
                }
            }
        }
        viewModelScope.launch {
            usageTracker.todayByApp().collect { perApp ->
                usageByPackage = perApp.associate { it.packageName to it.totalMs }
                // Batas per aplikasi bisa baru tercapai sekarang; perbarui daftar
                // agar ikon yang waktunya habis tidak tampak masih bisa dibuka.
                loadApps()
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

    /** Minta izin untuk aplikasi yang sedang diblokir (FR-06 AC2). */
    fun requestAccessForBlocked() {
        val blocked = _state.value.blocked ?: return
        if (_state.value.requestState == RequestState.SENDING) return
        _state.update { it.copy(requestState = RequestState.SENDING) }
        viewModelScope.launch {
            val result = requestRepository.requestExtraTime(
                reason = "Minta izin membuka ${blocked.label}",
                targetPackage = blocked.packageName,
            )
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

    /**
     * Mulai menarik aturan secara berkala selagi launcher terlihat.
     *
     * FR-05 AC2 meminta perubahan dari HP orang tua berlaku **< 10 detik** saat
     * online. Sebelumnya aturan hanya dimuat saat layar kembali aktif, sehingga
     * orang tua bisa memblokir aplikasi tetapi anak masih bisa membukanya sampai
     * ia keluar-masuk launcher.
     *
     * **Mengapa polling, bukan FCM:** push butuh proyek Firebase dan kunci server
     * yang belum ada. Polling hanya memakai endpoint `/policy` yang sudah jalan,
     * dan tetap benar saat FCM gagal (RANCANGAN §3.3: pull-based dengan notifikasi).
     * Bila FCM ditambahkan nanti, ini tetap berguna sebagai jaring pengaman.
     *
     * [POLL_INTERVAL_MS] sengaja di bawah 10 detik agar batas itu terpenuhi dengan
     * margin, tanpa membebani server: satu permintaan ringan per 5 detik hanya
     * selama launcher tampil.
     */
    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                // Hubungan sudah dicabut: tidak ada gunanya terus bertanya, dan
                // setiap percobaan hanya menghasilkan galat.
                if (_state.value.policySource == PolicySource.PairingExpired) break
                loadPolicyOnce()
            }
        }
    }

    /** Hentikan polling saat launcher tidak terlihat. */
    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    override fun onCleared() {
        stopPolling()
        grantExpiryJob?.cancel()
        grantExpiryJob = null
        scheduleBoundaryJob?.cancel()
        scheduleBoundaryJob = null
        super.onCleared()
    }

    private fun todayLabel(): String =
        now().atZone(clock.zone()).toLocalDate()
            .format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("id", "ID")))

    companion object {
        /**
         * Jeda antar-penarikan aturan.
         *
         * Harus **di bawah 10 detik**: itu batas FR-05 AC2 untuk perubahan aturan
         * berlaku di HP anak saat online. Diuji di `LauncherPollingTest`.
         */
        const val POLL_INTERVAL_MS: Long = 5_000L
    }
}
