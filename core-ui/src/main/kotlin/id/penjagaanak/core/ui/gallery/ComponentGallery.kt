package id.penjagaanak.core.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.EmptyState
import id.penjagaanak.core.ui.component.MetricItem
import id.penjagaanak.core.ui.component.NavDestination
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaChip
import id.penjagaanak.core.ui.component.PenjagaNavBar
import id.penjagaanak.core.ui.component.PenjagaOutlinedButton
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.PenjagaProgressBar
import id.penjagaanak.core.ui.component.PenjagaSecondaryButton
import id.penjagaanak.core.ui.component.PenjagaTextButton
import id.penjagaanak.core.ui.component.SettingSwitchRow
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.PenjagaTheme
import id.penjagaanak.core.ui.theme.Space as DesignSpace

/**
 * Galeri komponen — **alat pengembangan**, bukan layar yang tampil ke pengguna.
 *
 * Tujuan: memeriksa seluruh komponen bersama terhadap `DESIGN.md` tanpa emulator
 * (lewat Android Studio Preview). Semua data di sini adalah contoh statis dan
 * tidak pernah ditampilkan di aplikasi nyata (Larangan L8).
 */
@Composable
fun ComponentGallery(modifier: Modifier = Modifier) {
    var selectedTab by remember { mutableStateOf("beranda") }
    var notifOn by remember { mutableStateOf(true) }
    var filterOn by remember { mutableStateOf(false) }

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(DesignSpace.screenH),
            verticalArrangement = Arrangement.spacedBy(DesignSpace.xl),
        ) {
            Section("Tombol") {
                PenjagaPrimaryButton(text = "Minta izin ke orang tua", onClick = {})
                PenjagaSecondaryButton(text = "Kembali ke layar utama", onClick = {})
                PenjagaOutlinedButton(text = "Lihat semua", onClick = {})
                PenjagaTextButton(text = "Belum punya akun? Daftar", onClick = {})
            }

            Section("Chip & status") {
                Row(horizontalArrangement = Arrangement.spacedBy(DesignSpace.sm)) {
                    PenjagaChip("Aktif", tone = BannerTone.SUCCESS)
                    PenjagaChip("1 baru", tone = BannerTone.LOCKED)
                    PenjagaChip("Terbatas", tone = BannerTone.WARNING)
                }
                StatusBanner(
                    tone = BannerTone.SUCCESS,
                    title = "Anak Anda terlindungi",
                    message = "Semua aturan berjalan normal.",
                )
                StatusBanner(
                    tone = BannerTone.INFO,
                    title = "Aplikasi baru otomatis menunggu persetujuan.",
                )
                StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "Batas hampir tercapai",
                    message = "Sisa 5 menit untuk YouTube.",
                )
                StatusBanner(
                    tone = BannerTone.LOCKED,
                    title = "Izin aksesibilitas dicabut",
                    message = "Penyaringan situs web berhenti.",
                )
            }

            Section("Kartu status") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(DesignSpace.md),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Anak Anda terlindungi",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            PenjagaChip("Aktif", tone = BannerTone.SUCCESS)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DesignSpace.xl),
                        ) {
                            MetricItem("Waktu layar", "1j 40m", Modifier.weight(1f))
                            MetricItem("Aplikasi aktif", "3", Modifier.weight(1f))
                            MetricItem("Izin menunggu", "1", Modifier.weight(1f))
                        }
                    }
                }
            }

            Section("Progres & pengaturan") {
                PenjagaProgressBar(
                    value = 0.66f,
                    label = "Waktu bermain terpakai",
                    valueText = "40 / 60 menit",
                    description = "Terpakai 40 dari 60 menit",
                )
                PenjagaProgressBar(
                    value = 1f,
                    label = "Batas waktu harian",
                    valueText = "Habis",
                    description = "Batas waktu harian tercapai",
                )
                SettingSwitchRow(
                    title = "Jam belajar",
                    checked = notifOn,
                    onCheckedChange = { notifOn = it },
                    description = "Jadwal jam belajar",
                )
                SettingSwitchRow(
                    title = "Filter web",
                    checked = filterOn,
                    onCheckedChange = { filterOn = it },
                    description = "Penyaringan situs web",
                )
            }

            Section("Keadaan kosong") {
                EmptyState(
                    title = "Belum ada data aktivitas",
                    message = "Data akan muncul setelah perangkat anak terhubung.",
                    icon = Icons.Outlined.Apps,
                )
            }
        }
    }
}

/** Pratinjau navigasi bawah dalam keadaan terpilih berbeda. */
@Composable
fun NavBarGallery(modifier: Modifier = Modifier) {
    var selected by remember { mutableStateOf("beranda") }
    PenjagaNavBar(
        destinations = ParentNavDestinations,
        currentId = selected,
        onSelect = { selected = it },
        modifier = modifier,
    )
}

/** Tujuan navigasi tetap untuk app orang tua (FR-04…FR-15). */
val ParentNavDestinations = listOf(
    NavDestination("beranda", "Beranda", Icons.Outlined.Home),
    NavDestination("aplikasi", "Aplikasi", Icons.Outlined.Apps),
    NavDestination("jadwal", "Jadwal", Icons.Outlined.Schedule),
    NavDestination("lainnya", "Lainnya", Icons.Outlined.MoreHoriz),
)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignSpace.md)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

@Preview(name = "Galeri · Cerah", showBackground = true, heightDp = 2400)
@Composable
private fun GalleryLightPreview() = PenjagaTheme(darkTheme = false) { ComponentGallery() }

@Preview(name = "Galeri · Gelap", showBackground = true, heightDp = 2400)
@Composable
private fun GalleryDarkPreview() = PenjagaTheme(darkTheme = true) { ComponentGallery() }

@Preview(name = "Nav bar · Cerah", showBackground = true, widthDp = 412)
@Composable
private fun NavBarPreview() = PenjagaTheme(darkTheme = false) { NavBarGallery() }

@Preview(name = "Nav bar · Gelap", showBackground = true, widthDp = 412)
@Composable
private fun NavBarDarkPreview() = PenjagaTheme(darkTheme = true) { NavBarGallery() }
