package id.penjagaanak.child.onboarding

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import id.penjagaanak.child.usage.UsageAccess
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Izin yang benar-benar dipakai aplikasi **saat ini**, beserta keadaannya.
 *
 * **Mengapa daftarnya pendek:** layar onboarding hanya boleh meminta izin yang
 * ada gunanya. Menampilkan "Aksesibilitas" dan "Administrator perangkat" sekarang
 * akan menjanjikan fitur yang belum ada (Fase 4–5) dan membuat orang tua memberi
 * izin sensitif tanpa alasan — melanggar Larangan L8 dan prinsip hak akses
 * minimal. Keduanya ditambahkan ke layar ini ketika fiturnya benar-benar ada.
 */
enum class PermissionKind {
    /** Akses penggunaan — sumber durasi pemakaian (FR-04). */
    USAGE_ACCESS,

    /** Notifikasi — syarat layanan latar depan di Android 13+. */
    NOTIFICATIONS,

    /** Optimasi baterai — agar pencatatan tidak dibekukan sistem. */
    BATTERY,
}

/** Keadaan satu izin pada saat layar dibaca. */
data class PermissionState(
    val kind: PermissionKind,
    val granted: Boolean,
    /**
     * Izin ini wajib agar angka pemakaian bisa diukur.
     *
     * `false` = aplikasi tetap berjalan tanpa izin ini, dan layar harus
     * mengatakannya apa adanya — bukan menandai "selesai" palsu.
     */
    val required: Boolean,
)

/**
 * Memeriksa izin yang dibutuhkan aplikasi.
 *
 * Antarmuka supaya layar bisa diuji tanpa perangkat, dan supaya "belum diberi"
 * bisa dibedakan dari "tidak didukung versi Android ini".
 */
interface PermissionChecker {
    fun usageAccess(): Boolean
    fun notifications(): Boolean
    fun batteryOptimizationIgnored(): Boolean
}

@Singleton
class AndroidPermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageAccess: UsageAccess,
) : PermissionChecker {

    override fun usageAccess(): Boolean = usageAccess.isGranted()

    override fun notifications(): Boolean {
        // Di bawah Android 13 tidak ada izin notifikasi runtime: notifikasi
        // layanan latar depan selalu boleh. Mengembalikan `false` di sana akan
        // menampilkan "belum diizinkan" untuk izin yang tidak ada.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return manager.areNotificationsEnabled()
    }

    override fun batteryOptimizationIgnored(): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }
}

/** Membuka layar pengaturan sistem yang relevan untuk satu izin. */
interface PermissionSettingsOpener {
    /**
     * Buka layar pengaturan untuk [kind].
     *
     * Mengembalikan `false` bila tidak ada layar yang bisa dibuka — pemanggil
     * lalu menampilkan petunjuk manual alih-alih diam.
     */
    fun open(kind: PermissionKind): Boolean
}

@Singleton
class AndroidPermissionSettingsOpener @Inject constructor(
    @ApplicationContext private val context: Context,
) : PermissionSettingsOpener {

    override fun open(kind: PermissionKind): Boolean {
        val intent = when (kind) {
            PermissionKind.USAGE_ACCESS ->
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

            PermissionKind.NOTIFICATIONS ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

            PermissionKind.BATTERY ->
                // Layar daftar aplikasi yang dikecualikan dari optimasi baterai.
                // Sengaja **bukan** `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`:
                // intent itu butuh izin `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
                // yang dilarang Play untuk aplikasi biasa, dan tanpa izin itu
                // dialognya tidak muncul.
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .takeIf { it.resolveActivity(context.packageManager) != null }
                    ?: Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", context.packageName, null))
        }

        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
