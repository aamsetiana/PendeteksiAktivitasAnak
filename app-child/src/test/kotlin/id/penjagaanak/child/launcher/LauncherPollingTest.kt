package id.penjagaanak.child.launcher

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Jeda polling aturan di HP anak.
 *
 * **Mengapa diuji:** FR-05 AC2 menjanjikan perubahan aturan dari HP orang tua
 * berlaku **< 10 detik** saat online. Bila interval dinaikkan di kemudian hari
 * (mis. untuk menghemat baterai), janji itu diam-diam dilanggar — dan orang tua
 * akan mengira pemblokiran tidak berfungsi.
 */
class LauncherPollingTest {

    @Test
    fun `jeda polling memenuhi janji berlaku kurang dari sepuluh detik`() {
        assertTrue(
            "jeda polling ${LauncherViewModel.POLL_INTERVAL_MS} ms melanggar FR-05 AC2",
            LauncherViewModel.POLL_INTERVAL_MS < 10_000L,
        )
    }

    @Test
    fun `jeda polling tidak terlalu rapat`() {
        // Terlalu rapat membebani server dan baterai tanpa manfaat: orang tua
        // tidak mengubah aturan tiap detik.
        assertTrue(LauncherViewModel.POLL_INTERVAL_MS >= 2_000L)
    }
}
