package id.penjagaanak.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.DataStoreProfileStore
import id.penjagaanak.core.data.local.EncryptedSessionStore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Helper verifikasi visual — **bukan** test berisi asersi.
 *
 * Mengisi profil orang tua dan token sesi agar layar bisa diperiksa dengan data
 * dari server uji lokal. Tidak dijalankan di CI.
 *
 * Token di sini palsu dan hanya berlaku di server tiruan — tidak ada kredensial
 * sungguhan yang ditulis ke repo.
 */
@RunWith(AndroidJUnit4::class)
class SeedProfileForVisualCheck {

    @Test
    fun isiProfil() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        DataStoreProfileStore(context).apply {
            setDisplayName("Bu Aam")
            setChild(childId = "child-1", childName = "Aam")
        }
        EncryptedSessionStore(context).setToken("token-uji-lokal")
    }
}
