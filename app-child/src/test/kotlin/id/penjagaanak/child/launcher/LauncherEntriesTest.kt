package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.Decision
import id.penjagaanak.core.policy.EXTRA_TIME_TARGET
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.ReasonCode
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ikon mana yang tampil di launcher, dan apa yang terjadi saat ditekan.
 *
 * **Risiko bila salah:** aplikasi berstatus "dibatasi waktu" hilang sama sekali
 * (anak tidak bisa minta tambahan waktu), atau aplikasi yang diblokir orang tua
 * tetap terbuka karena daftar yang dipakai sudah basi.
 */
class LauncherEntriesTest {

    private val youtube = LauncherApp("com.google.android.youtube", "YouTube")
    private val whatsapp = LauncherApp("com.whatsapp", "WhatsApp")
    private val game = LauncherApp("com.mojang.minecraftpe", "Minecraft")
    private val semua = listOf(youtube, whatsapp, game)

    private val now: Instant = Instant.parse("2026-12-05T10:00:00Z")
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private fun aturan(vararg pasangan: Pair<String, RuleStatus>) = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appRules = pasangan.toMap(),
    )

    @Test
    fun `aplikasi dibatasi tetap tampil walau waktunya sudah habis`() {
        val rules = aturan(
            "com.google.android.youtube" to RuleStatus.LIMITED,
            "com.whatsapp" to RuleStatus.ALLOWED,
        ).copy(appLimitsMs = mapOf("com.google.android.youtube" to 30 * 60_000L))

        val entries = LauncherFilter.entries(
            installed = semua,
            rules = rules,
            usageByPackage = mapOf("com.google.android.youtube" to 30 * 60_000L),
            now = now,
            zone = zone,
        )

        // Sebelumnya ikonnya HILANG: anak tidak tahu mengapa, dan tidak punya jalan
        // untuk meminta tambahan waktu (FR-06/FR-07).
        // Urutan mengikuti label: "WhatsApp" < "YouTube".
        assertEquals(
            listOf("com.whatsapp", "com.google.android.youtube"),
            entries.map { it.app.packageName },
        )
        val youtubeEntry = entries.first { it.app.packageName == "com.google.android.youtube" }
        assertFalse(youtubeEntry.isOpenable)
        assertEquals(ReasonCode.DAILY_LIMIT_REACHED, youtubeEntry.result.reason)
    }

    @Test
    fun `aplikasi dibatasi masih bisa dibuka sebelum batasnya tercapai`() {
        val rules = aturan(
            "com.google.android.youtube" to RuleStatus.LIMITED,
        ).copy(appLimitsMs = mapOf("com.google.android.youtube" to 30 * 60_000L))

        val entries = LauncherFilter.entries(
            installed = semua,
            rules = rules,
            usageByPackage = mapOf("com.google.android.youtube" to 10 * 60_000L),
            now = now,
            zone = zone,
        )

        val youtubeEntry = entries.single()
        assertTrue(youtubeEntry.isOpenable)
        assertEquals(ReasonCode.APP_RULE_LIMITED, youtubeEntry.result.reason)
    }

    @Test
    fun `aplikasi diblokir orang tua tidak tampil sama sekali`() {
        val entries = LauncherFilter.entries(
            installed = semua,
            rules = aturan(
                "com.whatsapp" to RuleStatus.ALLOWED,
                "com.google.android.youtube" to RuleStatus.BLOCKED,
                "com.mojang.minecraftpe" to RuleStatus.BLOCKED,
            ),
            now = now,
            zone = zone,
        )

        assertEquals(listOf("com.whatsapp"), entries.map { it.app.packageName })
    }

    @Test
    fun `evaluasi saat ikon ditekan mengikuti aturan terbaru`() {
        // Daftar sudah digambar saat aplikasi masih diizinkan, lalu orang tua
        // memblokirnya. Menekan ikon tidak boleh membuka aplikasi.
        val hasil = LauncherFilter.evaluate(
            packageName = "com.mojang.minecraftpe",
            rules = aturan("com.mojang.minecraftpe" to RuleStatus.BLOCKED),
            now = now,
            zone = zone,
        )

        assertEquals(Decision.BLOCK, hasil.decision)
    }

    @Test
    fun `fakta layar blokir memakai batas aplikasi yang membuatnya terkunci`() {
        // Bug nyata: YouTube berbatas 1 menit diblokir, tetapi layar blokir
        // menampilkan "1 jam 10 menit / 1 jam" — total semua aplikasi dibanding
        // batas harian perangkat. Angka itu tidak ada hubungannya dengan sebab
        // blokir dan membuat anak (juga orang tua) salah paham (Larangan L8).
        val state = LauncherUiState(
            usageTodayMs = 70 * 60_000L,
            dailyLimitMs = 60 * 60_000L,
            blocked = BlockedApp(
                packageName = "com.google.android.youtube",
                label = "YouTube",
                title = "Waktu bermain habis",
                reason = "Waktu bermainmu untuk hari ini sudah habis.",
                limitMs = 60_000L,
                usageMs = 75_000L,
            ),
        )

        val fakta = blockFacts(state).toMap()

        assertEquals("1 menit", fakta["Batas YouTube"])
        // 75 detik harus terbaca melewati batas 60 detik. Dengan pembulatan ke
        // bawah keduanya tampil "1 menit" dan blokirnya tampak tidak masuk akal.
        assertEquals("1 menit 15 detik", fakta["Terpakai hari ini"])
        // Batas harian perangkat tidak boleh ikut tampil: itu bukan sebab blokir.
        assertNull(fakta["Batas hari ini"])
    }

    @Test
    fun `aplikasi diizinkan ikut terkunci saat batas total harian tercapai`() {
        // Batas total ("2 jam semua aplikasi") berlaku untuk SEMUA aplikasi. Bila
        // hanya diperiksa setelah aturan per-aplikasi, aplikasi ALLOWED langsung
        // mengembalikan ALLOW dan batas total tidak pernah ditegakkan — persis
        // bug yang membuat angka batas total dulu hanya hiasan (Larangan L8).
        val rules = aturan(
            "com.whatsapp" to RuleStatus.ALLOWED,
        ).copy(dailyLimitMs = 120 * 60_000L)

        val entries = LauncherFilter.entries(
            installed = semua,
            rules = rules,
            totalUsageTodayMs = 120 * 60_000L,
            now = now,
            zone = zone,
        )

        val whatsappEntry = entries.single()
        assertFalse(whatsappEntry.isOpenable)
        assertEquals(ReasonCode.TOTAL_DAILY_LIMIT_REACHED, whatsappEntry.result.reason)
    }

    @Test
    fun `sebelum batas total tercapai aplikasi diizinkan tetap bisa dibuka`() {
        val rules = aturan(
            "com.whatsapp" to RuleStatus.ALLOWED,
        ).copy(dailyLimitMs = 120 * 60_000L)

        val entries = LauncherFilter.entries(
            installed = semua,
            rules = rules,
            totalUsageTodayMs = 119 * 60_000L,
            now = now,
            zone = zone,
        )

        assertTrue(entries.single().isOpenable)
    }

    @Test
    fun `tambahan waktu dari orang tua melonggarkan batas total`() {
        // Orang tua yang menyetujui "tambahan waktu" jelas menghendaki anaknya
        // bisa bermain lagi — termasuk melewati batas total.
        val rules = aturan(
            "com.whatsapp" to RuleStatus.ALLOWED,
        ).copy(dailyLimitMs = 120 * 60_000L)
        val grant = TimeGrant(
            target = EXTRA_TIME_TARGET,
            expiresAt = now.plusSeconds(600),
        )

        val entries = LauncherFilter.entries(
            installed = semua,
            rules = rules,
            grants = listOf(grant),
            totalUsageTodayMs = 130 * 60_000L,
            now = now,
            zone = zone,
        )

        assertTrue(entries.single().isOpenable)
    }

    @Test
    fun `tambahan waktu tidak membuka aplikasi yang diblokir orang tua`() {
        val rules = aturan(
            "com.whatsapp" to RuleStatus.BLOCKED,
        )
        val grant = TimeGrant(
            target = EXTRA_TIME_TARGET,
            expiresAt = now.plusSeconds(600),
        )

        val hasil = LauncherFilter.evaluate(
            packageName = "com.whatsapp",
            rules = rules,
            grants = listOf(grant),
            now = now,
            zone = zone,
        )

        assertEquals(Decision.BLOCK, hasil.decision)
        assertEquals(ReasonCode.APP_RULE_BLOCK, hasil.reason)
    }

    @Test
    fun `fakta layar blokir menyebut batas semua aplikasi untuk blokir total`() {
        val state = LauncherUiState(
            usageTodayMs = 130 * 60_000L,
            dailyLimitMs = 120 * 60_000L,
            blocked = BlockedApp(
                packageName = "com.whatsapp",
                label = "WhatsApp",
                title = "Waktu bermain hari ini habis",
                reason = "Waktu bermainmu untuk hari ini sudah habis.",
                limitMs = 120 * 60_000L,
                usageMs = 130 * 60_000L,
                limitIsTotal = true,
            ),
        )

        val fakta = blockFacts(state).toMap()

        // Bukan "Batas WhatsApp": WhatsApp tidak punya batas sendiri — yang habis
        // adalah jatah total semua aplikasi.
        assertEquals("2 jam", fakta["Batas semua aplikasi"])
        assertNull(fakta["Batas WhatsApp"])
        assertEquals("2 jam 10 menit", fakta["Terpakai hari ini"])
    }

    @Test
    fun `blokir karena aturan orang tua tidak menampilkan angka waktu`() {
        // Diblokir orang tua: tidak ada batas waktu yang berlaku, jadi menampilkan
        // "0 menit / 1 jam" akan mengarang sebab yang tidak ada.
        val state = LauncherUiState(
            blocked = BlockedApp(
                packageName = "com.instagram.android",
                label = "Instagram",
                title = "Aplikasi ini dikunci",
                reason = "Orang tua belum mengizinkan aplikasi ini.",
            ),
        )

        assertTrue(blockFacts(state).isEmpty())
    }

    @Test
    fun `tanpa layar blokir tidak ada fakta yang ditampilkan`() {
        assertTrue(blockFacts(LauncherUiState()).isEmpty())
    }

    @Test
    fun `layar blokir memberi kabar saat permintaan dikirim`() {
        // Tanpa kabar, tombol "Minta izin" terasa mati: layar tidak berubah dan
        // anak menekannya berkali-kali (antrean orang tua penuh permintaan kembar).
        assertNull(requestStatusText(RequestState.IDLE))
        assertTrue(requestStatusText(RequestState.SENDING)!!.contains("Mengirim"))
        assertTrue(requestStatusText(RequestState.SENT)!!.contains("terkirim", ignoreCase = true))
    }

    @Test
    fun `sebab blokir berbeda untuk jadwal dan batas waktu`() {
        val jadwal = id.penjagaanak.core.policy.Schedule(
            id = "jam-belajar",
            name = "Jam belajar",
            days = java.util.EnumSet.allOf(java.time.DayOfWeek::class.java),
            startTime = java.time.LocalTime.of(7, 0),
            endTime = java.time.LocalTime.of(12, 0),
            mode = id.penjagaanak.core.policy.ScheduleMode.LOCK_ALL,
        )
        // 09:00 WIB — di dalam jam belajar 07:00–12:00.
        val pagi = Instant.parse("2026-12-05T02:00:00Z")
        val hasil = LauncherFilter.evaluate(
            packageName = "com.google.android.youtube",
            rules = aturan("com.google.android.youtube" to RuleStatus.ALLOWED)
                .copy(schedules = listOf(jadwal)),
            now = pagi,
            zone = zone,
        )

        assertEquals(ReasonCode.SCHEDULE_BLOCK, hasil.reason)
        val teks = blockReasonText(hasil.reason)
        // Anak yang diblokir jadwal tidak boleh diberi tahu "waktu bermain habis".
        assertTrue(teks.title.contains("jam belajar", ignoreCase = true))
        assertFalse(teks.title.contains("habis", ignoreCase = true))
    }
}
