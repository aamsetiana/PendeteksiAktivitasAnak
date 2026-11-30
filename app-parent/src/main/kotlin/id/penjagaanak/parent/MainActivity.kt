package id.penjagaanak.parent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.core.ui.theme.PenjagaTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PenjagaTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    ParentHome(modifier = Modifier.padding(padding))
                }
            }
        }
    }
}

/** Layar awal Parent App. Fitur diisi per fase (lihat ROADMAP.md). */
@Composable
private fun ParentHome(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Penjaga Anak — Orang Tua", style = MaterialTheme.typography.headlineMedium)
        Text("Fase 0 — fondasi siap dikembangkan.", style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview(showBackground = true)
@Composable
private fun ParentHomePreview() = PenjagaTheme { ParentHome() }
