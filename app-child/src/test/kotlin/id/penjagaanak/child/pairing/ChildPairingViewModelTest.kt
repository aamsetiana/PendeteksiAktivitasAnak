package id.penjagaanak.child.pairing

import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.remote.DeviceInfo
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Layar pairing HP anak.
 *
 * **Risiko bila salah:** HP anak masuk ke launcher padahal belum terhubung ke akun
 * mana pun. Launcher tanpa aturan menutup semua aplikasi, sehingga anak melihat HP
 * yang tidak bisa dipakai apa-apa dan orang tua tidak tahu mengapa.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChildPairingViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeRepository(
        private var nextResult: LoadResult<Unit> = LoadResult.Success(Unit),
        private val terhubung: Boolean = false,
    ) : ChildPairingRepository {
        var redeemCalls = 0
        var lastCode: String? = null

        fun willReturn(result: LoadResult<Unit>) {
            nextResult = result
        }

        override fun isPaired(): Boolean = terhubung

        override val paired: Flow<Boolean> = MutableStateFlow(terhubung)

        override suspend fun redeem(code: String, device: DeviceInfo): LoadResult<Unit> {
            redeemCalls++
            lastCode = code
            return nextResult
        }

        override suspend fun unpair() = Unit
    }

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    @Test
    fun `tombol mati sampai enam angka terisi`() {
        val vm = ChildPairingViewModel(FakeRepository())

        assertFalse(vm.state.value.canSubmit)

        vm.onCodeChange("48392")
        assertFalse(vm.state.value.canSubmit)

        vm.onCodeChange("483920")
        assertTrue(vm.state.value.canSubmit)
    }

    @Test
    fun `kode berhasil memindahkan layar ke launcher`() = runTest {
        val repo = FakeRepository(LoadResult.Success(Unit))
        val vm = ChildPairingViewModel(repo)
        var keLauncher = false

        vm.onCodeChange("483920")
        vm.submit(onPaired = { keLauncher = true })
        advanceUntilIdle()

        assertTrue(keLauncher)
        assertTrue(vm.state.value.paired)
        assertEquals("483920", repo.lastCode)
    }

    @Test
    fun `kode ditolak tidak memindahkan layar dan mengosongkan isian`() = runTest {
        val repo = FakeRepository(
            LoadResult.Failure("Kode sudah kedaluwarsa. Minta orang tua membuat kode baru."),
        )
        val vm = ChildPairingViewModel(repo)
        var keLauncher = false

        vm.onCodeChange("483920")
        vm.submit(onPaired = { keLauncher = true })
        advanceUntilIdle()

        assertFalse(keLauncher)
        assertFalse(vm.state.value.paired)
        // Dikosongkan agar orang tua bisa langsung mengetik kode baru.
        assertEquals("", vm.state.value.code)
        assertTrue(vm.state.value.error.orEmpty().contains("kedaluwarsa"))
    }

    @Test
    fun `mengetik ulang menghapus pesan galat lama`() = runTest {
        val repo = FakeRepository(LoadResult.Failure("Kode tidak ditemukan."))
        val vm = ChildPairingViewModel(repo)

        vm.onCodeChange("111111")
        vm.submit()
        advanceUntilIdle()
        assertTrue(vm.state.value.error != null)

        vm.onCodeChange("4")

        // Pesan lama tidak boleh menempel saat pengguna mulai memperbaiki kode.
        assertEquals(null, vm.state.value.error)
    }

    @Test
    fun `percobaan kedua yang gagal tidak memindahkan layar`() = runTest {
        val repo = FakeRepository(LoadResult.Success(Unit))
        val vm = ChildPairingViewModel(repo)
        var berpindah = 0

        vm.onCodeChange("483920")
        vm.submit(onPaired = { berpindah++ })
        advanceUntilIdle()

        // Perangkat diputuskan lalu layar pairing muncul lagi; percobaan gagal
        // tidak boleh memakai state `paired` lama untuk masuk ke launcher.
        repo.willReturn(LoadResult.Failure("Kode tidak ditemukan."))
        vm.onCodeChange("999999")
        vm.submit(onPaired = { berpindah++ })
        advanceUntilIdle()

        assertEquals(1, berpindah)
    }

    @Test
    fun `layar pairing muncul lagi dengan isian bersih`() = runTest {
        val repo = FakeRepository(LoadResult.Success(Unit))
        val vm = ChildPairingViewModel(repo)

        vm.onCodeChange("483920")
        vm.submit()
        advanceUntilIdle()

        vm.reset()

        // Kode pairing sekali pakai. Menampilkan kode percobaan sebelumnya membuat
        // orang tua mengira kode itu masih berlaku.
        assertEquals("", vm.state.value.code)
        assertEquals(null, vm.state.value.error)
        assertFalse(vm.state.value.submitting)
    }

    @Test
    fun `kode kurang dari enam angka tidak memanggil server`() = runTest {
        val repo = FakeRepository()
        val vm = ChildPairingViewModel(repo)

        vm.onCodeChange("483")
        vm.submit()
        advanceUntilIdle()

        assertEquals(0, repo.redeemCalls)
    }
}
