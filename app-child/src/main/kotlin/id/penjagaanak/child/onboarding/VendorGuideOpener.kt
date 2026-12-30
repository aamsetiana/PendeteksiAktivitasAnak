package id.penjagaanak.child.onboarding

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Hasil upaya membuka layar pengaturan Autostart/Baterai merek HP. */
enum class VendorOpenResult {
    OPENED_VENDOR_SCREEN,
    OPENED_SYSTEM_FALLBACK,
    FAILED,
}

/** Membuka layar pengaturan OEM beserta fallback aman ke pengaturan baterai/info aplikasi. */
interface VendorGuideOpener {
    fun open(guide: VendorBatteryGuide): VendorOpenResult
}

@Singleton
class AndroidVendorGuideOpener @Inject constructor(
    @ApplicationContext private val context: Context,
) : VendorGuideOpener {

    override fun open(guide: VendorBatteryGuide): VendorOpenResult {
        for (target in guide.intentTargets) {
            val intent = Intent()
                .setComponent(ComponentName(target.packageName, target.className))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolvable = runCatching {
                intent.resolveActivity(context.packageManager) != null
            }.getOrDefault(false)
            if (!resolvable) continue
            // Beberapa ROM menandai activity OEM sebagai tidak diekspor sehingga
            // startActivity melempar SecurityException meski resolveActivity lolos.
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return VendorOpenResult.OPENED_VENDOR_SCREEN
        }

        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStart(batteryIntent)) {
            return VendorOpenResult.OPENED_SYSTEM_FALLBACK
        }

        val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStart(appDetailsIntent)) {
            return VendorOpenResult.OPENED_SYSTEM_FALLBACK
        }

        return VendorOpenResult.FAILED
    }

    private fun tryStart(intent: Intent): Boolean {
        val resolvable = runCatching {
            intent.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)
        if (!resolvable) return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
