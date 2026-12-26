package id.penjagaanak.child.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apakah izin **Akses penggunaan** (`PACKAGE_USAGE_STATS`) sudah diberikan?
 *
 * Izin ini bukan izin runtime: pengguna memberikannya lewat
 * `Settings.ACTION_USAGE_ACCESS_SETTINGS`, dan aplikasi tidak bisa memintanya
 * dengan dialog biasa (RANCANGAN §3.1). Karena itu keberadaannya harus
 * **diperiksa**, bukan diasumsikan.
 *
 * Tanpa pemeriksaan ini, `queryEvents` mengembalikan daftar kosong dan launcher
 * menampilkan "pemakaian 0 menit" seolah anak tidak memakai HP — data karangan
 * (Larangan L8).
 */
interface UsageAccess {
    fun isGranted(): Boolean
}

@Singleton
class AndroidUsageAccess @Inject constructor(
    @ApplicationContext private val context: Context,
) : UsageAccess {

    override fun isGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false

        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }

        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            // MODE_DEFAULT: izin ini bawaannya menolak, kecuali aplikasi sistem.
            // Menganggapnya "boleh" akan membuat angka pemakaian tampak nol tanpa
            // sebab yang jelas.
            else -> false
        }
    }
}

/**
 * Membaca kejadian foreground/background dari sistem.
 *
 * Dipisah sebagai antarmuka supaya [UsageStatsCollector] bisa diuji tanpa
 * perangkat — dan supaya "tidak ada izin" bisa dibedakan dari "tidak ada
 * pemakaian".
 */
interface UsageStatsReader {
    /**
     * Kejadian dalam `[fromMs, toMs]`.
     *
     * Mengembalikan daftar kosong bila izin belum diberikan. Pemanggil wajib
     * memeriksa [UsageAccess] lebih dulu bila perlu membedakan keduanya.
     */
    fun events(fromMs: Long, toMs: Long): List<ForegroundEvent>
}

@Singleton
class AndroidUsageStatsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageAccess: UsageAccess,
) : UsageStatsReader {

    override fun events(fromMs: Long, toMs: Long): List<ForegroundEvent> {
        if (toMs <= fromMs) return emptyList()
        // Tanpa izin, `queryEvents` tidak melempar — ia hanya mengembalikan
        // daftar kosong. Memeriksa di sini membuat pemanggil tidak salah
        // menyimpulkan "tidak ada pemakaian".
        if (!usageAccess.isGranted()) return emptyList()

        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()

        val usageEvents = runCatching { manager.queryEvents(fromMs, toMs) }.getOrNull()
            ?: return emptyList()

        val result = mutableListOf<ForegroundEvent>()
        val event = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            if (!usageEvents.getNextEvent(event)) break
            val foreground = when (event.eventType) {
                // ACTIVITY_RESUMED (API 29+) dan MOVE_TO_FOREGROUND (deprecated)
                // bernilai sama, jadi satu cabang cukup untuk minSdk 26.
                UsageEvents.Event.ACTIVITY_RESUMED -> true
                UsageEvents.Event.ACTIVITY_PAUSED -> false
                else -> continue
            }
            val packageName = event.packageName ?: continue
            result += ForegroundEvent(
                packageName = packageName,
                tsMs = event.timeStamp,
                foreground = foreground,
            )
        }
        return result
    }
}
