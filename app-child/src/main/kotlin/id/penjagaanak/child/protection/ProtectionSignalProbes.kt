package id.penjagaanak.child.protection

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import id.penjagaanak.child.onboarding.PermissionChecker
import id.penjagaanak.child.usage.UsageAccess
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Probe status izin dan proteksi lokal di perangkat anak.
 *
 * Dipisah sebagai antarmuka agar [TamperGuard] dapat diuji di JVM.
 * Semua pembacaan Android gagal tertutup (`false`, Larangan L6): keadaan yang
 * tidak dapat diverifikasi tidak pernah dilaporkan sebagai "aman".
 */
interface ProtectionSignalProbes {
    fun usageAccessGranted(): Boolean
    fun notificationsEnabled(): Boolean
    fun vpnActive(): Boolean
    fun deviceAdminActive(): Boolean
    fun accessibilityEnabled(): Boolean
}

@Singleton
class AndroidProtectionSignalProbes @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageAccess: UsageAccess,
    private val permissionChecker: PermissionChecker,
) : ProtectionSignalProbes {

    override fun usageAccessGranted(): Boolean = runCatching {
        usageAccess.isGranted()
    }.getOrDefault(false)

    override fun notificationsEnabled(): Boolean = runCatching {
        permissionChecker.notifications()
    }.getOrDefault(false)

    override fun vpnActive(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }.getOrDefault(false)

    override fun deviceAdminActive(): Boolean = runCatching {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (dpm.isDeviceOwnerApp(context.packageName)) return true
        dpm.activeAdmins.orEmpty().any { it.packageName == context.packageName }
    }.getOrDefault(false)

    override fun accessibilityEnabled(): Boolean = runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val prefix = "${context.packageName}/"
        enabled.split(':').any { it.startsWith(prefix) }
    }.getOrDefault(false)
}
