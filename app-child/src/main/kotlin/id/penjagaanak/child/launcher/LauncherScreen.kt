package id.penjagaanak.child.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.AppIconGrid
import id.penjagaanak.core.ui.component.AppIconImage
import id.penjagaanak.core.ui.component.BlockScreen
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.PenjagaProgressBar
import id.penjagaanak.core.ui.component.RemainingTimeCard
import id.penjagaanak.core.ui.format.DurationFormat
import id.penjagaanak.core.ui.theme.PillShape
import id.penjagaanak.core.ui.theme.Space
import id.penjagaanak.core.ui.theme.statusColors

/**
 * Launcher anak (`desain/ui/anak-launcher.png`).
 *
 * Urutan: sapaan + tanggal → grid aplikasi yang diizinkan → pemakaian waktu →
 * kartu sisa waktu (FR-07) → catatan penjelasan untuk anak.
 *
 * Tidak ada iklan, tautan keluar, atau notifikasi pihak ketiga (`DESIGN.md` §6 no. 5).
 */
@Composable
fun LauncherScreen(
    onOpenApp: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LauncherViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Muat ulang aturan setiap layar kembali aktif, lalu teruskan dengan polling
    // selama layar tampil. Tanpa polling, perubahan dari HP orang tua baru berlaku
    // setelah launcher ditinggalkan dan dibuka lagi (FR-05 AC2 meminta < 10 detik).
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        viewModel.startPolling()
        onPauseOrDispose { viewModel.stopPolling() }
    }

    // Ikon asli dimuat sekali per paket, lalu di-cache selama layar hidup.
    val icons = remember(state.apps) {
        state.apps.associate { app ->
            app.packageName to loadIcon(context, app.packageName)
        }
    }

    // Orang tua bisa menyetujui permintaan izin **selagi** layar blokir tampil.
    // Begitu aturan baru tiba, ViewModel meminta aplikasinya dibuka; tanpa ini
    // anak tetap melihat "sedang dikunci" dan mengira permintaannya diabaikan.
    LaunchedEffect(state.openRequested) {
        val paket = state.openRequested ?: return@LaunchedEffect
        onOpenApp(paket)
        viewModel.consumeOpenRequest()
    }

    // Layar blokir (FR-06) menutupi launcher saat aplikasi terkunci. Tombol
    // "Kembali ke layar utama" wajib ada (FR-06 AC3).
    val blocked = state.blocked
    if (blocked != null) {
        // FR-06 AC3: menutup layar blokir harus kembali ke Home. Tombol Back
        // fisik juga harus begitu — tanpa ini, Back keluar dari aplikasi ke
        // peluncur sistem dan anak bisa membuka aplikasi lain yang diblokir.
        BackHandler { viewModel.dismissBlock() }
        BlockScreen(
            title = blocked.title,
            appName = blocked.label,
            reasonText = blocked.reason,
            onRequestPermission = viewModel::requestAccessForBlocked,
            onGoHome = viewModel::dismissBlock,
            // Tanpa kabar ini, anak menekan "Minta izin" dan layar tidak berubah —
            // ia mengira tombolnya rusak lalu menekan berkali-kali.
            requestStatus = requestStatusText(state.requestState),
            requestInFlight = state.requestState == RequestState.SENDING,
            requestSent = state.requestState == RequestState.SENT,
            // Angka nyata dari perangkat, bukan contoh: orang tua dan anak perlu
            // tahu apa yang membuat aplikasi ini terkunci. Hanya ditampilkan bila
            // memang relevan (ada batas waktu yang berlaku).
            facts = blockFacts(state),
            modifier = modifier,
        )
        return
    }

    LauncherContent(
        state = state,
        onOpenApp = { packageName ->
            // Label dibutuhkan layar blokir untuk menyebut aplikasi yang dikunci.
            val label = state.apps.firstOrNull { it.packageName == packageName }?.label
                ?: packageName
            viewModel.openApp(packageName, label, onOpenApp)
        },
        onRequestMore = viewModel::requestMoreTime,
        icons = icons,
        modifier = modifier,
    )
}

