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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.child.heartbeat.HeartbeatWorker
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
                // Keadaan diikuti sebagai aliran, bukan sekali baca: hubungan bisa
                // berakhir saat aplikasi sedang berjalan (token perangkat ditolak
                // server). Tanpa ini, launcher tetap tampil sampai aplikasi dibuka
                // ulang, dan anak bisa terus membuka aplikasi yang sudah tidak diatur
                // orang tua.
                val paired by pairingRepository.paired.collectAsStateWithLifecycle(
                    initialValue = sudahPairing,
                )

                // Laporan berkala ke server hanya berguna selama HP ini terhubung.
                // Dijadwalkan di sini (bukan di launcher) supaya tetap berjalan
                // ketika anak sedang di dalam aplikasi lain — justru saat itu
                // server paling perlu tahu perangkatnya masih hidup.
                LaunchedEffect(paired) {
                    if (paired) {
                        HeartbeatWorker.schedule(this@MainActivity)
                    } else {
                        HeartbeatWorker.cancel(this@MainActivity)
                    }
                }

                if (!paired) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding)) {
                            // Perpindahan ke launcher tidak dilakukan di sini:
                            // layar induk mengikuti aliran `paired`, sehingga token
                            // yang tersimpan (atau dicabut) langsung tercermin.
                            ChildPairingScreen()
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
