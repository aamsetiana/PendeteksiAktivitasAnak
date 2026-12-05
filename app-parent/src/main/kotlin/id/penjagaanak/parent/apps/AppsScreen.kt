package id.penjagaanak.parent.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import id.penjagaanak.core.data.apps.displayName
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.policy.format.AppTargetFormat
import id.penjagaanak.core.ui.component.AppRuleRow
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaChip
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.PermissionRequestRow
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.theme.Space

/**
 * Tab Aplikasi orang tua — mengatur aplikasi mana yang boleh dibuka anak.
 *
 * Inilah tempat orang tua mengubah allowlist yang dipakai launcher anak
 * (ADR-002). Urutan: permintaan izin yang menunggu → aturan per aplikasi.
 */
@Composable
fun AppsScreen(
    modifier: Modifier = Modifier,
    viewModel: AppsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Aturan bisa diubah dari perangkat lain dan permintaan izin baru bisa masuk
    // saat orang tua berada di aplikasi lain. Muat ulang setiap layar aktif.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    AppsContent(
        state = state,
        onToggle = viewModel::setAllowed,
        onApprove = { request -> viewModel.decide(request, approve = true) },
        onReject = { request -> viewModel.decide(request, approve = false) },
        onRetry = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
internal fun AppsContent(
    state: AppsUiState,
    onToggle: (AppRule, Boolean) -> Unit,
    onApprove: (PendingRequest) -> Unit,
    onReject: (PendingRequest) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(
                text = "Aplikasi",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = state.childName?.let { "Aturan untuk $it" } ?: "Aturan untuk perangkat anak",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val notice = state.notice
        if (notice != null) {
            SectionNote(text = notice)
        }

        PendingAppsSection(
            section = state.requests,
            decidingRequestId = state.decidingRequestId,
            onApprove = onApprove,
            onReject = onReject,
            onRetry = onRetry,
        )

        RulesSection(
            section = state.rules,
            savingPackage = state.savingPackage,
            onToggle = onToggle,
            onRetry = onRetry,
        )

        // Aturan kini benar-benar dipakai HP anak (diverifikasi di emulator), tetapi
        // baru berlaku saat launcher anak kembali aktif — belum ada push. Menyebut
        // "seketika" akan menjanjikan yang belum ada.
        Text(
            text = "Perubahan disimpan di server dan dipakai HP anak saat launcher-nya " +
                "dibuka kembali. Saat HP anak offline, aturan terakhir yang tersimpan " +
                "tetap berlaku.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        // Ruang agar baris terakhir tidak menempel ke tepi/nav bar saat digulir.
        Spacer(Modifier.height(Space.lg))
    }
}

@Composable
private fun PendingAppsSection(
    section: AppsSection<List<PendingRequest>>,
    decidingRequestId: String?,
    onApprove: (PendingRequest) -> Unit,
    onReject: (PendingRequest) -> Unit,
    onRetry: () -> Unit,
) {
    // Tidak ada permintaan = tidak perlu kartu kosong yang mengambil ruang.
    if (section is AppsSection.Ready && section.data.isNullOrEmpty()) return

    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Menunggu persetujuan",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            when (section) {
                is AppsSection.Ready -> PenjagaChip(
                    "${section.data?.size ?: 0} baru",
                    tone = BannerTone.LOCKED,
                )
                is AppsSection.Failed -> PenjagaChip("Gagal dimuat", tone = BannerTone.WARNING)
                AppsSection.Loading -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        when (section) {
            AppsSection.Loading -> LoadingText("Memuat permintaan…")
            is AppsSection.Failed -> RetryNotice(section.message, onRetry)
            is AppsSection.Ready -> (section.data.orEmpty()).forEach { request ->
                PermissionRequestRow(
                    appName = AppTargetFormat.display(request.targetType, request.target),
                    reason = request.reason,
                    onApprove = { onApprove(request) },
                    onReject = { onReject(request) },
                    enabled = decidingRequestId == null,
                )
            }
        }
    }
}

@Composable
private fun RulesSection(
    section: AppsSection<List<AppRule>>,
    savingPackage: String?,
    onToggle: (AppRule, Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Aturan aplikasi",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (section is AppsSection.Ready && !section.data.isNullOrEmpty()) {
                PenjagaChip("${section.data.size} aplikasi")
            }
        }
        when (section) {
            AppsSection.Loading -> LoadingText("Memuat aturan aplikasi…")
            is AppsSection.Failed -> RetryNotice(section.message, onRetry)
            is AppsSection.Ready -> {
                val items = section.data.orEmpty()
                if (items.isEmpty()) {
                    EmptyState(
                        title = "Belum ada aturan aplikasi",
                        message = "Belum ada aplikasi yang aturannya tersimpan untuk anak ini. " +
                            "Saat anak meminta izin, aplikasinya muncul di sini untuk Anda izinkan.",
                        icon = Icons.Outlined.Apps,
                    )
                } else {
                    items.sortedBy { it.displayName().lowercase() }.forEach { rule ->
                        AppRuleRow(
                            appName = rule.displayName(),
                            allowed = rule.status == AppRuleStatus.Diizinkan,
                            onToggle = { allowed -> onToggle(rule, allowed) },
                            enabled = savingPackage == null,
                            note = when (rule.status) {
                                // Batas menit belum bisa diatur; jangan janjikan.
                                AppRuleStatus.Dibatasi -> "Dibatasi waktu (belum dapat diatur)"
                                AppRuleStatus.BelumDiatur -> "Belum diatur"
                                else -> null
                            },
                        )
                    }
                    SectionNote(
                        text = "Aplikasi di luar daftar ini belum punya aturan tersimpan.",
                    )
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

@Composable
private fun RetryNotice(message: String, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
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
