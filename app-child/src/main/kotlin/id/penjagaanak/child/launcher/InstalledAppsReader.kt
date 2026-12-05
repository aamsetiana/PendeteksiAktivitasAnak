package id.penjagaanak.child.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Membaca aplikasi yang bisa diluncurkan di perangkat ini. */
interface InstalledAppsReader {
    /** Aplikasi yang punya activity peluncur. Daftar kosong bila izin belum ada. */
    fun launchable(): List<LauncherApp>
}

/**
 * Membaca aplikasi lewat `PackageManager`.
 *
 * Memerlukan izin `QUERY_ALL_PACKAGES` (dideklarasikan di manifest app-child).
 * Izin ini hanya dipakai **di perangkat anak** untuk membangun launcher — bukan
 * untuk mengumpulkan daftar aplikasi ke server. Bila izin tidak diberikan,
 * kembalikan daftar kosong agar launcher menampilkan keadaan kosong yang jujur,
 * bukan aplikasi karangan.
 */
@Singleton
class PackageManagerAppsReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : InstalledAppsReader {

    override fun launchable(): List<LauncherApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolved: List<ResolveInfo> = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }.getOrElse { return emptyList() }

        return resolved.mapNotNull { info ->
            val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
            // Lewati aplikasi kita sendiri dan paket sistem yang tidak relevan.
            if (packageName == context.packageName) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isEmpty()) return@mapNotNull null
            LauncherApp(packageName = packageName, label = label)
        }
    }
}
