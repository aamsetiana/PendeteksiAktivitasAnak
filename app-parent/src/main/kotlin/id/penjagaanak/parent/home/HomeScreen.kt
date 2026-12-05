package id.penjagaanak.parent.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import id.penjagaanak.core.data.home.AppUsage
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaChip
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.PermissionRequestRow
import id.penjagaanak.core.ui.component.ProtectionStatusCard
import id.penjagaanak.core.ui.component.UsageRow
import id.penjagaanak.core.policy.format.AppNameFormat
import id.penjagaanak.core.policy.format.AppTargetFormat
import id.penjagaanak.core.ui.format.DurationFormat
import id.penjagaanak.core.ui.format.LastSeenFormat
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar Beranda orang tua (`DESIGN.md` layar 03, `desain/ui/orangtua-beranda.png`).
 *
 * Urutan bagian: sapaan → kartu status → permintaan izin → aktivitas hari ini.
 * Setiap bagian menangani tiga keadaan: memuat, gagal, dan belum ada data.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Muat ulang setiap layar kembali aktif. Status "HP anak terhubung" berubah
    // karena tindakan yang terjadi di luar layar ini (orang tua mempairing HP anak
    // dari tab Lainnya, atau perangkat memutuskan hubungan). Tanpa ini, Beranda
    // tetap menampilkan keadaan lama sampai aplikasi dibuka ulang.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    HomeContent(
        state = state,
        onApprove = { request -> viewModel.decide(request, approve = true) },
        onReject = { request -> viewModel.decide(request, approve = false) },
        onRetry = viewModel::refresh,
        onNoticeShown = viewModel::noticeShown,
        modifier = modifier,
    )
}

