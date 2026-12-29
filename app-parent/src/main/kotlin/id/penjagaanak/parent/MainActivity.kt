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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.ui.component.PenjagaNavBar
import id.penjagaanak.core.ui.gallery.ParentNavDestinations
import id.penjagaanak.core.ui.theme.PenjagaTheme
import id.penjagaanak.parent.apps.AppsScreen
import id.penjagaanak.parent.auth.SignInScreen
import id.penjagaanak.parent.dataanak.ChildDataScreen
import id.penjagaanak.parent.home.HomeScreen
import id.penjagaanak.parent.jadwal.ScheduleScreen
import id.penjagaanak.parent.lainnya.MoreDestination
import id.penjagaanak.parent.lainnya.MoreScreen
import id.penjagaanak.parent.pairing.PairingScreen
import id.penjagaanak.parent.privasi.PrivacyScreen
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var authRepository: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Sesi dibaca sekali di awal agar pengguna yang sudah masuk langsung
        // melihat Beranda, tanpa berkedip ke layar masuk.
        val sudahMasuk = authRepository.isSignedIn()

        setContent {
            PenjagaTheme {
                var signedIn by remember { mutableStateOf(sudahMasuk) }
                val scope = rememberCoroutineScope()

                // Token orang tua berumur ±1 jam. Tanpa penyegaran, tab Aplikasi
                // mulai menjawab 401 setelah itu dan orang tua melihat galat yang
                // tidak bisa ia perbaiki. Penyegaran dilakukan saat aplikasi kembali
                // aktif — cukup jarang untuk hemat jaringan, cukup sering untuk
                // tidak pernah memakai token mati.
                LifecycleResumeEffect(Unit) {
                    scope.launch {
                        // Tanpa sesi, `refreshIfNeeded()` mengembalikan `false`;
                        // efeknya hanya memastikan layar masuk tetap tampil.
                        if (!authRepository.refreshIfNeeded()) signedIn = false
                    }
                    onPauseOrDispose { }
                }

                if (!signedIn) {
                    SignInScreen(onSignedIn = { signedIn = true })
                } else {
                    ParentScaffold(onSignedOut = { signedIn = false })
                }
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
 * Tab **Beranda**, **Aplikasi**, **Jadwal**, dan **Lainnya** sudah layar sungguhan.
 * Placeholder yang tersisa hanya dipakai bila suatu saat ada tab baru yang belum
 * dibangun — menampilkan "belum tersedia", bukan data contoh (Larangan L8).
 */
@Composable
private fun ParentScaffold(onSignedOut: () -> Unit) {
    var currentTab by remember { mutableStateOf("beranda") }
    // Tujuan yang dibuka dari tab "Lainnya". Disimpan di sini (bukan di dalam
    // `MoreScreen`) agar berpindah tab tidak mengubah tujuan yang sedang dibuka
    // dan tombol Back tidak diperlukan untuk kembali ke daftar.
    var moreDestination by remember { mutableStateOf<MoreDestination?>(null) }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        bottomBar = {
            PenjagaNavBar(
                destinations = ParentNavDestinations,
                currentId = currentTab,
                onSelect = {
                    currentTab = it
                    // Kembali ke daftar "Lainnya" setiap tab ditekan: membuka
                    // tab yang sama dua kali tidak boleh menyandera pengguna di
                    // sublayar yang sama.
                    moreDestination = null
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (currentTab) {
                "beranda" -> HomeScreen()
                "aplikasi" -> AppsScreen()
                "jadwal" -> ScheduleScreen()
                // "Lainnya" memuat pengaturan perangkat. Pairing diletakkan di sini
                // karena desain menetapkan empat tab tetap dan pairing bukan
                // pekerjaan sehari-hari — cukup dibuka sekali saat menyiapkan HP anak.
                else -> when (moreDestination) {
                    MoreDestination.PerangkatAnak -> PairingScreen(
                        onSignedOut = onSignedOut,
                        onBack = { moreDestination = null },
                    )
                    MoreDestination.Privasi -> PrivacyScreen(onBack = { moreDestination = null })
                    MoreDestination.DataAnak -> ChildDataScreen(onBack = { moreDestination = null })
                    null -> MoreScreen(onOpen = { moreDestination = it })
                }
            }
        }
    }
}
