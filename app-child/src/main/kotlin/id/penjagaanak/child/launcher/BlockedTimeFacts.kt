package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode

/**
 * Angka waktu yang **benar-benar membuat** satu aplikasi terkunci.
 *
 * **Mengapa tidak dibaca dari state launcher:** state memuat batas harian
 * **total** dan total pemakaian **semua** aplikasi. Aplikasi dengan batas 1 menit
 * lalu tampil "1 jam 10 menit / 1 jam" — angka yang tidak ada hubungannya dengan
 * sebab blokir dan membuat anak (juga orang tua) salah paham (Larangan L8).
 *
 * Sebabnya menentukan angka mana yang dipakai:
 * - [ReasonCode.DAILY_LIMIT_REACHED] → batas **aplikasi ini** dan pemakaiannya;
 * - [ReasonCode.TOTAL_DAILY_LIMIT_REACHED] → batas **total** dan total pemakaian.
 *
 * Sebab lain (diblokir orang tua, jadwal, tamper) tidak punya angka waktu: `null`.
 */
data class BlockedTimeFacts(
    val limitMs: Long? = null,
    val usageMs: Long = 0L,
    val limitIsTotal: Boolean = false,
)

internal fun blockedTimeFacts(
    reason: ReasonCode,
    packageName: String,
    rules: PolicyRules,
    usageByPackage: Map<String, Long>,
    totalUsageTodayMs: Long,
): BlockedTimeFacts = when (reason) {
    ReasonCode.DAILY_LIMIT_REACHED -> BlockedTimeFacts(
        limitMs = rules.appLimitsMs[packageName],
        usageMs = usageByPackage[packageName] ?: 0L,
    )

    ReasonCode.TOTAL_DAILY_LIMIT_REACHED -> BlockedTimeFacts(
        limitMs = rules.dailyLimitMs,
        usageMs = totalUsageTodayMs,
        limitIsTotal = true,
    )

    else -> BlockedTimeFacts()
}
