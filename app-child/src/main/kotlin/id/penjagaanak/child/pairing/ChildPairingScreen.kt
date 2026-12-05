package id.penjagaanak.child.pairing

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PairingCodeField
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar pairing HP anak.
 *
 * Muncul hanya bila perangkat belum terhubung. Setelah berhasil, layar induk
 * berpindah ke launcher dan aturan orang tua mulai berlaku.
 *
 * Nada bahasanya untuk anak ("kamu"), tetapi yang mengetik kode adalah orang tua
 * saat menyiapkan HP — karena itu instruksinya menyebut "orang tua".
 */
@Composable
fun ChildPairingScreen(
    /**
     * Dipanggil setelah kode berhasil ditukar.
     *
     * Bawaan kosong: layar induk mengikuti aliran `paired` dari repository, jadi
     * tidak perlu memberi tahu siapa pun. Parameter ini tetap ada untuk pemanggil
     * yang mengatur perpindahan layar sendiri.
     */
    onPaired: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ChildPairingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Layar ini bisa muncul lagi setelah hubungan dicabut. Isian dari percobaan
    // sebelumnya harus kosong: kode pairing sekali pakai, dan menampilkannya lagi
    // membuat orang tua mengira kode itu masih berlaku.
    LaunchedEffect(Unit) { viewModel.reset() }

    ChildPairingContent(
        state = state,
        onCodeChange = viewModel::onCodeChange,
        // Berpindah ke launcher hanya dari hasil `submit` yang berhasil — bukan
        // dari pembacaan state. `ChildPairingViewModel` hidup selama Activity, jadi
        // efek berbasis state akan langsung berpindah lagi bila layar ini muncul
        // kembali (mis. setelah perangkat diputuskan dari sisi orang tua).
        onSubmit = { viewModel.submit(onPaired = onPaired) },
        modifier = modifier,
    )
}

@Composable
internal fun ChildPairingContent(
    state: ChildPairingUiState,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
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
            text = "Hubungkan ke HP orang tua",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Minta orang tua membuka menu \"Hubungkan HP anak\" di aplikasi mereka, " +
                "lalu masukkan 6 angka yang tampil di sana.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(Space.sm))

        PairingCodeField(
            value = state.code,
            onValueChange = onCodeChange,
            enabled = !state.submitting,
        )

        if (state.error != null) {
            StatusBanner(
                tone = BannerTone.WARNING,
                title = "Belum berhasil",
                message = state.error,
            )
        }

        PenjagaPrimaryButton(
            text = if (state.submitting) "Menghubungkan…" else "Hubungkan",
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

        Text(
            text = "Setelah terhubung, HP ini hanya menampilkan aplikasi yang diizinkan " +
                "orang tua. Kamu bisa meminta izin lewat tombol di layar utama.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
