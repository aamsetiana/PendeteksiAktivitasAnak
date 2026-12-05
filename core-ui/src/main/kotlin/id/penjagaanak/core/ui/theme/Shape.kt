package id.penjagaanak.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Skala bentuk sesuai `DESIGN.md` §3.
 *
 * Radius: xs 4 · sm 8 · md 12 · lg 16 · xl 28 · full 999.
 * Tombol & chip memakai `full` (kapsul) — lihat [PillShape].
 */
val PenjagaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Bentuk kapsul untuk tombol, chip, dan badge. */
val PillShape = RoundedCornerShape(percent = 50)

/** Bentuk kartu (radius 20 — antara `large` dan `extraLarge`). */
val CardShape = RoundedCornerShape(20.dp)

/** Skala jarak `DESIGN.md` §3. */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    /** Padding horizontal layar. */
    val screenH = 24.dp

    /** Target sentuh minimum (aksesibilitas). */
    val touchTarget = 48.dp
}
