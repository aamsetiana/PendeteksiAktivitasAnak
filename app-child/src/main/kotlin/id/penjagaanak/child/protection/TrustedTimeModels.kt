package id.penjagaanak.child.protection

import java.time.ZoneId

/** Status kepercayaan waktu perangkat saat dievaluasi (`ADR/006-trusted-time.md`). */
enum class TrustedTimeStatus {
    TRUSTED,
    UNSYNCED,
    UNVERIFIED_AFTER_REBOOT,
    TAMPERED,
}

/** Jenis penyimpangan jam yang terdeteksi. */
enum class ClockTamperReason {
    CLOCK_MOVED_BACKWARD,
    CLOCK_MOVED_FORWARD,
    WALL_CLOCK_REWIND_AFTER_REBOOT,
    EXTREME_FORWARD_JUMP,
    LOCAL_CLOCK_JUMP,
}

/** Insiden manipulasi jam yang tetap tersimpan sampai dikonfirmasi. */
data class ClockTamperIncident(
    val reason: ClockTamperReason,
    val driftMs: Long,
    val detectedAtTrustedMs: Long,
    val requiresFailSafeLock: Boolean,
)

/** Hasil evaluasi waktu tepercaya pada satu saat. */
data class TrustedTimeReading(
    val trustedNowMs: Long,
    val wallClockNowMs: Long,
    val driftMs: Long,
    val status: TrustedTimeStatus,
    val tamperReason: ClockTamperReason?,
    val requiresFailSafeLock: Boolean,
    val zone: ZoneId,
)

/** Jangkar waktu server yang diikat ke jam monotonik `elapsedRealtime`. */
data class TrustedTimeAnchor(
    val serverEpochMs: Long,
    val elapsedRealtimeMs: Long,
    val wallClockMs: Long,
    val bootCount: Int?,
)

/** Garis dasar jam lokal sebelum perangkat menerima waktu server pertama. */
data class LocalTimeBaseline(
    val wallClockMs: Long,
    val elapsedRealtimeMs: Long,
    val bootCount: Int?,
)

/** Ambang toleransi selisih jam perangkat. */
data class TrustedTimeThresholds(
    val allowedDriftMs: Long = 5 * 60_000L,
    val extremeDriftMs: Long = 30 * 60_000L,
    val maxRebootForwardJumpMs: Long = 30L * 24 * 60 * 60_000L,
)
