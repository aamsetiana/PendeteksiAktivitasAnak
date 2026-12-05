package id.penjagaanak.child

import android.content.Intent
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
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.child.launcher.LauncherScreen
import id.penjagaanak.child.pairing.ChildPairingScreen
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.ui.theme.PenjagaTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var pairingRepository: ChildPairingRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keadaan awal dibaca sekali dari penyimpanan: perangkat yang sudah
        // pairing langsung masuk launcher, tanpa berkedip ke layar pairing.
        val sudahPairing = pairingRepository.isPaired()

        setContent {
            PenjagaTheme {
                var paired by remember { mutableStateOf(sudahPairing) }

                if (!paired) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            ChildPairingScreen(onPaired = { paired = true })
                        }
                    }
                } else {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) { padding ->
                        LauncherScreen(
                            onOpenApp = ::openApp,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding),
                        )
                    }
                }
            }
        }
    }

    private fun openApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        startActivity(intent)
    }
}
