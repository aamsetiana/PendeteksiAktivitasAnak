package id.penjagaanak.core.data.policy

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Menyimpan [PolicyRules] ke JSON agar bisa dipakai **offline**.
 *
 * HP anak sering kehilangan internet. Tanpa simpanan lokal, aturan terakhir akan
 * hilang saat offline dan anak bisa membuka apa saja — persis kebalikan dari
 * tujuan aplikasi. Karena itu aturan disimpan di Room (`policy_snapshot`).
 *
 * Serialisasi ditulis manual (bukan memakai serializer otomatis) supaya bentuk
 * JSON-nya stabil: perubahan internal model tidak boleh membuat snapshot lama
 * gagal dibaca dan tiba-tiba membuka semua aplikasi.
 *
 * Bila JSON rusak/tidak terbaca, [decode] mengembalikan `null` — pemanggil lalu
 * memakai aturan paling ketat, **bukan** aturan kosong yang membuka semuanya.
 */
object PolicySnapshotCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(rules: PolicyRules): String = json.encodeToString(
        SnapshotDto.serializer(),
        rules.toDto(),
    )

    fun decode(raw: String?): PolicyRules? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(SnapshotDto.serializer(), raw).toRules() }
            .getOrNull()
    }

    private fun PolicyRules.toDto() = SnapshotDto(
        ageProfile = ageProfile.name,
        appRules = appRules.mapValues { it.value.name },
        appLimitsMs = appLimitsMs,
        categoryRules = categoryRules.mapValues { it.value.name },
        categoryLimitsMs = categoryLimitsMs,
        schedules = schedules.map { s ->
            ScheduleSnapshot(
                id = s.id,
                name = s.name,
                days = s.days.map { it.value }.sorted(),
                startTime = s.startTime.toString(),
                endTime = s.endTime.toString(),
                mode = s.mode.name,
                allowedPackages = s.allowedPackages.sorted(),
                enabled = s.enabled,
            )
        },
        // Disimpan agar batas total tetap ditegakkan saat offline. Tanpa ini,
        // HP anak yang kehilangan internet akan membuka semua aplikasi sepuasnya
        // meski orang tua sudah menetapkan batas harian.
        dailyLimitMs = dailyLimitMs,
    )

    private fun SnapshotDto.toRules() = PolicyRules(
        ageProfile = runCatching { AgeProfile.valueOf(ageProfile) }.getOrDefault(AgeProfile.SD_AWAL),
        appRules = appRules.mapNotNull { (k, v) ->
            runCatching { RuleStatus.valueOf(v) }.getOrNull()?.let { k to it }
        }.toMap(),
        appLimitsMs = appLimitsMs,
        categoryRules = categoryRules.mapNotNull { (k, v) ->
            runCatching { RuleStatus.valueOf(v) }.getOrNull()?.let { k to it }
        }.toMap(),
        categoryLimitsMs = categoryLimitsMs,
        schedules = schedules.mapNotNull { it.toScheduleOrNull() },
        dailyLimitMs = dailyLimitMs?.takeIf { it > 0 },
    )

    private fun ScheduleSnapshot.toScheduleOrNull(): Schedule? {
        val mode = runCatching { ScheduleMode.valueOf(this.mode) }.getOrNull() ?: return null
        val start = runCatching { LocalTime.parse(startTime) }.getOrNull() ?: return null
        val end = runCatching { LocalTime.parse(endTime) }.getOrNull() ?: return null
        val hari = days.filter { it in 1..7 }.map { DayOfWeek.of(it) }.toSet()
        if (hari.isEmpty()) return null
        return Schedule(
            id = id,
            name = name,
            days = hari,
            startTime = start,
            endTime = end,
            mode = mode,
            allowedPackages = allowedPackages.toSet(),
            enabled = enabled,
        )
    }

    @Serializable
    private data class SnapshotDto(
        @SerialName("age_profile") val ageProfile: String,
        @SerialName("app_rules") val appRules: Map<String, String> = emptyMap(),
        @SerialName("app_limits_ms") val appLimitsMs: Map<String, Long> = emptyMap(),
        @SerialName("category_rules") val categoryRules: Map<String, String> = emptyMap(),
        @SerialName("category_limits_ms") val categoryLimitsMs: Map<String, Long> = emptyMap(),
        val schedules: List<ScheduleSnapshot> = emptyList(),
        /**
         * Batas harian total semua aplikasi. Default `null` agar snapshot lama
         * (sebelum field ini ada) tetap terbaca sebagai "belum ditetapkan",
         * bukan gagal dibaca lalu membuka semua aplikasi.
         */
        @SerialName("daily_limit_ms") val dailyLimitMs: Long? = null,
    )

    @Serializable
    private data class ScheduleSnapshot(
        val id: String,
        val name: String,
        val days: List<Int>,
        @SerialName("start_time") val startTime: String,
        @SerialName("end_time") val endTime: String,
        val mode: String,
        @SerialName("allowed_packages") val allowedPackages: List<String> = emptyList(),
        /**
         * Bawaannya `true`: snapshot lama (sebelum field ini ada) berisi jadwal
         * yang saat itu memang berlaku — membacanya sebagai `false` akan
         * membebaskan anak dari jadwal yang masih diinginkan orang tua.
         */
        val enabled: Boolean = true,
    )
}
