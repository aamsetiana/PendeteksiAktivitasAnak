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
    /**
     * `false` = jadwal disimpan tetapi **tidak ditegakkan** (sakelar di tab
     * Jadwal). Bawaannya `true` supaya snapshot lama yang belum punya field ini
     * tetap berlaku seperti sebelumnya.
     */
    val enabled: Boolean = true,
) {
    /**
     * Apakah jadwal aktif pada [now] di zona [zone]? Mendukung rentang lintas
     * tengah malam.
     *
     * Rentang lintas tengah malam (mis. Selasa 21:00–06:00) terdiri dari **dua**
     * bagian yang harinya berbeda:
     * - malam hari mulainya (Selasa ≥ 21:00), dan
     * - pagi **setelah** hari mulainya (Rabu < 06:00).
     *
     * Keduanya harus diperiksa terpisah. Memeriksa `dayOfWeek in days` sekali di
     * awal lalu menerima `t >= startTime` untuk hari apa pun membuat jadwal
     * Selasa malam mengunci HP anak setiap malam sepanjang minggu — jadwal yang
     * hanya diminta untuk satu malam.
     */
    fun isActiveAt(now: Instant, zone: ZoneId): Boolean {
        // Jadwal yang dimatikan orang tua tidak pernah aktif. Diperiksa di sini,
        // bukan hanya di server: snapshot offline di HP anak masih memuat jadwal
        // itu, dan tanpa pemeriksaan ini sakelar "nonaktif" tidak berpengaruh
        // apa pun saat HP kehilangan internet.
        if (!enabled) return false

        val zoned = now.atZone(zone)
        val t = zoned.toLocalTime()
        val hariIni = zoned.dayOfWeek
        val kemarin = hariIni.minus(1)

        // Rentang tanpa lintas tengah malam: hari dan jam harus cocok keduanya.
        if (endTime > startTime) {
            return hariIni in days && t >= startTime && t < endTime
        }

        // `startTime == endTime`: jadwal sepanjang hari, hanya pada hari jadwal.
        // Tanpa cabang ini, `t >= start || t < end` selalu benar untuk hari apa pun.
        if (startTime == endTime) return hariIni in days

        // Lintas tengah malam: malam hari mulainya, atau pagi setelahnya.
        val malamHariMulai = hariIni in days && t >= startTime
        val pagiSetelahHariMulai = kemarin in days && t < endTime
        return malamHariMulai || pagiSetelahHariMulai
    }
}

/**
 * Target untuk "tambahan waktu bermain" — bukan aplikasi tertentu.
 *
 * Dipakai di dua tempat yang harus sepakat: permintaan izin yang dikirim HP anak
 * (`target_type = "time"`) dan pemeriksaan izin di [PolicyEngine]. Nilai ini
 * pernah berbeda sehingga izin tambahan waktu yang disetujui orang tua tidak
 * pernah membuka apa pun.
 */
const val EXTRA_TIME_TARGET = "waktu-bermain"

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
    /**
     * Batas pemakaian **total semua aplikasi** per hari, ditetapkan orang tua.
     *
     * `null` = orang tua belum menetapkan batas total. Dibedakan dari angka
     * bawaan: menampilkan "1 jam tersisa" untuk batas yang tidak pernah dipilih
     * orang tua adalah data karangan (Larangan L8) — dan, lebih buruk, angka itu
     * tidak pernah ditegakkan.
     */
    val dailyLimitMs: Long? = null,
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
    /** Pemakaian **target ini** hari ini (dipakai aturan `LIMITED`). */
    val usageTodayMs: Long,
    /**
     * Pemakaian **semua aplikasi** hari ini, untuk dibandingkan dengan
     * [PolicyRules.dailyLimitMs] (batas harian total perangkat).
     *
     * Dipisah dari [usageTodayMs] karena dua angka itu berbeda: batas aplikasi
     * dibandingkan dengan pemakaian aplikasi itu, sedangkan batas total
     * dibandingkan dengan total seluruh aplikasi.
     */
    val totalUsageTodayMs: Long = 0L,
    /** Domain yang diizinkan/ diblokir dari aturan web (pakai target yang sama). */
    val isEmergencyTarget: Boolean = false,
)

/** Hasil evaluasi. */
data class PolicyResult(
    val decision: Decision,
    val reason: ReasonCode,
    val matchedRule: String? = null,
)
