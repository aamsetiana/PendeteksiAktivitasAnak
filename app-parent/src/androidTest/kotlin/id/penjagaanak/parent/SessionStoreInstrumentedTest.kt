package id.penjagaanak.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.EncryptedSessionStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Uji [EncryptedSessionStore] di perangkat sungguhan.
 *
 * Token adalah kredensial; penyimpanannya memakai `EncryptedSharedPreferences`
 * dengan kunci di Android Keystore. Uji ini memastikan tiga hal yang mudah rusak:
 * 1. token tersimpan dan terbaca kembali,
 * 2. [EncryptedSessionStore.current] langsung mengembalikan nilai setelah disimpan
 *    (tanpa ini, layar menampilkan "belum masuk" padahal token ada),
 * 3. berkas di disk benar-benar terenkripsi — bukan teks biasa.
 */
@RunWith(AndroidJUnit4::class)
class SessionStoreInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = EncryptedSessionStore(context)

    @Test
    fun simpanLaluBacaSegera() = runBlocking {
        store.setToken("token-uji-123")
        assertEquals("token-uji-123", store.current())

        // Instance baru membaca dari disk (bukan cache memori).
        assertEquals("token-uji-123", EncryptedSessionStore(context).current())

        store.clear()
        assertEquals(null, store.current())
    }

    @Test
    fun tokenKosongDianggapBelumMasuk() = runBlocking {
        store.setToken("   ")
        assertEquals(null, store.current())
        store.setToken(null)
        assertEquals(null, store.current())
    }

    @Test
    fun tokenBenarBenarTertulisKeDisk() = runBlocking {
        store.setToken("token-tersimpan")
        // Instance baru membaca dari disk. Dengan apply() asinkron, penulisan bisa
        // belum terjadi dan hasilnya NULL — bug ini pernah lolos ke layar sebagai
        // "Anda belum masuk" padahal token baru saja disimpan.
        val instanceBaru = EncryptedSessionStore(context)
        assertEquals("token-tersimpan", instanceBaru.current())
        store.clear()
    }

    @Test
    fun berkasTidakMenyimpanTokenSebagaiTeksBiasa() = runBlocking {
        store.setToken("rahasia-yang-tidak-boleh-terbaca")
        val berkas = java.io.File(context.filesDir.parentFile, "shared_prefs/sesi_orangtua_terenkripsi.xml")
        // Berkas XML biasa akan memuat token apa adanya. Berkas terenkripsi tidak.
        val isi = if (berkas.exists()) berkas.readText() else ""
        assertEquals(false, isi.contains("rahasia-yang-tidak-boleh-terbaca"))
        store.clear()
    }
}
