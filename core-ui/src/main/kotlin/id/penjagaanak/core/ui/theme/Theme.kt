package id.penjagaanak.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Tema aplikasi Penjaga Anak — Material You 3.
 *
 * Palet merek ada di [PenjagaLightScheme] / [PenjagaDarkScheme] (sumber:
 * `desain/penjagaanak-ui.figcraft`, koleksi variabel "M3 · Penjaga Anak").
 *
 * `dynamicColor` memakai warna wallpaper pengguna (Material You) bila tersedia
 * (Android 12+). Untuk aplikasi anak, pertimbangkan [dynamicColor] = false agar
 * palet merek tetap konsisten dan kontrasnya sudah teruji.
 */
@Composable
fun PenjagaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme -> PenjagaDarkScheme
        else -> PenjagaLightScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = PenjagaTypography,
        shapes = PenjagaShapes,
        content = content,
    )
}
