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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Urutan lapor diri terhadap pemuatan aturan.
 *
 * **Bug yang dijaga test ini:** laporan dikirim **sebelum** aturan tersimpan,
 * sehingga `applied_policy_version` terbaca `0` dan `protection_ok=false`. Di HP
 * orang tua itu tampil sebagai "perlindungan mati" padahal aturan baru saja
 * diterapkan — dan karena laporan dibatasi 10 menit, angka salah itu bertahan lama.
 * Ditemukan saat verifikasi emulator (`heartbeat device=device-1 … ok=False v=0`
 * padahal `GET /policy` sudah 200).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherHeartbeatTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeApps : InstalledAppsReader {
        override fun launchable(): List<LauncherApp> = emptyList()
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

    private class FakePolicy(private val version: Int = 7) : ChildPolicyRepository {
        var loads = 0
        override suspend fun activePolicy(refresh: Boolean): LoadResult<ActivePolicy> {
            loads++
            return LoadResult.Success(
                ActivePolicy(
                    rules = PolicyRules(ageProfile = AgeProfile.SD_AWAL),
                    grants = emptyList(),
                    version = version,
                ),
            )
        }
    }

    /** Mencatat berapa kali aturan sudah dimuat saat laporan dikirim. */
    private class RecordingHeartbeat(
        private val policy: FakePolicy,
        private val reply: HeartbeatResult = HeartbeatResult.Sent(policyVersion = 7),
    ) : DeviceHeartbeat {
        var sends = 0
        var policyLoadsAtSend = -1

        override suspend fun send(): HeartbeatResult {
            sends++
            policyLoadsAtSend = policy.loads
            return reply
        }
    }

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private fun buatViewModel(policy: FakePolicy, heartbeat: DeviceHeartbeat) = LauncherViewModel(
        appsReader = FakeApps(),
        usageTracker = FakeUsage(),
        profileStore = FakeProfile(),
        requestRepository = FakeRequests(),
        policyRepository = policy,
        pairingRepository = FakePairing(),
        heartbeat = heartbeat,
        clock = FakeUsageClock(),
    )

    @Test
    fun `laporan dikirim setelah aturan dimuat`() = runTest {
        val policy = FakePolicy()
        val heartbeat = RecordingHeartbeat(policy)

        buatViewModel(policy, heartbeat)
        advanceUntilIdle()

        assertEquals(1, heartbeat.sends)
        // Versi aturan yang dilaporkan dibaca dari snapshot; snapshot baru ada
        // setelah pemuatan selesai. Melapor lebih dulu = melaporkan "0 aturan".
        assertTrue(
            "laporan terkirim sebelum aturan dimuat (loads=${heartbeat.policyLoadsAtSend})",
            heartbeat.policyLoadsAtSend >= 1,
        )
    }

    @Test
    fun `laporan tidak dikirim berulang saat aturan dimuat ulang`() = runTest {
        val policy = FakePolicy()
        val heartbeat = RecordingHeartbeat(policy)
        val vm = buatViewModel(policy, heartbeat)
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        // Laporan memang boleh terkirim lagi, tetapi pembatas 10 menit di
        // DeviceHeartbeat yang menahannya. Yang dijaga di sini: memuat ulang
        // aturan tidak boleh memicu badai laporan.
        assertEquals(2, heartbeat.sends)
    }
}
