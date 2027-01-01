package id.penjagaanak.child.onboarding

import android.os.Build
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Merek HP yang memiliki pembatasan latar belakang agresif (PRD FR-03 AC2, RANCANGAN §3.5). */
enum class DeviceVendor {
    XIAOMI,
    OPPO,
    VIVO,
    SAMSUNG,
    HUAWEI,
    OTHER,
}

/** Satu langkah panduan manual di Pengaturan merek HP. */
data class VendorGuideStep(
    val title: String,
    val detail: String,
)

/** Tujuan komponen layar pengaturan OEM untuk dicoba secara berurutan. */
data class VendorIntentTarget(
    val packageName: String,
    val className: String,
)

/** Panduan lengkap Autostart dan baterai untuk satu merek HP. */
data class VendorBatteryGuide(
    val vendor: DeviceVendor,
    val brandDisplayName: String,
    val shortChipLabel: String,
    val systemUiName: String,
    val summary: String,
    val actionLabel: String,
    val steps: List<VendorGuideStep>,
    val intentTargets: List<VendorIntentTarget>,
    val fallbackNote: String,
)

/** Detektor merek HP; dipisah sebagai antarmuka agar ViewModel bisa diuji di JVM. */
interface DeviceVendorDetector {
    fun detect(): DeviceVendor
}

@Singleton
class AndroidDeviceVendorDetector @Inject constructor() : DeviceVendorDetector {
    override fun detect(): DeviceVendor = VendorBatteryGuides.detect(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND,
    )
}

/** Katalog deteksi dan panduan pengaturan Autostart/Baterai untuk 5 merek utama + fallback. */
object VendorBatteryGuides {

    fun detect(manufacturer: String?, brand: String?): DeviceVendor {
        val combined = listOfNotNull(manufacturer, brand)
            .joinToString(" ") { it.trim().lowercase(Locale.ROOT) }
        if (combined.isBlank()) return DeviceVendor.OTHER

        return when {
            "xiaomi" in combined || "redmi" in combined || "poco" in combined -> DeviceVendor.XIAOMI
            "oppo" in combined || "realme" in combined || "oneplus" in combined -> DeviceVendor.OPPO
            "vivo" in combined || "iqoo" in combined -> DeviceVendor.VIVO
            "samsung" in combined -> DeviceVendor.SAMSUNG
            "huawei" in combined || "honor" in combined -> DeviceVendor.HUAWEI
            else -> DeviceVendor.OTHER
        }
    }

