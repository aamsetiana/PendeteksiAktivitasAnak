package id.penjagaanak.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.theme.Space
import id.penjagaanak.core.ui.theme.statusColors

/**
 * Kartu status utama Beranda orang tua (`DESIGN.md` §4, layar 03).
 *
 * Memakai `primaryContainer`/`onPrimaryContainer` — bukan `primary` — karena di
 * tema gelap `primary` adalah hijau terang (#8FD6B0) dan kartu akan tampak
 * menyala. Desain gelap (`desain/ui/orangtua-beranda-gelap.png`) memakai hijau
 * gelap untuk kartu ini.
 *
 * [metrics] minimal satu; nilai `null` berarti datanya belum tersedia dan
 * ditampilkan sebagai tanda pisah, **bukan** angka karangan (Larangan L8).
 */
@Composable
fun ProtectionStatusCard(
    title: String,
    statusLabel: String,
    metrics: List<Pair<String, String?>>,
    modifier: Modifier = Modifier,
    protected: Boolean = true,
    /**
     * Keterangan kecil di bawah deret metrik, mis. "Terakhir melapor: 5 menit lalu".
     *
     * Dipisahkan dari [metrics] karena deret metrik mengikuti desain tiga kolom
     * sejajar (`desain/ui/orangtua-beranda.png`); menambah kolom keempat memecah
     * tata letaknya dan mengecilkan angka yang paling penting. `null` = tidak ada
     * yang perlu dikatakan (mis. server belum pernah menerima laporan).
     */
    footnote: String? = null,
) {
    // Warna kartu mengikuti keadaan: hijau `primaryContainer` hanya dipakai bila
    // perlindungan benar-benar berjalan. Kartu hijau bertuliskan "HP anak belum
    // terhubung" tetap terbaca sebagai "aman" dari sekilas pandang, padahal
    // sebaliknya (DESIGN.md §6: warna tidak boleh menjadi satu-satunya penanda,
    // tetapi juga tidak boleh bertentangan dengan teksnya).
    val container = if (protected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val onContainer = if (protected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = onContainer,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShieldMark(protected = protected)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = onContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Status memakai teks + ikon; warna hanya penegas (DESIGN.md §6 no. 2).
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (protected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    statusColors.warning
                                },
                                RoundedCornerShape(percent = 50),
                            ),
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = onContainer,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.lg),
            ) {
                metrics.forEach { (label, value) ->
                    MetricItem(
                        label = label,
                        value = value ?: "—",
                        modifier = Modifier.weight(1f),
                        valueColor = onContainer,
                        labelColor = onContainer,
                    )
                }
            }
            footnote?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer,
                )
            }
        }
    }
}

/**
 * Lambang perisai kecil. Digambar sebagai bentuk sederhana agar tidak butuh
 * aset dan tetap tajam di semua kerapatan layar.
 */
@Composable
private fun ShieldMark(protected: Boolean, modifier: Modifier = Modifier) {
    val container = if (protected) {
        MaterialTheme.colorScheme.primary
    } else {
        statusColors.warningContainer
    }
    val content = if (protected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .size(26.dp)
            .background(container, RoundedCornerShape(percent = 50)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (protected) "✓" else "!",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = content,
        )
    }
}

/**
 * Baris satu permintaan izin dari anak (FR-07).
 *
 * Menampilkan alasan anak apa adanya (dalam tanda kutip) supaya orang tua
 * memahami konteks sebelum memutuskan. Tombol memakai bentuk kapsul sesuai
 * `DESIGN.md` §4.
 */
@Composable
fun PermissionRequestRow(
    appName: String,
    reason: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier,
    approveLabel: String = "Izinkan 15 mnt",
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppAvatar(label = appName, modifier = Modifier.size(44.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!reason.isNullOrBlank()) {
                    Text(
                        text = "“$reason”",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            // Tombol utama lebih lebar daripada tombol tolak.
            Box(modifier = Modifier.weight(1.15f)) {
                PenjagaPrimaryButton(
                    text = approveLabel,
                    onClick = onApprove,
                    enabled = enabled,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                PenjagaSecondaryButton(
                    text = "Tolak",
                    onClick = onReject,
                    enabled = enabled,
                )
            }
        }
    }
}

/**
 * Avatar aplikasi berbentuk kotak membulat berisi huruf awal nama aplikasi.
 *
 * Alasan tidak memakai ikon aplikasi asli: butuh izin `QUERY_ALL_PACKAGES`
 * (dilarang, ADR-008) dan menyiratkan pelacakan. Huruf awal sudah cukup untuk
 * membedakan aplikasi di daftar.
 */
@Composable
fun AppAvatar(
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label.trim().take(1).uppercase().ifEmpty { "?" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                // Avatar murni hiasan; nama aplikasi sudah dibacakan di sebelahnya.
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/**
 * Baris pemakaian satu aplikasi hari ini: avatar, nama, keterangan, nilai di kanan.
 *
 * [valueLabel] untuk durasi atau kata "Diblokir". [valueIsAlert] memberi warna
 * peringatan **dan** tetap disertai teks — bukan warna saja (`DESIGN.md` §6 no. 2).
 */
@Composable
fun UsageRow(
    appName: String,
    detail: String,
    valueLabel: String,
    modifier: Modifier = Modifier,
    valueIsAlert: Boolean = false,
) {
    val valueColor = if (valueIsAlert) statusColors.warning else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Space.sm)
            // Pembaca layar membaca satu kalimat utuh, bukan empat potongan.
            .clearAndSetSemantics {
                contentDescription = "$appName, $detail, $valueLabel"
            },
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppAvatar(label = appName, modifier = Modifier.size(44.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = appName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
        )
    }
}
