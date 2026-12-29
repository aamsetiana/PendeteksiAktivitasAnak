package id.penjagaanak.parent.auth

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.PenjagaTextField
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar masuk & daftar orang tua (`desain/ui/auth-masuk.png`, PRD FR-01).
 *
 * Alasan layar ini ada: seluruh tab lain bergantung pada sesi orang tua. Tanpa
 * token, `GET /policy` menjawab 401 dan tab Aplikasi hanya menampilkan galat.
 *
 * Persetujuan privasi dicatat ke server lewat `POST /privacy-consent` setelah
 * sesi terbentuk (`SignInViewModel`) — versi kebijakan + waktu + identitas
 * diambil server dari token sesi (FR-01 AC2). Bila pencatatan gagal, sesi
 * dibatalkan lagi: aplikasi tidak boleh dipakai atas dasar persetujuan yang
 * tidak pernah tercatat.
 */
@Composable
fun SignInScreen(
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SignInViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Layar ini dipakai bergantian oleh beberapa orang (mis. orang tua lain
    // meminjam HP). Isian dan centang persetujuan dari sesi sebelumnya harus
    // dibersihkan, supaya tidak ada yang dianggap sudah menyetujui privasi.
    LaunchedEffect(Unit) { viewModel.reset() }

    SignInContent(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onConsentChange = viewModel::onConsentChange,
        // Berpindah layar **hanya** dari hasil `submit` yang berhasil, bukan dari
        // pembacaan state. `SignInViewModel` hidup selama Activity: setelah
        // "Keluar", state `signedIn` masih `true` dari sesi sebelumnya, sehingga
        // efek berbasis state akan memantulkan pengguna kembali ke Beranda.
        onSubmit = { viewModel.submit(onSuccess = onSignedIn) },
        onSwitchMode = viewModel::switchMode,
        modifier = modifier,
    )
}

@Composable
internal fun SignInContent(
    state: SignInUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onSwitchMode: (AuthMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        // Logo: perisai di dalam kotak hijau muda, sesuai desain.
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(14.dp)
                    .size(32.dp),
            )
        }

        Text(
            text = "Penjaga Anak",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Menemani anak belajar batas waktu dengan tenang.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(Space.sm))

        PenjagaTextField(
            value = state.email,
            onValueChange = onEmailChange,
            label = "Email",
            enabled = !state.submitting,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
        )

        PenjagaTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = "Kata sandi",
            enabled = !state.submitting,
            isPassword = true,
            imeAction = ImeAction.Done,
            supportingText = if (state.mode == AuthMode.DAFTAR) {
                "Minimal 8 karakter."
            } else {
                null
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = state.consent,
                    enabled = !state.submitting,
                    role = Role.Checkbox,
                    onValueChange = onConsentChange,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            Checkbox(
                checked = state.consent,
                onCheckedChange = null,
                enabled = !state.submitting,
            )
            Text(
                text = "Saya setuju Kebijakan Privasi & UU PDP",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        if (state.error != null) {
            StatusBanner(
                tone = BannerTone.WARNING,
                title = "Belum berhasil",
                message = state.error,
            )
        }
        if (state.notice != null) {
            // Banner ini **tidak** dihapus otomatis. Percobaan sebelumnya memakai
            // `LaunchedEffect(state.notice) { onNoticeShown() }` yang langsung
            // menghapusnya pada komposisi pertama — pengguna tidak pernah sempat
            // membaca "periksa email Anda". Pesan hilang saat ia mulai mengubah
            // isian (lihat `onEmailChange`/`switchMode`).
            StatusBanner(
                tone = BannerTone.INFO,
                title = "Periksa email Anda",
                message = state.notice,
            )
        }

        PenjagaPrimaryButton(
            text = when {
                state.submitting -> "Memproses…"
                state.mode == AuthMode.MASUK -> "Masuk"
                else -> "Daftar"
            },
            onClick = onSubmit,
            enabled = state.canSubmit,
        )

        if (state.submitting) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.mode == AuthMode.MASUK) {
                    "Belum punya akun?"
                } else {
                    "Sudah punya akun?"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    onSwitchMode(
                        if (state.mode == AuthMode.MASUK) AuthMode.DAFTAR else AuthMode.MASUK,
                    )
                },
                enabled = !state.submitting,
            ) {
                Text(if (state.mode == AuthMode.MASUK) "Daftar" else "Masuk")
            }
        }

        Text(
            text = "Penjaga Anak tidak menyadap isi pesan atau layar anak. Yang tercatat " +
                "hanya aplikasi yang dibuka dan berapa lama.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
