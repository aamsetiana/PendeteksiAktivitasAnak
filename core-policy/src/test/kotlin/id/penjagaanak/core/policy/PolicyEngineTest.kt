package id.penjagaanak.core.policy

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Uji PolicyEngine. Setiap [ReasonCode] punya minimal satu kasus (lihat TESTING.md).
 * Waktu di-inject agar deterministik.
 */
class PolicyEngineTest {

    private val engine = PolicyEngine()
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")
    // Selasa, 2026-12-01 10:00 waktu Jakarta (UTC+7) = 03:00 UTC.
    private val now: Instant = Instant.parse("2026-12-01T03:00:00Z")

    private fun input(
        target: String = "com.game.x",
        targetType: TargetType = TargetType.APP,
        category: String? = null,
        rules: PolicyRules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR),
        grants: List<TimeGrant> = emptyList(),
        tamperLocked: Boolean = false,
        isEmergencyTarget: Boolean = false,
        usageTodayMs: Long = 0,
        totalUsageTodayMs: Long = 0,
        at: Instant = now,
    ) = PolicyInput(
        now = at,
        zone = zone,
        targetType = targetType,
        target = target,
        category = category,
        tamperLocked = tamperLocked,
        grants = grants,
        rules = rules,
        usageTodayMs = usageTodayMs,
        totalUsageTodayMs = totalUsageTodayMs,
        isEmergencyTarget = isEmergencyTarget,
    )

    // ---- 1. Tamper ----
    @Test fun `tamper lock memblokir aplikasi biasa`() {
        val r = engine.evaluate(input(tamperLocked = true))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.TAMPER_LOCKED, r.reason)
    }

    @Test fun `tamper lock tetap mengizinkan target darurat`() {
        val r = engine.evaluate(input(tamperLocked = true, isEmergencyTarget = true))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.EMERGENCY_ALLOWLIST, r.reason)
    }

    // ---- 2. Allowlist darurat ----
    @Test fun `allowlist darurat menang atas aturan blokir`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.android.dialer" to RuleStatus.BLOCKED),
            emergencyAllowlist = setOf("com.android.dialer"),
        )
        val r = engine.evaluate(input(target = "com.android.dialer", rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.EMERGENCY_ALLOWLIST, r.reason)
    }

    // ---- 3. Jadwal ----
    private fun activeSchedule() = Schedule(
        id = "s1",
        name = "Jam Belajar",
        days = setOf(DayOfWeek.TUESDAY),
        startTime = LocalTime.of(9, 0),
        endTime = LocalTime.of(11, 0),
        mode = ScheduleMode.ALLOW_ONLY,
        allowedPackages = setOf("com.duolingo"),
    )

    @Test fun `jadwal aktif allow_only mengizinkan paket di allowlist`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            schedules = listOf(activeSchedule()),
        )
        val r = engine.evaluate(input(target = "com.duolingo", rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.SCHEDULE_ALLOW_ONLY, r.reason)
    }

    @Test fun `jadwal aktif memblokir paket di luar allowlist`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            schedules = listOf(activeSchedule()),
        )
        val r = engine.evaluate(input(target = "com.game.x", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.SCHEDULE_BLOCK, r.reason)
    }

    @Test fun `jadwal yang dimatikan orang tua tidak ditegakkan`() {
        // Sakelar di tab Jadwal menyimpan jadwal tetapi tidak menegakkannya.
        // Bila engine tetap memakainya, mematikan jadwal tidak berpengaruh apa
        // pun — orang tua mengira anak bebas memakai HP padahal masih terkunci.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.duolingo" to RuleStatus.ALLOWED),
            schedules = listOf(activeSchedule().copy(enabled = false)),
        )
        val r = engine.evaluate(input(target = "com.duolingo", rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.APP_RULE_ALLOW, r.reason)
    }

    @Test fun `jadwal nonaktif tidak menutup aplikasi yang diblokir`() {
        // Jalur sebaliknya: mematikan jadwal tidak boleh membuka aplikasi yang
        // diblokir orang tua — itu akan menjadikan sakelar sebagai celah.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.BLOCKED),
            schedules = listOf(activeSchedule().copy(enabled = false)),
        )
        val r = engine.evaluate(input(target = "com.game.x", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.APP_RULE_BLOCK, r.reason)
    }

    @Test fun `jadwal lintas tengah malam aktif pada pagi dini hari`() {
        val sleep = Schedule(
            id = "s2",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        // 2026-12-02 02:00 Jakarta = 2026-12-01T19:00Z
        val earlyMorning = Instant.parse("2026-12-01T19:00:00Z")
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(sleep))
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = earlyMorning))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.SCHEDULE_BLOCK, r.reason)
    }

    @Test fun `jadwal lintas tengah malam tidak bocor ke malam berikutnya`() {
        // Jadwal "Tidur" hanya untuk Selasa (21:00–06:00). Malam **Rabu**
        // 22:00 bukan bagian jadwal itu: jendelanya berakhir Rabu 06:00.
        val sleep = Schedule(
            id = "s2",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        val rabuMalam = Instant.parse("2026-12-02T15:00:00Z") // 2026-12-02 22:00 WIB

        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(sleep))
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = rabuMalam))

        // **Bug yang dijaga:** `isActiveAt` menerima Rabu karena `dayOfWeek in
        // days` hanya diperiksa saat hari ini BUKAN hari jadwal, lalu bagian
        // `t >= startTime` dianggap aktif tanpa melihat apakah hari ini memang
        // hari mulainya. Akibatnya jadwal Selasa malam mengunci HP anak sepanjang
        // malam Rabu, Kamis, dan seterusnya — setiap malam.
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    @Test fun `jadwal lintas tengah malam aktif pada malam hari mulainya`() {
        val sleep = Schedule(
            id = "s2",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        val selasaMalam = Instant.parse("2026-12-01T15:00:00Z") // 2026-12-01 22:00 WIB
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(sleep))

        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = selasaMalam))

        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.SCHEDULE_BLOCK, r.reason)
    }

    @Test fun `jadwal lintas tengah malam berakhir di pagi hari mulainya`() {
        val sleep = Schedule(
            id = "s2",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        // Rabu 05:59 WIB — masih dalam jendela Selasa 21:00 → Rabu 06:00.
        val rabuSubuh = Instant.parse("2026-12-01T22:59:00Z")
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(sleep))

        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = rabuSubuh))

        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.SCHEDULE_BLOCK, r.reason)
    }

    @Test fun `jadwal lintas tengah malam tidak aktif tepat saat berakhir`() {
        val sleep = Schedule(
            id = "s2",
            name = "Tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        // Rabu 06:00 WIB — batas akhir, jendela sudah tertutup.
        val rabuPagi = Instant.parse("2026-12-01T23:00:00Z")
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(sleep))

        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = rabuPagi))

        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    @Test fun `jadwal biasa tidak aktif di luar jamnya pada hari yang sama`() {
        val belajar = Schedule(
            id = "s1",
            name = "Jam Belajar",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(11, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        // Selasa 14:00 WIB — hari cocok, jam tidak.
        val selasaSiang = Instant.parse("2026-12-01T07:00:00Z")
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, schedules = listOf(belajar))

        val r = engine.evaluate(input(target = "com.game.x", rules = rules, at = selasaSiang))

        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    // ---- 4. Web ----
    @Test fun `web allowlist mengizinkan domain`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, webAllow = setOf("sekolah.go.id"))
        val r = engine.evaluate(input(target = "sekolah.go.id", targetType = TargetType.DOMAIN, rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.WEB_ALLOWLIST, r.reason)
    }

    @Test fun `web blocklist memblokir domain`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, webBlock = setOf("contoh-terlarang.com"))
        val r = engine.evaluate(input(target = "contoh-terlarang.com", targetType = TargetType.DOMAIN, rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.WEB_BLOCKLIST, r.reason)
    }

    // ---- 5. Time grant ----
    @Test fun `time grant aktif menang atas kategori terblokir`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            categoryRules = mapOf("games" to RuleStatus.BLOCKED),
        )
        val grant = TimeGrant(target = "com.game.x", expiresAt = now.plusSeconds(600))
        val r = engine.evaluate(input(target = "com.game.x", category = "games", rules = rules, grants = listOf(grant)))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.TIME_GRANT, r.reason)
    }

    @Test fun `time grant kedaluwarsa diabaikan`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR)
        val expired = TimeGrant(target = "com.game.x", expiresAt = now.minusSeconds(1))
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, grants = listOf(expired)))
        // Tidak ada aturan -> default tetap BLOCK; grant kedaluwarsa tidak membuka.
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    // ---- 6. Aturan aplikasi ----
    @Test fun `aturan aplikasi blokir`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, appRules = mapOf("com.game.x" to RuleStatus.BLOCKED))
        val r = engine.evaluate(input(target = "com.game.x", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.APP_RULE_BLOCK, r.reason)
    }

    @Test fun `aturan aplikasi izinkan menang atas default SD_AWAL`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AWAL, appRules = mapOf("com.belajar.y" to RuleStatus.ALLOWED))
        val r = engine.evaluate(input(target = "com.belajar.y", rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.APP_RULE_ALLOW, r.reason)
    }

    @Test fun `aturan aplikasi limited sebelum batas`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.LIMITED),
            appLimitsMs = mapOf("com.game.x" to 60_000),
        )
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, usageTodayMs = 1000))
        assertEquals(Decision.LIMITED, r.decision)
        assertEquals(ReasonCode.APP_RULE_LIMITED, r.reason)
    }

    @Test fun `aturan aplikasi limited tepat di batas menjadi blokir`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.LIMITED),
            appLimitsMs = mapOf("com.game.x" to 60_000),
        )
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, usageTodayMs = 60_000))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.DAILY_LIMIT_REACHED, r.reason)
    }

    @Test fun `aturan aplikasi limited tanpa angka batas tidak memblokir`() {
        // `LIMITED` tanpa batas berarti orang tua memilih "dibatasi" tetapi belum
        // mengisi menitnya. Engine tidak boleh mengarang angka — ia hanya
        // mengembalikan LIMITED, dan penjagaan sebenarnya ada di sisi server
        // (menolak `limited` tanpa `daily_limit_min`).
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.LIMITED),
        )
        val r = engine.evaluate(input(target = "com.game.x", rules = rules, usageTodayMs = 999_999))
        assertEquals(Decision.LIMITED, r.decision)
        assertEquals(ReasonCode.APP_RULE_LIMITED, r.reason)
    }

    // ---- 7. Kategori ----
    @Test fun `kategori terblokir`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, categoryRules = mapOf("social" to RuleStatus.BLOCKED))
        val r = engine.evaluate(input(category = "social", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.CATEGORY_BLOCK, r.reason)
    }

    @Test fun `kategori diizinkan`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR, categoryRules = mapOf("education" to RuleStatus.ALLOWED))
        val r = engine.evaluate(input(category = "education", rules = rules))
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.CATEGORY_ALLOW, r.reason)
    }

    @Test fun `kategori limited melewati batas menjadi blokir`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            categoryRules = mapOf("video" to RuleStatus.LIMITED),
            categoryLimitsMs = mapOf("video" to 60_000),
        )
        val r = engine.evaluate(input(category = "video", rules = rules, usageTodayMs = 120_000))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.DAILY_LIMIT_REACHED, r.reason)
    }

    // ---- 8. Batas harian total semua aplikasi ----
    @Test fun `batas total tercapai memblokir aplikasi yang diizinkan`() {
        // **Bug yang dijaga:** sebelumnya batas total hanya angka hiasan di
        // launcher — aplikasi berstatus ALLOWED langsung lolos sehingga batas
        // "Total semua aplikasi 2 jam" tidak pernah ditegakkan.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
            dailyLimitMs = 2 * 60 * 60_000L,
        )
        val r = engine.evaluate(
            input(target = "com.game.x", rules = rules, totalUsageTodayMs = 2 * 60 * 60_000L),
        )
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.TOTAL_DAILY_LIMIT_REACHED, r.reason)
    }

    @Test fun `batas total belum tercapai tidak menghalangi aplikasi diizinkan`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
            dailyLimitMs = 2 * 60 * 60_000L,
        )
        val r = engine.evaluate(
            input(target = "com.game.x", rules = rules, totalUsageTodayMs = 2 * 60 * 60_000L - 1),
        )
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.APP_RULE_ALLOW, r.reason)
    }

    @Test fun `batas total tidak berlaku bila orang tua belum menetapkannya`() {
        // `null` = belum ada batas total. Jangan mengarang angka bawaan (L8).
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
        )
        val r = engine.evaluate(
            input(target = "com.game.x", rules = rules, totalUsageTodayMs = 10 * 60 * 60_000L),
        )
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.APP_RULE_ALLOW, r.reason)
    }

    @Test fun `aplikasi diblokir orang tua disebut apa adanya meski batas total tercapai`() {
        // Alasan yang salah membuat anak menunggu sampai besok untuk hal yang
        // tidak akan berubah.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.BLOCKED),
            dailyLimitMs = 60_000,
        )
        val r = engine.evaluate(
            input(target = "com.game.x", rules = rules, totalUsageTodayMs = 999_999),
        )
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.APP_RULE_BLOCK, r.reason)
    }

    @Test fun `kategori diblokir orang tua disebut apa adanya meski batas total tercapai`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            categoryRules = mapOf("social" to RuleStatus.BLOCKED),
            dailyLimitMs = 60_000,
        )
        val r = engine.evaluate(
            input(category = "social", rules = rules, totalUsageTodayMs = 999_999),
        )
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.CATEGORY_BLOCK, r.reason)
    }

    @Test fun `tambahan waktu melonggarkan batas total`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
            dailyLimitMs = 60_000,
        )
        val grant = TimeGrant(target = EXTRA_TIME_TARGET, expiresAt = now.plusSeconds(600))
        val r = engine.evaluate(
            input(
                target = "com.game.x",
                rules = rules,
                grants = listOf(grant),
                totalUsageTodayMs = 999_999,
            ),
        )
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.APP_RULE_ALLOW, r.reason)
    }

    @Test fun `tambahan waktu melonggarkan batas aplikasi limited`() {
        // **Bug yang dijaga:** izin "tambahan waktu" dikirim dengan
        // `target = waktu-bermain`, sedangkan engine hanya mencocokkan nama paket
        // — sehingga izin yang disetujui orang tua tidak pernah membuka apa pun.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.LIMITED),
            appLimitsMs = mapOf("com.game.x" to 60_000),
        )
        val grant = TimeGrant(target = EXTRA_TIME_TARGET, expiresAt = now.plusSeconds(600))
        val r = engine.evaluate(
            input(
                target = "com.game.x",
                rules = rules,
                grants = listOf(grant),
                usageTodayMs = 999_999,
            ),
        )
        assertEquals(Decision.ALLOW, r.decision)
        assertEquals(ReasonCode.TIME_GRANT, r.reason)
    }

    @Test fun `tambahan waktu tidak membuka aplikasi yang diblokir orang tua`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.BLOCKED),
            dailyLimitMs = 60_000,
        )
        val grant = TimeGrant(target = EXTRA_TIME_TARGET, expiresAt = now.plusSeconds(600))
        val r = engine.evaluate(
            input(
                target = "com.game.x",
                rules = rules,
                grants = listOf(grant),
                totalUsageTodayMs = 999_999,
            ),
        )
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.APP_RULE_BLOCK, r.reason)
    }

    @Test fun `tambahan waktu kedaluwarsa tidak melonggarkan batas total`() {
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AKHIR,
            appRules = mapOf("com.game.x" to RuleStatus.ALLOWED),
            dailyLimitMs = 60_000,
        )
        val expired = TimeGrant(target = EXTRA_TIME_TARGET, expiresAt = now.minusSeconds(1))
        val r = engine.evaluate(
            input(
                target = "com.game.x",
                rules = rules,
                grants = listOf(expired),
                totalUsageTodayMs = 60_000,
            ),
        )
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.TOTAL_DAILY_LIMIT_REACHED, r.reason)
    }

    // ---- 9. Default profil usia ----
    @Test fun `default SD_AWAL memblokir aplikasi tak dikenal`() {
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AWAL)
        val r = engine.evaluate(input(target = "com.tak.dikenal", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    @Test fun `default SD_AKHIR tetap memblokir aplikasi tak dikenal`() {
        // ADR-002: default allowlist. Profil usia yang lebih besar TIDAK boleh
        // membuka aplikasi yang belum diizinkan orang tua — pernah menyebabkan
        // Chrome/Play Store/Settings tampil di HP anak.
        val rules = PolicyRules(ageProfile = AgeProfile.SD_AKHIR)
        val r = engine.evaluate(input(target = "com.tak.dikenal", rules = rules))
        assertEquals(Decision.BLOCK, r.decision)
        assertEquals(ReasonCode.AGE_PROFILE_DEFAULT_BLOCK, r.reason)
    }

    @Test fun `profil usia tidak membuka aplikasi yang tidak diatur`() {
        // Kedua profil harus sama-sama menutup; perbedaannya bukan di sini.
        listOf(AgeProfile.SD_AWAL, AgeProfile.SD_AKHIR).forEach { profil ->
            val r = engine.evaluate(
                input(target = "com.contoh.baru", rules = PolicyRules(ageProfile = profil)),
            )
            assertEquals("profil $profil seharusnya memblokir", Decision.BLOCK, r.decision)
        }
    }

    // ---- Edge case: prioritas tamper vs darurat ----
    @Test fun `tamper lock menang atas time grant untuk target non-darurat`() {
        val grant = TimeGrant(target = "com.game.x", expiresAt = now.plusSeconds(600))
        val r = engine.evaluate(input(tamperLocked = true, grants = listOf(grant)))
        assertEquals(ReasonCode.TAMPER_LOCKED, r.reason)
    }
}
