package id.penjagaanak.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * Warna status di luar peran inti Material 3.
 *
 * Ditulis sebagai [androidx.compose.runtime.CompositionLocal]-gratis: cukup baca
 * [PenjagaColors] di dalam composable. Nilai dipilih agar kontras ≥ 4.5:1 terhadap
 * latar `surface` (dijaga oleh `ColorContrastTest`).
 *
 * Rujukan desain: `DESIGN.md` §1, tabel "Warna status".
 */
data class PenjagaStatusColors(
    val success: Color,
    val warning: Color,
    val locked: Color,
    val onSuccessContainer: Color,
    val successContainer: Color,
    val warningContainer: Color,
    val lockedContainer: Color,
)

private val LightExtras = PenjagaStatusColors(
    success = SuccessLight,
    warning = WarningLight,
    locked = LockedLight,
    onSuccessContainer = OnPrimaryContainerLight,
    successContainer = PrimaryContainerLight,
    warningContainer = Color(0xFFFFE0A3),
    lockedContainer = ErrorContainerLight,
)

private val DarkExtras = PenjagaStatusColors(
    success = SuccessDark,
    warning = WarningDark,
    locked = LockedDark,
    onSuccessContainer = OnPrimaryContainerDark,
    successContainer = PrimaryContainerDark,
    warningContainer = Color(0xFF3D2F00),
    lockedContainer = ErrorContainerDark,
)

/**
 * Warna status sesuai tema aktif. Pilih berdasarkan luminans latar agar tetap
 * benar walau tema dipaksa `darkTheme` berbeda dari setelan sistem.
 */
val statusColors: PenjagaStatusColors
    @Composable
    @ReadOnlyComposable
    get() = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) LightExtras else DarkExtras

/** Luminans relatif sederhana (cukup untuk memilih varian warna). */
private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
