package id.penjagaanak.child.launcher

import id.penjagaanak.child.FakeUsageClock
import id.penjagaanak.core.data.heartbeat.DeviceHeartbeat
import id.penjagaanak.core.data.heartbeat.HeartbeatResult
import id.penjagaanak.core.data.home.ChildRequestRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.RequestAccessResult
import id.penjagaanak.core.data.local.ParentProfile
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.policy.ActivePolicy
import id.penjagaanak.core.data.policy.ChildPolicyRepository
import id.penjagaanak.core.data.remote.DeviceInfo
import id.penjagaanak.core.data.usage.AppUsageToday
import id.penjagaanak.core.data.usage.UsageTracker
import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Grant izin sementara berakhir **tepat waktu**, bukan menunggu aturan dimuat
 * ulang (FR-07 AC3).
 *
 * **Celah yang ditutup:** grant disimpan apa adanya di ViewModel dan baru
 * disaring saat `/policy` dijawab server. Bila jaringan putus — atau polling
 * tertunda — aplikasi yang izinnya sudah habis tetap bisa dibuka melewati batas
 * yang diberikan orang tua. Anak belajar bahwa batas itu tidak nyata.
 *
 * **Mengapa memakai `runCurrent()`, bukan `advanceUntilIdle()`:** timer
 * kedaluwarsa adalah tugas tertunda. `advanceUntilIdle()` melompatinya sampai
 * habis, sehingga test tidak akan pernah melihat keadaan "grant masih berlaku".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherGrantExpiryTest {

    private val dispatcher = StandardTestDispatcher()
    private val scheduler: TestCoroutineScheduler get() = dispatcher.scheduler

    /** Awal waktu test; nilai apa pun yang jauh dari epoch. */
    private val baseMs: Long = Instant.parse("2026-12-05T10:00:00Z").toEpochMilli()

    private val youtube = LauncherApp("com.google.android.youtube", "YouTube")

    private class FakeApps : InstalledAppsReader {
        override fun launchable(): List<LauncherApp> =
            listOf(LauncherApp("com.google.android.youtube", "YouTube"))
    }

    private class FakeUsage : UsageTracker {
        override fun todayTotal(): Flow<Long> = flowOf(0L)
        override fun todayByApp(): Flow<List<AppUsageToday>> = flowOf(emptyList())
        override suspend fun reportForeground(packageName: String, nowMs: Long) = Unit
        override suspend fun recordUsage(
            packageName: String,
            day: String,
            durationMs: Long,
            nowMs: Long,
        ) = Unit
    }

    private class FakeProfile : ProfileStore {
        override val profile: Flow<ParentProfile> = flowOf(ParentProfile())
        override suspend fun setDisplayName(name: String?) = Unit
        override suspend fun setChild(childId: String?, childName: String?) = Unit
        override suspend fun clear() = Unit
    }

    private class FakeRequests : ChildRequestRepository {
        override suspend fun requestExtraTime(
            reason: String?,
            targetPackage: String?,
        ): RequestAccessResult = RequestAccessResult.Sent("req-1")
    }

    private class FakePairing : ChildPairingRepository {
        override fun isPaired(): Boolean = true
        override val paired: Flow<Boolean> = flowOf(true)
        override suspend fun redeem(code: String, device: DeviceInfo): LoadResult<Unit> =
            LoadResult.Success(Unit)
        override suspend fun unpair() = Unit
    }

    private class FakeHeartbeat : DeviceHeartbeat {
        override suspend fun send(): HeartbeatResult = HeartbeatResult.Throttled
    }

    private class FakePolicy(
        private val rules: PolicyRules,
        private val grants: List<TimeGrant>,
    ) : ChildPolicyRepository {
        var loads = 0
        override suspend fun activePolicy(refresh: Boolean): LoadResult<ActivePolicy> {
            loads++
            return LoadResult.Success(ActivePolicy(rules = rules, grants = grants, version = 7))
        }
    }

    /** Aplikasi diblokir orang tua; satu-satunya alasan tampil adalah grant. */
    private fun aturan() = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appRules = mapOf(youtube.packageName to RuleStatus.BLOCKED),
    )

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    /** Jam yang ikut waktu virtual coroutine test, bukan jam dinding. */
    private fun clock() = FakeUsageClock(
        nowMs = baseMs,
        timeSource = { baseMs + scheduler.currentTime },
    )

    private fun buatViewModel(policy: ChildPolicyRepository, clock: FakeUsageClock) = LauncherViewModel(
        appsReader = FakeApps(),
        usageTracker = FakeUsage(),
        profileStore = FakeProfile(),
        requestRepository = FakeRequests(),
        policyRepository = policy,
        pairingRepository = FakePairing(),
        heartbeat = FakeHeartbeat(),
        clock = clock,
    )

    private fun policyWithGrant(expiresAtMs: Long) = FakePolicy(
        rules = aturan(),
        grants = listOf(TimeGrant(youtube.packageName, Instant.ofEpochMilli(expiresAtMs))),
    )

    @Test
    fun `aplikasi yang izinnya habis tidak bisa dibuka lagi`() = runTest(dispatcher) {
        val vm = buatViewModel(policyWithGrant(baseMs + 60_000L), clock())
        runCurrent()

        // Awalnya grant berlaku: ikon tampil.
        assertEquals(listOf(youtube.packageName), vm.state.value.apps.map { it.packageName })

        // Waktu berjalan melewati batas grant. Aturan TIDAK dimuat ulang: ini
        // meniru jaringan putus, keadaan yang paling mudah membuat celah ini lolos.
        advanceTimeBy(61_000L)
        runCurrent()

        vm.openApp(youtube.packageName, youtube.label) { }
        runCurrent()

        val blocked = vm.state.value.blocked
        assertNotNull("aplikasi harus terkunci setelah grant habis", blocked)
        // Sebabnya harus jujur: diblokir orang tua, bukan "waktu bermain habis".
        assertEquals("Aplikasi ini dikunci", blocked!!.title)
    }

    @Test
    fun `ikon yang izinnya habis hilang dari launcher tanpa menunggu polling`() = runTest(dispatcher) {
        val vm = buatViewModel(policyWithGrant(baseMs + 60_000L), clock())
        runCurrent()
        assertEquals(1, vm.state.value.apps.size)

        advanceTimeBy(61_000L)
        runCurrent()

        // Grant adalah satu-satunya alasan ikon ini tampil (aturan = BLOCKED).
        // Setelah habis, ikonnya harus hilang tanpa menunggu aturan baru.
        assertTrue(
            "ikon masih tampil setelah grant habis: ${vm.state.value.apps.map { it.packageName }}",
            vm.state.value.apps.isEmpty(),
        )
    }

    @Test
    fun `grant yang belum habis tetap membuka aplikasi`() = runTest(dispatcher) {
        val vm = buatViewModel(policyWithGrant(baseMs + 60_000L), clock())
        runCurrent()

        // Baru 30 detik dari 60 detik: masih berlaku.
        advanceTimeBy(30_000L)
        runCurrent()

        var dibuka: String? = null
        vm.openApp(youtube.packageName, youtube.label) { dibuka = it }
        runCurrent()

        assertNull(vm.state.value.blocked)
        assertEquals(youtube.packageName, dibuka)
    }

    @Test
    fun `anak yang sedang memakai aplikasi terkunci begitu grant habis`() = runTest(dispatcher) {
        val vm = buatViewModel(policyWithGrant(baseMs + 60_000L), clock())
        runCurrent()

        // Anak membuka aplikasi saat grant masih berlaku.
        advanceTimeBy(10_000L)
        vm.openApp(youtube.packageName, youtube.label) { }
        runCurrent()
        assertNull(vm.state.value.blocked)

        // Grant habis saat anak masih di dalam aplikasi.
        advanceTimeBy(55_000L)
        runCurrent()

        // Kembali ke launcher lalu menekan ikon yang sama: harus terkunci.
        vm.openApp(youtube.packageName, youtube.label) { }
        runCurrent()

        assertNotNull("ikon harus terkunci setelah grant habis", vm.state.value.blocked)
    }

    @Test
    fun `grant yang sudah lewat sejak awal tidak menjadwalkan timer tanpa henti`() = runTest(dispatcher) {
        val vm = buatViewModel(policyWithGrant(baseMs - 1L), clock())

        // Bila timer dijadwalkan untuk grant yang sudah lewat, `delay(0)` akan
        // berputar tanpa jeda dan test ini tidak akan pernah selesai.
        runCurrent()

        assertTrue(vm.state.value.apps.isEmpty())
    }
}
