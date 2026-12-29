package id.penjagaanak.parent.lainnya

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.theme.Space

/** Tujuan yang bisa dibuka dari tab Lainnya. */
enum class MoreDestination { PerangkatAnak, Privasi, DataAnak }

/**
 * Tab "Lainnya" (`desain/ui/orangtua-lainnya.png`, FR-15).
 *
 * Hanya memuat tujuan yang **benar-benar berfungsi**. Desain aslinya punya enam
 * baris (Filter web, Notifikasi, Kata sandi proteksi, Ekspor data anak);
 * menampilkannya sebagai baris yang tidak membuka apa pun berarti menjanjikan
 * fitur yang belum ada (Larangan L8) — baris-baris itu menyusul bersama fasenya.
 */
@Composable
fun MoreScreen(
    onOpen: (MoreDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        Text(
            text = "Lainnya",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        PenjagaCard {
            MoreRow(
                title = "Perangkat anak",
                subtitle = "Buat kode pairing untuk HP anak",
                icon = Icons.Outlined.PhoneAndroid,
                onClick = { onOpen(MoreDestination.PerangkatAnak) },
            )
            MoreRow(
                title = "Privasi & persetujuan",
                subtitle = "Baca Kebijakan Privasi lengkap & riwayat persetujuan",
                icon = Icons.Outlined.Balance,
                onClick = { onOpen(MoreDestination.Privasi) },
            )
            MoreRow(
                title = "Data anak",
                subtitle = "Ekspor salinan data anak atau hapus permanen",
                icon = Icons.Outlined.FolderOpen,
                onClick = { onOpen(MoreDestination.DataAnak) },
            )
        }

        SectionNote(
            "Filter web, notifikasi, dan kata sandi proteksi belum tersedia — akan " +
                "muncul di tab ini setelah fiturnya selesai.",
        )
    }
}

@Composable
private fun MoreRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Space.touchTarget)
            .clickable(onClick = onClick)
            .padding(vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
