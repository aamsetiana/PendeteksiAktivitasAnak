package id.penjagaanak.core.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Menjaga kontras token warna terhadap WCAG 2.1 AA.
 *
 * Rujukan: `DESIGN.md` §1 dan `desain/penjaga-anak-ui.figcraft`.
 * Latar belakang asal masalah: `outline` #707972 gagal AA pada `surfaceContainer`
 * (3.86:1). Test ini mencegah nilai serupa masuk lagi.
 */
class ColorContrastTest {

    /** Luminans relatif menurut WCAG 2.1. */
    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertAA(label: String, fg: Color, bg: Color, min: Double = 4.5) {
        val ratio = contrast(fg, bg)
        assertTrue(
            "$label: kontras ${"%.2f".format(ratio)}:1, minimal $min:1",
            ratio >= min,
        )
    }

    @Test
    fun `pasangan teks dan latar mode cerah lolos AA`() {
        val s = PenjagaLightScheme
        assertAA("onPrimary/primary", s.onPrimary, s.primary)
        assertAA("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer)
        assertAA("onSecondary/secondary", s.onSecondary, s.secondary)
        assertAA("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
        assertAA("onTertiary/tertiary", s.onTertiary, s.tertiary)
        assertAA("onError/error", s.onError, s.error)
        assertAA("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer)
        assertAA("onSurface/surface", s.onSurface, s.surface)
        assertAA("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface)
        assertAA("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer)
        assertAA("outline/surface", s.outline, s.surface)
        assertAA("outline/surfaceContainer", s.outline, s.surfaceContainer)
        assertAA("outline/surfaceContainerHighest", s.outline, s.surfaceContainerHighest)
    }

    @Test
    fun `pasangan teks dan latar mode gelap lolos AA`() {
        val s = PenjagaDarkScheme
        assertAA("onPrimary/primary", s.onPrimary, s.primary)
        assertAA("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer)
        assertAA("onSecondary/secondary", s.onSecondary, s.secondary)
        assertAA("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
        assertAA("onError/error", s.onError, s.error)
        assertAA("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer)
        assertAA("onSurface/surface", s.onSurface, s.surface)
        assertAA("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface)
        assertAA("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer)
        assertAA("outline/surface", s.outline, s.surface)
    }

    @Test
    fun `warna status kontras terhadap latar layar`() {
        assertAA("success/surface (cerah)", SuccessLight, SurfaceLight)
        assertAA("warning/surface (cerah)", WarningLight, SurfaceLight)
        assertAA("locked/surface (cerah)", LockedLight, SurfaceLight)
        assertAA("success/surface (gelap)", SuccessDark, SurfaceDark)
        assertAA("warning/surface (gelap)", WarningDark, SurfaceDark)
        assertAA("locked/surface (gelap)", LockedDark, SurfaceDark)
    }

    /**
     * Pasangan warna yang **benar-benar dipakai komponen** (`PenjagaChip`,
     * `StatusBanner`, `PenjagaNavBar`), bukan sekadar token mentah.
     *
     * Latar belakang: chip "1 baru" di tema gelap pernah memakai `errorContainer`
     * (#93000A) dengan teks `onErrorContainer` (#FFDAD6) — lolos AA secara angka
     * tetapi terbaca buruk pada 12 sp. Chip sekarang memakai `error`/`onError`.
     */
    @Test
    fun `pasangan warna komponen lolos AA di kedua tema`() {
        listOf("cerah" to PenjagaLightScheme, "gelap" to PenjagaDarkScheme).forEach { (mode, s) ->
            // PenjagaChip
            assertAA("chip INFO ($mode)", s.onSecondaryContainer, s.secondaryContainer)
            assertAA("chip SUCCESS ($mode)", s.onPrimaryContainer, s.primaryContainer)
            assertAA("chip LOCKED ($mode)", s.onError, s.error)
            // StatusBanner
            assertAA("banner LOCKED ($mode)", s.onErrorContainer, s.errorContainer)
            assertAA("banner INFO ($mode)", s.onSecondaryContainer, s.secondaryContainer)
            // PenjagaNavBar: label & ikon di atas surfaceContainerHigh
            assertAA("nav aktif ($mode)", s.onSurface, s.surfaceContainerHigh)
            assertAA("nav non-aktif ($mode)", s.onSurfaceVariant, s.surfaceContainerHigh)
            // PenjagaCard: isi di atas surfaceContainerLowest
            assertAA("card isi ($mode)", s.onSurface, s.surfaceContainerLowest)
            assertAA("card keterangan ($mode)", s.onSurfaceVariant, s.surfaceContainerLowest)
            // ProtectionStatusCard (Beranda) memakai primaryContainer, bukan primary —
            // di tema gelap `primary` hijau terang sehingga kartu tampak menyala.
            assertAA("kartu status ($mode)", s.onPrimaryContainer, s.primaryContainer)
        }
    }
}
