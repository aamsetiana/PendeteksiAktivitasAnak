package id.penjagaanak.child.protection

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.Decision
import id.penjagaanak.core.policy.PolicyEngine
import id.penjagaanak.core.policy.PolicyInput
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import id.penjagaanak.core.policy.TargetType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Waktu tepercaya (`elapsedRealtime` + offset server) dan deteksi manipulasi jam
 * (`ADR/006-trusted-time.md`, `RANCANGAN.md` §3.2 & §3.4, `SECURITY-PRIVACY.md` T6).
 */
class TrustedTimeTrackerTest {

    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")
    private val baseEpochMs: Long = Instant.parse("2026-12-07T11:30:00Z").toEpochMilli() // Senin 18:30 WIB

    private class FakeMonotonicClock(
        var wallMs: Long,
        var elapsedMs: Long = 1_000_000L,
        var boot: Int? = 5,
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
            if (epochMs > highWaterMs) {
                highWaterMs = epochMs
            }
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

    private fun newTracker(
        clock: FakeMonotonicClock,
        store: InMemoryTrustedTimeStore = InMemoryTrustedTimeStore(),
    ) = DefaultTrustedTimeTracker(
        clock = clock,
        store = store,
        thresholds = TrustedTimeThresholds(),
    )

    @Test
    fun `keadaan awal tanpa sinkronisasi server berstatus UNSYNCED dan merekam baseline`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 10_000L)
        val store = InMemoryTrustedTimeStore()
        val tracker = newTracker(clock, store)