    fun guideFor(vendor: DeviceVendor): VendorBatteryGuide = when (vendor) {
        DeviceVendor.XIAOMI -> VendorBatteryGuide(
            vendor = DeviceVendor.XIAOMI,
            brandDisplayName = "Xiaomi / Redmi / POCO",
            shortChipLabel = "Xiaomi",
            systemUiName = "MIUI / HyperOS",
            summary = "Agar layanan pemantau tidak dihentikan saat layar mati, aktifkan Mulai Otomatis dan pilih baterai Tanpa pembatasan.",
            actionLabel = "Buka pengaturan Xiaomi",
            steps = listOf(
                VendorGuideStep(
                    title = "Aktifkan Mulai Otomatis",
                    detail = "Buka Aplikasi lalu Kelola aplikasi, pilih Penjaga Anak, lalu aktifkan Mulai Otomatis.",
                ),
                VendorGuideStep(
                    title = "Ubah penghemat baterai",
                    detail = "Di menu Penghemat baterai aplikasi Penjaga Anak, pilih Tanpa pembatasan.",
                ),
                VendorGuideStep(
                    title = "Kunci di aplikasi terbaru",
                    detail = "Buka daftar aplikasi terbaru, tekan lama Penjaga Anak, lalu ketuk ikon gembok bila tersedia.",
                ),
            ),
            intentTargets = listOf(
                VendorIntentTarget(
                    packageName = "com.miui.securitycenter",
                    className = "com.miui.permcenter.autostart.AutoStartManagementActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.miui.powerkeeper",
                    className = "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                ),
            ),
            fallbackNote = "Jika menu Xiaomi tidak terbuka otomatis, buka Pengaturan, pilih Aplikasi, lalu cari Penjaga Anak.",
        )

        DeviceVendor.OPPO -> VendorBatteryGuide(
            vendor = DeviceVendor.OPPO,
            brandDisplayName = "OPPO / realme / OnePlus",
            shortChipLabel = "OPPO",
            systemUiName = "ColorOS",
            summary = "ColorOS sering membekukan aplikasi latar belakang. Izinkan aktivitas latar belakang dan mulai otomatis untuk Penjaga Anak.",
            actionLabel = "Buka pengaturan OPPO",
            steps = listOf(
                VendorGuideStep(
                    title = "Izinkan mulai otomatis",
                    detail = "Buka Pengaturan, pilih Manajemen aplikasi, lalu izinkan Mulai otomatis atau Startup untuk Penjaga Anak.",
                ),
                VendorGuideStep(
                    title = "Izinkan aktivitas latar belakang",
                    detail = "Di Pengaturan Baterai aplikasi Penjaga Anak, aktifkan Izinkan aktivitas latar belakang.",
                ),
                VendorGuideStep(
                    title = "Matikan pembekuan otomatis",
                    detail = "Pastikan opsi Matikan aplikasi saat tidak dipakai atau Pembekuan cepat dalam posisi nonaktif.",
                ),
            ),
            intentTargets = listOf(
                VendorIntentTarget(
                    packageName = "com.coloros.safecenter",
                    className = "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.oplus.battery",
                    className = "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.oppo.safe",
                    className = "com.oppo.safe.permission.startup.StartupAppListActivity",
                ),
            ),
            fallbackNote = "Jika menu ColorOS tidak terbuka otomatis, buka Pengaturan, pilih Aplikasi, lalu Penjaga Anak dan menu Baterai.",
        )

        DeviceVendor.VIVO -> VendorBatteryGuide(
            vendor = DeviceVendor.VIVO,
            brandDisplayName = "vivo / iQOO",
            shortChipLabel = "vivo",
            systemUiName = "Funtouch OS",
            summary = "Funtouch OS menutup layanan saat layar terkunci kecuali Mulai Otomatis dan konsumsi daya tinggi diizinkan.",
            actionLabel = "Buka pengaturan vivo",
            steps = listOf(
                VendorGuideStep(
                    title = "Aktifkan Mulai otomatis",
                    detail = "Buka iManager atau Pengaturan, pilih Aplikasi dan izin, lalu aktifkan Mulai otomatis untuk Penjaga Anak.",
                ),
                VendorGuideStep(
                    title = "Izinkan konsumsi daya tinggi",
                    detail = "Di menu Baterai lalu Penggunaan daya latar belakang, izinkan Penjaga Anak tetap berjalan saat layar mati.",
                ),
                VendorGuideStep(
                    title = "Jangan batasi di daftar aplikasi",
                    detail = "Pada Info aplikasi Penjaga Anak, pilih Baterai lalu ubah ke Tidak dibatasi.",
                ),
            ),
            intentTargets = listOf(
                VendorIntentTarget(
                    packageName = "com.vivo.permissionmanager",
                    className = "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.iqoo.secure",
                    className = "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.vivo.abe",
                    className = "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity",
                ),
            ),
            fallbackNote = "Jika menu vivo tidak terbuka otomatis, buka Pengaturan, pilih Aplikasi, lalu Penjaga Anak dan menu Baterai.",
        )

        DeviceVendor.SAMSUNG -> VendorBatteryGuide(
            vendor = DeviceVendor.SAMSUNG,
            brandDisplayName = "Samsung",
            shortChipLabel = "Samsung",
            systemUiName = "One UI",
            summary = "One UI dapat memasukkan aplikasi ke mode tidur. Atur Penjaga Anak menjadi Tidak dibatasi dan kecualikan dari aplikasi tidur.",
            actionLabel = "Buka pengaturan baterai Samsung",
            steps = listOf(
                VendorGuideStep(
                    title = "Pilih baterai Tidak dibatasi",
                    detail = "Buka Pengaturan, pilih Aplikasi, pilih Penjaga Anak, buka Baterai, lalu pilih Tidak dibatasi.",
                ),
                VendorGuideStep(
                    title = "Masukkan ke aplikasi tidak pernah tidur",
                    detail = "Buka Perawatan perangkat, pilih Baterai, lalu Batas penggunaan latar belakang, tambahkan Penjaga Anak ke Tidak pernah tidur.",
                ),
                VendorGuideStep(
                    title = "Matikan optimasi aplikasi tidak terpakai",
                    detail = "Nonaktifkan opsi Nonaktifkan aplikasi yang tidak digunakan agar pencatatan tetap aktif setiap hari.",
                ),
            ),
            intentTargets = listOf(
                VendorIntentTarget(
                    packageName = "com.samsung.android.lool",
                    className = "com.samsung.android.sm.battery.ui.BatteryActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.samsung.android.sm",
                    className = "com.samsung.android.sm.ui.battery.BatteryActivity",
                ),
            ),
            fallbackNote = "Jika menu Samsung tidak terbuka otomatis, buka Pengaturan, pilih Perawatan perangkat, lalu menu Baterai.",
        )

        DeviceVendor.HUAWEI -> VendorBatteryGuide(
            vendor = DeviceVendor.HUAWEI,
            brandDisplayName = "Huawei / HONOR",
            shortChipLabel = "Huawei",
            systemUiName = "EMUI / MagicOS",
            summary = "EMUI membatasi layanan otomatis. Ubah Peluncuran aplikasi Penjaga Anak ke Kelola manual dan aktifkan semua opsi.",
            actionLabel = "Buka pengaturan Huawei",
            steps = listOf(
                VendorGuideStep(
                    title = "Ubah ke Kelola secara manual",
                    detail = "Buka Pengaturan, pilih Baterai, pilih Peluncuran aplikasi, lalu matikan kelola otomatis pada Penjaga Anak.",
                ),
                VendorGuideStep(
                    title = "Aktifkan tiga izin peluncuran",
                    detail = "Pastikan Mulai otomatis, Peluncuran sekunder, dan Berjalan di latar belakang semuanya aktif.",
                ),
                VendorGuideStep(
                    title = "Abaikan optimasi baterai",
                    detail = "Buka Info aplikasi Penjaga Anak lalu pastikan baterai tidak dibatasi sistem.",
                ),
            ),
            intentTargets = listOf(
                VendorIntentTarget(
                    packageName = "com.huawei.systemmanager",
                    className = "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.huawei.systemmanager",
                    className = "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
                ),
                VendorIntentTarget(
                    packageName = "com.huawei.systemmanager",
                    className = "com.huawei.systemmanager.optimize.process.ProtectActivity",
                ),
            ),
            fallbackNote = "Jika menu Huawei tidak terbuka otomatis, buka Pengaturan, pilih Baterai, lalu cari Peluncuran aplikasi.",
        )

        DeviceVendor.OTHER -> VendorBatteryGuide(
            vendor = DeviceVendor.OTHER,
            brandDisplayName = "Android lainnya",
            shortChipLabel = "Lainnya",
            systemUiName = "Android standar",
            summary = "Pastikan sistem tidak membatasi baterai untuk Penjaga Anak agar pemantauan tetap berjalan setelah layar mati.",
            actionLabel = "Buka pengaturan baterai sistem",
            steps = listOf(
                VendorGuideStep(
                    title = "Buka Info aplikasi Penjaga Anak",
                    detail = "Buka Pengaturan, pilih Aplikasi, lalu pilih Penjaga Anak.",
                ),
                VendorGuideStep(
                    title = "Pilih penggunaan baterai Tidak dibatasi",
                    detail = "Masuk ke menu Baterai lalu ubah dari Dioptimalkan menjadi Tidak dibatasi atau Jangan optimalkan.",
                ),
            ),
            intentTargets = emptyList(),
            fallbackNote = "Anda juga dapat memilih merek HP di atas jika HP memakai antarmuka khusus seperti MIUI, ColorOS, Funtouch, One UI, atau EMUI.",
        )
    }
}
