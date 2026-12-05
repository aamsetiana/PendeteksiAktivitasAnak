package id.penjagaanak.child.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kartu "Sisa waktu bermain" (FR-07) adalah tempat paling mudah salah:
 * sisa waktu bisa menjadi negatif, batas bisa nol, dan pemakaian bisa melebihi
 * batas karena kebijakan baru diturunkan. Semua kasus itu harus tetap masuk akal.
 */
class LauncherUiStateTest {

    @Test
    fun `sisa waktu dihitung dari batas dikurangi pemakaian`() {
        val state = LauncherUiState(usageTodayMs = 40 * 60_000L, dailyLimitMs = 60 * 60_000L)
        assertEquals(20 * 60_000L, state.remainingMs)
    }

    @Test
    fun `pemakaian melebihi batas tidak menghasilkan sisa negatif`() {
        val state = LauncherUiState(usageTodayMs = 90 * 60_000L, dailyLimitMs = 60 * 60_000L)
        assertEquals(0L, state.remainingMs)
    }

    @Test
    fun `pemakaian tepat sama dengan batas berarti habis`() {
        val state = LauncherUiState(usageTodayMs = 60 * 60_000L, dailyLimitMs = 60 * 60_000L)
        assertEquals(0L, state.remainingMs)
    }

    @Test
    fun `keadaan awal jujur - belum ada pemakaian dan batas bawaan jelas`() {
        val state = LauncherUiState()
        assertEquals(0L, state.usageTodayMs)
        assertEquals(60 * 60_000L, state.dailyLimitMs)
        assertEquals(60 * 60_000L, state.remainingMs)
        // Belum ada nama anak: layar memakai sapaan netral, bukan nama karangan.
        assertEquals(null, state.childName)
        assertTrue(state.apps.isEmpty())
        assertFalse(state.appsLoadFailed)
    }

    @Test
    fun `batas bawaan ditandai sebagai bawaan, bukan aturan orang tua`() {
        // Batas harian belum bisa diatur orang tua (Fase 3). Bila keadaan ini tidak
        // ditandai, layar anak menampilkan "1 jam tersisa" seolah keputusan orang
        // tua — klaim yang belum benar (Larangan L8).
        val state = LauncherUiState()

        assertTrue(state.dailyLimitIsDefault)
    }
}
