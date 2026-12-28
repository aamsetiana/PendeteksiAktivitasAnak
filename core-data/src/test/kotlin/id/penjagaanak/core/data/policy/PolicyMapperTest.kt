package id.penjagaanak.core.data.policy

import id.penjagaanak.core.data.remote.AppRuleDto
import id.penjagaanak.core.data.remote.CategoryRuleDto
import id.penjagaanak.core.data.remote.PolicyResponse
import id.penjagaanak.core.data.remote.ScheduleDto
import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.ScheduleMode
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pemetaan snapshot `/policy` → [id.penjagaanak.core.policy.PolicyRules].
 *
 * **Mengapa diuji ketat:** kesalahan di sini tidak terlihat sebagai galat. Anak
 * hanya tiba-tiba tidak bisa membuka apa pun, atau bisa membuka semuanya. Karena
 * itu aturannya: data yang tidak jelas → **tutup**, bukan buka.
 */
class PolicyMapperTest {

    private fun response(
        ageProfile: String? = "sd_awal",
        appRules: List<AppRuleDto> = emptyList(),
        categoryRules: List<CategoryRuleDto> = emptyList(),
        schedules: List<ScheduleDto> = emptyList(),
        dailyLimitMin: Int? = null,
    ) = PolicyResponse(
        policyVersion = 1,
        ageProfile = ageProfile,
        appRules = appRules,
        categoryRules = categoryRules,
        schedules = schedules,
        dailyLimitMin = dailyLimitMin,
    )

    private fun rule(pkg: String, status: String, limit: Int? = null) =
        AppRuleDto(packageName = pkg, status = status, dailyLimitMin = limit)

    @Test
    fun `aturan aplikasi dipetakan apa adanya`() {
        val rules = PolicyMapper.toRules(
            response(
                appRules = listOf(
                    rule("com.whatsapp", "allowed"),
                    rule("com.instagram.android", "blocked"),
                    rule("com.mojang.minecraftpe", "limited", limit = 30),
                ),
            ),
        )

        assertEquals(RuleStatus.ALLOWED, rules.appRules["com.whatsapp"])
        assertEquals(RuleStatus.BLOCKED, rules.appRules["com.instagram.android"])
        assertEquals(RuleStatus.LIMITED, rules.appRules["com.mojang.minecraftpe"])
    }

    @Test
    fun `status pending tidak masuk peta aturan`() {
        // "Belum diatur" bukan "boleh". Memasukkannya sebagai ALLOWED akan membuka
        // aplikasi yang belum pernah disetujui orang tua.
        val rules = PolicyMapper.toRules(
            response(appRules = listOf(rule("com.spotify.music", "pending"))),
        )

        assertNull(rules.appRules["com.spotify.music"])
        assertTrue(rules.appRules.isEmpty())
    }

    @Test
    fun `status tak dikenal ditutup, bukan dibuka`() {
        val rules = PolicyMapper.toRules(
            response(appRules = listOf(rule("com.aneh.app", "sesuatu_baru"))),
        )

        assertEquals(RuleStatus.BLOCKED, rules.appRules["com.aneh.app"])
    }

    @Test
    fun `status tidak peka huruf besar kecil`() {
        val rules = PolicyMapper.toRules(
            response(
                appRules = listOf(
                    rule("com.a", "ALLOWED"),
                    rule("com.b", " Blocked "),
                    rule("com.c", "LIMITED"),
                ),
            ),
        )

        assertEquals(RuleStatus.ALLOWED, rules.appRules["com.a"])
        assertEquals(RuleStatus.BLOCKED, rules.appRules["com.b"])
        assertEquals(RuleStatus.LIMITED, rules.appRules["com.c"])
    }

    @Test
    fun `batas menit diubah ke milidetik`() {
        val rules = PolicyMapper.toRules(
            response(appRules = listOf(rule("com.mojang.minecraftpe", "limited", limit = 30))),
        )

        assertEquals(30 * 60_000L, rules.appLimitsMs["com.mojang.minecraftpe"])
    }

    @Test
    fun `batas menit nol atau negatif diabaikan`() {
        // Batas 0 menit akan mengunci aplikasi seolah diblokir; lebih jujur
        // mengabaikannya daripada menebak maksud server.
        val rules = PolicyMapper.toRules(
            response(
                appRules = listOf(
                    rule("com.a", "limited", limit = 0),
                    rule("com.b", "limited", limit = -5),
                ),
            ),
        )

        assertTrue(rules.appLimitsMs.isEmpty())
        // Statusnya tetap tercatat sebagai limited.
        assertEquals(RuleStatus.LIMITED, rules.appRules["com.a"])
    }

    @Test
    fun `paket kosong dibuang`() {
        val rules = PolicyMapper.toRules(
            response(appRules = listOf(rule("   ", "allowed"), rule("", "blocked"))),
        )

        assertTrue(rules.appRules.isEmpty())
    }

    @Test
    fun `profil usia dipetakan, tidak dikenal menjadi paling ketat`() {
        assertEquals(AgeProfile.SD_AKHIR, PolicyMapper.toRules(response("sd_akhir")).ageProfile)
        assertEquals(AgeProfile.SD_AWAL, PolicyMapper.toRules(response("sd_awal")).ageProfile)
        assertEquals(AgeProfile.SD_AWAL, PolicyMapper.toRules(response("remaja")).ageProfile)
        assertEquals(AgeProfile.SD_AWAL, PolicyMapper.toRules(response(null)).ageProfile)
    }

