package id.penjagaanak.child.launcher

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Launcher dan penegakan aturan **wajib** sepakat (ADR-002).
 *
 * Risiko nyata bila salah: aplikasi yang seharusnya diblokir muncul di launcher,
 * atau aplikasi yang diizinkan orang tua malah hilang.
 */
class LauncherFilterTest {

    // 09:00 WIB (02:00Z) — di dalam jam belajar 07:00–12:00 pada test jadwal.
    private val now = Instant.parse("2026-12-05T02:00:00Z")
    private val zone = ZoneId.of("Asia/Jakarta")

    private fun apps(vararg packages: String) =
        packages.map { LauncherApp(packageName = it, label = it.substringAfterLast('.')) }

    @Test
    fun `hanya aplikasi dalam daftar awal yang lolos`() {
        val installed = apps(
            "com.whatsapp",
            "com.google.android.youtube",
            "com.game.tidakdiizinkan",
        )
        val hasil = LauncherFilter.allowed(installed, now = now, zone = zone)

        // Diurutkan menurut label: "whatsapp" < "youtube".
        assertEquals(
            listOf("com.whatsapp", "com.google.android.youtube"),
            hasil.map { it.packageName },
        )
    }

    @Test
    fun `default menutup semua di luar daftar awal`() {
        // Ini inti ADR-002: tanpa aturan, aplikasi TIDAK boleh muncul.
        val installed = apps("com.unknown.game", "com.unknown.social")
        assertTrue(LauncherFilter.allowed(installed, now = now, zone = zone).isEmpty())
    }

    @Test
    fun `aturan orang tua menambah aplikasi`() {
        val rules = LauncherFilter.defaultRules().let { dasar ->
            dasar.copy(appRules = dasar.appRules + ("com.game.tidakdiizinkan" to
                id.penjagaanak.core.policy.RuleStatus.ALLOWED))
        }
        val hasil = LauncherFilter.allowed(
            apps("com.game.tidakdiizinkan", "com.lain.lagi"),
            rules = rules,
            now = now,
            zone = zone,
        )
        assertEquals(listOf("com.game.tidakdiizinkan"), hasil.map { it.packageName })
    }

    @Test
    fun `aturan orang tua memblokir aplikasi yang ada di daftar awal`() {
        val rules = LauncherFilter.defaultRules().let { dasar ->
            dasar.copy(appRules = dasar.appRules + ("com.whatsapp" to
                id.penjagaanak.core.policy.RuleStatus.BLOCKED))
        }
        val hasil = LauncherFilter.allowed(
            apps("com.whatsapp", "com.google.android.youtube"),
            rules = rules,
            now = now,
            zone = zone,
        )
        assertEquals(listOf("com.google.android.youtube"), hasil.map { it.packageName })
    }

    @Test
    fun `hasil diurutkan berdasarkan label dan tanpa duplikat`() {
        val installed = listOf(
            LauncherApp("com.google.android.youtube", "YouTube"),
            LauncherApp("com.whatsapp", "WhatsApp"),
            LauncherApp("com.google.android.youtube", "YouTube"),
        )
        val hasil = LauncherFilter.allowed(installed, now = now, zone = zone)
        assertEquals(listOf("WhatsApp", "YouTube"), hasil.map { it.label })
    }

    @Test
    fun `jadwal aktif memblokir semua aplikasi`() {
        val jadwal = id.penjagaanak.core.policy.Schedule(
            id = "jam-belajar",
            name = "Jam belajar",
            days = java.util.EnumSet.allOf(java.time.DayOfWeek::class.java),
            startTime = java.time.LocalTime.of(7, 0),
            endTime = java.time.LocalTime.of(12, 0),
            mode = id.penjagaanak.core.policy.ScheduleMode.LOCK_ALL,
        )
        val rules = LauncherFilter.defaultRules().copy(schedules = listOf(jadwal))
        // now = 09:00 WIB → jadwal aktif.
        val hasil = LauncherFilter.allowed(
            apps("com.whatsapp", "com.google.android.youtube"),
            rules = rules,
            now = now,
            zone = zone,
        )
        assertTrue(hasil.isEmpty())
    }
}
