package id.penjagaanak.parent.home

import id.penjagaanak.core.data.home.AppUsage
import id.penjagaanak.core.data.home.ChildDeviceStatus
import id.penjagaanak.core.data.home.DailyActivity
import id.penjagaanak.core.data.home.HomeRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.data.local.ParentProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Beranda orang tua.
 *
 * **Risiko bila salah:** data milik akun sebelumnya tetap tampil setelah "Keluar",
 * atau kartu status mengklaim perlindungan yang belum berjalan. Keduanya membuat
 * orang tua mengambil keputusan dari informasi yang bukan miliknya / belum benar.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeHomeRepository(
        profile: ParentProfile = ParentProfile(),
        private val requests: List<PendingRequest> = emptyList(),
        private val deviceCount: Int? = null,
        private val lastSeenAt: String? = null,
        /** `true` = server tidak mengenal profil anak ini. */
        private val childUnknown: Boolean = false,
        private val protectionOk: Boolean? = null,
    ) : HomeRepository {
        val profileFlow = MutableStateFlow(profile)
        override val profile: Flow<ParentProfile> = profileFlow
        var requestsCalls = 0
        var deviceCountCalls = 0

        override suspend fun pendingRequests(): LoadResult<List<PendingRequest>> {
            requestsCalls++
            return LoadResult.Success(requests)
        }

        override suspend fun dailyActivity(
            childId: String,
            day: String,
        ): LoadResult<DailyActivity?> = LoadResult.Success(
            DailyActivity(totalMs = 60_000L, byApp = listOf(AppUsage("com.whatsapp", 60_000L))),
        )

        override suspend fun deviceStatus(childId: String): LoadResult<ChildDeviceStatus?> {
            deviceCountCalls++
            if (childUnknown) return LoadResult.Success(null)
            return LoadResult.Success(
                ChildDeviceStatus(
                    deviceCount = deviceCount,
                    lastSeenAt = lastSeenAt,
                    protectionOk = protectionOk,
                ),
            )
        }

        override suspend fun decide(
            requestId: String,
            approve: Boolean,
            grantMinutes: Int?,
        ): LoadResult<Unit> = LoadResult.Success(Unit)
    }

    private fun request(id: String) = PendingRequest(
        id = id,
        targetType = "app",
        target = "com.whatsapp",
        reason = "tugas",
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
    fun `keluar mengosongkan data milik akun sebelumnya`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            requests = listOf(request("r1")),
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.state.value.requests is Section.Ready)

        // "Keluar" menghapus profil lokal; aliran profil mengirim keadaan kosong.
        repo.profileFlow.value = ParentProfile()
        advanceUntilIdle()

        // Orang tua berikutnya tidak boleh melihat permintaan izin akun lain.
        assertNull(vm.state.value.childId)
        assertFalse(vm.state.value.isPaired)
        assertEquals(Section.Loading, vm.state.value.requests)
        assertEquals(Section.Loading, vm.state.value.activity)
        assertNull(vm.state.value.pairedDeviceCount)
    }

    @Test
    fun `status perangkat dimuat dari server`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 2,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        assertEquals(2, vm.state.value.pairedDeviceCount)
        assertTrue(vm.state.value.isProtectionActive)
    }

    @Test
    fun `waktu laporan terakhir perangkat ikut dimuat`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 1,
            lastSeenAt = "2026-12-05T14:32:05Z",
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        // Heartbeat perangkat memperbarui kolom ini; tanpa ditampilkan, laporan
        // itu tidak berguna bagi orang tua.
        assertEquals("2026-12-05T14:32:05Z", vm.state.value.lastSeenAt)
    }

    @Test
    fun `laporan yang sudah basi membuat kartu tidak menyebut terlindungi`() = runTest {
        // Laporan 3 jam lalu: HP anak bisa saja mati atau aplikasinya dihentikan.
        // Kartu hijau "terlindungi" untuk perangkat seperti itu adalah klaim kosong.
        val lama = java.time.Instant.now().minusSeconds(3 * 3600).toString()
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 1,
            lastSeenAt = lama,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.lastSeenIsStale)
        assertFalse(vm.state.value.isProtectionActive)
    }

    @Test
    fun `laporan baru tetap membuat kartu menyebut terlindungi`() = runTest {
        val baru = java.time.Instant.now().minusSeconds(60).toString()
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 1,
            lastSeenAt = baru,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        assertFalse(vm.state.value.lastSeenIsStale)
        assertTrue(vm.state.value.isProtectionActive)
    }

    @Test
    fun `perangkat yang belum pernah melapor tidak diberi waktu karangan`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 1,
            lastSeenAt = null,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        // "0 menit lalu" akan tampil sebagai data nyata padahal tidak ada
        // laporan sama sekali (Larangan L8).
        assertNull(vm.state.value.lastSeenAt)
    }

    @Test
    fun `profil anak yang tidak dikenal server tidak menampilkan status`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            childUnknown = true,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        assertNull(vm.state.value.pairedDeviceCount)
        assertNull(vm.state.value.lastSeenAt)
    }

    @Test
    fun `server tanpa informasi perangkat tidak dianggap nol`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = null,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        // `null` = belum diketahui; kartu memakai kalimat yang tidak mengklaim apa pun.
        assertNull(vm.state.value.pairedDeviceCount)
        assertFalse(vm.state.value.isProtectionActive)
    }

    @Test
    fun `klaim perangkat tentang izinnya ikut dimuat ke state`() = runTest {
        val baru = java.time.Instant.now().minusSeconds(60).toString()
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            deviceCount = 1,
            lastSeenAt = baru,
            protectionOk = false,
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        // Server meneruskan klaim perangkat apa adanya; ViewModel tidak boleh
        // menebaknya sendiri.
        assertEquals(false, vm.state.value.protectionOk)
        assertFalse(vm.state.value.isProtectionActive)
        assertEquals("Izin di HP anak perlu diperiksa", vm.state.value.protectionTitle)
    }

    @Test
    fun `memuat ulang tidak mengembalikan daftar ke spinner`() = runTest {
        val repo = FakeHomeRepository(
            profile = ParentProfile(childId = "child-1", childName = "Aisyah"),
            requests = listOf(request("r1")),
        )
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()

        val sebelum = vm.state.value.requests
        vm.refresh()

        // Resume terjadi setiap kali orang tua kembali dari aplikasi lain; daftar
        // yang berkedip menjadi spinner setiap saat akan terasa rusak.
        assertEquals(sebelum, vm.state.value.requests)
        advanceUntilIdle()
    }
}
