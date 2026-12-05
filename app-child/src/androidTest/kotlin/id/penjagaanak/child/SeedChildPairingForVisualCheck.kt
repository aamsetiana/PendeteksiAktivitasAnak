package id.penjagaanak.child

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.EncryptedDeviceSessionStore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Helper verifikasi visual — **bukan** test berisi asersi.
 *
 * Menyiapkan perangkat anak seolah baru selesai pairing: hanya token perangkat
 * (palsu, berlaku di server uji lokal). Aturan **tidak** ditanam di perangkat —
 * justru itu yang ingin diperiksa: apakah launcher mengambil aturan dari server
 * dan memakainya, bukan memakai `STARTER_ALLOWLIST`.
 */
@RunWith(AndroidJUnit4::class)
class SeedChildPairingForVisualCheck {

    @Test
    fun siapkanPerangkatAnak() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        EncryptedDeviceSessionStore(context).setToken(
            token = "token-uji-anak",
            childId = "child-1",
        )
    }
}
