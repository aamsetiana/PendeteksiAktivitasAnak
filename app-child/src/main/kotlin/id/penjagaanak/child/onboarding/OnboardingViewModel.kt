package id.penjagaanak.child.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keadaan layar onboarding izin. */
data class OnboardingUiState(
    val permissions: List<PermissionState> = emptyList(),
    /**
     * Semua izin yang dibutuhkan sudah diberikan.
     *
     * Dihitung dari izin **wajib** saja: izin opsional yang ditolak tidak boleh
     * menahan anak dari launcher — itu akan membuat aplikasi tidak bisa dipakai
     * sama sekali hanya karena merek HP tidak punya layar pengaturan tertentu.
     */
    val allRequiredGranted: Boolean = false,
    /** Merek HP yang terdeteksi otomatis dari perangkat. */
    val detectedVendor: DeviceVendor = DeviceVendor.OTHER,
    /** Merek HP yang sedang ditampilkan panduannya (bisa diganti manual). */
    val selectedVendor: DeviceVendor = DeviceVendor.OTHER,
    /** Isi panduan Autostart dan baterai untuk [selectedVendor]. */
    val vendorGuide: VendorBatteryGuide = VendorBatteryGuides.guideFor(DeviceVendor.OTHER),
    /** Hasil terakhir saat orang tua menekan tombol buka pengaturan merek HP. */
    val vendorOpenResult: VendorOpenResult? = null,
)

/**
 * ViewModel layar onboarding izin (FR-03).
 *
 * **Mengapa ada:** tanpa izin Akses penggunaan, angka pemakaian tidak bisa
 * dibaca dan launcher hanya bisa menebak. Sebelum ini, izin itu tidak pernah
 * diminta — sehingga seluruh fitur pemakaian tidak berjalan di HP nyata
 * (RANCANGAN §3.1: "setiap permintaan izin lewat wizard onboarding").
 *
 * Keadaan izin **dibaca ulang** setiap layar kembali aktif (`refresh()`), bukan
 * disimpan: orang tua memberi izin di layar Pengaturan sistem, lalu kembali ke
 * sini, dan centangnya harus langsung berubah tanpa membuka ulang aplikasi.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val checker: PermissionChecker,
    private val opener: PermissionSettingsOpener,
    private val vendorDetector: DeviceVendorDetector,
    private val vendorOpener: VendorGuideOpener,
) : ViewModel() {

    /** Konstruktor ringkas untuk test lama yang hanya menguji daftar izin. */
    constructor(
        checker: PermissionChecker,
        opener: PermissionSettingsOpener,
    ) : this(
        checker = checker,
        opener = opener,
        vendorDetector = object : DeviceVendorDetector {
            override fun detect(): DeviceVendor = DeviceVendor.OTHER
        },
        vendorOpener = object : VendorGuideOpener {
            override fun open(guide: VendorBatteryGuide): VendorOpenResult =
                VendorOpenResult.OPENED_SYSTEM_FALLBACK
        },
    )

    private val initialVendor = vendorDetector.detect()
    private val _state = MutableStateFlow(
        OnboardingUiState(
            detectedVendor = initialVendor,
            selectedVendor = initialVendor,
            vendorGuide = VendorBatteryGuides.guideFor(initialVendor),
        ),
    )
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** Baca ulang keadaan semua izin. */
    fun refresh() {
        viewModelScope.launch {
            val permissions = PermissionKind.entries.map { kind ->
                PermissionState(
                    kind = kind,
                    granted = when (kind) {
                        PermissionKind.USAGE_ACCESS -> checker.usageAccess()
                        PermissionKind.NOTIFICATIONS -> checker.notifications()
                        PermissionKind.BATTERY -> checker.batteryOptimizationIgnored()
                    },
                    required = kind.isRequired(),
                )
            }
            _state.update {
                it.copy(
                    permissions = permissions,
                    allRequiredGranted = permissions.filter { p -> p.required }.all { p -> p.granted },
                )
            }
        }
    }

    /** Buka layar pengaturan sistem untuk satu izin. */
    fun openSettings(kind: PermissionKind) {
        opener.open(kind)
    }

    /** Pilih merek HP lain secara manual untuk melihat langkah yang sesuai. */
    fun selectVendor(vendor: DeviceVendor) {
        _state.update {
            it.copy(
                selectedVendor = vendor,
                vendorGuide = VendorBatteryGuides.guideFor(vendor),
                vendorOpenResult = null,
            )
        }
    }

    /** Coba buka layar Autostart/Baterai merek HP yang sedang dipilih beserta fallback aman. */
    fun openVendorSettings() {
        val result = vendorOpener.open(_state.value.vendorGuide)
        _state.update { it.copy(vendorOpenResult = result) }
    }
}

/**
 * Apakah izin ini wajib?
 *
 * Hanya Akses penggunaan: tanpa itu durasi pemakaian tidak bisa diukur sama
 * sekali, sehingga batas waktu tidak bisa ditegakkan. Notifikasi dan optimasi
 * baterai membuat pencatatan lebih andal, tetapi aplikasi tetap berfungsi
 * tanpanya — dan menahannya sebagai syarat akan mengunci anak dari launcher.
 */
internal fun PermissionKind.isRequired(): Boolean = this == PermissionKind.USAGE_ACCESS