        val reading = tracker.evaluate()
        assertEquals(TrustedTimeStatus.UNSYNCED, reading.status)
        assertEquals(baseEpochMs, reading.trustedNowMs)
        assertFalse(reading.requiresFailSafeLock)
        assertNotNull(store.baseline)
    }

    @Test
    fun `setelah sinkronisasi server waktu tepercaya mengikuti elapsedRealtime walau jam dibekukan atau dimundurkan`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 100_000L)
        val tracker = newTracker(clock)

        val synced = tracker.recordServerTime(baseEpochMs)
        assertEquals(TrustedTimeStatus.TRUSTED, synced.status)
        assertEquals(baseEpochMs, synced.trustedNowMs)

        // 15 menit kemudian secara fisik, tetapi jam dinding dimundurkan 3 jam.
        clock.elapsedMs += 15 * 60_000L
        clock.wallMs = baseEpochMs - 3 * 60 * 60_000L

        val reading = tracker.onSystemTimeChanged()
        assertEquals(baseEpochMs + 15 * 60_000L, reading.trustedNowMs)
        assertEquals(TrustedTimeStatus.TAMPERED, reading.status)
        assertEquals(ClockTamperReason.CLOCK_MOVED_BACKWARD, reading.tamperReason)
        assertTrue(reading.requiresFailSafeLock)
    }

    @Test
    fun `jam mundur 10 menit ditandai TAMPERED tanpa fail-safe lock ekstrem`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 100_000L)
        val tracker = newTracker(clock)
        tracker.recordServerTime(baseEpochMs)

        clock.elapsedMs += 60_000L
        clock.wallMs = baseEpochMs + 60_000L - 10 * 60_000L

        val reading = tracker.evaluate()
        assertEquals(TrustedTimeStatus.TAMPERED, reading.status)
        assertEquals(ClockTamperReason.CLOCK_MOVED_BACKWARD, reading.tamperReason)
        assertFalse(reading.requiresFailSafeLock)
        assertNotNull(tracker.lastIncident())
    }

    @Test
    fun `jam maju 2 jam ditandai TAMPERED CLOCK_MOVED_FORWARD dengan fail-safe lock`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 100_000L)
        val tracker = newTracker(clock)
        tracker.recordServerTime(baseEpochMs)

        clock.wallMs = baseEpochMs + 2 * 60 * 60_000L
        val reading = tracker.evaluate()

        assertEquals(TrustedTimeStatus.TAMPERED, reading.status)
        assertEquals(ClockTamperReason.CLOCK_MOVED_FORWARD, reading.tamperReason)
        assertTrue(reading.requiresFailSafeLock)
    }

    @Test
    fun `insiden manipulasi jam tetap terkunci walau anak mengembalikan jam ke normal`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 100_000L)
        val tracker = newTracker(clock)
        tracker.recordServerTime(baseEpochMs)

        // Anak memundurkan jam 2 jam lalu mengembalikannya.
        clock.wallMs = baseEpochMs - 2 * 60 * 60_000L
        val tampered = tracker.evaluate()
        assertEquals(TrustedTimeStatus.TAMPERED, tampered.status)
        assertNotNull(tracker.lastIncident())

        clock.wallMs = baseEpochMs
        val recovered = tracker.evaluate()
        assertEquals(TrustedTimeStatus.TRUSTED, recovered.status)
        assertNotNull("insiden harus tetap tercatat sampai dikonfirmasi", tracker.lastIncident())

        tracker.acknowledgeIncident()
        assertNull(tracker.lastIncident())
    }

    @Test
    fun `setelah reboot normal deteksi manipulasi jam tetap berjalan di sesi boot baru`() {
        // Tanpa memindahkan jangkar ke sesi boot baru, `isRebootDetected` akan
        // bernilai true selamanya sehingga seluruh evaluasi jatuh ke jalur
        // `evaluateAfterReboot` — anak cukup me-reboot HP lalu memajukan jam
        // untuk melewati jadwal tanpa terdeteksi.
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 500_000L, boot = 10)
        val store = InMemoryTrustedTimeStore()
        val tracker = newTracker(clock, store)
        tracker.recordServerTime(baseEpochMs)

        // Reboot normal: elapsed reset, jam wajar (+5 menit).
        clock.boot = 11
        clock.elapsedMs = 20_000L
        clock.wallMs = baseEpochMs + 5 * 60_000L
        assertEquals(TrustedTimeStatus.UNVERIFIED_AFTER_REBOOT, tracker.evaluate().status)

        // Di sesi boot yang sama, anak memajukan jam 3 jam.
        clock.elapsedMs += 60_000L
        clock.wallMs += 3 * 60 * 60_000L
        val tampered = tracker.evaluate()

        assertEquals(TrustedTimeStatus.TAMPERED, tampered.status)
        assertEquals(ClockTamperReason.CLOCK_MOVED_FORWARD, tampered.tamperReason)
        assertTrue(tampered.requiresFailSafeLock)
        assertNotNull(store.incident)
    }

    @Test
    fun `reboot wajar berstatus UNVERIFIED_AFTER_REBOOT dan menjaga batas bawah monotonik`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 500_000L, boot = 10)
        val store = InMemoryTrustedTimeStore()
        val tracker = newTracker(clock, store)
        tracker.recordServerTime(baseEpochMs)

        // Simulasi reboot normal (5 menit berlalu, elapsed reset lebih kecil).
        clock.boot = 11
        clock.elapsedMs = 20_000L
        clock.wallMs = baseEpochMs + 5 * 60_000L

        val reading = tracker.evaluate()
        assertEquals(TrustedTimeStatus.UNVERIFIED_AFTER_REBOOT, reading.status)
        assertFalse(reading.requiresFailSafeLock)
        assertTrue(reading.trustedNowMs >= baseEpochMs)
    }

    @Test
    fun `reboot disertai jam mundur dideteksi lewat elapsed lebih kecil atau bootCount bertambah`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 500_000L, boot = 10)
        val tracker = newTracker(clock)
        tracker.recordServerTime(baseEpochMs)

        // Kasus A: elapsedRealtime reset ke nilai kecil dan jam mundur 1 jam.
        clock.elapsedMs = 15_000L
        clock.wallMs = baseEpochMs - 60 * 60_000L
        val resA = tracker.evaluate()
        assertEquals(TrustedTimeStatus.TAMPERED, resA.status)
        assertEquals(ClockTamperReason.WALL_CLOCK_REWIND_AFTER_REBOOT, resA.tamperReason)
        assertTrue(resA.requiresFailSafeLock)
        assertTrue("trustedNowMs tidak boleh turun di bawah high-water", resA.trustedNowMs >= baseEpochMs)

        // Kasus B: bootCount naik meski kebetulan elapsedRealtime lebih besar.
        val clock2 = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 50_000L, boot = 20)
        val tracker2 = newTracker(clock2)
        tracker2.recordServerTime(baseEpochMs)

        clock2.boot = 21
        clock2.elapsedMs = 90_000L
        clock2.wallMs = baseEpochMs + 40L * 24 * 60 * 60_000L // Lompat maju 40 hari
        val resB = tracker2.evaluate()
        assertEquals(TrustedTimeStatus.TAMPERED, resB.status)
        assertEquals(ClockTamperReason.EXTREME_FORWARD_JUMP, resB.tamperReason)
        assertTrue(resB.requiresFailSafeLock)
    }

    @Test
    fun `lonjakan jam lokal sebelum sinkronisasi server tetap dideteksi`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 10_000L)
        val tracker = newTracker(clock)
        assertEquals(TrustedTimeStatus.UNSYNCED, tracker.evaluate().status)

        // Jam dinding mundur 20 menit sementara elapsed baru maju 1 menit.
        clock.elapsedMs += 60_000L
        clock.wallMs = baseEpochMs + 60_000L - 20 * 60_000L

        val reading = tracker.onSystemTimeChanged()
        assertEquals(TrustedTimeStatus.TAMPERED, reading.status)
        assertEquals(ClockTamperReason.LOCAL_CLOCK_JUMP, reading.tamperReason)
    }

    @Test
    fun `recordServerTime menolak timestamp tidak masuk akal`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs)
        val tracker = newTracker(clock)

        val tooOld = Instant.parse("2020-01-01T00:00:00Z").toEpochMilli()
        val tooFuture = Instant.parse("2150-01-01T00:00:00Z").toEpochMilli()

        assertEquals(TrustedTimeStatus.UNSYNCED, tracker.recordServerTime(tooOld).status)
        assertEquals(TrustedTimeStatus.UNSYNCED, tracker.recordServerTime(tooFuture).status)
    }

    @Test
    fun `ServerDateHeaderParser mem-parse header HTTP RFC 1123 yang sah`() {
        val parsed = ServerDateHeaderParser.parseHttpDateToEpochMs("Tue, 29 Dec 2026 05:52:18 GMT")
        assertEquals(Instant.parse("2026-12-29T05:52:18Z").toEpochMilli(), parsed)

        assertNull(ServerDateHeaderParser.parseHttpDateToEpochMs(null))
        assertNull(ServerDateHeaderParser.parseHttpDateToEpochMs("   "))
        assertNull(ServerDateHeaderParser.parseHttpDateToEpochMs("not-a-date"))
        assertNull(ServerDateHeaderParser.parseHttpDateToEpochMs("Mon, 01 Jan 1990 00:00:00 GMT"))
    }

    @Test
    fun `integrasi PolicyEngine tetap memblokir jadwal belajar meski jam HP dimundurkan`() {
        val clock = FakeMonotonicClock(wallMs = baseEpochMs, elapsedMs = 100_000L, zoneId = zone) // Senin 18:30 WIB
        val tracker = newTracker(clock)
        tracker.recordServerTime(baseEpochMs)

        // Anak memundurkan jam HP ke 15:00 WIB (di luar jam belajar 18:00-20:00).
        clock.elapsedMs += 60_000L
        clock.wallMs = Instant.parse("2026-12-07T08:00:00Z").toEpochMilli()
        val reading = tracker.onSystemTimeChanged()

        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
            schedules = listOf(belajar),
        )

        val engine = PolicyEngine()
        // Dengan trustedNow(), jadwal belajar tetap mengunci aplikasi.
        val scheduleRes = engine.evaluate(
            PolicyInput(
                now = tracker.trustedNow(),
                zone = zone,
                targetType = TargetType.APP,
                target = "com.game.x",
                category = null,
                tamperLocked = false,
                grants = emptyList(),
                rules = rules,
                usageTodayMs = 0L,
            ),
        )
        assertEquals(Decision.BLOCK, scheduleRes.decision)
        assertEquals(ReasonCode.SCHEDULE_BLOCK, scheduleRes.reason)

        // Dengan tamperLocked = reading.requiresFailSafeLock, perangkat masuk TAMPER_LOCKED.
        assertTrue(reading.requiresFailSafeLock)
        val tamperRes = engine.evaluate(
            PolicyInput(
                now = tracker.trustedNow(),
                zone = zone,
                targetType = TargetType.APP,
                target = "com.game.x",
                category = null,
                tamperLocked = reading.requiresFailSafeLock,
                grants = emptyList(),
                rules = rules,
                usageTodayMs = 0L,
            ),
        )
        assertEquals(Decision.BLOCK, tamperRes.decision)
        assertEquals(ReasonCode.TAMPER_LOCKED, tamperRes.reason)
    }
}
