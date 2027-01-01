package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Ringkasan jadwal yang sedang aktif untuk ditampilkan di Kid Launcher (`RANCANGAN.md` §3.6). */
data class ActiveScheduleInfo(
    val scheduleId: String,
    val name: String,
    val mode: ScheduleMode,
    val timeRangeLabel: String,
    val title: String,
    val message: String,
    val modeChipLabel: String,
    val isLockAll: Boolean,
)

/**
 * Mengubah jadwal aktif pada [PolicyRules] menjadi informasi ramah anak untuk
 * banner Kid Launcher serta menghitung batas perubahan jadwal berikutnya.
 *
 * Pemilih jadwal sengaja memakai `firstOrNull { it.isActiveAt(now, zone) }` agar
 * 100% selaras dengan `PolicyEngine` dan launcher tidak pernah berbeda pendapat
 * dengan penegakan aturan.
 */
object ActiveScheduleResolver {

    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun resolve(rules: PolicyRules, now: Instant, zone: ZoneId): ActiveScheduleInfo? {
        val active = rules.schedules.firstOrNull { it.isActiveAt(now, zone) } ?: return null
        val isLockAll = active.mode == ScheduleMode.LOCK_ALL
        val timeRangeLabel = formatTimeRange(active)
        val title = formatTitle(active.name, isLockAll)
        val modeChipLabel = if (isLockAll) "Semua dijeda" else "Sebagian aplikasi"
        val message = if (isLockAll) {
            "Berlaku $timeRangeLabel. Semua aplikasi dijeda sementara."
        } else {
            "Berlaku $timeRangeLabel. Hanya aplikasi pilihan orang tua yang bisa dibuka."
        }
        return ActiveScheduleInfo(
            scheduleId = active.id,
            name = active.name,
            mode = active.mode,
            timeRangeLabel = timeRangeLabel,
            title = title,
            message = message,
            modeChipLabel = modeChipLabel,
            isLockAll = isLockAll,
        )
    }

    /**
     * Jeda milidetik sampai batas mulai atau selesai jadwal terdekat setelah [now].
     *
     * Mengembalikan `null` bila tidak ada jadwal aktif (enabled) yang memiliki hari.
     */
    fun nextBoundaryDelayMs(schedules: List<Schedule>, now: Instant, zone: ZoneId): Long? {
        val enabledSchedules = schedules.filter { it.enabled && it.days.isNotEmpty() }
        if (enabledSchedules.isEmpty()) return null

        val today = now.atZone(zone).toLocalDate()
        var nearest: Instant? = null

        // Mulai dari -1 hari agar akhir jadwal lintas tengah malam yang dimulai kemarin
        // (mis. Selasa 21:00 sampai Rabu 06:00 saat sekarang Rabu 05:30) ikut dihitung.
        for (dayOffset in -1L..7L) {
            val date = today.plusDays(dayOffset)
            val dayOfWeek = date.dayOfWeek
            for (schedule in enabledSchedules) {
                if (dayOfWeek !in schedule.days) continue
                // `startTime == endTime` berarti jadwal aktif **sepanjang hari**
                // kalender itu (lihat `Schedule.isActiveAt`): batasnya adalah awal
                // hari dan awal hari berikutnya. Menghitungnya sebagai
                // "08:00 sampai 08:00 besok" membuat banner tetap menyala sampai
                // pukul 08:00 keesokan hari padahal jadwal sudah berakhir pukul
                // 00:00 — anak melihat alasan yang sudah tidak berlaku (Larangan L8).
                val startInstant: Instant
                val endInstant: Instant
                if (schedule.startTime == schedule.endTime) {
                    startInstant = date.atStartOfDay(zone).toInstant()
                    endInstant = date.plusDays(1).atStartOfDay(zone).toInstant()
                } else {
                    startInstant = date.atTime(schedule.startTime).atZone(zone).toInstant()
                    val endDate = if (schedule.endTime > schedule.startTime) date else date.plusDays(1)
                    endInstant = endDate.atTime(schedule.endTime).atZone(zone).toInstant()
                }

                if (startInstant.isAfter(now) && (nearest == null || startInstant.isBefore(nearest))) {
                    nearest = startInstant
                }
                if (endInstant.isAfter(now) && (nearest == null || endInstant.isBefore(nearest))) {
                    nearest = endInstant
                }
            }
        }

        val target = nearest ?: return null
        return (target.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(1L)
    }

    private fun formatTimeRange(schedule: Schedule): String {
        if (schedule.startTime == schedule.endTime) {
            return "Sepanjang hari"
        }
        return "${schedule.startTime.format(TIME_FORMATTER)} sampai ${schedule.endTime.format(TIME_FORMATTER)}"
    }

    private fun formatTitle(rawName: String, isLockAll: Boolean): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return if (isLockAll) "Sedang jadwal kunci" else "Sedang jadwal khusus"
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("sedang ")) {
            return trimmed
        }
        if (lower.startsWith("jam ") || lower.startsWith("waktu ")) {
            val loweredFirst = trimmed.replaceFirstChar { it.lowercase(Locale.ROOT) }
            return "Sedang $loweredFirst"
        }
        return "Sedang jadwal: $trimmed"
    }
}
