package id.penjagaanak.parent.dataanak

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaOutlinedButton
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar "Data anak" — hak subjek data orang tua (FR-15, UU PDP No. 27/2022).
 *
 * Dua hak yang dijamin undang-undang ada di sini: **ekspor** seluruh data anak
 * dan **hapus permanen** data anak. Keduanya memanggil server; tidak ada yang
 * dikerjakan di perangkat saja, karena data yang dimaksud ada di server.
 */
@Composable
fun ChildDataScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: ChildDataViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Dimuat ulang setiap layar dibuka: daftar anak bisa berubah dari perangkat
    // lain, dan state lama bisa memuat anak milik akun sebelumnya.
    LaunchedEffect(Unit) { viewModel.startFresh() }

    // Pemilih berkas sistem (SAF) dipakai alih-alih menulis ke folder aplikasi:
    // orang tua yang meminta salinan datanya harus bisa menyimpannya ke tempat
    // yang **ia** pilih (Drive, kartu SD, folder Unduhan) — bukan ke folder yang
    // tidak bisa ia temukan. Tanpa izin penyimpanan, tanpa FileProvider.
    val simpanBerkas = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val berkas = state.pendingExport
        if (uri == null || berkas == null) {
            viewModel.exportFinished(saved = false)
        } else {
            val ok = tulisBerkas(context, uri, berkas.json)
            viewModel.exportFinished(saved = ok)
        }
    }

    // Berkas ekspor siap → minta orang tua memilih tujuan penyimpanan. Dijalankan
    // sebagai efek karena pemilih berkas adalah API Activity, bukan state.
    LaunchedEffect(state.pendingExport) {
        val berkas = state.pendingExport ?: return@LaunchedEffect
        simpanBerkas.launch(berkas.fileName)
    }

    ChildDataContent(
        state = state,
        onSelectChild = viewModel::selectChild,
        onExport = viewModel::export,
        onDelete = viewModel::delete,
        onRetry = viewModel::startFresh,
        onNoticeShown = viewModel::noticeShown,
        onBack = onBack,
        modifier = modifier,
    )
}

/** Tulis isi ekspor ke URI yang dipilih orang tua. `false` bila gagal. */
private fun tulisBerkas(context: Context, uri: Uri, isi: String): Boolean =
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(isi.toByteArray(Charsets.UTF_8))
        } ?: return false
        true
    }.getOrDefault(false)

@Composable
internal fun ChildDataContent(
    state: ChildDataUiState,
    onSelectChild: (String) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onNoticeShown: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        if (onBack != null) {
            TextButton(onClick = onBack) { Text("← Lainnya") }
        }
        Text(
            text = "Data anak",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Anda berhak mendapatkan salinan data anak dan meminta penghapusan " +
                "permanennya (UU PDP No. 27/2022).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.loading && !state.hasChildren) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        } else {
            // Pesan hasil tindakan sengaja di luar cabang daftar anak: setelah
            // anak **terakhir** dihapus, daftarnya kosong dan pesan "dihapus
            // permanen" tetap harus terlihat. Di dalam cabang daftar, orang tua
            // tidak pernah tahu apakah penghapusannya berhasil.
            state.error?.let {
                StatusBanner(tone = BannerTone.WARNING, title = "Belum berhasil", message = it)
                if (!state.hasChildren) {
                    PenjagaPrimaryButton(text = "Coba lagi", onClick = onRetry)
                }
            }
            state.notice?.let {
                StatusBanner(tone = BannerTone.INFO, title = "Selesai", message = it)
                PenjagaOutlinedButton(text = "Tutup pesan", onClick = onNoticeShown)
            }
            // Angka baris yang benar-benar terhapus ditampilkan sebagai bukti;
            // "dihapus permanen" tanpa angka tidak bisa diperiksa orang tua.
            state.lastDeletion?.let { deletion ->
                SectionNote(
                    "Penghapusan ini mencakup ${deletion.totalRows} baris data di " +
                        "server. Jejak penghapusannya tercatat di log audit.",
                )
            }

            if (!state.hasChildren) {
                if (state.error == null && state.notice == null) {
                    StatusBanner(
                        tone = BannerTone.INFO,
                        title = "Belum ada profil anak",
                        message = "Tambahkan profil anak lebih dulu di menu Perangkat anak.",
                    )
                }
            } else {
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

                EksporCard(state = state, onExport = onExport)

                HapusCard(
                    state = state,
                    onAskDelete = { confirmDelete = true },
                )
            }
        }
    }

    if (confirmDelete) {
        val nama = state.selectedChild?.name ?: "anak ini"
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus semua data \"$nama\"?") },
            text = {
                Text(
                    "Seluruh data anak ini di server dihapus permanen: aturan aplikasi, " +
                        "jadwal, riwayat pemakaian, dan laporan. Tindakan ini tidak bisa " +
                        "dibatalkan — data yang sudah dihapus tidak bisa dipulihkan lewat " +
                        "aplikasi.\n\n" +
                        "Salinan cadangan (backup) server masih memuatnya sampai masa " +
                        "simpan cadangan habis.\n\n" +
                        "HP anak akan berhenti mendapat aturan dan perlu dipairing ulang.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) { Text("Hapus permanen") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun EksporCard(state: ChildDataUiState, onExport: () -> Unit) {
    PenjagaCard {
        Text(
            text = "Ekspor data",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Salinan data dalam satu berkas JSON: profil anak, perangkat, " +
                "aturan, jadwal, permintaan izin, pemakaian harian, dan event mentah " +
                "yang masih disimpan (maks. 2000 baris terbaru per jenis; jumlah " +
                "sebenarnya ikut ditulis di berkas).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PenjagaPrimaryButton(
            text = if (state.exporting) "Menyiapkan…" else "Ekspor data",
            onClick = onExport,
            enabled = !state.busy,
        )
        SectionNote(
            "Berkas disimpan ke tempat yang Anda pilih. Simpan di tempat yang aman — " +
                "isinya data tentang anak Anda.",
        )
    }
}

@Composable
private fun HapusCard(state: ChildDataUiState, onAskDelete: () -> Unit) {
    PenjagaCard {
        Text(
            text = "Hapus data",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Menghapus permanen seluruh data anak ini dari server, termasuk " +
                "riwayat pemakaian dan laporan. Tidak bisa dibatalkan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PenjagaOutlinedButton(
            text = if (state.deleting) "Menghapus…" else "Hapus permanen data anak",
            onClick = onAskDelete,
            enabled = !state.busy,
        )
    }
}
