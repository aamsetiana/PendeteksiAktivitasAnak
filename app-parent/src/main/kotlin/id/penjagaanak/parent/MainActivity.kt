package id.penjagaanak.parent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaNavBar
import id.penjagaanak.core.ui.gallery.ParentNavDestinations
import id.penjagaanak.core.ui.theme.PenjagaTheme
import id.penjagaanak.parent.home.HomeScreen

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
 * Kerangka Parent App.
 *
 * Nav bar ditempatkan lewat `bottomBar` agar selalu menempel di dasar layar
 * (`DESIGN.md` §5.1).
 *
 * Tab **Beranda** sudah layar sungguhan. Tab lain masih placeholder yang jujur:
 * menampilkan "belum tersedia", bukan data contoh (Larangan L8).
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
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (currentTab) {
                "beranda" -> HomeScreen()
                "aplikasi" -> Placeholder("Aplikasi", "Daftar aplikasi & aturan per aplikasi akan tersedia di Fase 2.")
                "jadwal" -> Placeholder("Jadwal", "Pengaturan jam belajar & waktu tidur akan tersedia di Fase 3.")
                else -> Placeholder("Lainnya", "Laporan, pengaturan, dan profil akan tersedia di fase berikutnya.")
            }
        }
    }
}

@Composable
private fun Placeholder(title: String, message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        EmptyState(
            title = "$title belum tersedia",
            message = message,
        )
    }
}
