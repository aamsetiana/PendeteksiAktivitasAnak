package id.penjagaanak.parent.apps

import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import id.penjagaanak.core.data.apps.displayName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Perubahan status di daftar aturan aplikasi.
 *
 * Layar memakai pembaruan optimistis: sakelar berubah lebih dulu, lalu
 * dikembalikan bila server menolak. Fungsi ini yang menjaga pengembaliannya
 * benar — kalau salah, orang tua melihat aturan yang tidak pernah tersimpan.
 */
class AppsSectionStatusTest {

    private val youtube = AppRule("com.google.android.youtube", "YouTube", AppRuleStatus.Diizinkan)
    private val game = AppRule("com.game.x", "Game", AppRuleStatus.Diblokir)

    @Test
    fun `status satu paket berubah, paket lain tidak tersentuh`() {
        val awal: AppsSection<List<AppRule>> = AppsSection.Ready(listOf(youtube, game))
        val hasil = awal.withStatus("com.google.android.youtube", AppRuleStatus.Diblokir)

        val data = (hasil as AppsSection.Ready).data.orEmpty()
        assertEquals(AppRuleStatus.Diblokir, data.first { it.packageName == "com.google.android.youtube" }.status)
        assertEquals(AppRuleStatus.Diblokir, data.first { it.packageName == "com.game.x" }.status)
    }

    @Test
    fun `paket yang tidak ada tidak menambah atau menghapus baris`() {
        val awal: AppsSection<List<AppRule>> = AppsSection.Ready(listOf(youtube))
        val hasil = awal.withStatus("com.tidak.ada", AppRuleStatus.Diizinkan)
        assertEquals(1, (hasil as AppsSection.Ready).data?.size)
    }

    @Test
    fun `daftar kosong tetap kosong, bukan berubah jadi galat`() {
        val awal: AppsSection<List<AppRule>> = AppsSection.Ready(null)
        val hasil = awal.withStatus("com.game.x", AppRuleStatus.Diizinkan)
        assertTrue((hasil as AppsSection.Ready).data == null)
    }

    @Test
    fun `keadaan memuat dan gagal tidak diubah menjadi berisi`() {
        // Mencegah sakelar "hidup" di layar yang datanya belum ada.
        val gagal: AppsSection<List<AppRule>> = AppsSection.Failed("Tidak dapat terhubung")
        assertEquals(gagal, gagal.withStatus("com.game.x", AppRuleStatus.Diizinkan))

        val memuat: AppsSection<List<AppRule>> = AppsSection.Loading
        assertEquals(memuat, memuat.withStatus("com.game.x", AppRuleStatus.Diizinkan))
    }

    @Test
    fun `pengembalian status memakai nilai lama`() {
        val awal: AppsSection<List<AppRule>> = AppsSection.Ready(listOf(youtube))
        // Simulasi: optimistis -> gagal -> kembalikan.
        val optimistis = awal.withStatus("com.google.android.youtube", AppRuleStatus.Diblokir)
        val kembali = optimistis.withStatus("com.google.android.youtube", AppRuleStatus.Diizinkan)

        assertEquals(AppRuleStatus.Diizinkan, (kembali as AppsSection.Ready).data?.first()?.status)
    }

    @Test
    fun `nama tampilan memakai label, atau nama paket bila label kosong`() {
        assertEquals("YouTube", youtube.displayName())
        // Tanpa label: segmen paket terakhir dipakai (com.game.ular -> "Ular").
        assertEquals(
            "Ular",
            AppRule("com.game.ular", null, AppRuleStatus.Diblokir).displayName(),
        )
        // Label berisi spasi saja dianggap kosong, dan akhiran teknis dibuang.
        assertEquals(
            "Instagram",
            AppRule("com.instagram.android", "   ", AppRuleStatus.Diblokir).displayName(),
        )
        // Tidak pernah mengembalikan teks kosong.
        assertTrue(AppRule("", null, AppRuleStatus.Diblokir).displayName().isNotBlank())
    }
}
