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
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
 * Layar blokir dan aturan yang berubah selagi layar itu tampil (FR-06/FR-07).
 *
 * **Bug yang dijaga test ini:** anak menekan "Minta izin", orang tua menyetujui,
 * aturan baru tiba lewat polling — tetapi layar blokir tetap berkata "sedang
 * dikunci". Anak mengira permintaannya diabaikan, padahal izinnya sudah masuk.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModelBlockTest {

    private val dispatcher = StandardTestDispatcher()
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

    /** Aturan yang bisa diubah test, meniru jawaban server berikutnya. */
    private class FakePolicy(var rules: PolicyRules, var grants: List<TimeGrant> = emptyList()) :
        ChildPolicyRepository {
        var loads = 0
        override suspend fun activePolicy(refresh: Boolean): LoadResult<ActivePolicy> {
            loads++
            return LoadResult.Success(
                ActivePolicy(rules = rules, grants = grants, version = 7),
            )
        }
    }

    private fun aturan(status: RuleStatus) = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appRules = mapOf(youtube.packageName to status),
    )

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private class FakeHeartbeat : DeviceHeartbeat {
        override suspend fun send(): HeartbeatResult = HeartbeatResult.Throttled
    }

    private fun buatViewModel(policy: FakePolicy, clock: FakeUsageClock = FakeUsageClock()) =
        LauncherViewModel(
            appsReader = FakeApps(),
            usageTracker = FakeUsage(),
            profileStore = FakeProfile(),
            requestRepository = FakeRequests(),
            policyRepository = policy,
            pairingRepository = FakePairing(),
            heartbeat = FakeHeartbeat(),
            clock = clock,
        )

    @Test
    fun `aplikasi terkunci menampilkan layar blokir dengan sebab sebenarnya`() = runTest {
        val vm = buatViewModel(FakePolicy(aturan(RuleStatus.BLOCKED)))
        advanceUntilIdle()

        vm.openApp(youtube.packageName, youtube.label) { }
        advanceUntilIdle()

        val blocked = vm.state.value.blocked
        assertNotNull(blocked)
        // Diblokir orang tua, bukan "waktu bermain habis".
        assertEquals("Aplikasi ini dikunci", blocked!!.title)
        assertTrue(blocked.reason.contains("belum mengizinkan"))
    }

    @Test
    fun `izin dari orang tua menutup layar blokir sendiri`() = runTest {
        val policy = FakePolicy(aturan(RuleStatus.BLOCKED))
        val vm = buatViewModel(policy)
        advanceUntilIdle()

        vm.openApp(youtube.packageName, youtube.label) { }
        advanceUntilIdle()
        assertNotNull(vm.state.value.blocked)

        // Orang tua menyetujui: aturan berikutnya mengizinkan aplikasi ini.
        policy.rules = aturan(RuleStatus.ALLOWED)
        vm.refresh()
        advanceUntilIdle()

        assertNull("layar blokir harus hilang setelah izin masuk", vm.state.value.blocked)
        assertEquals(
            "aplikasi yang baru diizinkan harus dibuka",
            youtube.packageName,
            vm.state.value.openRequested,
        )
    }

    @Test
    fun `permintaan buka hanya sekali agar aplikasi tidak terbuka berulang`() = runTest {
        val policy = FakePolicy(aturan(RuleStatus.BLOCKED))
        val vm = buatViewModel(policy)
        advanceUntilIdle()

        vm.openApp(youtube.packageName, youtube.label) { }
        advanceUntilIdle()
        policy.rules = aturan(RuleStatus.ALLOWED)
        vm.refresh()
        advanceUntilIdle()

        vm.consumeOpenRequest()

        assertNull(vm.state.value.openRequested)
    }

    @Test
    fun `izin sementara dari orang tua membuka aplikasi yang diblokir`() = runTest {
        val policy = FakePolicy(aturan(RuleStatus.BLOCKED))
        val vm = buatViewModel(policy)
        advanceUntilIdle()

        vm.openApp(youtube.packageName, youtube.label) { }
        advanceUntilIdle()
        assertNotNull(vm.state.value.blocked)

        // "Izinkan 15 mnt": grant berbatas waktu, aturan permanen tidak berubah.
        policy.grants = listOf(
            TimeGrant(youtube.packageName, Instant.now().plusSeconds(900)),
        )
        vm.refresh()
        advanceUntilIdle()

        assertNull(vm.state.value.blocked)
        assertEquals(youtube.packageName, vm.state.value.openRequested)
    }

    @Test
    fun `sebab blokir diperbarui bila keadaannya berubah`() = runTest {
        val policy = FakePolicy(aturan(RuleStatus.BLOCKED))
        val vm = buatViewModel(policy)
        advanceUntilIdle()

        vm.openApp(youtube.packageName, youtube.label) { }
        advanceUntilIdle()
        assertEquals("Aplikasi ini dikunci", vm.state.value.blocked?.title)

        // Keadaan berubah: jam belajar dimulai, sehingga sebabnya bukan lagi
        // "dikunci orang tua" melainkan jadwal.
        policy.rules = aturan(RuleStatus.ALLOWED).copy(
            schedules = listOf(
                Schedule(
                    id = "jam-belajar",
                    name = "Jam belajar",
                    days = java.util.EnumSet.allOf(java.time.DayOfWeek::class.java),
                    startTime = java.time.LocalTime.MIDNIGHT,
                    endTime = java.time.LocalTime.of(23, 59),
                    mode = ScheduleMode.LOCK_ALL,
                ),
            ),
        )
        vm.refresh()
        advanceUntilIdle()

        // Judul lama yang basi akan membuat anak menunggu hal yang salah.
        assertNotNull(vm.state.value.blocked)
        assertEquals("Sekarang jam belajar", vm.state.value.blocked?.title)
    }
}
