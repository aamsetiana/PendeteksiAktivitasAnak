package id.penjagaanak.parent.auth

import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.auth.AuthResult
import id.penjagaanak.core.data.auth.AuthSession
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
 * Layar masuk orang tua.
 *
 * **Risiko bila salah:** pengguna bisa masuk tanpa menyetujui kebijakan privasi
 * (melanggar FR-01 AC3), atau layar tidak berpindah setelah masuk berhasil
 * sehingga orang tua mengira aplikasi rusak.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    /** Repository tiruan: cukup mengembalikan hasil yang sudah ditentukan. */
    private class FakeAuthRepository(
        private var nextResult: AuthResult = AuthResult.Failure("belum diatur"),
        private val signedIn: Boolean = false,
    ) : AuthRepository {
        var signInCalls = 0
        var signedOut = false

        fun willReturn(result: AuthResult) {
            nextResult = result
        }

        override fun isSignedIn(): Boolean = signedIn
        override suspend fun signIn(email: String, password: String): AuthResult {
            signInCalls++
            return nextResult
        }

        override suspend fun signUp(email: String, password: String): AuthResult {
            signInCalls++
            return nextResult
        }

        override suspend fun refreshIfNeeded(): Boolean = true
        override suspend fun signOut() {
            signedOut = true
        }
    }

    /** Pencatatan persetujuan tiruan: berhasil secara bawaan. */
    private class FakeConsentRepository(
        var nextResult: LoadResult<ConsentRecord> = LoadResult.Success(
            ConsentRecord(policyVersion = PrivacyPolicy.VERSION, consentedAtIso = "2026-12-29T10:00:00Z"),
        ),
    ) : PrivacyConsentRepository {
        var recordCalls = 0
        override val policyVersion: String = PrivacyPolicy.VERSION

        override suspend fun record(): LoadResult<ConsentRecord> {
            recordCalls++
            return nextResult
        }

        override suspend fun status(): LoadResult<ConsentStatus> =
            LoadResult.Success(ConsentStatus())
    }

    @Before
    fun siapkan() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun bersihkan() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: FakeAuthRepository,
        consent: FakeConsentRepository = FakeConsentRepository(),
    ) = SignInViewModel(repository, consent)

    @Test
    fun `tombol mati sebelum persetujuan privasi dicentang`() {
        val vm = viewModel(FakeAuthRepository())
        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")

        // FR-01 AC3: tanpa persetujuan, aplikasi tidak boleh dipakai.
        assertFalse(vm.state.value.canSubmit)

        vm.onConsentChange(true)

        assertTrue(vm.state.value.canSubmit)
    }

    @Test
    fun `submit diabaikan bila persetujuan belum dicentang`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val vm = viewModel(repo)
        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")

        vm.submit()
        advanceUntilIdle()

        // Tidak ada permintaan ke server: persetujuan adalah syarat, bukan hiasan.
        assertEquals(0, repo.signInCalls)
        assertFalse(vm.state.value.signedIn)
    }

    @Test
    fun `masuk berhasil memberi tahu layar induk`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val vm = viewModel(repo)
        var berpindah = false

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.submit(onSuccess = { berpindah = true })
        advanceUntilIdle()

        assertTrue(berpindah)
        assertTrue(vm.state.value.signedIn)
        // Sandi tidak boleh tertinggal di state setelah dipakai.
        assertEquals("", vm.state.value.password)
    }

    @Test
    fun `masuk gagal menampilkan pesan dan tidak berpindah`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Failure("Email atau sandi salah."))
        val vm = viewModel(repo)
        var berpindah = false

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-salah-panjang")
        vm.onConsentChange(true)
        vm.submit(onSuccess = { berpindah = true })
        advanceUntilIdle()

        assertFalse(berpindah)
        assertEquals("Email atau sandi salah.", vm.state.value.error)
        // Sandi dipertahankan agar pengguna bisa memperbaiki salah ketik.
        assertEquals("sandi-salah-panjang", vm.state.value.password)
    }

    @Test
    fun `pendaftaran yang perlu konfirmasi email tidak dianggap berhasil`() = runTest {
        val repo = FakeAuthRepository(AuthResult.NeedsEmailConfirmation)
        val vm = viewModel(repo)
        var berpindah = false

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.switchMode(AuthMode.DAFTAR)
        vm.submit(onSuccess = { berpindah = true })
        advanceUntilIdle()

        // Belum bisa memakai aplikasi: jangan berpindah layar.
        assertFalse(berpindah)
        assertFalse(vm.state.value.signedIn)
        // Mode kembali ke MASUK supaya pengguna bisa masuk setelah konfirmasi.
        assertEquals(AuthMode.MASUK, vm.state.value.mode)
        assertTrue(vm.state.value.notice.orEmpty().contains("Periksa email"))
    }

    @Test
    fun `pesan konfirmasi tetap ada sampai pengguna mengubah isian`() = runTest {
        val repo = FakeAuthRepository(AuthResult.NeedsEmailConfirmation)
        val vm = viewModel(repo)

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.switchMode(AuthMode.DAFTAR)
        vm.submit()
        advanceUntilIdle()

        // Pesan tidak boleh hilang sendiri: pengguna harus sempat membacanya.
        assertTrue(vm.state.value.notice != null)

        vm.onEmailChange("b@contoh.id")

        assertNull(vm.state.value.notice)
    }

    @Test
    fun `masuk kedua kali yang gagal tidak memindahkan layar`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val vm = viewModel(repo)
        var berpindah = 0

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.submit(onSuccess = { berpindah++ })
        advanceUntilIdle()

        // Pengguna keluar lalu mencoba masuk dengan sandi salah. State `signedIn`
        // masih `true` dari percobaan pertama; layar tidak boleh dipantulkan
        // kembali ke Beranda hanya karena nilai lama itu.
        repo.willReturn(AuthResult.Failure("Email atau sandi salah."))
        // Sandi dikosongkan setelah berhasil, jadi diisi ulang seperti pengguna.
        vm.onPasswordChange("sandi-salah-panjang")
        vm.submit(onSuccess = { berpindah++ })
        advanceUntilIdle()

        assertEquals(1, berpindah)
        assertEquals("Email atau sandi salah.", vm.state.value.error)
    }

    @Test
    fun `mode daftar memakai alur pendaftaran`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Failure("Email ini sudah terdaftar. Coba masuk."))
        val vm = viewModel(repo)

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.switchMode(AuthMode.DAFTAR)
        vm.submit()
        advanceUntilIdle()

        assertEquals(1, repo.signInCalls)
        assertEquals(AuthMode.DAFTAR, vm.state.value.mode)
        assertTrue(vm.state.value.error.orEmpty().contains("sudah terdaftar"))
    }

    @Test
    fun `reset membersihkan isian dan persetujuan dari sesi sebelumnya`() {
        val vm = viewModel(FakeAuthRepository())

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)

        vm.reset()

        // Penting: centang persetujuan tidak boleh diwarisi orang berikutnya yang
        // memakai HP ini — ia belum membaca kebijakan privasi.
        assertFalse(vm.state.value.consent)
        assertEquals("", vm.state.value.email)
        assertEquals("", vm.state.value.password)
    }

    @Test
    fun `reset membaca ulang status sesi dari penyimpanan`() {
        // Sesi sudah dihapus (mis. keluar dari layar lain) tetapi ViewModel masih
        // menyimpan `signedIn = true` dari percobaan masuk sebelumnya.
        val vm = viewModel(FakeAuthRepository(signedIn = false))
        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)

        vm.reset()

        assertFalse(vm.state.value.signedIn)
    }

    @Test
    fun `masuk berhasil mencatat persetujuan privasi ke server`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val consent = FakeConsentRepository()
        val vm = viewModel(repo, consent)
        var berpindah = false

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.submit(onSuccess = { berpindah = true })
        advanceUntilIdle()

        // FR-01 AC2: persetujuan harus tercatat di server, bukan hanya di layar.
        assertEquals(1, consent.recordCalls)
        assertTrue(berpindah)
        assertTrue(vm.state.value.signedIn)
    }

    @Test
    fun `persetujuan gagal dicatat membatalkan sesi dan tidak berpindah layar`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val consent = FakeConsentRepository(
            LoadResult.Failure("Persetujuan belum tersimpan di server. Coba lagi nanti."),
        )
        val vm = viewModel(repo, consent)
        var berpindah = false

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.submit(onSuccess = { berpindah = true })
        advanceUntilIdle()

        // Sesi tidak boleh bertahan: tanpa ini, orang tua menutup lalu membuka
        // aplikasi dan langsung masuk dengan persetujuan yang tak pernah tercatat.
        assertTrue(repo.signedOut)
        assertFalse(berpindah)
        assertFalse(vm.state.value.signedIn)
        assertEquals(AuthMode.MASUK, vm.state.value.mode)
        val pesan = vm.state.value.error.orEmpty()
        assertTrue("pesan: $pesan", pesan.contains("belum tersimpan"))
        assertTrue("pesan: $pesan", pesan.contains("Masuk lagi"))
    }

    @Test
    fun `kegagalan mencatat persetujuan tidak meninggalkan sandi di state`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val consent = FakeConsentRepository(LoadResult.Failure("gagal"))
        val vm = viewModel(repo, consent)

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.submit()
        advanceUntilIdle()

        // Sandi sudah dipakai untuk masuk; menyimpannya di state hanya menambah
        // risiko tanpa manfaat.
        assertEquals("", vm.state.value.password)
    }

    @Test
    fun `daftar berhasil juga mencatat persetujuan`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Success(AuthSession("token")))
        val consent = FakeConsentRepository()
        val vm = viewModel(repo, consent)

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-panjang")
        vm.onConsentChange(true)
        vm.switchMode(AuthMode.DAFTAR)
        vm.submit()
        advanceUntilIdle()

        // Persetujuan diberikan sebelum akun ada; setelah akun terbentuk, catatan
        // itu tetap harus tersimpan — kalau tidak, pendaftar baru lolos tanpa bukti.
        assertEquals(1, consent.recordCalls)
        assertTrue(vm.state.value.signedIn)
    }

    @Test
    fun `masuk gagal tidak mencoba mencatat persetujuan`() = runTest {
        val repo = FakeAuthRepository(AuthResult.Failure("Email atau sandi salah."))
        val consent = FakeConsentRepository()
        val vm = viewModel(repo, consent)

        vm.onEmailChange("a@contoh.id")
        vm.onPasswordChange("sandi-salah-panjang")
        vm.onConsentChange(true)
        vm.submit()
        advanceUntilIdle()

        // Tanpa sesi, Edge Function pasti menjawab 401; memanggilnya hanya
        // menghasilkan galat kedua yang menutupi galat yang sebenarnya.
        assertEquals(0, consent.recordCalls)
    }
}
