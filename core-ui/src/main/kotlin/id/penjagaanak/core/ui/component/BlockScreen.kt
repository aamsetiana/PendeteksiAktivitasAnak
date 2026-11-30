package id.penjagaanak.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Layar blokir ramah anak. Bahasa positif, alasan jelas, tombol "Minta izin".
 * Dipakai Child Agent saat aplikasi/situs diblokir (RANCANGAN §3.2/FR-06).
 */
@Composable
fun BlockScreen(
    appName: String,
    reasonText: String,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = "🔒", style = MaterialTheme.typography.displayMedium)
            Text(text = appName, style = MaterialTheme.typography.headlineSmall)
            Text(text = reasonText, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onRequestPermission) {
                Text("Minta izin")
            }
        }
    }
}
