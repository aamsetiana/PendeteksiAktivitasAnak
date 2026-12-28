package id.penjagaanak.parent.jadwal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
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
import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleMode
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaChip
import id.penjagaanak.core.ui.component.PenjagaProgressBar
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.PenjagaTextField
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.format.DurationFormat
import id.penjagaanak.core.ui.theme.Space

/**
 * Tab Jadwal orang tua (`desain/ui/orangtua-jadwal.png`).
 *
 * Dua bagian: **batas waktu harian** total semua aplikasi (bisa diatur di sini) dan
 * daftar **jadwal** (jam belajar/tidur) yang dibaca dari `/policy`.
 *
 * Jadwal belum bisa dibuat dari aplikasi — belum ada endpoint tulisnya. Karena itu
 * bagian jadwal hanya menampilkan yang benar-benar tersimpan di server; bila
 * kosong, ia menyebut terus terang bahwa belum ada jadwal (Larangan L8).
 */
@Composable
fun ScheduleScreen(
    modifier: Modifier = Modifier,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Aturan bisa diubah dari perangkat lain; muat ulang setiap layar aktif.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    ScheduleContent(
        state = state,
        onRetry = viewModel::refresh,
        onOpenLimit = viewModel::openLimitDialog,
        onSaveLimit = viewModel::setDailyLimit,
        onDismissLimit = viewModel::dismissLimitDialog,
        modifier = modifier,
    )
}

@Composable
internal fun ScheduleContent(
    state: ScheduleUiState,
    onRetry: () -> Unit,
    onOpenLimit: () -> Unit,
    onSaveLimit: (Int?) -> Unit,
    onDismissLimit: () -> Unit,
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
                text = "Jadwal & batas",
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

        when (val section = state.settings) {
            ScheduleSection.Loading -> Text(
                text = "Memuat jadwal…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is ScheduleSection.Failed -> Column(
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Text(
                    text = section.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    PenjagaTextButton(text = "Coba lagi", onClick = onRetry)
                }
            }

            is ScheduleSection.Ready -> {
                DailyLimitCard(
                    dailyLimitMin = section.data?.dailyLimitMin,
                    onEdit = onOpenLimit,
                )
                SchedulesSection(schedules = section.data?.schedules.orEmpty())
            }
        }
    }

    val dialog = state.limitDialog
    if (dialog != null) {
        DailyLimitDialog(
            dialog = dialog,
            saving = state.savingLimit,
            notice = state.notice,
            onSave = onSaveLimit,
            onDismiss = onDismissLimit,
        )
    }
}

/**
 * Kartu "Batas waktu harian — Total semua aplikasi".
 *
 * Angka yang tampil adalah angka yang tersimpan di server dan ditegakkan HP anak.
 * Bila orang tua belum menetapkannya, kartu menyebut "Belum ditetapkan" — bukan
 * angka bawaan (Larangan L8).
 */
@Composable
private fun DailyLimitCard(
    dailyLimitMin: Int?,
    onEdit: () -> Unit,
) {
    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Batas waktu harian",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Total semua aplikasi",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = dailyLimitMin?.let { DurationFormat.spoken(it * 60_000L) } ?: "Belum ditetapkan",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (dailyLimitMin != null) {
            // Batang penuh = batas sudah ditetapkan. Nilai pemakaian hari ini tidak
            // ditampilkan di sini: tab ini mengatur aturan, bukan melaporkan
            // pemakaian (itu di Beranda, dengan data nyata dari server).
            PenjagaProgressBar(
                value = 1f,
                description = "Batas waktu harian ${DurationFormat.spoken(dailyLimitMin * 60_000L)} untuk semua aplikasi",
            )
        }
        Box {
            PenjagaTextButton(
                text = if (dailyLimitMin == null) "Atur batas" else "Ubah batas",
                onClick = onEdit,
            )
        }
    }
}

@Composable
private fun SchedulesSection(schedules: List<ParentSchedule>) {
    PenjagaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Jadwal",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (schedules.isNotEmpty()) {
                PenjagaChip("${schedules.size} jadwal")
            }
        }
        if (schedules.isEmpty()) {
            EmptyState(
                title = "Belum ada jadwal",
                message = "Jadwal jam belajar dan jam tidur belum bisa dibuat dari aplikasi. " +
                    "Yang tampil di sini hanya jadwal yang benar-benar tersimpan di server.",
                icon = Icons.Outlined.Schedule,
            )
        } else {
            schedules.forEach { schedule ->
                ScheduleRow(schedule)
            }
        }
    }
}

@Composable
private fun ScheduleRow(schedule: ParentSchedule) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            text = schedule.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "${scheduleDaysLabel(schedule.days)} · ${schedule.startTime}–${schedule.endTime}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = when (schedule.mode) {
                ScheduleMode.KunciSemua -> "Semua aplikasi dikunci"
                ScheduleMode.HanyaYangDiizinkan -> "Hanya aplikasi yang diizinkan"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Label hari yang dibaca orang tua: "Setiap hari", "Sen–Jum", "Sabtu, Minggu". */
internal fun scheduleDaysLabel(days: Set<Int>): String {
    if (days.isEmpty()) return "Tanpa hari"
    if (days.size == 7) return "Setiap hari"

    val urut = days.sorted()
    // Rentang berurutan ditulis ringkas (mis. 1..5 → "Sen–Jum") agar mudah dibaca.
    if (urut.size >= 2 && urut == (urut.first()..urut.last()).toList()) {
        return "${dayName(urut.first())}–${dayName(urut.last())}"
    }
    return urut.joinToString(", ") { dayName(it) }
}

private fun dayName(iso: Int): String = when (iso) {
    1 -> "Sen"
    2 -> "Sel"
    3 -> "Rab"
    4 -> "Kam"
    5 -> "Jum"
    6 -> "Sab"
    7 -> "Min"
    else -> iso.toString()
}

/**
 * Dialog pengaturan batas total semua aplikasi.
 *
 * Pilihan cepat (30/60/120/240 menit) mendahului kolom isian karena keputusan
 * orang tua biasanya salah satu angka itu; kolom isian tetap ada untuk angka lain.
 */
@Composable
private fun DailyLimitDialog(
    dialog: ScheduleUiState.LimitDialog,
    saving: Boolean,
    notice: String?,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var isian by remember(dialog.currentLimitMin) {
        mutableStateOf(dialog.currentLimitMin?.toString().orEmpty())
    }
    val menit = isian.trim().toIntOrNull()
    val valid = menit != null && menit in 1..ScheduleRepository.MAX_DAILY_LIMIT_MIN
    val galat = isian.isNotBlank() && !valid

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Batas waktu harian") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
                Text(
                    text = "Berapa menit total semua aplikasi boleh dipakai per hari?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    listOf(30, 60, 120, 240).forEach { cepat ->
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
                        isian = input.filter { it.isDigit() }.take(4)
                    },
                    label = "Menit per hari",
                    enabled = !saving,
                    keyboardType = KeyboardType.Number,
                    supportingText = if (galat) {
                        "Isi 1–${ScheduleRepository.MAX_DAILY_LIMIT_MIN} menit."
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
