package id.penjagaanak.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.theme.CardShape
import id.penjagaanak.core.ui.theme.statusColors
import id.penjagaanak.core.ui.theme.Space

/**
 * Kartu dasar Material 3 sesuai `DESIGN.md` §4.
 *
 * Latar `surfaceContainerLowest` (cerah: putih) agar menonjol dari latar `surface`.
 * Radius 20 dp, padding 18 dp.
 */
@Composable
fun PenjagaCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(Space.md),
            content = content,
        )
    }
}

/** Jenis banner status — menentukan warna, ikon, dan tingkat penekanan. */
enum class BannerTone { INFO, SUCCESS, WARNING, LOCKED }

/**
 * Banner status: ikon + judul + isi singkat.
 *
 * Aturan desain (DESIGN.md §6 no. 2): status **tidak** boleh disampaikan lewat
 * warna saja — selalu ada ikon dan teks.
 */
@Composable
fun StatusBanner(
    tone: BannerTone,
    title: String,
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    val extras = statusColors
    val (container, content, icon) = when (tone) {
        BannerTone.INFO -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            BannerIcons.info,
        )
        BannerTone.SUCCESS -> Triple(extras.successContainer, extras.onSuccessContainer, BannerIcons.success)
        BannerTone.WARNING -> Triple(extras.warningContainer, MaterialTheme.colorScheme.onSurface, BannerIcons.warning)
        BannerTone.LOCKED -> Triple(extras.lockedContainer, MaterialTheme.colorScheme.onErrorContainer, BannerIcons.locked)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                )
                if (message != null) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = content,
                    )
                }
            }
        }
    }
}

/** Ikon untuk banner — dipisah agar mudah diganti tanpa mengubah pemanggil. */
internal object BannerIcons {
    val info: ImageVector
        get() = Icons.Outlined.Info
    val success: ImageVector
        get() = Icons.Outlined.CheckCircle
    val warning: ImageVector
        get() = Icons.Outlined.Warning
    val locked: ImageVector
        get() = Icons.Outlined.Lock
}

/**
 * Keadaan kosong yang jujur (Larangan L8: tidak boleh menampilkan data palsu
 * sebagai data nyata).
 *
 * Dipakai saat fitur belum tersambung ke sumber data, mis. sebelum Fase 2.
 */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentDescription: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Space.xl)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Warna isi teks status untuk dipakai di tempat lain (mis. angka sisa waktu). */
@Composable
fun statusColor(tone: BannerTone): Color = when (tone) {
    BannerTone.INFO -> MaterialTheme.colorScheme.primary
    BannerTone.SUCCESS -> statusColors.success
    BannerTone.WARNING -> statusColors.warning
    BannerTone.LOCKED -> statusColors.locked
}
