package id.penjagaanak.child

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.child.launcher.LauncherScreen
import id.penjagaanak.core.ui.theme.PenjagaTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PenjagaTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) { padding ->
                    LauncherScreen(
                        onOpenApp = ::openApp,
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }
    }

    /**
     * Buka aplikasi yang dipilih anak.
     *
     * Hanya aplikasi yang lolos saringan launcher yang sampai ke sini, tetapi
     * tetap ditangani dengan aman bila paketnya hilang (mis. baru dihapus).
     */
    private fun openApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }
}
