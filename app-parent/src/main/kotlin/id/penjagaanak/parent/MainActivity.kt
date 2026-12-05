package id.penjagaanak.parent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.core.ui.component.PenjagaNavBar
import id.penjagaanak.core.ui.gallery.ComponentGallery
import id.penjagaanak.core.ui.gallery.ParentNavDestinations
import id.penjagaanak.core.ui.theme.PenjagaTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PenjagaTheme {
                ParentScaffold()
            }
        }
    }
}

/**
 * Kerangka Parent App Fase 1.
 *
 * Nav bar ditempatkan lewat `bottomBar` (bukan di dalam kolom isi) agar selalu
 * menempel di dasar layar — memperbaiki bug tata letak yang ditemukan saat
 * meninjau desain (DESIGN.md §5).
 *
 * Isi tiap tab masih berupa galeri komponen; layar sungguhan dibangun bertahap
 * di Fase 1–2 (lihat ROADMAP.md). Tidak ada data palsu yang ditampilkan (L8).
 */
@Composable
private fun ParentScaffold() {
    var currentTab by remember { mutableStateOf("beranda") }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        bottomBar = {
            PenjagaNavBar(
                destinations = ParentNavDestinations,
                currentId = currentTab,
                onSelect = { currentTab = it },
            )
        },
    ) { padding ->
        // ComponentGallery sudah menggulir sendiri; jangan dibungkus scroll lain.
        ComponentGallery(modifier = Modifier.padding(padding))
    }
}
