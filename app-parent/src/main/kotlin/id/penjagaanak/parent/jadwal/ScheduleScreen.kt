package id.penjagaanak.parent.jadwal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.data.schedule.AllowedApp
import id.penjagaanak.core.data.schedule.ParentSchedule
import id.penjagaanak.core.data.schedule.ScheduleDraft
import id.penjagaanak.core.data.schedule.ScheduleMode
import id.penjagaanak.core.data.schedule.ScheduleRepository
import id.penjagaanak.core.data.schedule.ScheduleSettings
import id.penjagaanak.core.data.schedule.validate
import id.penjagaanak.core.policy.format.AppNameFormat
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
 * Dua bagian: **jadwal** jam belajar/tidur (bisa ditambah, disunting, dimatikan,
 * dan dihapus) serta **batas waktu harian** total semua aplikasi.
 *
 * Semua yang tampil berasal dari `/policy` — snapshot yang sama yang ditegakkan
 * HP anak — dan setiap perubahan dikirim ke server sebelum layar menganggapnya
 * tersimpan (Larangan L8).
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
        onAddSchedule = viewModel::openNewScheduleDialog,
        onEditSchedule = viewModel::openEditScheduleDialog,
        onToggleSchedule = viewModel::setScheduleEnabled,
        onDialogChange = viewModel::updateScheduleDialog,
        onSaveSchedule = viewModel::saveSchedule,
        onDeleteSchedule = viewModel::deleteSchedule,
        onDismissSchedule = viewModel::dismissScheduleDialog,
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
    onAddSchedule: () -> Unit,
    onEditSchedule: (ParentSchedule) -> Unit,
    onToggleSchedule: (ParentSchedule, Boolean) -> Unit,
    onDialogChange: ((ScheduleUiState.ScheduleDialog) -> ScheduleUiState.ScheduleDialog) -> Unit,
    onSaveSchedule: () -> Unit,
    onDeleteSchedule: (ParentSchedule) -> Unit,
    onDismissSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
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
            // Tombol tambah hanya berarti bila sudah ada anak yang bisa diberi
            // jadwal; tanpa itu ia hanya membuka dialog yang pasti ditolak server.
            if (state.childId != null) {
                IconButton(
                    onClick = onAddSchedule,
                    enabled = !state.savingSchedule,
                    modifier = Modifier.semantics { contentDescription = "Tambah jadwal" },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        val notice = state.notice
        if (notice != null && state.scheduleDialog == null) {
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
                SchedulesSection(
                    schedules = section.data?.schedules.orEmpty(),
                    togglingId = state.togglingScheduleId,
                    saving = state.savingSchedule,
                    onEdit = onEditSchedule,
                    onToggle = onToggleSchedule,
                )
                DailyLimitCard(
                    dailyLimitMin = section.data?.dailyLimitMin,
                    onEdit = onOpenLimit,
                )
            }
        }

        // Aturan baru sampai ke HP anak saat launcher-nya menarik `/policy`.
        // Menyebut "seketika" akan menjanjikan yang belum ada.
        Text(
            text = "Jadwal disimpan di server dan dipakai HP anak saat launcher-nya " +
                "dibuka kembali. Saat HP anak offline, aturan terakhir yang tersimpan " +
                "tetap berlaku.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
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

    val jadwalDialog = state.scheduleDialog
    if (jadwalDialog != null) {
        ScheduleDialog(
            dialog = jadwalDialog,
            allowedApps = (state.settings as? ScheduleSection.Ready)?.data?.allowedApps.orEmpty(),
            saving = state.savingSchedule,
            notice = state.notice,
            onChange = onDialogChange,
            onSave = onSaveSchedule,
            onDelete = onDeleteSchedule,
            onDismiss = onDismissSchedule,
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
private fun SchedulesSection(
    schedules: List<ParentSchedule>,
    togglingId: String?,
    saving: Boolean,
    onEdit: (ParentSchedule) -> Unit,
    onToggle: (ParentSchedule, Boolean) -> Unit,
) {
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
                message = "Tambahkan jadwal jam belajar atau jam tidur lewat tombol + " +
                    "di kanan atas. Jadwal hanya berlaku di hari yang dipilih.",
                icon = Icons.Outlined.Schedule,
            )
        } else {
            schedules.forEach { schedule ->
                ScheduleRow(
                    schedule = schedule,
                    toggling = togglingId == schedule.id,
                    enabled = !saving && togglingId == null,
                    onEdit = { onEdit(schedule) },
                    onToggle = { onToggle(schedule, it) },
                )
            }
        }
    }
}

/**
 * Satu jadwal: nama, ringkasan hari & jam, chip hari, dan sakelar aktif.
 *
 * Seluruh baris (kecuali sakelar) bisa diketuk untuk menyunting.
 */
@Composable
private fun ScheduleRow(
    schedule: ParentSchedule,
    toggling: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onEdit)
            .padding(vertical = Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = schedule.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = scheduleSummary(schedule),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = schedule.enabled,
                onCheckedChange = onToggle,
                enabled = enabled && !toggling,
                modifier = Modifier.semantics {
                    contentDescription = if (schedule.enabled) {
                        "Jadwal ${schedule.name} aktif. Ketuk untuk mematikan."
                    } else {
                        "Jadwal ${schedule.name} nonaktif. Ketuk untuk menyalakan."
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                ),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            (1..7).forEach { iso ->
                DayDot(iso = iso, active = iso in schedule.days)
            }
        }
        if (!schedule.enabled) {
            // Sakelar mati harus terbaca sebagai kalimat, bukan hanya posisi
            // sakelar — pembaca layar dan orang tua yang memeriksa cepat perlu
            // tahu jadwal ini tidak sedang ditegakkan.
            Text(
                text = "Nonaktif — jadwal ini tidak ditegakkan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Lingkaran satu huruf hari, seperti di `desain/ui/orangtua-jadwal.png`. */
@Composable
private fun DayDot(iso: Int, active: Boolean) {
    Box(
        modifier = Modifier
            .semantics {
                contentDescription = "${dayName(iso)} ${if (active) "dipilih" else "tidak dipilih"}"
            },
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            PenjagaChip(
                text = dayInitial(iso),
                modifier = Modifier.semantics { contentDescription = dayName(iso) },
            )
        } else {
            // Hari yang tidak dipilih memakai permukaan kartu, bukan chip —
            // warna saja tidak cukup, jadi teksnya tetap ada.
            androidx.compose.material3.Surface(
                shape = id.penjagaanak.core.ui.theme.PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = dayInitial(iso),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Ringkasan satu baris: "Sen–Jum · 18:00–20:00".
 *
 * Dipisah sebagai fungsi murni supaya bisa diuji tanpa perangkat — jam yang
 * salah tulis di ringkasan membuat orang tua mengira jadwalnya berlaku di jam
 * yang berbeda.
 */
internal fun scheduleSummary(schedule: ParentSchedule): String =
    "${scheduleDaysLabel(schedule.days)} · ${schedule.startTime}–${schedule.endTime}"

/** Huruf satu karakter untuk chip hari (Senin & Sabtu sama-sama "S"). */
internal fun dayInitial(iso: Int): String = dayName(iso).first().toString()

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

/** Mode jadwal dalam kalimat yang bisa dibaca orang tua. */
internal fun scheduleModeLabel(mode: ScheduleMode): String = when (mode) {
    ScheduleMode.KunciSemua -> "Semua aplikasi dikunci"
    ScheduleMode.HanyaYangDiizinkan -> "Hanya aplikasi yang diizinkan"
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

/**
 * Dialog tambah/ubah jadwal.
 *
 * Isian divalidasi dengan fungsi yang sama dengan server (`ScheduleDraft.validate`),
 * jadi tombol Simpan sudah mati sebelum permintaan yang pasti ditolak dikirim.
 */
@Composable
private fun ScheduleDialog(
    dialog: ScheduleUiState.ScheduleDialog,
    allowedApps: List<AllowedApp>,
    saving: Boolean,
    notice: String?,
    onChange: ((ScheduleUiState.ScheduleDialog) -> ScheduleUiState.ScheduleDialog) -> Unit,
    onSave: () -> Unit,
    onDelete: (ParentSchedule) -> Unit,
    onDismiss: () -> Unit,
) {
    val draf = ScheduleDraft(
        name = dialog.name,
        days = dialog.days,
        startTime = dialog.startTime,
        endTime = dialog.endTime,
        mode = dialog.mode,
        allowedPackages = dialog.allowedPackages.toList(),
    )
    val galat = draf.validate()

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (dialog.editing == null) "Jadwal baru" else "Ubah jadwal") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                PenjagaTextField(
                    value = dialog.name,
                    onValueChange = { input ->
                        onChange { it.copy(name = input.take(60)) }
                    },
                    label = "Nama jadwal",
                    enabled = !saving,
                )

                Text(
                    text = "Hari",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    (1..7).forEach { iso ->
                        FilterChip(
                            selected = iso in dialog.days,
                            onClick = {
                                onChange { it.copy(days = toggleDay(it.days, iso)) }
                            },
                            label = { Text(dayInitial(iso)) },
                            enabled = !saving,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                ) {
                    PenjagaTextField(
                        value = dialog.startTime,
                        onValueChange = { input ->
                            onChange { it.copy(startTime = input.take(5)) }
                        },
                        label = "Mulai (HH:MM)",
                        enabled = !saving,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    PenjagaTextField(
                        value = dialog.endTime,
                        onValueChange = { input ->
                            onChange { it.copy(endTime = input.take(5)) }
                        },
                        label = "Selesai (HH:MM)",
                        enabled = !saving,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                SectionNote(
                    text = "Jam selesai lebih awal dari jam mulai berarti jadwal melewati " +
                        "tengah malam, mis. 20.30–06.00 untuk jam tidur.",
                )

                Text(
                    text = "Yang terjadi saat jadwal berlaku",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    ScheduleMode.entries.forEach { mode ->
                        FilterChip(
                            selected = dialog.mode == mode,
                            onClick = {
                                onChange {
                                    it.copy(
                                        mode = mode,
                                        // Allowlist tidak berlaku di mode kunci
                                        // semua; menyisakannya akan ditolak server.
                                        allowedPackages = if (mode == ScheduleMode.KunciSemua) {
                                            emptySet()
                                        } else {
                                            it.allowedPackages
                                        },
                                    )
                                }
                            },
                            label = { Text(scheduleModeLabel(mode)) },
                            enabled = !saving,
                        )
                    }
                }

                if (dialog.mode == ScheduleMode.HanyaYangDiizinkan) {
                    AllowedAppsPicker(
                        allowedApps = allowedApps,
                        selected = dialog.allowedPackages,
                        enabled = !saving,
                        onToggle = { paket ->
                            onChange { it.copy(allowedPackages = it.allowedPackages.toggle(paket)) }
                        },
                    )
                }

                if (galat != null) {
                    Text(
                        text = galat,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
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
                onClick = onSave,
                enabled = galat == null && !saving,
            ) {
                Text(if (saving) "Menyimpan…" else "Simpan")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                if (dialog.editing != null) {
                    TextButton(
                        onClick = { onDelete(dialog.editing) },
                        enabled = !saving,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.padding(end = Space.xs),
                        )
                        Text("Hapus")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                ) { Text("Batal") }
            }
        },
    )
}

/**
 * Pemilih aplikasi untuk jadwal `allow_only`.
 *
 * Daftar hanya berisi aplikasi yang sudah diizinkan orang tua (`allowed`), bukan
 * seluruh paket di HP anak: memasukkan aplikasi terblokir ke allowlist jadwal
 * akan membukanya selama jadwal berlaku, karena jadwal diperiksa sebelum aturan
 * per-aplikasi.
 */
@Composable
private fun AllowedAppsPicker(
    allowedApps: List<AllowedApp>,
    selected: Set<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit,
) {
    if (allowedApps.isEmpty()) {
        SectionNote(
            text = "Belum ada aplikasi yang diizinkan. Izinkan dulu di tab Aplikasi, " +
                "lalu kembali ke sini untuk memilihnya.",
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        allowedApps.forEach { app ->
            val nama = app.label?.takeIf { it.isNotBlank() }
                ?: AppNameFormat.display(app.packageName)
            val aktif = app.packageName in selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Space.touchTarget)
                    .clickable(enabled = enabled) { onToggle(app.packageName) }
                    .semantics {
                        contentDescription = if (aktif) {
                            "$nama dipilih untuk jadwal ini."
                        } else {
                            "$nama tidak dipilih untuk jadwal ini."
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = nama,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                // Teks "Dipilih"/"Tidak" selain warna centang: status tidak boleh
                // disampaikan lewat warna saja (DESIGN.md §6).
                Text(
                    text = if (aktif) "Dipilih" else "Tidak",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (aktif) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/** Tambah atau buang satu hari dari himpunan. */
internal fun toggleDay(days: Set<Int>, iso: Int): Set<Int> =
    if (iso in days) days - iso else days + iso

/** Tambah atau buang satu paket dari himpunan. */
internal fun Set<String>.toggle(paket: String): Set<String> =
    if (paket in this) this - paket else this + paket
