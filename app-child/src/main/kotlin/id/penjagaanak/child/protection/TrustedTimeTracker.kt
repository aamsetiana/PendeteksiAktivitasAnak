package id.penjagaanak.child.protection

import id.penjagaanak.core.data.usage.UsageClock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Penanda DI agar [TrustedTimeUsageClock] tidak bentrok dengan binding `UsageClock` milik `core-data`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TrustedClock

/**
 * Pelacak waktu tepercaya berbasis `elapsedRealtime` dan offset server (`ADR/006-trusted-time.md`).
 *
 * Mencegah manipulasi jam sistem oleh anak untuk melewati jadwal atau memperpanjang
 * izin sementara (`SECURITY-PRIVACY.md` T6).
 *
 * TODO(fase-5): `recordServerTime()` belum dipanggil dari mana pun — belum ada
 * kode yang meneruskan header `Date` respons server ke sini, sehingga status
 * waktu masih `UNSYNCED` di perangkat nyata dan `@TrustedClock` belum dipakai
 * layar mana pun. Pemanggil yang dituju: `ChildApi` (saat `/policy` atau
 * `/heartbeat` dibalas) dan `TamperGuard` (ROADMAP Fase 5).
 */
interface TrustedTimeTracker {
    val state: StateFlow<TrustedTimeReading>

    fun recordServerTime(serverEpochMs: Long): TrustedTimeReading
    fun onSystemTimeChanged(): TrustedTimeReading
    fun evaluate(): TrustedTimeReading
    fun trustedNow(): Instant
    fun lastIncident(): ClockTamperIncident?
    fun acknowledgeIncident()
}

