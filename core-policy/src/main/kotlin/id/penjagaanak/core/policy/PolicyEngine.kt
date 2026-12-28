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
 *  6. Diblokir orang tua?      -> BLOCK (alasan yang lebih khusus disebut lebih dulu)
 *  7. Batas harian total       -> BLOCK (kecuali ada tambahan waktu dari orang tua)
 *  8. Aturan per-aplikasi      -> ALLOW / LIMITED (BLOCK sudah ditangani di 6)
 *  9. Aturan per-kategori      -> ALLOW / LIMITED (BLOCK sudah ditangani di 6)
 * 10. Default profil usia      -> BLOCK
 *
 * **Mengapa diblokir orang tua diperiksa sebelum batas total:** anak yang membuka
 * aplikasi yang memang diblokir harus membaca "dikunci orang tua", bukan "waktu
 * bermain habis" — sebab yang salah membuatnya menunggu sampai besok untuk hal
 * yang tidak akan berubah (Larangan L8).
 *
 * **Mengapa batas total diperiksa sebelum aturan per-aplikasi:** batas total
 * ("Total semua aplikasi 2 jam") berlaku untuk **semua** aplikasi. Bila
 * diperiksa setelah aturan per-aplikasi, aplikasi berstatus `ALLOWED` langsung
 * mengembalikan ALLOW dan batas total tidak pernah berlaku — persis bug yang
 * membuat angka "1 jam" di launcher dulu tidak pernah ditegakkan.
 *
 * Jadwal dan tambahan waktu tetap menang atas batas total: jam belajar tidak
 * boleh terpotong karena anak sudah memakai waktunya bermain, dan orang tua yang
 * menyetujui tambahan waktu jelas menghendaki anaknya bisa bermain lagi.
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

        // 5. Time grant aktif untuk target ini.
        val grant = input.grants.firstOrNull {
            it.target == input.target && it.expiresAt.isAfter(input.now)
        }
        if (grant != null) {
            return PolicyResult(Decision.ALLOW, ReasonCode.TIME_GRANT)
        }

        // Tambahan waktu umum (`target = waktu-bermain`) berlaku untuk aplikasi
        // yang dibatasi waktu — bukan aplikasi yang diblokir orang tua. Tanpa
        // pemeriksaan ini, izin "tambahan waktu" yang disetujui orang tua tidak
        // pernah mengubah apa pun: targetnya tidak cocok dengan nama paket mana pun.
        val extraTimeActive = input.grants.any {
            it.target == EXTRA_TIME_TARGET && it.expiresAt.isAfter(input.now)
        }

        // 6. Diblokir orang tua — disebut apa adanya sebelum batas waktu.
        val appStatus = rules.appRules[input.target]
        val categoryStatus = if (appStatus == null) {
            input.category?.let { rules.categoryRules[it] }
        } else {
            null
        }
        if (appStatus == RuleStatus.BLOCKED) {
            return PolicyResult(Decision.BLOCK, ReasonCode.APP_RULE_BLOCK)
        }
        if (categoryStatus == RuleStatus.BLOCKED) {
            return PolicyResult(Decision.BLOCK, ReasonCode.CATEGORY_BLOCK)
        }

        // 7. Batas harian total semua aplikasi.
        val totalLimit = rules.dailyLimitMs
        if (!extraTimeActive && totalLimit != null && input.totalUsageTodayMs >= totalLimit) {
            return PolicyResult(Decision.BLOCK, ReasonCode.TOTAL_DAILY_LIMIT_REACHED)
        }

        // 8. Aturan per-aplikasi.
        when (appStatus) {
            RuleStatus.ALLOWED -> return PolicyResult(Decision.ALLOW, ReasonCode.APP_RULE_ALLOW)
            RuleStatus.LIMITED -> {
                // LIMITED: boleh sampai batas aplikasi ini sendiri.
                val limit = rules.appLimitsMs[input.target]
                if (limit != null && input.usageTodayMs >= limit) {
                    return if (extraTimeActive) {
                        PolicyResult(Decision.ALLOW, ReasonCode.TIME_GRANT)
                    } else {
                        PolicyResult(Decision.BLOCK, ReasonCode.DAILY_LIMIT_REACHED)
                    }
                }
                return PolicyResult(Decision.LIMITED, ReasonCode.APP_RULE_LIMITED)
            }
            RuleStatus.BLOCKED, null -> Unit
        }

        // 9. Aturan per-kategori.
        when (categoryStatus) {
            RuleStatus.ALLOWED -> return PolicyResult(Decision.ALLOW, ReasonCode.CATEGORY_ALLOW)
            RuleStatus.LIMITED -> {
                val category = input.category!!
                val limit = rules.categoryLimitsMs[category]
                if (limit != null && input.usageTodayMs >= limit) {
                    return if (extraTimeActive) {
                        PolicyResult(Decision.ALLOW, ReasonCode.TIME_GRANT)
                    } else {
                        PolicyResult(Decision.BLOCK, ReasonCode.DAILY_LIMIT_REACHED)
                    }
                }
                return PolicyResult(Decision.LIMITED, ReasonCode.CATEGORY_LIMITED)
            }
            RuleStatus.BLOCKED, null -> Unit
        }

        // 10. Default profil usia.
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
