package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Angka waktu di layar blokir harus berasal dari sebab blokirnya.
 *
 * **Risiko bila salah:** anak yang aplikasinya diblokir karena batas **total**
 * membaca "Batas YouTube 1 menit" (batas yang tidak pernah membuatnya terkunci),
 * atau sebaliknya aplikasi berbatas 1 menit menampilkan batas total perangkat.
 * Dua-duanya angka yang tidak ada hubungannya dengan blokirnya (Larangan L8).
 */
class BlockedTimeFactsTest {

    private val youtube = "com.google.android.youtube"
    private val rules = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appLimitsMs = mapOf(youtube to 60_000L),
        dailyLimitMs = 60 * 60_000L,
    )

    @Test
    fun `batas aplikasi memakai batas dan pemakaian aplikasi itu`() {
        val fakta = blockedTimeFacts(
            reason = ReasonCode.DAILY_LIMIT_REACHED,
            packageName = youtube,
            rules = rules,
            usageByPackage = mapOf(youtube to 75_000L),
            totalUsageTodayMs = 70 * 60_000L,
        )

        assertEquals(60_000L, fakta.limitMs)
        assertEquals(75_000L, fakta.usageMs)
        assertFalse("batas ini milik aplikasi, bukan total", fakta.limitIsTotal)
    }

    @Test
    fun `batas total memakai batas harian dan total semua aplikasi`() {
        val fakta = blockedTimeFacts(
            reason = ReasonCode.TOTAL_DAILY_LIMIT_REACHED,
            packageName = youtube,
            rules = rules,
            usageByPackage = mapOf(youtube to 5 * 60_000L),
            totalUsageTodayMs = 65 * 60_000L,
        )

        assertEquals(60 * 60_000L, fakta.limitMs)
        assertEquals(65 * 60_000L, fakta.usageMs)
        assertTrue("layar blokir harus menyebut 'Batas semua aplikasi'", fakta.limitIsTotal)
    }

    @Test
    fun `sebab bukan waktu tidak menampilkan angka apa pun`() {
        // Diblokir orang tua atau jadwal: tidak ada batas waktu yang berlaku.
        // Menampilkan "0 menit / 1 jam" akan mengarang sebab yang tidak ada.
        listOf(
            ReasonCode.APP_RULE_BLOCK,
            ReasonCode.CATEGORY_BLOCK,
            ReasonCode.SCHEDULE_BLOCK,
            ReasonCode.TAMPER_LOCKED,
            ReasonCode.AGE_PROFILE_DEFAULT_BLOCK,
        ).forEach { sebab ->
            val fakta = blockedTimeFacts(
                reason = sebab,
                packageName = youtube,
                rules = rules,
                usageByPackage = mapOf(youtube to 10 * 60_000L),
                totalUsageTodayMs = 20 * 60_000L,
            )
            assertNull("sebab $sebab tidak punya batas waktu", fakta.limitMs)
            assertFalse(fakta.limitIsTotal)
        }
    }

    @Test
    fun `batas total tanpa angka dari orang tua tidak mengarang batas`() {
        // Orang tua belum menetapkan batas total: `limitMs` harus null, bukan 0.
        val tanpaBatas = rules.copy(dailyLimitMs = null)

        val fakta = blockedTimeFacts(
            reason = ReasonCode.TOTAL_DAILY_LIMIT_REACHED,
            packageName = youtube,
            rules = tanpaBatas,
            usageByPackage = emptyMap(),
            totalUsageTodayMs = 0L,
        )

        assertNull(fakta.limitMs)
    }
}
