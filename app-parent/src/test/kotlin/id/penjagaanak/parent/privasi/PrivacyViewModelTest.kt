package id.penjagaanak.parent.privasi

import id.penjagaanak.core.data.consent.ConsentRecord
import id.penjagaanak.core.data.consent.ConsentStatus
import id.penjagaanak.core.data.consent.PrivacyConsentRepository
import id.penjagaanak.core.data.consent.PrivacyPolicy
import id.penjagaanak.core.data.home.LoadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Layar "Privasi & persetujuan".
 *
 * **Risiko bila salah:** layar menyatakan persetujuan "tercatat" padahal server
 * belum pernah menerimanya (melanggar UU PDP dan Larangan L8), atau orang tua
 * melihat riwayat kosong saat server hanya gagal dihubungi.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private class FakeRepo(
        var nextStatus: LoadResult<ConsentStatus> = LoadResult.Success(ConsentStatus()),
        var nextRecord: LoadResult<ConsentRecord> = LoadResult.Success(
            ConsentRecord(PrivacyPolicy.VERSION, "2026-12-29T10:00:00Z"),
        ),
    ) : PrivacyConsentRepository {
        var statusCalls = 0
        var recordCalls = 0
        override val policyVersion: String = PrivacyPolicy.VERSION

        override suspend fun record(): LoadResult<ConsentRecord> {
            recordCalls++
            return nextRecord
        }

        override suspend fun status(): LoadResult<ConsentStatus> {
            statusCalls++
            return nextStatus
        }
    }

    @Test
    fun `riwayat kosong tidak diklaim sudah menyetujui`() = runTest {
        val vm = PrivacyViewModel(FakeRepo())

        vm.startFresh()
        advanceUntilIdle()

        assertFalse(vm.state.value.recordedForAppVersion)
        assertTrue(vm.state.value.history.isEmpty())
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `riwayat yang memuat versi aplikasi dianggap tercatat`() = runTest {
        val repo = FakeRepo(
            nextStatus = LoadResult.Success(
                ConsentStatus(
                    consents = listOf(ConsentRecord(PrivacyPolicy.VERSION, "2026-12-29T10:00:00Z")),
                    serverPolicyVersion = PrivacyPolicy.VERSION,
                ),
            ),
        )
        val vm = PrivacyViewModel(repo)

        vm.startFresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.recordedForAppVersion)
        assertEquals(1, vm.state.value.history.size)
    }

    @Test
    fun `galat pemuatan tidak ditampilkan sebagai riwayat kosong`() = runTest {
        val repo = FakeRepo(nextStatus = LoadResult.Failure("Tidak dapat terhubung ke server."))
        val vm = PrivacyViewModel(repo)

        vm.startFresh()
        advanceUntilIdle()

        // Status tetap `null`: "belum tahu", bukan "belum pernah menyetujui".
        assertNull(vm.state.value.status)
        assertEquals("Tidak dapat terhubung ke server.", vm.state.value.error)
        assertFalse(vm.state.value.recordedForAppVersion)
    }

    @Test
    fun `mencatat persetujuan memuat ulang riwayat dari server`() = runTest {
        val repo = FakeRepo()
        val vm = PrivacyViewModel(repo)

        vm.startFresh()
        advanceUntilIdle()
        val sebelum = repo.statusCalls

        vm.recordConsent()
        advanceUntilIdle()

        assertEquals(1, repo.recordCalls)
        // Riwayat dimuat ulang dari server, bukan ditambah sendiri di klien:
        // waktu yang tampil harus waktu yang benar-benar dicatat server.
        assertEquals(sebelum + 1, repo.statusCalls)
        assertEquals("Persetujuan tercatat.", vm.state.value.notice)
        assertFalse(vm.state.value.recording)
    }

    @Test
    fun `pencatatan gagal tidak menampilkan pesan berhasil`() = runTest {
        val repo = FakeRepo(
            nextRecord = LoadResult.Failure("Persetujuan belum tersimpan di server."),
        )
        val vm = PrivacyViewModel(repo)

        vm.startFresh()
        advanceUntilIdle()

        vm.recordConsent()
        advanceUntilIdle()

        assertNull(vm.state.value.notice)
        assertEquals("Persetujuan belum tersimpan di server.", vm.state.value.error)
        assertFalse(vm.state.value.recording)
    }

    @Test
    fun `membuka layar ulang mengosongkan riwayat akun sebelumnya`() = runTest {
        val repo = FakeRepo(
            nextStatus = LoadResult.Success(
                ConsentStatus(consents = listOf(ConsentRecord("1", "2026-12-29T10:00:00Z"))),
            ),
        )
        val vm = PrivacyViewModel(repo)
        vm.startFresh()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.history.size)

        // Akun berganti: permintaan berikutnya gagal. Riwayat akun lama tidak
        // boleh tetap tampil sebagai milik akun baru.
        repo.nextStatus = LoadResult.Failure("Tidak dapat terhubung ke server.")
        vm.startFresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.history.isEmpty())
        assertNull(vm.state.value.status)
    }
}
