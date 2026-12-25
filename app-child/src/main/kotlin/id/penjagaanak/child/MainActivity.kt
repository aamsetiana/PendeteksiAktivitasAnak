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
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.child.heartbeat.HeartbeatWorker
import id.penjagaanak.child.launcher.LauncherScreen
import id.penjagaanak.child.onboarding.OnboardingScreen
import id.penjagaanak.child.onboarding.OnboardingStore
import id.penjagaanak.child.pairing.ChildPairingScreen
import id.penjagaanak.child.service.MonitorService
import id.penjagaanak.child.usage.EventUploadWorker
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.ui.theme.PenjagaTheme
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var pairingRepository: ChildPairingRepository

    @Inject
    lateinit var onboardingStore: OnboardingStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keadaan awal dibaca sekali dari penyimpanan: perangkat yang sudah
        // pairing langsung masuk launcher, tanpa berkedip ke layar pairing.
        val sudahPairing = pairingRepository.isPaired()
        val sudahOnboarding = onboardingStore.isCompleted()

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
                val onboardingDone by onboardingStore.completed.collectAsStateWithLifecycle(
                    initialValue = sudahOnboarding,
                )

                // Laporan berkala ke server hanya berguna selama HP ini terhubung.
                // Dijadwalkan di sini (bukan di launcher) supaya tetap berjalan
                // ketika anak sedang di dalam aplikasi lain — justru saat itu
                // server paling perlu tahu perangkatnya masih hidup.
                LaunchedEffect(paired) {
                    if (paired) {
                        HeartbeatWorker.schedule(this@MainActivity)
                        EventUploadWorker.schedule(this@MainActivity)
                        // Pencatatan pemakaian nyata (UsageStats) berjalan sebagai
                        // layanan latar depan: launcher hanya hidup saat anak di
                        // layar utama, sedangkan pemakaian sebenarnya terjadi di
                        // dalam aplikasi lain.
                        MonitorService.start(this@MainActivity)
                    } else {
                        HeartbeatWorker.cancel(this@MainActivity)
                        EventUploadWorker.cancel(this@MainActivity)
                        MonitorService.stop(this@MainActivity)
                    }
                }

                when {
                    !paired -> Layar { ChildPairingScreen() }

                    // Onboarding izin hanya ditampilkan setelah perangkat terhubung:
                    // izin Akses penggunaan baru berguna kalau sudah ada aturan
                    // orang tua yang ditegakkan. Orang tua juga yang menjalankan
                    // langkah ini (FR-02 AC4: pairing memandu wizard izin).
                    !onboardingDone -> Layar {
                        OnboardingScreen(
                            onDone = {
                                lifecycleScope.launch {
                                    onboardingStore.setCompleted(true)
                                }
                            },
                        )
                    }

                    else -> Layar {
                        LauncherScreen(
                            onOpenApp = ::openApp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    /** Scaffold dengan warna permukaan tema yang sama untuk semua langkah. */
    @Composable
    private fun Layar(content: @Composable () -> Unit) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { content() }
        }
    }

    private fun openApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        startActivity(intent)
    }
}
