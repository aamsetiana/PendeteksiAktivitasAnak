package id.penjagaanak.core.data.apps

import id.penjagaanak.core.data.remote.AppRuleDto
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pemetaan status aturan antara server dan layar.
 *
 * Risiko nyata bila salah: aplikasi yang diblokir tampil seolah diizinkan (atau
 * sebaliknya). Orang tua lalu mengira sudah mengatur sesuatu padahal belum.
 */
class AppRuleStatusTest {

    @Test
    fun `status server dikenali`() {
        assertEquals(AppRuleStatus.Diizinkan, "allowed".toAppRuleStatus())
        assertEquals(AppRuleStatus.Diblokir, "blocked".toAppRuleStatus())
        assertEquals(AppRuleStatus.Dibatasi, "limited".toAppRuleStatus())
        assertEquals(AppRuleStatus.BelumDiatur, "pending".toAppRuleStatus())
    }

    @Test
    fun `huruf besar kecil tidak berpengaruh`() {
        assertEquals(AppRuleStatus.Diizinkan, "ALLOWED".toAppRuleStatus())
        assertEquals(AppRuleStatus.Diblokir, "Blocked".toAppRuleStatus())
    }

    @Test
    fun `status tak dikenal dianggap belum diatur, bukan diizinkan`() {
        // Ini yang paling penting: status aneh TIDAK boleh dianggap "boleh".
        assertEquals(AppRuleStatus.BelumDiatur, "".toAppRuleStatus())
        assertEquals(AppRuleStatus.BelumDiatur, "sesuatu_baru".toAppRuleStatus())
        assertEquals(AppRuleStatus.BelumDiatur, "null".toAppRuleStatus())
    }

    @Test
    fun `terjemahan balik menghasilkan nilai yang diterima server`() {
        assertEquals("allowed", AppRuleStatus.Diizinkan.toWire())
        assertEquals("blocked", AppRuleStatus.Diblokir.toWire())
        assertEquals("limited", AppRuleStatus.Dibatasi.toWire())
        assertEquals("pending", AppRuleStatus.BelumDiatur.toWire())
    }

    @Test
    fun `pulang pergi tidak mengubah status`() {
        AppRuleStatus.entries.forEach { status ->
            assertEquals(status, status.toWire().toAppRuleStatus())
        }
    }

    @Test
    fun `DTO dari server dipetakan lengkap`() {
        val rule = AppRuleDto(
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            category = "media",
            status = "blocked",
            dailyLimitMin = null,
        ).toRule()

        assertEquals("com.google.android.youtube", rule.packageName)
        assertEquals("YouTube", rule.label)
        assertEquals(AppRuleStatus.Diblokir, rule.status)
    }

    @Test
    fun `label kosong dari server tidak dipakai`() {
        val rule = AppRuleDto(packageName = "com.contoh.app", appLabel = "", status = "allowed").toRule()
        assertEquals("", rule.label)
        // Nama tampilan jatuh ke nama paket, bukan string kosong.
        assertEquals("Contoh", rule.displayName())
    }
}
