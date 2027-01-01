package id.penjagaanak.child.protection

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pendeteksi tamper lokal yang menyatukan status izin, waktu tepercaya, dan antrean
 * sinyal alert (`RANCANGAN.md` §3.4 & §3.7, `PRD.md` FR-12).
 *
 * TODO(fase-5): belum dipanggil dari layanan mana pun. Pemanggil yang dituju
 * adalah `MonitorService` (evaluasi berkala) dan pengirim alert/FCM, sesuai
 * ROADMAP Fase 5 ("Semua jalur tamper memicu alert"). Sampai saat itu kelas ini
 * hanya tercakup unit test.
 */
interface TamperGuard {
    val status: StateFlow<ProtectionStatusSnapshot>

    suspend fun evaluate(policyApplied: Boolean): ProtectionStatusSnapshot
    suspend fun recordExplicitEvent(type: TamperSignalType, detail: String): TamperSignal?
    suspend fun pendingSignals(): List<TamperSignal>
    suspend fun markSignalsSent(ids: Collection<String>)
}

@Singleton
class DefaultTamperGuard @Inject constructor(
    private val probes: ProtectionSignalProbes,
    private val trustedTimeTracker: TrustedTimeTracker,
    private val signalQueue: TamperSignalQueue,
    private val config: TamperPolicyConfig,
) : TamperGuard {

    private val mutex = Mutex()

    private val _status = MutableStateFlow(ProtectionStatusSnapshot())
    override val status: StateFlow<ProtectionStatusSnapshot> = _status.asStateFlow()

    override suspend fun evaluate(policyApplied: Boolean): ProtectionStatusSnapshot = mutex.withLock {
        val timeReading = trustedTimeTracker.evaluate()
        val nowMs = timeReading.trustedNowMs

        val usageOk = probes.usageAccessGranted()
        val notificationsOk = probes.notificationsEnabled()
        val vpnOk = probes.vpnActive()
        val adminOk = probes.deviceAdminActive()
        val accessibilityOk = probes.accessibilityEnabled()

        if (!policyApplied) {
            val snapshot = ProtectionStatusSnapshot(
                evaluatedAtEpochMs = nowMs,
                policyApplied = false,
                usageAccessGranted = usageOk,
                notificationsEnabled = notificationsOk,
                vpnActive = vpnOk,
                deviceAdminActive = adminOk,
                accessibilityEnabled = accessibilityOk,
                clockStatus = timeReading.status,
                activeViolations = emptySet(),
                protectionOk = false,
                tamperLocked = false,
                pendingSignalsCount = signalQueue.pending().size,
            )
            _status.value = snapshot
            return@withLock snapshot
        }

        val violations = LinkedHashSet<TamperSignalType>()

        checkSignal(
            required = config.requireUsageAccess,
            healthy = usageOk,
            type = TamperSignalType.USAGE_ACCESS_REVOKED,
            severity = TamperSeverity.CRITICAL,
            detail = "Izin Akses penggunaan dicabut",
            nowMs = nowMs,
            violations = violations,
        )
        checkSignal(
            required = config.requireNotifications,
            healthy = notificationsOk,
            type = TamperSignalType.NOTIFICATIONS_DISABLED,
            severity = TamperSeverity.WARNING,
            detail = "Notifikasi pemantauan dimatikan",
            nowMs = nowMs,
            violations = violations,
        )
        checkSignal(
            required = config.requireVpn,
            healthy = vpnOk,
            type = TamperSignalType.VPN_REVOKED,
            severity = TamperSeverity.CRITICAL,
            detail = "Layanan VPN filter web tidak aktif",
            nowMs = nowMs,
            violations = violations,
        )
        checkSignal(
            required = config.requireDeviceAdmin,
            healthy = adminOk,
            type = TamperSignalType.DEVICE_ADMIN_DISABLED,
            severity = TamperSeverity.CRITICAL,
            detail = "Administrator perangkat dinonaktifkan",
            nowMs = nowMs,
            violations = violations,
        )
        checkSignal(
            required = config.requireAccessibility,
            healthy = accessibilityOk,
            type = TamperSignalType.ACCESSIBILITY_DISABLED,
            severity = TamperSeverity.WARNING,
            detail = "Layanan Aksesibilitas dinonaktifkan",
            nowMs = nowMs,
            violations = violations,
        )

        if (timeReading.status == TrustedTimeStatus.TAMPERED) {
            violations.add(TamperSignalType.CLOCK_TAMPERED)
            val severity = if (timeReading.requiresFailSafeLock) {
                TamperSeverity.CRITICAL
            } else {
                TamperSeverity.WARNING
            }
            signalQueue.enqueueIfAllowed(
                type = TamperSignalType.CLOCK_TAMPERED,
                severity = severity,
                detail = "Manipulasi jam terdeteksi: ${timeReading.tamperReason?.name ?: "TIDAK_DIKETAHUI"}",
                nowMs = nowMs,
                cooldownMs = config.dedupCooldownMs,
            )
        } else {
            signalQueue.recordRecovered(TamperSignalType.CLOCK_TAMPERED)
        }

        val tamperLocked = timeReading.requiresFailSafeLock ||
            TamperSignalType.VPN_REVOKED in violations ||
            TamperSignalType.DEVICE_ADMIN_DISABLED in violations

        val snapshot = ProtectionStatusSnapshot(
            evaluatedAtEpochMs = nowMs,
            policyApplied = true,
            usageAccessGranted = usageOk,
            notificationsEnabled = notificationsOk,
            vpnActive = vpnOk,
            deviceAdminActive = adminOk,
            accessibilityEnabled = accessibilityOk,
            clockStatus = timeReading.status,
            activeViolations = violations.toSet(),
            protectionOk = violations.isEmpty(),
            tamperLocked = tamperLocked,
            pendingSignalsCount = signalQueue.pending().size,
        )
        _status.value = snapshot
        snapshot
    }

    override suspend fun recordExplicitEvent(
        type: TamperSignalType,
        detail: String,
    ): TamperSignal? = mutex.withLock {
        val nowMs = trustedTimeTracker.evaluate().trustedNowMs
        val severity = defaultSeverityFor(type)
        val enqueued = signalQueue.enqueueIfAllowed(
            type = type,
            severity = severity,
            detail = detail,
            nowMs = nowMs,
            cooldownMs = config.dedupCooldownMs,
        )
        _status.value = _status.value.copy(
            pendingSignalsCount = signalQueue.pending().size,
        )
        enqueued
    }

    override suspend fun pendingSignals(): List<TamperSignal> = mutex.withLock {
        signalQueue.pending()
    }

    override suspend fun markSignalsSent(ids: Collection<String>) {
        mutex.withLock {
            signalQueue.markSent(ids)
            _status.value = _status.value.copy(
                pendingSignalsCount = signalQueue.pending().size,
            )
        }
    }

    private fun checkSignal(
        required: Boolean,
        healthy: Boolean,
        type: TamperSignalType,
        severity: TamperSeverity,
        detail: String,
        nowMs: Long,
        violations: MutableSet<TamperSignalType>,
    ) {
        if (!required) return
        if (healthy) {
            signalQueue.recordRecovered(type)
            return
        }
        violations.add(type)
        signalQueue.enqueueIfAllowed(
            type = type,
            severity = severity,
            detail = detail,
            nowMs = nowMs,
            cooldownMs = config.dedupCooldownMs,
        )
    }

    private fun defaultSeverityFor(type: TamperSignalType): TamperSeverity = when (type) {
        TamperSignalType.USAGE_ACCESS_REVOKED,
        TamperSignalType.VPN_REVOKED,
        TamperSignalType.DEVICE_ADMIN_DISABLED,
        TamperSignalType.CLOCK_TAMPERED,
        TamperSignalType.PIN_LOCKOUT_ESCALATED,
        -> TamperSeverity.CRITICAL

        TamperSignalType.NOTIFICATIONS_DISABLED,
        TamperSignalType.ACCESSIBILITY_DISABLED,
        -> TamperSeverity.WARNING
    }
}
