package id.penjagaanak.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Palet merek "Penjaga Anak" — peran warna Material You 3.
 *
 * Sumber kebenaran visual: `desain/penjagaanak-ui.figcraft` (halaman
 * "01 · Fondasi & Token"), koleksi variabel "M3 · Penjaga Anak" (mode Cerah/Gelap).
 *
 * Nuansa: hijau-tenang (rasa aman), hangat, ramah anak.
 * Semua pasangan teks/latar telah lolos audit kontras WCAG AA (>= 4.5:1).
 */

// ---- Mode cerah ----
val PrimaryLight = Color(0xFF2E6B4F)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFB4F1CE)
val OnPrimaryContainerLight = Color(0xFF00210F)
val SecondaryLight = Color(0xFF4E6355)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFD0E8D7)
val OnSecondaryContainerLight = Color(0xFF0B1F14)
val TertiaryLight = Color(0xFF3A6470)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFBEEAF8)
val OnTertiaryContainerLight = Color(0xFF001F26)
val ErrorLight = Color(0xFFBA1A1A)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)
val SurfaceLight = Color(0xFFF6FBF5)
val OnSurfaceLight = Color(0xFF171D19)
val SurfaceVariantLight = Color(0xFFDBE5DC)
val OnSurfaceVariantLight = Color(0xFF404943)
val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFF0F6F0)
val SurfaceContainerLight = Color(0xFFEAEFEA)
val SurfaceContainerHighLight = Color(0xFFE4EAE5)
val SurfaceContainerHighestLight = Color(0xFFDEE4DF)
val OutlineLight = Color(0xFF575F5A)
val OutlineVariantLight = Color(0xFFBFC9C1)
val InverseSurfaceLight = Color(0xFF2C322E)
val InverseOnSurfaceLight = Color(0xFFEDF2ED)
val InversePrimaryLight = Color(0xFF8FD6B0)

// ---- Mode gelap ----
val PrimaryDark = Color(0xFF8FD6B0)
val OnPrimaryDark = Color(0xFF003822)
val PrimaryContainerDark = Color(0xFF0F4F35)
val OnPrimaryContainerDark = Color(0xFFB4F1CE)
val SecondaryDark = Color(0xFFB6CCBB)
val OnSecondaryDark = Color(0xFF213528)
val SecondaryContainerDark = Color(0xFF374B3E)
val OnSecondaryContainerDark = Color(0xFFD0E8D7)
val TertiaryDark = Color(0xFFA2CDDB)
val OnTertiaryDark = Color(0xFF003641)
val TertiaryContainerDark = Color(0xFF204C57)
val OnTertiaryContainerDark = Color(0xFFBEEAF8)
val ErrorDark = Color(0xFFFFB4AB)
val OnErrorDark = Color(0xFF690005)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)
val SurfaceDark = Color(0xFF0F1511)
val OnSurfaceDark = Color(0xFFDFE4DF)
val SurfaceVariantDark = Color(0xFF3F4943)
val OnSurfaceVariantDark = Color(0xFFBEC9C0)
val SurfaceContainerLowestDark = Color(0xFF0A0F0C)
val SurfaceContainerLowDark = Color(0xFF171D19)
val SurfaceContainerDark = Color(0xFF1B211D)
val SurfaceContainerHighDark = Color(0xFF252B27)
val SurfaceContainerHighestDark = Color(0xFF303632)
val OutlineDark = Color(0xFF88938B)
val OutlineVariantDark = Color(0xFF3F4943)
val InverseSurfaceDark = Color(0xFFDFE4DF)
val InverseOnSurfaceDark = Color(0xFF2C322E)
val InversePrimaryDark = Color(0xFF2E6B4F)

/**
 * Warna status di luar peran inti M3.
 * Khusus teks: pastikan tetap >= 4.5:1 terhadap latar tempat ia dipakai.
 */
val SuccessLight = Color(0xFF1C6B3F)
val SuccessDark = Color(0xFF7FD9A4)
val WarningLight = Color(0xFF8A5A00)
val WarningDark = Color(0xFFF5C36B)
val LockedLight = Color(0xFF8C2F39)
val LockedDark = Color(0xFFFFB3B8)

val PenjagaLightScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    inverseSurface = InverseSurfaceLight,
    inverseOnSurface = InverseOnSurfaceLight,
    inversePrimary = InversePrimaryLight,
)

val PenjagaDarkScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    inverseSurface = InverseSurfaceDark,
    inverseOnSurface = InverseOnSurfaceDark,
    inversePrimary = InversePrimaryDark,
)