@Composable
internal fun LauncherContent(
    state: LauncherUiState,
    onOpenApp: (String) -> Unit,
    onRequestMore: () -> Unit,
    icons: Map<String, ImageBitmap?> = emptyMap(),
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
                text = if (state.childName.isNullOrBlank()) {
                    "Selamat datang"
                } else {
                    "Selamat datang, ${state.childName}"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = state.dateLabel,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        state.activeSchedule?.let { schedule ->
            ActiveScheduleBanner(schedule = schedule)
        }

        if (state.apps.isEmpty()) {
            EmptyState(
                title = when {
                    state.appsLoadFailed -> "Belum bisa membaca daftar aplikasi"
                    state.activeSchedule?.isLockAll == true -> state.activeSchedule.title
                    else -> "Belum ada aplikasi yang diizinkan"
                },
                message = when {
                    state.appsLoadFailed ->
                        "Minta orang tua membuka aplikasi ini sekali lagi."
                    state.activeSchedule?.isLockAll == true ->
                        "Semua aplikasi dijeda sementara selama ${state.activeSchedule.timeRangeLabel}. " +
                            "Kalau butuh akses penting, minta izin ke orang tua, ya."
                    else -> when (state.policySource) {
                        // Aturan dari orang tua belum pernah diterima: katakan apa adanya.
                        PolicySource.LocalDefault ->
                            "Perangkat ini belum terhubung ke akun orang tua, jadi hanya " +
                                "aplikasi bawaan yang tampil. Minta orang tua menghubungkannya."
                        PolicySource.OfflineCache ->
                            "Aturan terakhir dari orang tua tidak mengizinkan aplikasi apa pun. " +
                                "Coba lagi saat ada internet."
                        // Hubungan dengan HP orang tua tidak berlaku lagi. Jangan
                        // menawarkan daftar bawaan: itu bisa membuka aplikasi yang
                        // sudah diblokir orang tua.
                        PolicySource.PairingExpired ->
                            "HP ini sudah tidak terhubung ke akun orang tua. Minta orang tua " +
                                "menghubungkan ulang supaya aplikasi bisa dibuka lagi."
                        else ->
                            "Orang tua bisa menambah aplikasi lewat menu Aplikasi di HP mereka."
                    }
                },
                icon = if (state.activeSchedule?.isLockAll == true) {
                    Icons.Outlined.LockClock
                } else {
                    Icons.Outlined.Apps
                },
            )
        } else {
            AppIconGrid(
                apps = state.apps.map { it.packageName to it.label },
                onOpen = onOpenApp,
                iconFor = { packageName ->
                    icons[packageName]?.let { bitmap ->
                        { AppIconImage(painter = BitmapPainter(bitmap)) }
                    }
                },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            val limit = state.dailyLimitMs
            PenjagaProgressBar(
                value = if (limit != null && limit > 0) {
                    (state.usageTodayMs.toFloat() / limit).coerceIn(0f, 1f)
                } else {
                    1f
                },
                label = "Waktu bermain terpakai",
                valueText = if (limit != null) {
                    "${DurationFormat.spoken(state.usageTodayMs)} / ${DurationFormat.spoken(limit)}"
                } else {
                    DurationFormat.spoken(state.usageTodayMs)
                },
                description = if (limit != null) {
                    "Terpakai ${DurationFormat.spoken(state.usageTodayMs)} dari ${DurationFormat.spoken(limit)}"
                } else {
                    "Terpakai ${DurationFormat.spoken(state.usageTodayMs)} hari ini"
                },
            )
        }

        RemainingTimeCard(
            usedMs = state.usageTodayMs,
            limitMs = state.dailyLimitMs,
            onRequestMore = onRequestMore,
            requestEnabled = state.requestState != RequestState.SENDING,
            requestStatus = requestStatusText(state.requestState),
        )

        Text(
            text = if (state.dailyLimitMs == null) {
                // Jangan menjanjikan batas yang belum ada: orang tua belum
                // menetapkan batas total, jadi kalimatnya tidak boleh menyiratkan
                // seolah ada angka yang ditegakkan.
                "Aplikasi yang boleh dibuka ditentukan orang tua. Batas waktu harian " +
                    "belum ditetapkan."
            } else {
                "Waktu bermainmu dibuat oleh orang tua. Kalau butuh lebih, minta izin dulu, ya."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Banner indikator jadwal aktif ramah anak (`RANCANGAN.md` §3.6, `DESIGN.md` §1-§6).
 *
 * Selalu menampilkan ikon dan label teks di samping warna agar status mudah
 * dikenali oleh semua pembaca (tidak bergantung warna saja).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveScheduleBanner(
    schedule: ActiveScheduleInfo,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (schedule.isLockAll) {
        statusColors.warningContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (schedule.isLockAll) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val icon = if (schedule.isLockAll) {
        Icons.Outlined.LockClock
    } else {
        Icons.Outlined.Schedule
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "${schedule.title}. ${schedule.modeChipLabel}. ${schedule.message}"
            },
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(Space.lg),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    Text(
                        text = schedule.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                    )
                    // Memakai permukaan kontras tinggi + garis tepi 1 dp agar
                    // batas chip selalu >= 3:1 terhadap latar banner (cerah & gelap).
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, contentColor),
                    ) {
                        Text(
                            text = schedule.modeChipLabel,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                        )
                    }
                }
                Text(
                    text = schedule.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = contentColor,
                )
            }
        }
    }
}

