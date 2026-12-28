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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.data.apps.AppRule
import id.penjagaanak.core.data.apps.AppRuleStatus
import id.penjagaanak.core.data.apps.AppRulesRepository
import id.penjagaanak.core.data.apps.displayName
import id.penjagaanak.core.data.home.PendingRequest
import id.penjagaanak.core.policy.format.AppTargetFormat
import id.penjagaanak.core.ui.component.AppRuleRow
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaChip
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.PenjagaTextField
import id.penjagaanak.core.ui.component.PermissionRequestRow
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.format.DurationFormat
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
        onOpenLimit = viewModel::openLimitDialog,
        onSaveLimit = viewModel::setLimit,
        onDismissLimit = viewModel::dismissLimitDialog,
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
    onOpenLimit: (AppRule) -> Unit = {},
    onSaveLimit: (AppRule, Int?) -> Unit = { _, _ -> },
    onDismissLimit: () -> Unit = {},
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
            onOpenLimit = onOpenLimit,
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

    // Dialog batas harian dibuka dari keterangan baris aplikasi. Ditutup hanya
    // setelah server menjawab (atau orang tua membatalkan) — lihat AppsViewModel.
    val dialog = state.limitDialog
    if (dialog != null) {
        val rule = (state.rules as? AppsSection.Ready)?.data
            ?.firstOrNull { it.packageName == dialog.packageName }
        LimitDialog(
            dialog = dialog,
            saving = state.savingPackage == dialog.packageName,
            notice = state.notice,
            onSave = { menit -> if (rule != null) onSaveLimit(rule, menit) else Unit },
            onDismiss = onDismissLimit,
        )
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
    onOpenLimit: (AppRule) -> Unit,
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
                        // Batas harian hanya bisa diatur untuk aplikasi yang boleh
                        // dibuka. Aplikasi yang diblokir tidak punya waktu pemakaian
                        // untuk dibatasi.
                        val bisaDiatur = rule.status == AppRuleStatus.Diizinkan ||
                            rule.status == AppRuleStatus.Dibatasi
                        AppRuleRow(
                            appName = rule.displayName(),
                            allowed = rule.status == AppRuleStatus.Diizinkan ||
                                rule.status == AppRuleStatus.Dibatasi,
                            onToggle = { allowed -> onToggle(rule, allowed) },
                            enabled = savingPackage == null,
                            note = ruleNote(rule),
                            noteEmphasis = rule.status == AppRuleStatus.BelumDiatur,
                            onClick = if (bisaDiatur) {
                                { onOpenLimit(rule) }
                            } else {
                                null
                            },
                        )
                    }
                    SectionNote(
                        text = "Ketuk nama aplikasi untuk mengatur batas waktu hariannya. " +
                            "Aplikasi di luar daftar ini belum punya aturan tersimpan.",
                    )
                }
            }
        }
    }
}

/**
 * Keterangan baris aplikasi, mengikuti `desain/ui/orangtua-aplikasi.png`:
 * "Diizinkan · 1 jam/hari", "Diizinkan · tanpa batas", "Diblokir".
 *
 * Batas disebut **apa adanya** — angka yang tampil di sini adalah angka yang
 * benar-benar ditegakkan HP anak, bukan nilai bawaan (Larangan L8).
 */
internal fun ruleNote(rule: AppRule): String? = when (rule.status) {
    AppRuleStatus.Dibatasi -> {
        val menit = rule.dailyLimitMin
        if (menit != null && menit > 0) {
            "Diizinkan · ${DurationFormat.spoken(menit * 60_000L)}/hari"
        } else {
            // Server menolak `limited` tanpa angka, jadi keadaan ini hanya mungkin
            // dari data lama. Menyebut "tanpa batas" lebih jujur daripada mengarang
            // angka yang tidak tersimpan.
            "Diizinkan · tanpa batas"
        }
    }
    AppRuleStatus.Diizinkan -> "Diizinkan · tanpa batas"
    AppRuleStatus.Diblokir -> null
    AppRuleStatus.BelumDiatur -> "Belum diatur"
}

/**
 * Dialog pengaturan batas harian satu aplikasi.
 *
 * Pilihan cepat (15/30/60/120 menit) mendahului kolom isian karena keputusan
 * orang tua biasanya salah satu dari angka itu; kolom isian tetap ada untuk
 * angka lain. Tombol "Hapus batas" tersedia agar orang tua tidak perlu mengisi
 * angka untuk membatalkan batas.
 */
@Composable
private fun LimitDialog(
    dialog: AppsUiState.LimitDialog,
    saving: Boolean,
    notice: String?,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Isian awal mengikuti batas tersimpan. String kosong = belum diisi, bukan 0.
    var isian by remember(dialog.packageName, dialog.currentLimitMin) {
        mutableStateOf(dialog.currentLimitMin?.toString().orEmpty())
    }
    val menit = isian.trim().toIntOrNull()
    val valid = menit != null && menit in 1..AppRulesRepository.MAX_DAILY_LIMIT_MIN
    val galat = isian.isNotBlank() && !valid

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Batas waktu ${dialog.appName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
                Text(
                    text = "Berapa menit aplikasi ini boleh dipakai per hari?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    // Label ringkas: dialog sempit, dan "1j" sudah dibaca orang tua
                    // sebagai satu jam di seluruh aplikasi (DESIGN.md §2).
                    listOf(15, 30, 60, 120).forEach { cepat ->
                        PenjagaTextButton(
                            text = DurationFormat.short(cepat * 60_000L),
                            onClick = { isian = cepat.toString() },
                            enabled = !saving,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                PenjagaTextField(
                    value = isian,
                    onValueChange = { input ->
                        // Hanya angka; batas panjang mencegah angka raksasa yang
                        // membuat keyboard/parsing kacau.
                        isian = input.filter { it.isDigit() }.take(4)
                    },
                    label = "Menit per hari",
                    enabled = !saving,
                    keyboardType = KeyboardType.Number,
                    supportingText = if (galat) {
                        "Isi 1–${AppRulesRepository.MAX_DAILY_LIMIT_MIN} menit."
                    } else {
                        null
                    },
                    isError = galat,
                )
                if (notice != null) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { menit?.let(onSave) },
                enabled = valid && !saving,
            ) {
                Text(if (saving) "Menyimpan…" else "Simpan")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                if (dialog.currentLimitMin != null) {
                    TextButton(
                        onClick = { onSave(null) },
                        enabled = !saving,
                    ) { Text("Hapus batas") }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                ) { Text("Batal") }
            }
        },
    )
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
