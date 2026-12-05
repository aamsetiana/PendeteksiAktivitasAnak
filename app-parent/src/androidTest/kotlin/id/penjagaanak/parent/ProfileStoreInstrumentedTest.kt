package id.penjagaanak.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.DataStoreProfileStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Uji instrumentasi penyimpanan profil (DataStore).
 *
 * Dijalankan di perangkat/emulator karena DataStore butuh `Context` sungguhan.
 * Memastikan: nilai tersimpan terbaca kembali, dan `clear()` benar-benar kosong.
 */
@RunWith(AndroidJUnit4::class)
class ProfileStoreInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = DataStoreProfileStore(context)

    @Test
    fun simpanDanBacaProfil() = runBlocking {
        store.clear()
        store.setDisplayName("Bu Aam")
        store.setChild(childId = "child-1", childName = "Aam")

        val profile = store.profile.first()
        assertEquals("Bu Aam", profile.displayName)
        assertEquals("child-1", profile.childId)
        assertTrue(profile.isPaired)

        store.clear()
        val kosong = store.profile.first()
        assertTrue(!kosong.isPaired)
        assertEquals(null, kosong.displayName)
    }

    @Test
    fun namaKosongDianggapTidakAda() = runBlocking {
        store.clear()
        store.setDisplayName("   ")
        val profile = store.profile.first()
        assertEquals(null, profile.displayName)
        store.clear()
    }
}