/** Muat ikon aplikasi menjadi bitmap; `null` bila gagal (paket hilang/izin). */
private fun loadIcon(context: android.content.Context, packageName: String): ImageBitmap? =
    runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
        drawable.setBounds(0, 0, width, height)
        val bitmap = android.graphics.Bitmap.createBitmap(
            width,
            height,
            android.graphics.Bitmap.Config.ARGB_8888,
        )
        drawable.draw(android.graphics.Canvas(bitmap))
        bitmap.asImageBitmap()
    }.getOrNull()

/**
 * Fakta yang ditampilkan di layar blokir.
 *
 * Hanya memuat angka yang **benar-benar diketahui** perangkat. Bila batas harian
 * masih bawaan aplikasi, itu disebut apa adanya — sama seperti di launcher
 * (Larangan L8: jangan tampilkan data karangan sebagai data nyata).
 */
internal fun blockFacts(state: LauncherUiState): List<Pair<String, String>> {
    val blocked = state.blocked ?: return emptyList()

    // Hanya batas yang **benar-benar membuat ikon ini terkunci** yang boleh
    // ditampilkan. Aplikasi dengan batas 1 menit yang diblokir tidak boleh
    // menampilkan "1 jam 10 menit / 1 jam" — total semua aplikasi dibanding batas
    // harian perangkat, angka yang tidak ada hubungannya dengan blokirnya
    // (Larangan L8).
    val limit = blocked.limitMs?.takeIf { it > 0 } ?: return emptyList()

    return listOf(
        // Presisi detik: batas 1 menit yang terpakai 75 detik harus terlihat
        // melewati batas, bukan tampil "1 menit / 1 menit".
        (if (blocked.limitIsTotal) "Batas semua aplikasi" else "Batas ${blocked.label}") to
            DurationFormat.precise(limit),
        "Terpakai hari ini" to DurationFormat.precise(blocked.usageMs),
    )
}

/** Pesan status tombol — selalu menjelaskan apa yang terjadi, bukan hanya gagal diam-diam. */
internal fun requestStatusText(state: RequestState): String? = when (state) {
    RequestState.IDLE -> null
    RequestState.SENDING -> "Mengirim permintaan…"
    RequestState.SENT -> "Permintaan terkirim. Tunggu jawaban orang tua, ya."
    RequestState.NOT_PAIRED -> "HP ini belum terhubung ke HP orang tua."
    RequestState.OFFLINE -> "Tidak ada internet. Coba lagi saat tersambung, ya."
    RequestState.FAILED -> "Permintaan belum terkirim. Coba lagi nanti, ya."
}
