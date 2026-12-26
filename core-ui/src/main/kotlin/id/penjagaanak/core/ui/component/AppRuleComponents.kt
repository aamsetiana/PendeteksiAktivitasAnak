package id.penjagaanak.core.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.theme.Space
import id.penjagaanak.core.ui.theme.statusColors

/**
 * Satu baris aturan aplikasi di tab Aplikasi.
 *
 * Memakai **sakelar**, bukan menu status, karena keputusan yang paling sering
 * diambil orang tua hanya dua: boleh atau tidak. Batas harian (`Dibatasi`)
 * ditampilkan sebagai keterangan di bawah nama aplikasi; mengetuk keterangan
 * itu membuka pengaturan batasnya.
 *
 * @param onClick aksi saat baris diketuk (mis. membuka dialog batas harian);
 *   `null` = baris tidak bisa diketuk.
 * @param noteEmphasis `true` untuk keterangan yang perlu perhatian (mis. aturan
 *   yang belum pernah diatur), bukan sekadar informasi biasa.
 */
@Composable
fun AppRuleRow(
    appName: String,
    allowed: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    noteEmphasis: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppAvatar(label = appName, modifier = Modifier.size(40.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onClick != null) {
                        Modifier
                            .clickable(enabled = enabled, onClick = onClick)
                            .semantics {
                                contentDescription = if (note != null) {
                                    "$appName, $note. Ketuk untuk mengatur batas waktu."
                                } else {
                                    "$appName. Ketuk untuk mengatur batas waktu."
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Text(
                text = appName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = note ?: if (allowed) "Diizinkan" else "Diblokir",
                style = MaterialTheme.typography.bodySmall,
                color = if (noteEmphasis) {
                    statusColors.warning
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
            )
        }
        Switch(
            checked = allowed,
            onCheckedChange = onToggle,
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = if (allowed) {
                    "$appName diizinkan. Ketuk untuk memblokir."
                } else {
                    "$appName diblokir. Ketuk untuk mengizinkan."
                }
            },
        )
    }
}

/**
 * Keterangan kecil di bawah judul bagian — dipakai untuk menjelaskan
 * keterbatasan yang belum ada, bukan menyembunyikannya.
 */
@Composable
fun SectionNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    )
}
