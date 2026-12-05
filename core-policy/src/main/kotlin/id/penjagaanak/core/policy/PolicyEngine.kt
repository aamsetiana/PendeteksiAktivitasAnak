package id.penjagaanak.core.policy

/**
 * Inti keputusan Penjaga Anak. Murni, deterministik, tanpa dependensi Android.
 *
 * Urutan evaluasi (berhenti di aturan pertama yang cocok), mengikuti RANCANGAN §3.2:
 *  1. Tamper/lockdown          -> BLOCK (kecuali target darurat)
 *  2. Allowlist darurat        -> ALLOW
 *  3. Jadwal aktif             -> ALLOW bila allow_only & paket diizinkan, selain itu BLOCK
 *  4. Web allowlist/blocklist  -> (khusus DOMAIN) ALLOW / BLOCK
 *  5. Time grant aktif         -> ALLOW
 *  6. Aturan per-aplikasi      -> ALLOW/BLOCK/LIMITED
 *  7. Aturan per-kategori      -> ALLOW/BLOCK/LIMITED
 *  8. Batas harian terlampaui  -> BLOCK
 *  9. Default profil usia      -> ALLOW/BLOCK
 *
 * Setiap cabang mengembalikan [ReasonCode] yang unik agar bisa diaudit & diuji.
 */
class PolicyEngine {

    fun evaluate(input: PolicyInput): PolicyResult {
        val rules = input.rules

        // 1. Tamper/lockdown: semua diblokir kecuali target darurat.
        if (input.tamperLocked && !input.isEmergencyTarget) {
            return PolicyResult(Decision.BLOCK, ReasonCode.TAMPER_LOCKED)
        }

        // 2. Allowlist darurat menang atas segalanya.
        if (input.isEmergencyTarget || input.target in rules.emergencyAllowlist) {
            return PolicyResult(Decision.ALLOW, ReasonCode.EMERGENCY_ALLOWLIST)
        }

        // 3. Jadwal aktif.
        val activeSchedule = rules.schedules.firstOrNull { it.isActiveAt(input.now, input.zone) }
        if (activeSchedule != null) {
            val allowedInSchedule = activeSchedule.mode == ScheduleMode.ALLOW_ONLY &&
                input.targetType == TargetType.APP &&
                input.target in activeSchedule.allowedPackages
            return if (allowedInSchedule) {
                PolicyResult(Decision.ALLOW, ReasonCode.SCHEDULE_ALLOW_ONLY, activeSchedule.id)
            } else {
                PolicyResult(Decision.BLOCK, ReasonCode.SCHEDULE_BLOCK, activeSchedule.id)
            }
        }

        // 4. Web rules (hanya untuk DOMAIN).
        if (input.targetType == TargetType.DOMAIN) {
            if (input.target in rules.webAllow) {
                return PolicyResult(Decision.ALLOW, ReasonCode.WEB_ALLOWLIST)
            }
            if (input.target in rules.webBlock) {
                return PolicyResult(Decision.BLOCK, ReasonCode.WEB_BLOCKLIST)
            }
        }

        // 5. Time grant aktif.
        val grant = input.grants.firstOrNull {
            it.target == input.target && it.expiresAt.isAfter(input.now)
        }
        if (grant != null) {
            return PolicyResult(Decision.ALLOW, ReasonCode.TIME_GRANT)
        }

        // 6. Aturan per-aplikasi.
        rules.appRules[input.target]?.let { status ->
            when (status) {
                RuleStatus.BLOCKED -> return PolicyResult(Decision.BLOCK, ReasonCode.APP_RULE_BLOCK)
                RuleStatus.ALLOWED -> return PolicyResult(Decision.ALLOW, ReasonCode.APP_RULE_ALLOW)
                RuleStatus.LIMITED -> {
                    // LIMITED: boleh sampai batas harian.
                    val limit = input.dailyLimitMs ?: rules.appLimitsMs[input.target]
                    if (limit != null && input.usageTodayMs >= limit) {
                        return PolicyResult(Decision.BLOCK, ReasonCode.DAILY_LIMIT_REACHED)
                    }
                    return PolicyResult(Decision.LIMITED, ReasonCode.APP_RULE_LIMITED)
                }
            }
        }

        // 7. Aturan per-kategori.
        val category = input.category
        if (category != null) {
            rules.categoryRules[category]?.let { status ->
                when (status) {
                    RuleStatus.BLOCKED -> return PolicyResult(Decision.BLOCK, ReasonCode.CATEGORY_BLOCK)
                    RuleStatus.ALLOWED -> return PolicyResult(Decision.ALLOW, ReasonCode.CATEGORY_ALLOW)
                    RuleStatus.LIMITED -> {
                        val limit = input.dailyLimitMs ?: rules.categoryLimitsMs[category]
                        if (limit != null && input.usageTodayMs >= limit) {
                            return PolicyResult(Decision.BLOCK, ReasonCode.DAILY_LIMIT_REACHED)
                        }
                        return PolicyResult(Decision.LIMITED, ReasonCode.CATEGORY_LIMITED)
                    }
                }
            }
        }

        // 8. Batas harian umum bila target tidak punya aturan eksplisit.
        val limit = input.dailyLimitMs
        if (limit != null && input.usageTodayMs >= limit) {
            return PolicyResult(Decision.BLOCK, ReasonCode.DAILY_LIMIT_REACHED)
        }

        // 9. Default profil usia.
        //
        // **Selalu BLOCK**, untuk kedua profil. ADR-002 menetapkan "default
        // allowlist: semua terblokir; orang tua membuka yang diizinkan" — dan
        // membuka aplikasi hanya karena profil usianya lebih besar akan
        // membatalkan seluruh tujuan itu. Sebelumnya `SD_AKHIR` mengembalikan
        // ALLOW, sehingga HP anak menampilkan SEMUA aplikasi (Chrome, Play Store,
        // Settings) meski orang tua hanya mengizinkan dua.
        //
        // Perbedaan profil usia tetap ada, tetapi lewat aturan yang lebih longgar
        // (mis. kategori), bukan lewat pintu terbuka untuk aplikasi tak dikenal.
        return PolicyResult(Decision.BLOCK, ReasonCode.AGE_PROFILE_DEFAULT_BLOCK)
    }
}
