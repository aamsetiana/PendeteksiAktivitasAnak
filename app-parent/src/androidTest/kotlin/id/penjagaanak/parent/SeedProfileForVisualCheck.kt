package id.penjagaanak.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.DataStoreProfileStore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Helper verifikasi visual — **bukan** test berisi asersi.
 *
 * Mengisi profil (nama + child_id) agar layar Beranda bisa diperiksa dengan data
 * nyata dari server uji. Tidak dipakai di build rilis dan tidak dijalankan di CI.
 */
@RunWith(AndroidJUnit4::class)
class SeedProfileForVisualCheck {

    @Test
    fun isiProfil() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DataStoreProfileStore(context)
        store.setDisplayName("Bu Aam")
        store.setChild(childId = "child-1", childName = "Aam")
    }
}
