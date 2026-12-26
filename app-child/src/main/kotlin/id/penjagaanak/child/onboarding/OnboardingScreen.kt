package id.penjagaanak.child.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar onboarding izin (`desain/ui/onboarding-izin.png`, PRD FR-03).
 *
 * Ditampilkan **hanya** bila izin wajib belum diberikan. Izin yang belum ada
 * fiturnya (Aksesibilitas, Administrator perangkat) sengaja tidak dicantumkan:
 * meminta izin sensitif tanpa fitur yang memakainya melanggar Larangan L8 dan
 * prinsip hak akses minimal.
 */
@Composable
fun OnboardingScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Orang tua memberi izin lewat layar Pengaturan sistem lalu kembali ke sini.
    // Tanpa pembacaan ulang saat resume, centangnya tetap kosong dan mereka
    // mengira izinnya tidak tersimpan.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    OnboardingContent(
        state = state,
        onOpenSettings = viewModel::openSettings,
        onRefresh = viewModel::refresh,
        onDone = onDone,
        modifier = modifier,
    )
}

@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    onOpenSettings: (PermissionKind) -> Unit,
    onRefresh: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val belum = state.permissions.filter { it.required && !it.granted }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(
                text = "Siapkan proteksi",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (state.allRequiredGranted) {
                    "Semua izin yang dibutuhkan sudah aktif."
                } else {
                    "Aktifkan izin berikut supaya batas waktu bisa berjalan."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PenjagaCard {
            state.permissions.forEach { permission ->
                PermissionRow(permission = permission, onOpenSettings = onOpenSettings)
            }
        }

        if (belum.isNotEmpty()) {
            // Sebab yang bisa ditindaklanjuti, bukan peringatan kosong: orang tua
            // perlu tahu akibatnya bila izin ini dilewati.
            StatusBanner(
                tone = BannerTone.WARNING,
                title = "Pemakaian belum bisa dihitung",
                message = "Tanpa Akses penggunaan, aplikasi tidak tahu berapa lama HP " +
                    "dipakai — batas waktu tidak akan berjalan.",
            )
        }

        PenjagaPrimaryButton(
            text = if (state.allRequiredGranted) "Lanjut" else "Lanjut tanpa izin",
            onClick = onDone,
        )

        PenjagaTextButton(
            text = "Periksa ulang",
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PermissionRow(
    permission: PermissionState,
    onOpenSettings: (PermissionKind) -> Unit,
) {
    val info = permission.kind.info()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(
            imageVector = if (permission.granted) {
                Icons.Outlined.CheckCircle
            } else {
                Icons.Outlined.ErrorOutline
            },
            contentDescription = if (permission.granted) "Sudah aktif" else "Belum aktif",
            tint = if (permission.granted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier
                .size(28.dp)
                .semantics { contentDescription = if (permission.granted) "Sudah aktif" else "Belum aktif" },
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = info.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = info.explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!permission.granted) {
            PenjagaTextButton(
                text = "Atur",
                onClick = { onOpenSettings(permission.kind) },
            )
        }
    }
}

/** Judul + penjelasan bahasa manusia untuk setiap izin (FR-03 AC1). */
internal data class PermissionInfo(val title: String, val explanation: String)

internal fun PermissionKind.info(): PermissionInfo = when (this) {
    PermissionKind.USAGE_ACCESS -> PermissionInfo(
        title = "Akses penggunaan",
        explanation = "Untuk tahu aplikasi apa yang dibuka dan berapa lama.",
    )
    PermissionKind.NOTIFICATIONS -> PermissionInfo(
        title = "Notifikasi",
        explanation = "Agar pemberitahuan pemantauan bisa tampil.",
    )
    PermissionKind.BATTERY -> PermissionInfo(
        title = "Baterai tanpa batas",
        explanation = "Agar pencatatan tidak dihentikan sistem saat HP menganggur.",
    )
}
