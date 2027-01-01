package id.penjagaanak.child.protection

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.Decision
import id.penjagaanak.core.policy.PolicyEngine
import id.penjagaanak.core.policy.PolicyInput
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TargetType
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pengujian [DefaultTamperGuard] beserta integrasi langsung dengan
 * [DefaultTrustedTimeTracker] dan [PolicyEngine] (`RANCANGAN.md` §3.4, `PRD.md` FR-12).
 */
class TamperGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeProbes(
        var usage: Boolean = true,
        var notifications: Boolean = true,
        var vpn: Boolean = false,
        var admin: Boolean = false,
        var accessibility: Boolean = false,
    ) : ProtectionSignalProbes {
        override fun usageAccessGranted(): Boolean = usage
        override fun notificationsEnabled(): Boolean = notifications
        override fun vpnActive(): Boolean = vpn
        override fun deviceAdminActive(): Boolean = admin
        override fun accessibilityEnabled(): Boolean = accessibility
    }

    private class FakeMonotonicClock(
        var wallMs: Long = Instant.parse("2026-12-07T11:30:00Z").toEpochMilli(),
        var elapsedMs: Long = 200_000L,
        var boot: Int? = 3,
        var zoneId: ZoneId = ZoneId.of("Asia/Jakarta"),
    ) : MonotonicClock {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun wallClockMs(): Long = wallMs
        override fun bootCount(): Int? = boot
        override fun zone(): ZoneId = zoneId
    }

    private class InMemoryTrustedTimeStore : TrustedTimeStore {
        var anchor: TrustedTimeAnchor? = null
        var highWaterMs: Long = 0L
        var baseline: LocalTimeBaseline? = null
        var incident: ClockTamperIncident? = null

        override fun loadAnchor(): TrustedTimeAnchor? = anchor
        override fun saveAnchor(anchor: TrustedTimeAnchor) {
            this.anchor = anchor
        }

        override fun loadHighWaterMs(): Long = highWaterMs
        override fun saveHighWaterMs(epochMs: Long) {
            if (epochMs > highWaterMs) highWaterMs = epochMs
        }

        override fun loadLocalBaseline(): LocalTimeBaseline? = baseline
        override fun saveLocalBaseline(baseline: LocalTimeBaseline) {
            this.baseline = baseline
        }

        override fun loadIncident(): ClockTamperIncident? = incident
        override fun saveIncident(incident: ClockTamperIncident) {
            this.incident = incident
        }

        override fun clearIncident() {
            incident = null
        }
    }

    private fun newGuard(
        probes: FakeProbes = FakeProbes(),
        clock: FakeMonotonicClock = FakeMonotonicClock(),
        config: TamperPolicyConfig = TamperPolicyConfig(),
    ): Pair<DefaultTamperGuard, DefaultTrustedTimeTracker> {
        val queueFile = File(tempFolder.newFolder(), "tamper.tsv")
        val queue = FileTamperSignalQueue(queueFile)
        val tracker = DefaultTrustedTimeTracker(clock, InMemoryTrustedTimeStore(), TrustedTimeThresholds())
        val guard = DefaultTamperGuard(
            probes = probes,
            trustedTimeTracker = tracker,
            signalQueue = queue,
            config = config,
        )
        return guard to tracker
    }

    @Test
    fun `semua sinyal wajib sehat dan policyApplied true menghasilkan protectionOk true`() = runTest {
        val (guard) = newGuard()
        val snapshot = guard.evaluate(policyApplied = true)

        assertTrue(snapshot.protectionOk)
        assertFalse(snapshot.tamperLocked)
        assertTrue(snapshot.activeViolations.isEmpty())
        assertEquals(0, snapshot.pendingSignalsCount)
    }

    @Test
    fun `policyApplied false membuat protectionOk false tanpa mengantrekan alert tamper palsu`() = runTest {
        val (guard) = newGuard()
        val snapshot = guard.evaluate(policyApplied = false)

        assertFalse(snapshot.protectionOk)
        assertFalse(snapshot.tamperLocked)
        assertTrue(snapshot.activeViolations.isEmpty())
        assertEquals(0, guard.pendingSignals().size)
    }

    @Test
    fun `izin wajib dicabut memicu sinyal dan membuat protectionOk false`() = runTest {
        val probes = FakeProbes(usage = false, notifications = false)
        val (guard) = newGuard(probes = probes)

        val snapshot = guard.evaluate(policyApplied = true)
        assertFalse(snapshot.protectionOk)
        assertTrue(TamperSignalType.USAGE_ACCESS_REVOKED in snapshot.activeViolations)
        assertTrue(TamperSignalType.NOTIFICATIONS_DISABLED in snapshot.activeViolations)
        assertEquals(2, snapshot.pendingSignalsCount)
    }

    @Test
    fun `probe opsional yang mati tidak merusak protectionOk bila belum diwajibkan`() = runTest {
        val probes = FakeProbes(
            usage = true,
            notifications = true,
            vpn = false,
            admin = false,
            accessibility = false,
        )
        val (guard) = newGuard(
            probes = probes,
            config = TamperPolicyConfig(
                requireVpn = false,
                requireDeviceAdmin = false,
                requireAccessibility = false,
            ),
        )

        val snapshot = guard.evaluate(policyApplied = true)
        assertTrue(snapshot.protectionOk)
        assertFalse(snapshot.tamperLocked)
        assertTrue(snapshot.activeViolations.isEmpty())
        assertEquals(0, snapshot.pendingSignalsCount)
    }

    @Test
    fun `VPN, Device Admin, dan Accessibility wajib yang mati dilaporkan tepat`() = runTest {
        val probes = FakeProbes(
            usage = true,
            notifications = true,
            vpn = false,
            admin = false,
            accessibility = false,
        )
        val (guard) = newGuard(
            probes = probes,
            config = TamperPolicyConfig(
                requireVpn = true,
                requireDeviceAdmin = true,
                requireAccessibility = true,
            ),
        )

        val snapshot = guard.evaluate(policyApplied = true)
        assertFalse(snapshot.protectionOk)
        assertTrue(snapshot.tamperLocked)
        assertTrue(TamperSignalType.VPN_REVOKED in snapshot.activeViolations)
        assertTrue(TamperSignalType.DEVICE_ADMIN_DISABLED in snapshot.activeViolations)
        assertTrue(TamperSignalType.ACCESSIBILITY_DISABLED in snapshot.activeViolations)
        assertEquals(3, snapshot.pendingSignalsCount)
    }

    @Test
    fun `manipulasi jam ekstrem dari TrustedTimeTracker mengunci PolicyEngine dengan TAMPER_LOCKED`() = runTest {
        val clock = FakeMonotonicClock()
        val (guard, tracker) = newGuard(clock = clock)
        tracker.recordServerTime(clock.wallMs)

        // Anak memundurkan jam 2 jam.
        clock.elapsedMs += 60_000L
        clock.wallMs -= 2 * 60 * 60_000L

        val snapshot = guard.evaluate(policyApplied = true)
        assertFalse(snapshot.protectionOk)
        assertTrue(snapshot.tamperLocked)
        assertTrue(TamperSignalType.CLOCK_TAMPERED in snapshot.activeViolations)

        val decision = PolicyEngine().evaluate(
            PolicyInput(
                now = tracker.trustedNow(),
                zone = clock.zoneId,
                targetType = TargetType.APP,
                target = "com.game.x",
                category = null,
                tamperLocked = snapshot.tamperLocked,
                grants = emptyList(),
                rules = PolicyRules(
                    ageProfile = AgeProfile.SD_AWAL,
                    appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
                ),
                usageTodayMs = 0L,
            ),
        )
        assertEquals(Decision.BLOCK, decision.decision)
        assertEquals(ReasonCode.TAMPER_LOCKED, decision.reason)
    }

    @Test
    fun `recordExplicitEvent mengantrekan VPN_REVOKED dan PIN_LOCKOUT_ESCALATED`() = runTest {
        val (guard) = newGuard()
        guard.evaluate(policyApplied = true)

        assertNotNull(guard.recordExplicitEvent(TamperSignalType.VPN_REVOKED, "onRevoke dipanggil"))
        assertNotNull(guard.recordExplicitEvent(TamperSignalType.PIN_LOCKOUT_ESCALATED, "3 siklus lockout"))

        val types = guard.pendingSignals().map { it.type }
        assertTrue(TamperSignalType.VPN_REVOKED in types)
        assertTrue(TamperSignalType.PIN_LOCKOUT_ESCALATED in types)
        assertEquals(2, guard.status.value.pendingSignalsCount)
    }

    @Test
    fun `pemulihan izin menghapus violation dan pencabutan ulang langsung dicatat lagi`() = runTest {
        val probes = FakeProbes(usage = false)
        val (guard) = newGuard(probes = probes)

        val revoked = guard.evaluate(policyApplied = true)
        assertFalse(revoked.protectionOk)
        assertEquals(1, revoked.pendingSignalsCount)

        // Orang tua memulihkan izin.
        probes.usage = true
        val recovered = guard.evaluate(policyApplied = true)
        assertTrue(recovered.protectionOk)
        assertTrue(recovered.activeViolations.isEmpty())

        // Anak mencabut lagi segera setelah dipulihkan -> wajib tercatat (tidak tertahan cooldown lama).
        probes.usage = false
        val revokedAgain = guard.evaluate(policyApplied = true)
        assertFalse(revokedAgain.protectionOk)
        assertEquals(2, revokedAgain.pendingSignalsCount)
    }

    @Test
    fun `markSignalsSent menguras antrean dan memperbarui pendingSignalsCount`() = runTest {
        val probes = FakeProbes(usage = false)
        val (guard) = newGuard(probes = probes)
        guard.evaluate(policyApplied = true)

        val ids = guard.pendingSignals().map { it.id }
        assertEquals(1, ids.size)

        guard.markSignalsSent(ids)
        assertEquals(0, guard.pendingSignals().size)
        assertEquals(0, guard.status.value.pendingSignalsCount)
    }
}