@Singleton
class DefaultTrustedTimeTracker @Inject constructor(
    private val clock: MonotonicClock,
    private val store: TrustedTimeStore,
    private val thresholds: TrustedTimeThresholds,
) : TrustedTimeTracker {

    private val lock = Any()

    private val _state = MutableStateFlow(evaluateLocked())
    override val state: StateFlow<TrustedTimeReading> = _state.asStateFlow()

    override fun recordServerTime(serverEpochMs: Long): TrustedTimeReading = synchronized(lock) {
        if (!ServerDateHeaderParser.isPlausibleEpochMs(serverEpochMs)) {
            return@synchronized evaluateLocked().also { _state.value = it }
        }
        val anchor = TrustedTimeAnchor(
            serverEpochMs = serverEpochMs,
            elapsedRealtimeMs = clock.elapsedRealtimeMs(),
            wallClockMs = clock.wallClockMs(),
            bootCount = clock.bootCount(),
        )
        store.saveAnchor(anchor)
        // High-water hanya maju dari waktu server yang valid, tidak pernah dari jam dinding mentah.
        if (serverEpochMs > store.loadHighWaterMs()) {
            store.saveHighWaterMs(serverEpochMs)
        }
        val reading = TrustedTimeReading(
            trustedNowMs = serverEpochMs,
            wallClockNowMs = anchor.wallClockMs,
            driftMs = safeSubtract(anchor.wallClockMs, serverEpochMs),
            status = TrustedTimeStatus.TRUSTED,
            tamperReason = null,
            requiresFailSafeLock = false,
            zone = clock.zone(),
        )
        _state.value = reading
        reading
    }

    override fun onSystemTimeChanged(): TrustedTimeReading = evaluate()

    override fun evaluate(): TrustedTimeReading = synchronized(lock) {
        evaluateLocked().also { _state.value = it }
    }

    override fun trustedNow(): Instant = Instant.ofEpochMilli(evaluate().trustedNowMs)

    override fun lastIncident(): ClockTamperIncident? = synchronized(lock) {
        store.loadIncident()
    }

    override fun acknowledgeIncident() {
        synchronized(lock) {
            store.clearIncident()
        }
    }

    private fun evaluateLocked(): TrustedTimeReading {
        val elapsedNow = clock.elapsedRealtimeMs()
        val wallNow = clock.wallClockMs()
        val bootNow = clock.bootCount()
        val zone = clock.zone()
        val anchor = store.loadAnchor()
        val highWater = store.loadHighWaterMs()

        if (anchor == null) {
            return evaluateUnsynced(elapsedNow, wallNow, bootNow, highWater, zone)
        }

        val rebooted = isRebootDetected(anchor.elapsedRealtimeMs, elapsedNow, anchor.bootCount, bootNow)
        if (rebooted) {
            return evaluateAfterReboot(
                wallNow = wallNow,
                elapsedNow = elapsedNow,
                bootNow = bootNow,
                highWater = highWater,
                anchorServerMs = anchor.serverEpochMs,
                zone = zone,
            )
        }

        val elapsedDelta = safeSubtract(elapsedNow, anchor.elapsedRealtimeMs).coerceAtLeast(0L)
        val trustedNow = maxOf(safeAdd(anchor.serverEpochMs, elapsedDelta), highWater)
        val drift = safeSubtract(wallNow, trustedNow)
        val absDrift = safeAbs(drift)

        if (absDrift > thresholds.allowedDriftMs) {
            val reason = if (drift < 0L) {
                ClockTamperReason.CLOCK_MOVED_BACKWARD
            } else {
                ClockTamperReason.CLOCK_MOVED_FORWARD
            }
            val requiresLock = absDrift >= thresholds.extremeDriftMs
            latchIncident(reason, drift, trustedNow, requiresLock)
            return TrustedTimeReading(
                trustedNowMs = trustedNow,
                wallClockNowMs = wallNow,
                driftMs = drift,
                status = TrustedTimeStatus.TAMPERED,
                tamperReason = reason,
                requiresFailSafeLock = requiresLock,
                zone = zone,
            )
        }

        if (trustedNow > highWater) {
            store.saveHighWaterMs(trustedNow)
        }
        return TrustedTimeReading(
            trustedNowMs = trustedNow,
            wallClockNowMs = wallNow,
            driftMs = drift,
            status = TrustedTimeStatus.TRUSTED,
            tamperReason = null,
            requiresFailSafeLock = false,
            zone = zone,
        )
    }

    private fun evaluateAfterReboot(
        wallNow: Long,
        elapsedNow: Long,
        bootNow: Int?,
        highWater: Long,
        anchorServerMs: Long,
        zone: ZoneId,
    ): TrustedTimeReading {
        val floor = maxOf(highWater, anchorServerMs)
        val deltaFromFloor = safeSubtract(wallNow, floor)

        if (deltaFromFloor < -thresholds.allowedDriftMs) {
            latchIncident(
                reason = ClockTamperReason.WALL_CLOCK_REWIND_AFTER_REBOOT,
                driftMs = deltaFromFloor,
                detectedAtTrustedMs = floor,
                requiresFailSafeLock = true,
            )
            return TrustedTimeReading(
                trustedNowMs = floor,
                wallClockNowMs = wallNow,
                driftMs = deltaFromFloor,
                status = TrustedTimeStatus.TAMPERED,
                tamperReason = ClockTamperReason.WALL_CLOCK_REWIND_AFTER_REBOOT,
                requiresFailSafeLock = true,
                zone = zone,
            )
        }

        if (deltaFromFloor > thresholds.maxRebootForwardJumpMs) {
            // Jangan menaikkan highWater ke jam masa depan yang mencurigakan.
            latchIncident(
                reason = ClockTamperReason.EXTREME_FORWARD_JUMP,
                driftMs = deltaFromFloor,
                detectedAtTrustedMs = floor,
                requiresFailSafeLock = true,
            )
            return TrustedTimeReading(
                trustedNowMs = floor,
                wallClockNowMs = wallNow,
                driftMs = deltaFromFloor,
                status = TrustedTimeStatus.TAMPERED,
                tamperReason = ClockTamperReason.EXTREME_FORWARD_JUMP,
                requiresFailSafeLock = true,
                zone = zone,
            )
        }

        val trustedNow = maxOf(wallNow, floor)
        if (trustedNow > highWater) {
            store.saveHighWaterMs(trustedNow)
        }
        // Jangkar wajib dipindahkan ke sesi boot yang baru. Tanpa ini,
        // `isRebootDetected` akan terus bernilai true untuk selamanya dan
        // `evaluateAfterReboot` mengambil alih seluruh evaluasi — sehingga
        // deteksi manipulasi jam di dalam sesi ini (`CLOCK_MOVED_*`) tidak
        // pernah berjalan: anak cukup me-reboot HP lalu memajukan jam.
        store.saveAnchor(
            TrustedTimeAnchor(
                serverEpochMs = trustedNow,
                elapsedRealtimeMs = elapsedNow,
                wallClockMs = wallNow,
                bootCount = bootNow,
            ),
        )
        return TrustedTimeReading(
            trustedNowMs = trustedNow,
            wallClockNowMs = wallNow,
            driftMs = deltaFromFloor,
            status = TrustedTimeStatus.UNVERIFIED_AFTER_REBOOT,
            tamperReason = null,
            requiresFailSafeLock = false,
            zone = zone,
        )
    }

    private fun evaluateUnsynced(
        elapsedNow: Long,
        wallNow: Long,
        bootNow: Int?,
        highWater: Long,
        zone: ZoneId,
    ): TrustedTimeReading {
        val baseline = store.loadLocalBaseline()
        if (baseline == null) {
            store.saveLocalBaseline(LocalTimeBaseline(wallNow, elapsedNow, bootNow))
            return TrustedTimeReading(
                trustedNowMs = wallNow,
                wallClockNowMs = wallNow,
                driftMs = 0L,
                status = TrustedTimeStatus.UNSYNCED,
                tamperReason = null,
                requiresFailSafeLock = false,
                zone = zone,
            )
        }

        val rebooted = isRebootDetected(baseline.elapsedRealtimeMs, elapsedNow, baseline.bootCount, bootNow)
        if (rebooted) {
            val floor = maxOf(highWater, baseline.wallClockMs)
            val delta = safeSubtract(wallNow, floor)
            if (delta < -thresholds.allowedDriftMs) {
                latchIncident(ClockTamperReason.WALL_CLOCK_REWIND_AFTER_REBOOT, delta, floor, true)
                return TrustedTimeReading(
                    trustedNowMs = floor,
                    wallClockNowMs = wallNow,
                    driftMs = delta,
                    status = TrustedTimeStatus.TAMPERED,
                    tamperReason = ClockTamperReason.WALL_CLOCK_REWIND_AFTER_REBOOT,
                    requiresFailSafeLock = true,
                    zone = zone,
                )
            }
            store.saveLocalBaseline(LocalTimeBaseline(wallNow, elapsedNow, bootNow))
            return TrustedTimeReading(
                trustedNowMs = maxOf(wallNow, floor),
                wallClockNowMs = wallNow,
                driftMs = delta,
                status = TrustedTimeStatus.UNVERIFIED_AFTER_REBOOT,
                tamperReason = null,
                requiresFailSafeLock = false,
                zone = zone,
            )
        }

        val elapsedDelta = safeSubtract(elapsedNow, baseline.elapsedRealtimeMs).coerceAtLeast(0L)
        val expectedWall = safeAdd(baseline.wallClockMs, elapsedDelta)
        val drift = safeSubtract(wallNow, expectedWall)
        val absDrift = safeAbs(drift)
        if (absDrift > thresholds.allowedDriftMs) {
            val requiresLock = absDrift >= thresholds.extremeDriftMs
            latchIncident(ClockTamperReason.LOCAL_CLOCK_JUMP, drift, expectedWall, requiresLock)
            return TrustedTimeReading(
                trustedNowMs = expectedWall,
                wallClockNowMs = wallNow,
                driftMs = drift,
                status = TrustedTimeStatus.TAMPERED,
                tamperReason = ClockTamperReason.LOCAL_CLOCK_JUMP,
                requiresFailSafeLock = requiresLock,
                zone = zone,
            )
        }

        return TrustedTimeReading(
            trustedNowMs = wallNow,
            wallClockNowMs = wallNow,
            driftMs = drift,
            status = TrustedTimeStatus.UNSYNCED,
            tamperReason = null,
            requiresFailSafeLock = false,
            zone = zone,
        )
    }

    private fun isRebootDetected(
        anchorElapsed: Long,
        elapsedNow: Long,
        anchorBoot: Int?,
        bootNow: Int?,
    ): Boolean {
        if (elapsedNow < anchorElapsed) return true
        if (anchorBoot != null && bootNow != null && bootNow != anchorBoot) return true
        return false
    }

    private fun latchIncident(
        reason: ClockTamperReason,
        driftMs: Long,
        detectedAtTrustedMs: Long,
        requiresFailSafeLock: Boolean,
    ) {
        val existing = store.loadIncident()
        val escalated = existing?.requiresFailSafeLock == true || requiresFailSafeLock
        store.saveIncident(
            ClockTamperIncident(
                reason = reason,
                driftMs = driftMs,
                detectedAtTrustedMs = detectedAtTrustedMs,
                requiresFailSafeLock = escalated,
            ),
        )
    }

    private fun safeAdd(a: Long, b: Long): Long = try {
        Math.addExact(a, b)
    } catch (_: ArithmeticException) {
        if (b > 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun safeSubtract(a: Long, b: Long): Long = try {
        Math.subtractExact(a, b)
    } catch (_: ArithmeticException) {
        if (a >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
    }

    private fun safeAbs(value: Long): Long =
        if (value == Long.MIN_VALUE) Long.MAX_VALUE else abs(value)
}

/** Adaptor [UsageClock] berbasis waktu tepercaya (diikat hanya dengan `@TrustedClock`). */
@Singleton
class TrustedTimeUsageClock @Inject constructor(
    private val tracker: TrustedTimeTracker,
) : UsageClock {
    override fun nowMs(): Long = tracker.evaluate().trustedNowMs
    override fun zone(): ZoneId = tracker.evaluate().zone
}

/** Parser header HTTP `Date` (RFC 1123) untuk memperbarui jangkar waktu server. */
object ServerDateHeaderParser {
    val MIN_VALID_EPOCH_MS: Long = Instant.parse("2024-01-01T00:00:00Z").toEpochMilli()
    val MAX_VALID_EPOCH_MS: Long = Instant.parse("2100-01-01T00:00:00Z").toEpochMilli()

    fun isPlausibleEpochMs(epochMs: Long): Boolean =
        epochMs in MIN_VALID_EPOCH_MS..MAX_VALID_EPOCH_MS

    fun parseHttpDateToEpochMs(header: String?): Long? {
        val trimmed = header?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val epochMs = runCatching {
            ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrNull() ?: return null
        return epochMs.takeIf { isPlausibleEpochMs(it) }
    }
}
