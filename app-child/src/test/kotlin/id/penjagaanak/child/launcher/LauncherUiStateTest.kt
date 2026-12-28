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
    fun `tanpa batas dari orang tua tidak ada sisa waktu yang dikarang`() {
        // Sebelumnya launcher memakai batas bawaan 1 jam, sehingga anak membaca
        // "1 jam tersisa" untuk batas yang tidak pernah dipilih orang tua — dan
        // angka itu tidak pernah ditegakkan (Larangan L8).
        val state = LauncherUiState(usageTodayMs = 40 * 60_000L)

        assertEquals(null, state.dailyLimitMs)
        assertEquals(null, state.remainingMs)
    }

    @Test
    fun `keadaan awal jujur - belum ada pemakaian dan belum ada batas`() {
        val state = LauncherUiState()
        assertEquals(0L, state.usageTodayMs)
        assertEquals(null, state.dailyLimitMs)
        // Belum ada nama anak: layar memakai sapaan netral, bukan nama karangan.
        assertEquals(null, state.childName)
        assertTrue(state.apps.isEmpty())
        assertFalse(state.appsLoadFailed)
    }
}
