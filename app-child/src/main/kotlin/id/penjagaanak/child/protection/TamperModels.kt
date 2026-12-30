package id.penjagaanak.child.protection

/** Jenis sinyal tamper yang terdeteksi secara lokal (`RANCANGAN.md` §3.4, `PRD.md` FR-12). */
enum class TamperSignalType {
    USAGE_ACCESS_REVOKED,
    NOTIFICATIONS_DISABLED,
    VPN_REVOKED,
    DEVICE_ADMIN_DISABLED,
    ACCESSIBILITY_DISABLED,
    CLOCK_TAMPERED,
    PIN_LOCKOUT_ESCALATED,
}

/** Tingkat keparahan sinyal tamper untuk prioritas antrean dan keputusan penguncian. */
enum class TamperSeverity {
    WARNING,
    CRITICAL,
}

/** Satu catatan sinyal tamper lokal yang menunggu dikirim ke server. */
data class TamperSignal(
    val id: String,
    val type: TamperSignalType,
    val severity: TamperSeverity,
    val detail: String,
    val occurredAtEpochMs: Long,
)

/**
 * Konfigurasi pemeriksaan wajib agar `TamperGuard` tidak mengirim peringatan palsu
 * untuk fitur fase berikutnya yang belum diaktifkan (Larangan L8).
 */
data class TamperPolicyConfig(
    val requireUsageAccess: Boolean = true,
    val requireNotifications: Boolean = true,
    val requireVpn: Boolean = false,
    val requireDeviceAdmin: Boolean = false,
    val requireAccessibility: Boolean = false,
    val dedupCooldownMs: Long = 15 * 60_000L,
)

/** Ringkasan keadaan perlindungan lokal saat dievaluasi. */
data class ProtectionStatusSnapshot(
    val evaluatedAtEpochMs: Long = 0L,
    val policyApplied: Boolean = false,
    val usageAccessGranted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val vpnActive: Boolean = false,
    val deviceAdminActive: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val clockStatus: TrustedTimeStatus = TrustedTimeStatus.UNSYNCED,
    val activeViolations: Set<TamperSignalType> = emptySet(),
    val protectionOk: Boolean = false,
    val tamperLocked: Boolean = false,
    val pendingSignalsCount: Int = 0,
)
