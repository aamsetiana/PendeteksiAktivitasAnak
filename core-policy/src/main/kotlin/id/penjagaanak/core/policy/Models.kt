package id.penjagaanak.core.policy

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Profil usia anak — menentukan default allowlist. */
enum class AgeProfile { SD_AWAL, SD_AKHIR }

/** Status aturan per-target. */
enum class RuleStatus { ALLOWED, BLOCKED, LIMITED }

/** Mode jadwal. */
enum class ScheduleMode { LOCK_ALL, ALLOW_ONLY }

/** Izin sementara berbasis waktu. */
data class TimeGrant(
    val target: String,
    val expiresAt: Instant,
)

/** Aturan satu jadwal (hari, jam, mode, serta allowlist paket bila ALLOW_ONLY). */
data class Schedule(
    val id: String,
    val name: String,
    val days: Set<DayOfWeek>,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val mode: ScheduleMode,
    val allowedPackages: Set<String> = emptySet(),
) {
    /** Apakah jadwal aktif pada [now] di zona [zone]? Mendukung rentang lintas tengah malam. */
    fun isActiveAt(now: Instant, zone: ZoneId): Boolean {
        val zoned = now.atZone(zone)
        if (zoned.dayOfWeek !in days) {
            // Untuk rentang lintas tengah malam, hari "awal" bisa kemarin.
            val isOvernight = endTime <= startTime
            if (!isOvernight || zoned.minusDays(1).dayOfWeek !in days) return false
        }
        val t = zoned.toLocalTime()
        return if (endTime > startTime) {
            t >= startTime && t < endTime
        } else {
            // Lintas tengah malam: aktif jika t >= start ATAU t < end.
            t >= startTime || t < endTime
        }
    }
}

/** Snapshot aturan (versi terkini) untuk dievaluasi offline. */
data class PolicyRules(
    val ageProfile: AgeProfile = AgeProfile.SD_AWAL,
    val appRules: Map<String, RuleStatus> = emptyMap(),
    val appLimitsMs: Map<String, Long> = emptyMap(),
    val categoryRules: Map<String, RuleStatus> = emptyMap(),
    val categoryLimitsMs: Map<String, Long> = emptyMap(),
    val webAllow: Set<String> = emptySet(),
    val webBlock: Set<String> = emptySet(),
    val webCategoryRules: Map<String, RuleStatus> = emptyMap(),
    val schedules: List<Schedule> = emptyList(),
    val emergencyAllowlist: Set<String> = emptySet(),
)

/** Input tunggal untuk PolicyEngine. */
data class PolicyInput(
    val now: Instant,
    val zone: ZoneId,
    val targetType: TargetType,
    val target: String,
    val category: String?,
    val tamperLocked: Boolean,
    val grants: List<TimeGrant>,
    val rules: PolicyRules,
    val usageTodayMs: Long,
    val dailyLimitMs: Long?,
    /** Domain yang diizinkan/ diblokir dari aturan web (pakai target yang sama). */
    val isEmergencyTarget: Boolean = false,
)

/** Hasil evaluasi. */
data class PolicyResult(
    val decision: Decision,
    val reason: ReasonCode,
    val matchedRule: String? = null,
)
