package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Apakah aturan dari orang tua benar-benar mengubah aplikasi yang terlihat anak.
 *
 * **Inilah inti fitur:** tab Aplikasi di HP orang tua tidak berguna bila launcher
 * anak mengabaikannya. Test ini memastikan aturan server dipakai, bukan daftar
 * awal bawaan.
 */
class LauncherPolicyTest {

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
    fun `aplikasi yang diizinkan orang tua tampil`() {
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan("com.google.android.youtube" to RuleStatus.ALLOWED),
            now = now,
            zone = zone,
        )

        assertEquals(listOf("com.google.android.youtube"), hasil.map { it.packageName })
    }

    @Test
    fun `aplikasi yang diblokir orang tua tidak tampil`() {
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan(
                "com.google.android.youtube" to RuleStatus.ALLOWED,
                "com.whatsapp" to RuleStatus.BLOCKED,
                "com.mojang.minecraftpe" to RuleStatus.BLOCKED,
            ),
            now = now,
            zone = zone,
        )

        assertEquals(listOf("com.google.android.youtube"), hasil.map { it.packageName })
    }

    @Test
    fun `aplikasi tanpa aturan tidak tampil`() {
        // ADR-002: default allowlist. Yang tidak disebut orang tua = terkunci.
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan("com.whatsapp" to RuleStatus.ALLOWED),
            now = now,
            zone = zone,
        )

        assertTrue(hasil.none { it.packageName == "com.mojang.minecraftpe" })
        assertTrue(hasil.none { it.packageName == "com.google.android.youtube" })
    }

    @Test
    fun `aturan orang tua mengalahkan daftar awal bawaan`() {
        // Minecraft TIDAK ada di STARTER_ALLOWLIST, tetapi orang tua mengizinkannya.
        // Launcher harus menampilkannya.
        assertTrue("com.mojang.minecraftpe" !in LauncherFilter.STARTER_ALLOWLIST)

        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan("com.mojang.minecraftpe" to RuleStatus.ALLOWED),
            now = now,
            zone = zone,
        )

        assertEquals(listOf("com.mojang.minecraftpe"), hasil.map { it.packageName })
    }

    @Test
    fun `izin sementara membuka aplikasi yang diblokir`() {
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan("com.mojang.minecraftpe" to RuleStatus.BLOCKED),
            grants = listOf(
                TimeGrant("com.mojang.minecraftpe", now.plusSeconds(15 * 60)),
            ),
            now = now,
            zone = zone,
        )

        assertEquals(listOf("com.mojang.minecraftpe"), hasil.map { it.packageName })
    }

    @Test
    fun `izin yang sudah kedaluwarsa tidak membuka apa pun`() {
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan("com.mojang.minecraftpe" to RuleStatus.BLOCKED),
            grants = listOf(
                TimeGrant("com.mojang.minecraftpe", now.minusSeconds(1)),
            ),
            now = now,
            zone = zone,
        )

        assertTrue(hasil.isEmpty())
    }

    @Test
    fun `aturan kosong mengunci semua, bukan membuka semua`() {
        val hasil = LauncherFilter.allowed(
            installed = semua,
            rules = aturan(),
            now = now,
            zone = zone,
        )

        assertTrue(hasil.isEmpty())
    }

    @Test
    fun `daftar awal bawaan tetap dipakai bila aturan server tidak ada`() {
        // Perilaku sebelum pairing: STARTER_ALLOWLIST yang tampil.
        val hasil = LauncherFilter.allowed(installed = semua, rules = LauncherFilter.defaultRules(), now = now, zone = zone)

        // Urutan mengikuti label (case-insensitive): WhatsApp sebelum YouTube.
        assertEquals(listOf("com.whatsapp", "com.google.android.youtube"), hasil.map { it.packageName })
    }
}
