package id.penjagaanak.parent.dataanak

import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.pairing.ChildProfile
import id.penjagaanak.core.data.pairing.PairingCode
import id.penjagaanak.core.data.pairing.ParentPairingRepository
import id.penjagaanak.core.data.privacy.ChildDataDeletion
import id.penjagaanak.core.data.privacy.ChildDataExport
import id.penjagaanak.core.data.privacy.ChildDataRepository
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Layar "Data anak" — hak subjek data orang tua (FR-15, UU PDP No. 27/2022).
 *
 * **Risiko bila salah:** layar menyatakan ekspor "tersimpan" padahal berkas
 * tidak pernah ditulis, atau menyatakan data "terhapus permanen" padahal
 * permintaannya gagal — orang tua berhenti mengulang dan data anak tetap
 * tersimpan (Larangan L8).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChildDataViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private class FakePairingRepo(
        var nextChildren: LoadResult<List<ChildProfile>> = LoadResult.Success(
            listOf(ChildProfile("anak-1", "Aisyah")),
        ),
    ) : ParentPairingRepository {
        var childrenCalls = 0

        override suspend fun children(): LoadResult<List<ChildProfile>> {
            childrenCalls++
            return nextChildren
        }

        override suspend fun createChild(name: String, birthYear: Int?): LoadResult<ChildProfile> =
            throw UnsupportedOperationException()

        override suspend fun createCode(childId: String): LoadResult<PairingCode> =
            throw UnsupportedOperationException()
    }

    private class FakeDataRepo(
        var nextExport: LoadResult<ChildDataExport> = LoadResult.Success(
            ChildDataExport(json = """{"format_version":1}""", fileName = "penjaga-anak-aisyah.json"),
        ),
        var nextDelete: LoadResult<ChildDataDeletion> = LoadResult.Success(
            ChildDataDeletion(
                deletedRows = mapOf("app_rules" to 3, "devices" to 1),
                deviceAccountsDeleted = 1,
                deviceAccountsFailed = 0,
            ),
        ),
    ) : ChildDataRepository {
        var exportCalls = 0
        var deleteCalls = 0
        var lastChildId: String? = null

        override suspend fun export(
            childId: String,
            childName: String?,
        ): LoadResult<ChildDataExport> {
            exportCalls++
            lastChildId = childId
            return nextExport
        }

        override suspend fun delete(childId: String): LoadResult<ChildDataDeletion> {
            deleteCalls++
            lastChildId = childId
            return nextDelete
        }
    }

    private fun vm(
        pairing: FakePairingRepo = FakePairingRepo(),
        data: FakeDataRepo = FakeDataRepo(),
    ) = ChildDataViewModel(pairing, data)

    @Test
    fun `memuat daftar memilih anak pertama secara otomatis`() = runTest {
        val pairing = FakePairingRepo(
            nextChildren = LoadResult.Success(
                listOf(ChildProfile("anak-1", "Aisyah"), ChildProfile("anak-2", "Bima")),
            ),
        )
        val vm = vm(pairing)

        vm.startFresh()
        advanceUntilIdle()

        assertEquals(2, vm.state.value.children.size)
        assertEquals("anak-1", vm.state.value.selectedChildId)
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.hasChildren)
    }

    @Test
    fun `ekspor sukses menyiapkan berkas tanpa mengklaim sudah tersimpan`() = runTest {
        val data = FakeDataRepo()
        val vm = vm(data = data)

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        advanceUntilIdle()

        assertEquals(1, data.exportCalls)
        assertEquals("anak-1", data.lastChildId)
        assertNotNull(vm.state.value.pendingExport)
        // Berkas belum ditulis ke mana pun: pesan "tersimpan" baru boleh muncul
        // setelah layar benar-benar menulisnya.
        assertNull(vm.state.value.notice)
        assertFalse(vm.state.value.exporting)
    }

    @Test
    fun `ekspor gagal tidak menyisakan berkas untuk ditulis`() = runTest {
        val data = FakeDataRepo(
            nextExport = LoadResult.Failure("Ekspor belum berhasil. Coba lagi nanti."),
        )
        val vm = vm(data = data)

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        advanceUntilIdle()

        // Tanpa `pendingExport`, layar tidak membuka pemilih berkas — orang tua
        // tidak bisa menyimpan berkas kosong sebagai "data anaknya".
        assertNull(vm.state.value.pendingExport)
        assertNull(vm.state.value.notice)
        assertEquals("Ekspor belum berhasil. Coba lagi nanti.", vm.state.value.error)
        assertFalse(vm.state.value.exporting)
    }

    @Test
    fun `ekspor yang dibatalkan tidak mengklaim berkas tersimpan`() = runTest {
        val vm = vm()

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        advanceUntilIdle()
        assertNotNull(vm.state.value.pendingExport)

        // Orang tua menekan "Batal" di pemilih berkas sistem.
        vm.exportFinished(saved = false)

        assertNull(vm.state.value.pendingExport)
        assertNull("tidak boleh mengklaim tersimpan", vm.state.value.notice)
        assertEquals(
            "Ekspor dibatalkan — tidak ada berkas yang disimpan.",
            vm.state.value.error,
        )
    }

    @Test
    fun `ekspor yang selesai menulis memberi pesan tersimpan`() = runTest {
        val vm = vm()

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        advanceUntilIdle()

        vm.exportFinished(saved = true)

        assertNull(vm.state.value.pendingExport)
        assertEquals("Berkas ekspor tersimpan.", vm.state.value.notice)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `hapus sukses memuat ulang daftar anak dari server`() = runTest {
        val pairing = FakePairingRepo()
        val data = FakeDataRepo()
        val vm = vm(pairing, data)

        vm.startFresh()
        advanceUntilIdle()
        val sebelum = pairing.childrenCalls

        // Server sudah tidak punya anak itu saat daftar dimuat ulang.
        pairing.nextChildren = LoadResult.Success(emptyList())
        vm.delete()
        advanceUntilIdle()

        assertEquals(1, data.deleteCalls)
        assertEquals("anak-1", data.lastChildId)
        // Daftar dimuat ulang dari server, bukan dihapus sendiri di klien:
        // sisa anak dan angkanya harus yang benar-benar tercatat.
        assertEquals(sebelum + 1, pairing.childrenCalls)
        assertTrue(vm.state.value.children.isEmpty())
        assertNull(vm.state.value.selectedChildId)
        assertFalse(vm.state.value.deleting)
    }

    @Test
    fun `hapus gagal tidak mengosongkan pilihan maupun mengklaim berhasil`() = runTest {
        val data = FakeDataRepo(
            nextDelete = LoadResult.Failure("Data belum terhapus. Coba lagi nanti."),
        )
        val vm = vm(data = data)

        vm.startFresh()
        advanceUntilIdle()
        vm.delete()
        advanceUntilIdle()

        assertEquals("anak-1", vm.state.value.selectedChildId)
        assertNull(vm.state.value.lastDeletion)
        assertNull("tidak boleh ada pesan berhasil", vm.state.value.notice)
        assertEquals("Data belum terhapus. Coba lagi nanti.", vm.state.value.error)
        assertFalse(vm.state.value.deleting)
    }

    @Test
    fun `akun perangkat yang gagal dihapus disebut apa adanya`() = runTest {
        val data = FakeDataRepo(
            nextDelete = LoadResult.Success(
                ChildDataDeletion(
                    deletedRows = mapOf("app_rules" to 3),
                    deviceAccountsDeleted = 0,
                    deviceAccountsFailed = 2,
                ),
            ),
        )
        val vm = vm(data = data)

        vm.startFresh()
        advanceUntilIdle()
        vm.delete()
        advanceUntilIdle()

        val notice = vm.state.value.notice.orEmpty()
        // Token perangkat yang masih hidup adalah risiko nyata; pesan yang
        // menyembunyikannya membuat orang tua mengira semuanya tuntas (L8).
        assertTrue("harus menyebut jumlah akun gagal: $notice", notice.contains("2 akun perangkat"))
        assertFalse("tidak boleh mengklaim tuntas: $notice", notice.contains("dihapus permanen."))
    }

    @Test
    fun `membuka layar ulang mengosongkan state akun sebelumnya`() = runTest {
        val pairing = FakePairingRepo()
        val data = FakeDataRepo()
        val vm = vm(pairing, data)

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        advanceUntilIdle()
        vm.delete()
        advanceUntilIdle()
        assertNotNull(vm.state.value.lastDeletion)

        // Akun berganti: permintaan berikutnya gagal. Anak dan hasil tindakan
        // akun lama tidak boleh tetap tampil sebagai milik akun baru.
        pairing.nextChildren = LoadResult.Failure("Tidak dapat terhubung ke server.")
        vm.startFresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.children.isEmpty())
        assertNull(vm.state.value.selectedChildId)
        assertNull(vm.state.value.lastDeletion)
        assertNull(vm.state.value.pendingExport)
    }

    @Test
    fun `anak terpilih yang sudah tidak ada diganti anak pertama daftar`() = runTest {
        val pairing = FakePairingRepo(
            nextChildren = LoadResult.Success(
                listOf(ChildProfile("anak-1", "Aisyah"), ChildProfile("anak-2", "Bima")),
            ),
        )
        val vm = vm(pairing)

        vm.startFresh()
        advanceUntilIdle()
        vm.selectChild("anak-2")
        assertEquals("anak-2", vm.state.value.selectedChildId)

        // Anak yang dipilih dihapus dari perangkat lain.
        pairing.nextChildren = LoadResult.Success(listOf(ChildProfile("anak-1", "Aisyah")))
        vm.startFresh()
        advanceUntilIdle()

        assertEquals("anak-1", vm.state.value.selectedChildId)
    }

    @Test
    fun `menghapus anak terakhir tetap menyisakan pesan hasil untuk ditampilkan`() = runTest {
        val pairing = FakePairingRepo()
        val data = FakeDataRepo()
        val vm = vm(pairing, data)

        vm.startFresh()
        advanceUntilIdle()
        pairing.nextChildren = LoadResult.Success(emptyList())
        vm.delete()
        advanceUntilIdle()

        // Daftar kini kosong. Bila pesan hasil ikut hilang, orang tua tidak
        // pernah tahu apakah penghapusan berhasil atau gagal.
        assertTrue(vm.state.value.children.isEmpty())
        assertNotNull(vm.state.value.lastDeletion)
        assertTrue(vm.state.value.notice.orEmpty().contains("dihapus permanen"))
    }

    @Test
    fun `memilih anak lain menghapus angka penghapusan anak sebelumnya`() = runTest {
        val pairing = FakePairingRepo(
            nextChildren = LoadResult.Success(
                listOf(ChildProfile("anak-1", "Aisyah"), ChildProfile("anak-2", "Bima")),
            ),
        )
        val vm = vm(pairing)

        vm.startFresh()
        advanceUntilIdle()
        vm.delete()
        advanceUntilIdle()
        assertNotNull(vm.state.value.lastDeletion)

        vm.selectChild("anak-2")

        // Angka "4 baris terhapus" milik Aisyah tidak boleh terbaca sebagai
        // milik Bima yang belum pernah dihapus.
        assertNull(vm.state.value.lastDeletion)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `tindakan diabaikan saat belum ada anak terpilih`() = runTest {
        val pairing = FakePairingRepo(nextChildren = LoadResult.Success(emptyList()))
        val data = FakeDataRepo()
        val vm = vm(pairing, data)

        vm.startFresh()
        advanceUntilIdle()
        vm.export()
        vm.delete()
        advanceUntilIdle()

        assertEquals(0, data.exportCalls)
        assertEquals(0, data.deleteCalls)
        assertFalse(vm.state.value.busy)
    }
}
