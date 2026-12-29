package id.penjagaanak.parent.privasi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.format.ConsentDateFormat
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar "Privasi & persetujuan" (tab Lainnya, `desain/ui/orangtua-lainnya.png`,
 * PRD FR-01 AC2, `RANCANGAN.md` §10.1).
 *
 * Menampilkan apa yang **benar-benar tercatat di server**: versi kebijakan dan
 * waktu persetujuan. Tidak ada baris contoh — bila riwayat kosong, layar
 * mengatakannya apa adanya (Larangan L8).
 */
@Composable
fun PrivacyScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: PrivacyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Dimuat ulang setiap kali layar dibuka: catatan persetujuan bisa bertambah
    // dari perangkat lain dengan akun yang sama, dan riwayat basi membuat orang
    // tua mengira persetujuannya hilang. `startFresh` mengosongkan state dulu
    // supaya riwayat akun sebelumnya tidak sempat tampil setelah ganti akun.
    LaunchedEffect(Unit) { viewModel.startFresh() }

    PrivacyContent(
        state = state,
        onRecord = viewModel::recordConsent,
        onRetry = viewModel::refresh,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun PrivacyContent(
    state: PrivacyUiState,
    onRecord: () -> Unit,
    onRetry: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
            text = "Privasi & persetujuan",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Penjaga Anak mencatat aplikasi yang dibuka dan berapa lama — " +
                "bukan isi pesan, foto, atau layar anak.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when {
            // Pemuatan pertama: belum ada apa pun untuk ditampilkan.
            state.loading && state.status == null -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }

            // Galat ditampilkan sebagai galat, bukan sebagai "belum ada
            // persetujuan": keduanya menuntut tindakan berbeda dari orang tua.
            state.error != null && state.status == null -> {
                StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "Belum berhasil",
                    message = state.error,
                )
                PenjagaPrimaryButton(text = "Coba lagi", onClick = onRetry)
            }

            else -> {
                StatusBanner(
                    tone = if (state.recordedForAppVersion) BannerTone.SUCCESS else BannerTone.WARNING,
                    title = if (state.recordedForAppVersion) {
                        "Persetujuan tercatat di server"
                    } else {
                        "Persetujuan versi ini belum tercatat"
                    },
                    message = if (state.recordedForAppVersion) {
                        "Versi kebijakan ${state.policyVersion} sudah Anda setujui."
                    } else {
                        "Centang di layar masuk saja belum cukup: persetujuan harus " +
                            "tercatat di server sebagai dasar pemrosesan data anak."
                    },
                )

                if (!state.recordedForAppVersion) {
                    PenjagaPrimaryButton(
                        text = if (state.recording) "Menyimpan…" else "Setujui versi ini",
                        onClick = onRecord,
                        enabled = !state.recording,
                    )
                }

                if (state.error != null) {
                    // Gagal mencatat saat riwayat sudah termuat: riwayat lama
                    // tetap ditampilkan, galatnya muncul di atasnya.
                    StatusBanner(
                        tone = BannerTone.WARNING,
                        title = "Belum tersimpan",
                        message = state.error,
                    )
                }

                if (state.notice != null) {
                    StatusBanner(
                        tone = BannerTone.INFO,
                        title = "Tersimpan",
                        message = state.notice,
                    )
                }

                HistoryCard(state = state)
            }
        }
    }
}

/**
 * Riwayat persetujuan apa adanya.
 *
 * Waktu ditampilkan sebagai tanggal utuh, bukan "3 hari lalu": catatan
 * kepatuhan harus bisa disebutkan tepat kapan (lihat [ConsentDateFormat]).
 */
@Composable
private fun HistoryCard(state: PrivacyUiState) {
    PenjagaCard {
        Text(
            text = "Riwayat persetujuan",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (state.history.isEmpty()) {
            Text(
                text = "Belum ada persetujuan yang tercatat di server untuk akun ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@PenjagaCard
        }

        state.history.forEach { record ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Kebijakan versi ${record.policyVersion}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    // Tanggal tidak bisa diurai → dikatakan tidak terbaca, bukan
                    // diganti waktu karangan (Larangan L8).
                    text = ConsentDateFormat.label(record.consentedAtIso)
                        ?: "Waktu tidak terbaca dari server",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
