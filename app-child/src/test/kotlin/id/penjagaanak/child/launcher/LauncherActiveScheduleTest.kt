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
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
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
import org.junit.Before
import org.junit.Test

/**
 * Integrasi indikator jadwal aktif di [LauncherViewModel] (`RANCANGAN.md` §3.6).
 *
 * Memastikan banner jadwal ikut berubah tepat di batas waktu mulai/selesai walau
 * jaringan offline (tidak menunggu polling `/policy`) dan bersih saat pairing dicabut.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherActiveScheduleTest {

    private val dispatcher = StandardTestDispatcher()
    private val scheduler: TestCoroutineScheduler get() = dispatcher.scheduler
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private val wiki = LauncherApp("org.wikipedia", "Wikipedia")

    private class FakeApps : InstalledAppsReader {
        override fun launchable(): List<LauncherApp> = listOf(LauncherApp("org.wikipedia", "Wikipedia"))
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

    private class FakePairing(var isPairedNow: Boolean = true) : ChildPairingRepository {
        override fun isPaired(): Boolean = isPairedNow
        override val paired: Flow<Boolean> = flowOf(isPairedNow)
        override suspend fun redeem(code: String, device: DeviceInfo): LoadResult<Unit> =
            LoadResult.Success(Unit)
        override suspend fun unpair() {
            isPairedNow = false
        }
    }

    private class FakeHeartbeat : DeviceHeartbeat {
        override suspend fun send(): HeartbeatResult = HeartbeatResult.Throttled
    }

    private class FakePolicy(
        var result: LoadResult<ActivePolicy>,
    ) : ChildPolicyRepository {
        override suspend fun activePolicy(refresh: Boolean): LoadResult<ActivePolicy> = result
    }

    private fun clockAt(isoInstant: String) = FakeUsageClock(
        nowMs = Instant.parse(isoInstant).toEpochMilli(),
        zoneId = zone,
        timeSource = { Instant.parse(isoInstant).toEpochMilli() + scheduler.currentTime },
    )

    private fun buatViewModel(
        policy: ChildPolicyRepository,
        pairing: ChildPairingRepository = FakePairing(),
        clock: FakeUsageClock,
    ) = LauncherViewModel(
        appsReader = FakeApps(),
        usageTracker = FakeUsage(),
        profileStore = FakeProfile(),
        requestRepository = FakeRequests(),
        policyRepository = policy,
        pairingRepository = pairing,
        heartbeat = FakeHeartbeat(),
        clock = clock,
    )

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    @Test
    fun `jadwal aktif dari aturan server mengisi state activeSchedule`() = runTest(dispatcher) {
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
            allowedPackages = setOf(wiki.packageName),
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf(wiki.packageName to RuleStatus.ALLOWED),
            schedules = listOf(belajar),
        )
        val policy = FakePolicy(LoadResult.Success(ActivePolicy(rules = rules, grants = emptyList(), version = 5)))
        val vm = buatViewModel(policy = policy, clock = clockAt("2026-12-07T11:30:00Z")) // Senin 18:30 WIB
        runCurrent()

        val active = vm.state.value.activeSchedule
        assertNotNull(active)
        assertEquals("belajar", active!!.scheduleId)
        assertEquals("Sedang jam belajar", active.title)
    }

    @Test
    fun `jadwal nonaktif tidak mengisi activeSchedule`() = runTest(dispatcher) {
        val nonaktif = Schedule(
            id = "belajar-off",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.LOCK_ALL,
            enabled = false,
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf(wiki.packageName to RuleStatus.ALLOWED),
            schedules = listOf(nonaktif),
        )
        val policy = FakePolicy(LoadResult.Success(ActivePolicy(rules = rules, grants = emptyList(), version = 5)))
        val vm = buatViewModel(policy = policy, clock = clockAt("2026-12-07T11:30:00Z"))
        runCurrent()

        assertNull(vm.state.value.activeSchedule)
    }

    @Test
    fun `indikator otomatis muncul saat jadwal mulai tanpa menunggu polling`() = runTest(dispatcher) {
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
            allowedPackages = setOf(wiki.packageName),
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf(wiki.packageName to RuleStatus.ALLOWED),
            schedules = listOf(belajar),
        )
        val policy = FakePolicy(LoadResult.Success(ActivePolicy(rules = rules, grants = emptyList(), version = 5)))
        // Mulai 17:59:00 WIB (1 menit sebelum jadwal mulai)
        val vm = buatViewModel(policy = policy, clock = clockAt("2026-12-07T10:59:00Z"))
        runCurrent()
        assertNull(vm.state.value.activeSchedule)

        // Maju 61 detik melewati 18:00 WIB tanpa memanggil refresh() / startPolling()
        advanceTimeBy(61_000L)
        runCurrent()

        assertNotNull("indikator harus muncul saat jam mulai tiba", vm.state.value.activeSchedule)
        assertEquals("belajar", vm.state.value.activeSchedule!!.scheduleId)
    }

    @Test
    fun `indikator otomatis hilang saat jadwal berakhir tanpa menunggu polling`() = runTest(dispatcher) {
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
            allowedPackages = setOf(wiki.packageName),
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf(wiki.packageName to RuleStatus.ALLOWED),
            schedules = listOf(belajar),
        )
        val policy = FakePolicy(LoadResult.Success(ActivePolicy(rules = rules, grants = emptyList(), version = 5)))
        // Mulai 19:59:00 WIB (1 menit sebelum jadwal berakhir)
        val vm = buatViewModel(policy = policy, clock = clockAt("2026-12-07T12:59:00Z"))
        runCurrent()
        assertNotNull(vm.state.value.activeSchedule)

        // Maju 61 detik melewati 20:00 WIB tanpa memanggil refresh() / startPolling()
        advanceTimeBy(61_000L)
        runCurrent()

        assertNull("indikator harus hilang saat jadwal selesai", vm.state.value.activeSchedule)
    }

    @Test
    fun `pairing kedaluwarsa mengosongkan indikator jadwal aktif`() = runTest(dispatcher) {
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf(wiki.packageName to RuleStatus.ALLOWED),
            schedules = listOf(belajar),
        )
        val pairing = FakePairing(isPairedNow = true)
        val policy = FakePolicy(LoadResult.Success(ActivePolicy(rules = rules, grants = emptyList(), version = 5)))
        val vm = buatViewModel(policy = policy, pairing = pairing, clock = clockAt("2026-12-07T11:30:00Z"))
        runCurrent()
        assertNotNull(vm.state.value.activeSchedule)

        pairing.isPairedNow = false
        policy.result = LoadResult.Failure("token dicabut")
        vm.refresh()
        runCurrent()

        assertEquals(PolicySource.PairingExpired, vm.state.value.policySource)
        assertNull(vm.state.value.activeSchedule)
    }
}
