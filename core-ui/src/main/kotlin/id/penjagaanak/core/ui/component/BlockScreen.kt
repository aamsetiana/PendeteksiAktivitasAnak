package id.penjagaanak.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Layar blokir ramah anak. Bahasa positif, alasan jelas, tombol "Minta izin".
 * Dipakai Child Agent saat aplikasi/situs diblokir (RANCANGAN §3.2/FR-06).
 *
 * Rujukan desain: `desain/ui/anak-blokir.png` (DESIGN.md §5).
 * Aturan keras: FR-06 AC3 — wajib ada jalan kembali ke Home.
 */
@Composable
fun BlockScreen(
    appName: String,
    reasonText: String,
    onRequestPermission: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Judul besar di layar blokir.
     *
     * Dulu judulnya selalu "Waktu bermain habis", padahal aplikasi bisa diblokir
     * karena aturan orang tua atau jadwal — bukan karena waktunya habis. Judul yang
     * tidak cocok dengan sebabnya membuat anak (dan orang tua) salah paham, jadi
     * pemanggil wajib menyebut sebab yang sebenarnya.
     */
    title: String,
    /**
     * Kabar tentang permintaan izin, mis. "Permintaan terkirim. Tunggu jawaban
     * orang tua, ya."
     *
     * Tanpa ini tombol "Minta izin" terasa mati: anak menekan, tidak terjadi
     * apa pun di layar, lalu ia menekan berulang kali atau mengira aplikasinya
     * rusak. `null` = belum ada kabar (belum ditekan).
     */
    requestStatus: String? = null,
    /** `true` selagi permintaan dikirim; tombol dinonaktifkan agar tidak dobel. */
    requestInFlight: Boolean = false,
    /**
     * `true` bila permintaan sudah terkirim.
     *
     * Tombol dinonaktifkan supaya anak tidak mengirim permintaan yang sama
     * berkali-kali — orang tua akan melihat antrean penuh permintaan kembar.
     */
    requestSent: Boolean = false,
    /**
     * Baris fakta tambahan, mis. "Batas hari ini" → "1 jam / 1 jam".
     *
     * Rujukan desain `anak-blokir.png` menampilkan kartu fakta ini. Isinya harus
     * **data nyata** dari perangkat (bukan contoh): orang tua dan anak sama-sama
     * perlu tahu angka mana yang membuat aplikasi terkunci. Daftar kosong =
     * kartu tidak ditampilkan.
     */
    facts: List<Pair<String, String>> = emptyList(),
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                    .semantics { contentDescription = "Terkunci" },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "\uD83D\uDD12", fontSize = 40.sp)
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "$appName sedang dikunci. $reasonText " +
                    "Minta izin ke orang tua dulu, ya.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (facts.isNotEmpty()) {
                PenjagaCard(modifier = Modifier.fillMaxWidth()) {
                    facts.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth(),
                enabled = !requestInFlight && !requestSent,
                shape = RoundedCornerShape(percent = 50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = when {
                        requestInFlight -> "Mengirim permintaan…"
                        requestSent -> "Permintaan sudah terkirim"
                        else -> "Minta izin ke orang tua"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (requestStatus != null) {
                // Kabar wajib terlihat: tanpa ini tombol terasa tidak berfungsi.
                Text(
                    text = requestStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Button(
                onClick = onGoHome,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(percent = 50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Text("Kembali ke layar utama", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