@Composable
internal fun HomeContent(
    state: HomeUiState,
    onApprove: (PendingRequest) -> Unit,
    onReject: (PendingRequest) -> Unit,
    onRetry: () -> Unit,
    onNoticeShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        Greeting(name = state.greetingName)
        ProtectionSection(state = state, onRetry = onRetry)
        RequestsSection(
            section = state.requests,
            decidingRequestId = state.decidingRequestId,
            onApprove = onApprove,
            onReject = onReject,
            onRetry = onRetry,
        )
        ActivitySection(section = state.activity, onRetry = onRetry)

        // Catatan hasil aksi (mis. "Izin diberikan.") — teks, bukan hanya warna.
        //
        // Ditampilkan beberapa detik lalu dihapus. Sebelumnya `LaunchedEffect`
        // memanggil `onNoticeShown()` **tanpa jeda**, sehingga pesan hilang pada
        // frame berikutnya dan orang tua tidak pernah membacanya.
        state.notice?.let { notice ->
            LaunchedEffect(notice) {
                delay(NOTICE_VISIBLE_MS)
                onNoticeShown()
            }
            Text(
                text = notice,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Sapaan. Tanpa nama tersimpan → "Halo" saja, bukan nama karangan (L8). */
@Composable
private fun Greeting(name: String?) {
    Text(
        text = if (name.isNullOrBlank()) "Halo" else "Halo, $name",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ProtectionSection(state: HomeUiState, onRetry: () -> Unit) {
    val requestCount = when (val section = state.requests) {
        is Section.Ready -> section.data?.size ?: 0
        else -> null
    }
    ProtectionStatusCard(
        // Tiga keadaan dibedakan dengan jujur: belum ada profil, profil ada tetapi
        // HP anak belum terhubung, dan perlindungan benar-benar berjalan.
        title = when {
            !state.isPaired -> "Belum terhubung"
            state.isProtectionActive -> "Anak Anda terlindungi"
            state.pairedDeviceCount == null -> "Status perangkat belum diketahui"
            // HP sudah terhubung tetapi berhenti melapor: aturan mungkin masih
            // tersimpan, tetapi tidak ada bukti perangkatnya hidup.
            state.lastSeenIsStale -> "HP anak belum melapor lagi"
            else -> "HP anak belum terhubung"
        },
        statusLabel = when {
            !state.isPaired -> "Belum aktif"
            state.isProtectionActive -> "Aktif"
            state.pairedDeviceCount == null -> "Belum diketahui"
            state.lastSeenIsStale -> "Perlu diperiksa"
            else -> "Menunggu HP anak"
        },
        protected = state.isProtectionActive,
        metrics = listOf(
            // Waktu layar & aplikasi aktif berasal dari laporan harian (Fase 2).
            "Waktu layar" to screenTimeLabel(state.activity),
            "Aplikasi aktif" to appCountLabel(state.activity),
            "Izin menunggu" to requestCount?.toString(),
        ),
        // Hanya ditampilkan bila server benar-benar mengirim waktunya. Baris kosong
        // lebih jujur daripada "0 menit lalu" untuk perangkat yang belum pernah
        // melapor (Larangan L8). Deret metrik tetap tiga kolom sesuai desain.
        footnote = LastSeenFormat.relativeLabel(state.lastSeenAt)
            ?.let { "Terakhir melapor: $it" },
    )
    when (val activity = state.activity) {
        is Section.Failed -> RetryNotice(message = activity.message, onRetry = onRetry)
        else -> Unit
    }
}

private fun screenTimeLabel(section: Section<List<AppUsage>>): String? = when (section) {
    is Section.Ready -> section.data
        ?.takeIf { it.isNotEmpty() }
        ?.sumOf { it.totalMs }
        ?.takeIf { it > 0 }
        ?.let(DurationFormat::short)

    else -> null
}

private fun appCountLabel(section: Section<List<AppUsage>>): String? = when (section) {
    is Section.Ready -> section.data?.count()?.takeIf { it > 0 }?.toString()
    else -> null
}

@Composable
private fun RequestsSection(
    section: Section<List<PendingRequest>>,
    decidingRequestId: String?,
    onApprove: (PendingRequest) -> Unit,
    onReject: (PendingRequest) -> Unit,
    onRetry: () -> Unit,
) {
    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Permintaan izin",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            when (section) {
                is Section.Ready -> {
                    val count = section.data?.size ?: 0
                    if (count > 0) {
                        PenjagaChip("$count baru", tone = BannerTone.LOCKED)
                    }
                }
                is Section.Failed -> PenjagaChip("Gagal dimuat", tone = BannerTone.WARNING)
                Section.Loading -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        when (section) {
            Section.Loading -> LoadingText("Memuat permintaan izin…")
            is Section.Failed -> RetryNotice(message = section.message, onRetry = onRetry)
            is Section.Ready -> {
                val items = section.data.orEmpty()
                if (items.isEmpty()) {
                    EmptyState(
                        title = "Tidak ada permintaan",
                        message = "Permintaan izin dari anak akan muncul di sini.",
                        icon = Icons.Outlined.NotificationsNone,
                    )
                } else {
                    items.forEach { request ->
                        PermissionRequestRow(
                            appName = request.displayName(),
                            reason = request.reason,
                            onApprove = { onApprove(request) },
                            onReject = { onReject(request) },
                            enabled = decidingRequestId == null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivitySection(section: Section<List<AppUsage>>, onRetry: () -> Unit) {
    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Aktivitas hari ini",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (section is Section.Ready && !section.data.isNullOrEmpty()) {
                PenjagaTextButton(text = "Lihat semua", onClick = { /* Fase 2 */ })
            }
        }
        when (section) {
            Section.Loading -> LoadingText("Memuat aktivitas…")
            is Section.Failed -> RetryNotice(message = section.message, onRetry = onRetry)
            is Section.Ready -> {
                val items = section.data.orEmpty()
                if (items.isEmpty()) {
                    EmptyState(
                        title = "Belum ada data aktivitas",
                        message = "Data pemakaian akan muncul setelah perangkat anak terhubung dan mengirim laporan.",
                        icon = Icons.Outlined.Apps,
                    )
                } else {
                    items.sortedByDescending { it.totalMs }.forEach { usage ->
                        UsageRow(
                            appName = AppNameFormat.display(usage.packageName),
                            detail = DurationFormat.spoken(usage.totalMs),
                            valueLabel = DurationFormat.short(usage.totalMs),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Galat + tombol coba lagi — jelas apa yang terjadi dan apa yang bisa dilakukan. */
@Composable
private fun RetryNotice(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            PenjagaTextButton(text = "Coba lagi", onClick = onRetry)
        }
    }
}

/**
 * Nama target untuk ditampilkan.
 *
 * Memakai [AppTargetFormat], bukan [AppNameFormat]: permintaan bisa menyangkut
 * domain, dan domain yang diproses sebagai nama paket berubah menjadi "Com".
 */
internal fun PendingRequest.displayName(): String = AppTargetFormat.display(targetType, target)

/**
 * Lama catatan hasil aksi terlihat.
 *
 * Cukup lama untuk dibaca (sekitar dua kali baca kalimat pendek), cukup singkat
 * agar tidak menumpuk di layar.
 */
private const val NOTICE_VISIBLE_MS = 4_000L