    @Test
    fun `aturan kategori ikut dipetakan`() {
        val rules = PolicyMapper.toRules(
            response(
                categoryRules = listOf(
                    CategoryRuleDto(category = "social", status = "blocked"),
                    CategoryRuleDto(category = "media", status = "limited", dailyLimitMin = 45),
                ),
            ),
        )

        assertEquals(RuleStatus.BLOCKED, rules.categoryRules["social"])
        assertEquals(RuleStatus.LIMITED, rules.categoryRules["media"])
        assertEquals(45 * 60_000L, rules.categoryLimitsMs["media"])
    }

    @Test
    fun `jadwal lengkap dipetakan`() {
        val rules = PolicyMapper.toRules(
            response(
                schedules = listOf(
                    ScheduleDto(
                        id = "s1",
                        name = "Jam Belajar",
                        days = listOf(1, 2, 3, 4, 5),
                        startTime = "18:00:00",
                        endTime = "20:00",
                        mode = "allow_only",
                        allowedPackages = listOf("com.duolingo"),
                    ),
                ),
            ),
        )

        val s = rules.schedules.single()
        assertEquals("s1", s.id)
        assertEquals("Jam Belajar", s.name)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY) intersect s.days)
        assertEquals(5, s.days.size)
        assertEquals(LocalTime.of(18, 0), s.startTime)
        assertEquals(LocalTime.of(20, 0), s.endTime)
        assertEquals(ScheduleMode.ALLOW_ONLY, s.mode)
        assertEquals(setOf("com.duolingo"), s.allowedPackages)
    }

    @Test
    fun `jadwal rusak dilewati, bukan ditebak`() {
        val rules = PolicyMapper.toRules(
            response(
                schedules = listOf(
                    ScheduleDto(id = "ok", days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                    ScheduleDto(id = null, days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                    ScheduleDto(id = "jam-rusak", days = listOf(1), startTime = "25:99", endTime = "20:00", mode = "lock_all"),
                    ScheduleDto(id = "mode-aneh", days = listOf(1), startTime = "18:00", endTime = "20:00", mode = "bebas"),
                    ScheduleDto(id = "tanpa-hari", days = emptyList(), startTime = "18:00", endTime = "20:00", mode = "lock_all"),
                ),
            ),
        )

        // Hanya yang benar-benar bisa dijalankan yang disimpan.
        assertEquals(listOf("ok"), rules.schedules.map { it.id })
    }

    @Test
    fun `jadwal nonaktif dipetakan dengan enabled false`() {
        val rules = PolicyMapper.toRules(
            response(
                schedules = listOf(
                    ScheduleDto(
                        id = "s1",
                        days = listOf(1),
                        startTime = "18:00",
                        endTime = "20:00",
                        mode = "lock_all",
                        enabled = false,
                    ),
                ),
            ),
        )

        assertEquals(false, rules.schedules.single().enabled)
    }

    @Test
    fun `jadwal dari server lama tanpa enabled dianggap aktif`() {
        // `null` = server belum mengenal field ini; jadwal itu memang berlaku.
        val rules = PolicyMapper.toRules(
            response(
                schedules = listOf(
                    ScheduleDto(
                        id = "s1",
                        days = listOf(1),
                        startTime = "18:00",
                        endTime = "20:00",
                        mode = "lock_all",
                    ),
                ),
            ),
        )

        assertEquals(true, rules.schedules.single().enabled)
    }

    @Test
    fun `hari di luar rentang 1 sampai 7 dibuang`() {
        val rules = PolicyMapper.toRules(
            response(
                schedules = listOf(
                    ScheduleDto(id = "s", days = listOf(0, 1, 8, 7), startTime = "08:00", endTime = "09:00", mode = "lock_all"),
                ),
            ),
        )

        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), rules.schedules.single().days)
    }

    @Test
    fun `respons kosong menghasilkan aturan kosong, bukan galat`() {
        // Aturan kosong + profil SD_AWAL = semua terkunci (ADR-002), bukan semua boleh.
        val rules = PolicyMapper.toRules(response())

        assertTrue(rules.appRules.isEmpty())
        assertTrue(rules.schedules.isEmpty())
        assertEquals(AgeProfile.SD_AWAL, rules.ageProfile)
    }

    @Test
    fun `batas harian total dipetakan ke milidetik`() {
        val rules = PolicyMapper.toRules(response(dailyLimitMin = 120))

        assertEquals(120 * 60_000L, rules.dailyLimitMs)
    }

    @Test
    fun `tanpa batas total berarti null, bukan nol`() {
        // `null` = orang tua belum menetapkan. Menggantinya dengan angka bawaan
        // membuat launcher menampilkan "1 jam tersisa" untuk batas yang tidak
        // pernah dipilih orang tua dan tidak pernah ditegakkan (Larangan L8).
        assertNull(PolicyMapper.toRules(response(dailyLimitMin = null)).dailyLimitMs)
    }

    @Test
    fun `batas total nol atau negatif diabaikan`() {
        // Batas 0 menit akan mengunci semua aplikasi sepanjang hari hanya karena
        // data lama/rusak.
        assertNull(PolicyMapper.toRules(response(dailyLimitMin = 0)).dailyLimitMs)
        assertNull(PolicyMapper.toRules(response(dailyLimitMin = -10)).dailyLimitMs)
    }
}
