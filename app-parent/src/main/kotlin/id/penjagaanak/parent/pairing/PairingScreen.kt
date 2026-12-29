package id.penjagaanak.parent.pairing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PairingCodeField
import id.penjagaanak.core.ui.component.PenjagaOutlinedButton
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.PenjagaTextField
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Layar "Hubungkan HP anak" (`desain/ui/auth-pairing.png`, PRD FR-02 AC1).
 *
 * Menampilkan kode 6 digit yang dibuat server. **QR belum ditampilkan** karena
 * aplikasi belum punya pustaka pembuat QR; kode angka sudah cukup untuk
 * menyelesaikan pairing, dan `qr_payload` disimpan untuk dipakai nanti. Layar ini
 * tidak menampilkan kotak QR kosong yang berpura-pura berfungsi.
 *
 * Tab ini juga memuat tombol **Keluar**, karena ini satu-satunya layar pengaturan
 * yang tersedia. Tanpa itu, orang tua tidak punya jalan keluar dari akun yang salah.
 */
@Composable
fun PairingScreen(
    modifier: Modifier = Modifier,
    onSignedOut: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    viewModel: PairingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // ViewModel hidup selama Activity; daftar anak dimuat saat tab ini benar-benar
    // dibuka, dan dimuat ulang setelah "Keluar" mengosongkan state.
    LaunchedEffect(Unit) { viewModel.ensureLoaded() }

    PairingContent(
        state = state,
        onNewChildNameChange = viewModel::onNewChildNameChange,
        onCreateChild = viewModel::createChild,
        onSelectChild = viewModel::selectChild,
        onCreateCode = viewModel::createCode,
        onRetry = viewModel::loadChildren,
        onSignOut = {
            // Berpindah layar **setelah** sesi terhapus. Urutan sebaliknya membuat
            // `MainActivity` membaca sesi yang masih ada dan memantulkan pengguna
            // kembali ke Beranda.
            scope.launch {
                viewModel.signOut()
                onSignedOut()
            }
        },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun PairingContent(
    state: PairingUiState,
    onNewChildNameChange: (String) -> Unit,
    onCreateChild: () -> Unit,
    onSelectChild: (String) -> Unit,
    onCreateCode: () -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    var confirmSignOut by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        if (onBack != null) {
            // Layar ini dibuka dari daftar tab Lainnya; tanpa jalan kembali,
            // pengguna harus menekan tab di bawah untuk keluar — tidak jelas.
            TextButton(onClick = onBack) { Text("← Lainnya") }
        }
        Text(
            text = "Hubungkan HP anak",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Masukkan kode 6 angka ini di aplikasi Penjaga Anak pada HP anak.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.loading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        } else {
            when {
                state.error != null -> {
                    StatusBanner(
                        tone = BannerTone.WARNING,
                        title = "Belum berhasil",
                        message = state.error,
                    )
                    PenjagaPrimaryButton(text = "Coba lagi", onClick = onRetry)
                }

                // Belum ada profil anak: minta nama dulu. Tanpa profil, kode pairing
                // tidak bisa dibuat karena server butuh child_id.
                state.needsChild -> {
                    StatusBanner(
                        tone = BannerTone.INFO,
                        title = "Belum ada profil anak",
                        message = "Buat profil dulu supaya aturan bisa disimpan untuk anak Anda.",
                    )
                    PenjagaTextField(
                        value = state.newChildName,
                        onValueChange = onNewChildNameChange,
                        label = "Nama anak",
                        enabled = !state.creatingChild,
                        imeAction = ImeAction.Done,
                    )
                    PenjagaPrimaryButton(
                        text = if (state.creatingChild) "Menyimpan…" else "Buat profil & kode",
                        onClick = onCreateChild,
                        enabled = state.newChildName.isNotBlank() && !state.creatingChild,
                    )
                }

                state.code == null -> {
                    if (state.children.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Space.sm),
                        ) {
                            state.children.forEach { child ->
                                FilterChip(
                                    selected = child.id == state.selectedChildId,
                                    onClick = { onSelectChild(child.id) },
                                    label = { Text(child.name) },
                                )
                            }
                        }
                    }
                    PenjagaPrimaryButton(
                        text = if (state.creatingCode) "Membuat kode…" else "Buat kode pairing",
                        onClick = onCreateCode,
                        enabled = !state.creatingCode && state.selectedChildId != null,
                    )
                }

                else -> {
                    PairingCodeField(
                        value = state.code.code,
                        onValueChange = { },
                        enabled = false,
                    )

                    StatusBanner(
                        tone = if (state.codeUsable) BannerTone.INFO else BannerTone.WARNING,
                        title = if (state.codeUsable) {
                            "Kode berlaku ${formatRemaining(state.secondsLeft)} lagi"
                        } else {
                            "Kode sudah kedaluwarsa"
                        },
                        message = if (state.codeUsable) {
                            "Kode hanya bisa dipakai sekali."
                        } else {
                            "Buat kode baru untuk melanjutkan."
                        },
                    )

                    PenjagaPrimaryButton(
                        text = if (state.codeUsable) "Salin kode" else "Buat kode baru",
                        onClick = {
                            if (state.codeUsable) {
                                clipboard.setText(AnnotatedString(state.code.code))
                            } else {
                                onCreateCode()
                            }
                        },
                    )

                    Text(
                        text = "Setelah HP anak memasukkan kode ini, aturan dari tab Aplikasi " +
                            "akan dipakai di HP anak saat launcher-nya dibuka.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(Space.xxl))

        // Keluar diletakkan paling bawah dan bergaris (bukan tombol utama):
        // tindakan ini jarang dipakai dan tidak boleh mudah tersentuh.
        PenjagaOutlinedButton(
            text = "Keluar dari akun",
            onClick = { confirmSignOut = true },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Keluar dari akun?") },
            text = {
                Text(
                    "Aturan yang sudah tersimpan tetap berlaku di HP anak. Anda perlu " +
                        "masuk lagi untuk mengubahnya.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                ) { Text("Keluar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("Batal") }
            },
        )
    }
}

/**
 * Sisa waktu dalam bentuk yang mudah dibaca: "9 menit 12 detik".
 *
 * Nilai di atas satu jam ditampilkan dalam jam. Tanpa ini, `expires_at` yang
 * keliru jauh di masa depan (pernah terjadi saat uji dengan server tiruan)
 * menghasilkan teks seperti "37907474 menit" — angka yang tidak berarti apa pun
 * bagi orang tua dan membuat layar tampak rusak.
 */
internal fun formatRemaining(seconds: Long): String {
    if (seconds <= 0) return "0 detik"

    val hours = seconds / 3_600
    if (hours > 0) {
        val minutes = (seconds % 3_600) / 60
        return if (minutes > 0) "$hours jam $minutes menit" else "$hours jam"
    }

    val minutes = seconds / 60
    val rest = seconds % 60
    return when {
        minutes <= 0 -> "$rest detik"
        rest == 0L -> "$minutes menit"
        else -> "$minutes menit $rest detik"
    }
}
