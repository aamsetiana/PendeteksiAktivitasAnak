package id.penjagaanak.parent.apps

import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Keterangan baris aplikasi di tab Aplikasi (`desain/ui/orangtua-aplikasi.png`).
 *
 * **Risiko bila salah (Larangan L8):** keterangan "1 jam/hari" yang muncul tanpa
 * batas tersimpan membuat orang tua mengira anaknya sudah dibatasi padahal tidak.
 * Angka yang tampil harus berasal dari `daily_limit_min` yang benar-benar ada.
 */
class AppRuleNoteTest {

    @Test
    fun `aplikasi dibatasi menyebut angka batasnya`() {
        val rule = AppRule(
            packageName = "com.google.android.youtube",
            label = "YouTube",
            status = AppRuleStatus.Dibatasi,
            dailyLimitMin = 60,
        )

        assertEquals("Diizinkan · 1 jam/hari", ruleNote(rule))
    }

    @Test
    fun `batas menit ditulis dalam menit dan jam`() {
        val rule = AppRule("com.game.x", "Game", AppRuleStatus.Dibatasi, dailyLimitMin = 90)
        assertEquals("Diizinkan · 1 jam 30 menit/hari", ruleNote(rule))
    }

    @Test
    fun `aplikasi diizinkan tanpa angka disebut tanpa batas`() {
        val rule = AppRule("com.whatsapp", "WhatsApp", AppRuleStatus.Diizinkan)

        assertEquals("Diizinkan · tanpa batas", ruleNote(rule))
    }

    @Test
    fun `dibatasi tanpa angka tidak mengarang batas`() {
        // Data lama mungkin berstatus `limited` dengan `daily_limit_min` kosong
        // (server kini menolak kombinasi itu, tetapi baris lama tetap ada).
        val rule = AppRule("com.game.x", "Game", AppRuleStatus.Dibatasi, dailyLimitMin = null)

        assertEquals("Diizinkan · tanpa batas", ruleNote(rule))
    }

    @Test
    fun `dibatasi dengan angka nol tidak disebut dibatasi nol menit`() {
        val rule = AppRule("com.game.x", "Game", AppRuleStatus.Dibatasi, dailyLimitMin = 0)

        // "0 menit/hari" akan terbaca sebagai aplikasi yang tidak bisa dibuka
        // sama sekali — padahal angka itu tidak pernah ditetapkan orang tua.
        assertEquals("Diizinkan · tanpa batas", ruleNote(rule))
    }

    @Test
    fun `aplikasi diblokir tidak butuh keterangan tambahan`() {
        val rule = AppRule("com.game.x", "Game", AppRuleStatus.Diblokir)

        // Baris sudah menampilkan "Diblokir" sebagai keterangan bawaan; menambah
        // teks lagi hanya mengulang.
        assertNull(ruleNote(rule))
    }

    @Test
    fun `aplikasi belum diatur disebut apa adanya`() {
        val rule = AppRule("com.game.x", "Game", AppRuleStatus.BelumDiatur)

        assertEquals("Belum diatur", ruleNote(rule))
    }
}
