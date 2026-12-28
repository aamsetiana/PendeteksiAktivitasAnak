package id.penjagaanak.core.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.format.DurationFormat
import id.penjagaanak.core.ui.theme.Space
import id.penjagaanak.core.ui.theme.statusColors

/**
 * Satu ikon aplikasi di grid launcher anak.
 *
 * [icon] boleh `null` — saat itu ditampilkan kotak warna dengan huruf awal
 * sebagai pengganti. Jangan pernah menampilkan kotak kosong tanpa keterangan.
 */
@Composable
fun AppTile(
    label: String,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    tileSize: Dp = 72.dp,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = Space.sm)
            .semantics(mergeDescendants = true) {
                contentDescription = "Buka $label"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Surface(
            modifier = Modifier.size(tileSize),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (icon != null) {
                    icon()
                } else {
                    Text(
                        text = label.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Grid ikon aplikasi — tiga kolom sesuai `desain/ui/anak-launcher.png`.
 *
 * Memakai `Column` + `Row` (bukan `LazyVerticalGrid`) karena jumlah aplikasi yang
 * diizinkan kecil dan bisa digulir bersama seluruh halaman.
 */
@Composable
fun AppIconGrid(
    apps: List<Pair<String, String>>,
    onOpen: (packageName: String) -> Unit,
    modifier: Modifier = Modifier,
    iconFor: (String) -> (@Composable () -> Unit)? = { null },
    columns: Int = 3,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        apps.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { (packageName, label) ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        AppTile(
                            label = label,
                            icon = iconFor(packageName),
                            onClick = { onOpen(packageName) },
                        )
                    }
                }
                // Isi sisa baris agar tata letak tidak bergeser.
                repeat(columns - row.size) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Kartu "Sisa waktu bermain" (FR-07).
 *
 * Menampilkan sisa waktu secara besar dan tombol minta tambahan. Bahasa sengaja
 * tidak menyalahkan anak (`DESIGN.md` §6 no. 3): "waktu habis" + jalan keluar.
 *
 * [limitMs] boleh `null` — artinya orang tua **belum menetapkan** batas harian
 * total. Saat itu kartu hanya menyebut pemakaian apa adanya tanpa "sisa waktu":
 * menampilkan "1 jam tersisa" untuk batas yang tidak pernah dipilih orang tua
 * adalah data karangan (Larangan L8).
 */
@Composable
fun RemainingTimeCard(
    usedMs: Long,
    limitMs: Long?,
    onRequestMore: () -> Unit,
    modifier: Modifier = Modifier,
    requestEnabled: Boolean = true,
    requestStatus: String? = null,
) {
    val sisaMs = limitMs?.let { (it - usedMs).coerceAtLeast(0) }
    val habis = sisaMs != null && sisaMs <= 0
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (limitMs == null) "Waktu bermain terpakai" else "Sisa waktu bermain",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sisaMs != null) {
                    Text(
                        text = DurationFormat.spoken(sisaMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (habis) statusColors.locked else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = when {
                    sisaMs == null -> DurationFormat.spoken(usedMs)
                    habis -> "Waktu bermain habis"
                    else -> "${DurationFormat.spoken(sisaMs)} tersisa"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (limitMs != null) {
                PenjagaProgressBar(
                    value = if (limitMs > 0) usedMs.toFloat() / limitMs else 1f,
                    description = "Terpakai ${DurationFormat.spoken(usedMs)} dari ${DurationFormat.spoken(limitMs)}",
                )
            } else {
                // Tanpa batas, tidak ada batang progres: pembandingnya tidak ada.
                Text(
                    text = "Orang tua belum menetapkan batas waktu harian.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PenjagaSecondaryButton(
                text = "Minta tambahan waktu",
                onClick = onRequestMore,
                enabled = requestEnabled,
            )
            if (requestStatus != null) {
                Text(
                    text = requestStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Ikon aplikasi dari gambar; dipakai bila tersedia. */
@Composable
fun AppIconImage(
    painter: androidx.compose.ui.graphics.painter.Painter,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        // Mengisi sebagian besar kotak agar ikon tidak tampak tenggelam.
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp)
            .clearAndSetSemantics { },
    )
}
