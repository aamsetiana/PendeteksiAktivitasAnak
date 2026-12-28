package id.penjagaanak.core.data.policy

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import id.penjagaanak.core.data.remote.PolicyResponse
import id.penjagaanak.core.data.remote.ScheduleDto
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeParseException

/**
 * Menerjemahkan snapshot `/policy` dari server menjadi [PolicyRules].
 *
 * Fungsi ini murni (tanpa Android) supaya bisa diuji langsung — dan memang perlu:
 * bila pemetaan salah, anak bisa **terkunci dari semua aplikasi** atau justru
 * **mendapat akses ke semua**. Dua-duanya kegagalan serius.
 *
 * Prinsip yang dipakai saat data tidak jelas:
 * - **Status tak dikenal → BLOCKED**, bukan ALLOWED. Salah menutup masih bisa
 *   diperbaiki orang tua; salah membuka tidak terlihat sampai terlambat.
 * - **Jadwal rusak → dilewati**, bukan dianggap aktif. Jadwal yang salah tafsir
 *   bisa mengunci anak sepanjang hari.
 * - **Tidak ada aturan sama sekali → semua terkunci** (ADR-002: default allowlist).
 */
object PolicyMapper {

    fun toRules(response: PolicyResponse): PolicyRules {
        val appRules = response.appRules.mapNotNull { dto ->
            val status = dto.status.toRuleStatus() ?: return@mapNotNull null
            dto.packageName.trim().takeIf { it.isNotEmpty() }?.let { it to status }
        }.toMap()

        // Batas menit hanya bermakna untuk aturan yang diizinkan/dibatasi.
        val appLimits = response.appRules.mapNotNull { dto ->
            val menit = dto.dailyLimitMin ?: return@mapNotNull null
            if (menit <= 0) return@mapNotNull null
            val paket = dto.packageName.trim()
            if (paket.isEmpty()) return@mapNotNull null
            paket to menit * 60_000L
        }.toMap()

        val categoryRules = response.categoryRules.mapNotNull { dto ->
            val status = dto.status.toRuleStatus() ?: return@mapNotNull null
            dto.category.trim().takeIf { it.isNotEmpty() }?.let { it to status }
        }.toMap()

        val categoryLimits = response.categoryRules.mapNotNull { dto ->
            val menit = dto.dailyLimitMin ?: return@mapNotNull null
            if (menit <= 0) return@mapNotNull null
            dto.category.trim().takeIf { it.isNotEmpty() }?.let { it to menit * 60_000L }
        }.toMap()

        return PolicyRules(
            ageProfile = response.ageProfile.toAgeProfile(),
            appRules = appRules,
            appLimitsMs = appLimits,
            categoryRules = categoryRules,
            categoryLimitsMs = categoryLimits,
            schedules = response.schedules.mapNotNull { it.toScheduleOrNull() },
            // Batas total: nilai ≤ 0 atau kosong berarti "belum ditetapkan"
            // (`null`), bukan "0 menit" — angka nol akan mengunci semua aplikasi
            // sepanjang hari hanya karena data lama/rusak.
            dailyLimitMs = response.dailyLimitMin
                ?.takeIf { it > 0 }
                ?.let { it * 60_000L },
        )
    }

    private fun String?.toAgeProfile(): AgeProfile = when (this?.trim()?.lowercase()) {
        "sd_akhir" -> AgeProfile.SD_AKHIR
        // Termasuk null: profil belum diisi. SD_AWAL adalah default paling ketat.
        else -> AgeProfile.SD_AWAL
    }

    /**
     * `allowed` | `blocked` | `limited` → [RuleStatus].
     *
     * `pending` (belum diatur) sengaja menjadi `null`: aplikasi itu **tidak masuk
     * peta aturan**, sehingga engine memakai default profil usia. Memetakannya ke
     * ALLOWED akan membuka aplikasi yang belum pernah disetujui orang tua.
     */
    private fun String.toRuleStatus(): RuleStatus? = when (trim().lowercase()) {
        "allowed" -> RuleStatus.ALLOWED
        "blocked" -> RuleStatus.BLOCKED
        "limited" -> RuleStatus.LIMITED
        "pending" -> null
        // Status tak dikenal: tutup, jangan buka.
        else -> RuleStatus.BLOCKED
    }

    /**
     * Satu jadwal dari server. `null` bila datanya tidak masuk akal.
     *
     * Jam `time` dari Postgres datang sebagai `"18:00:00"`; detiknya dibuang
     * karena jadwal tidak perlu presisi detik.
     */
    private fun ScheduleDto.toScheduleOrNull(): Schedule? {
        val id = this.id?.trim()
        if (id.isNullOrEmpty()) return null

        val start = startTime.toLocalTimeOrNull() ?: return null
        val end = endTime.toLocalTimeOrNull() ?: return null

        val mode = when (this.mode?.trim()?.lowercase()) {
            "lock_all" -> ScheduleMode.LOCK_ALL
            "allow_only" -> ScheduleMode.ALLOW_ONLY
            // Mode tak dikenal: jangan menebak. Melewati jadwal lebih aman daripada
            // salah menafsirkan "kunci semua" menjadi "boleh semua".
            else -> return null
        }

        // Hari 1..7 (ISO: Senin=1). Nilai di luar rentang dibuang, bukan digeser.
        val days = (this.days ?: emptyList())
            .filter { it in 1..7 }
            .map { DayOfWeek.of(it) }
            .toSet()
        // Tanpa hari, jadwal tidak akan pernah aktif — tidak ada gunanya disimpan.
        if (days.isEmpty()) return null

        return Schedule(
            id = id,
            name = this.name?.takeIf { it.isNotBlank() } ?: "Jadwal",
            days = days,
            startTime = start,
            endTime = end,
            mode = mode,
            allowedPackages = (this.allowedPackages ?: emptyList())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet(),
            // Server versi lama tidak mengirim `enabled`; jadwal yang sudah ada
            // saat itu memang berlaku, jadi `null` dibaca sebagai `true`.
            enabled = this.enabled ?: true,
        )
    }

    private fun String?.toLocalTimeOrNull(): LocalTime? {
        if (this == null) return null
        return try {
            // Terima "18:00" maupun "18:00:00".
            LocalTime.parse(if (length == 5) "$this:00" else this)
        } catch (e: DateTimeParseException) {
            null
        }
    }
}

/** Waktu kedaluwarsa grant, dipakai untuk membersihkan grant yang sudah lewat. */
internal fun isExpired(expiresAt: Instant, now: Instant): Boolean = !expiresAt.isAfter(now)
