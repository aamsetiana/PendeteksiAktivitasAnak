package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Resolusi indikator jadwal aktif untuk layar Kid Launcher (`RANCANGAN.md` §3.6).
 *
 * **Risiko bila salah:** anak melihat aplikasi menghilang atau terkunci tanpa
 * tahu jadwal sedang aktif, atau banner tidak cocok dengan keputusan
 * `PolicyEngine` (mis. menampilkan jadwal yang sedang dinonaktifkan).
 */
class ActiveScheduleIndicatorTest {

    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private fun aturan(vararg schedules: Schedule) = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        schedules = schedules.toList(),
    )

    @Test
    fun `jadwal kosong atau tidak ada yang aktif menghasilkan null`() {
        val now = Instant.parse("2026-12-07T08:00:00Z") // Senin 15:00 WIB
        assertNull(ActiveScheduleResolver.resolve(aturan(), now, zone))

        val jadwalSore = Schedule(
            id = "sore",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        assertNull(ActiveScheduleResolver.resolve(aturan(jadwalSore), now, zone))
    }

    @Test
    fun `jadwal yang dimatikan orang tua tidak tampil sebagai aktif`() {
        val now = Instant.parse("2026-12-07T11:30:00Z") // Senin 18:30 WIB
        val nonaktif = Schedule(
            id = "belajar-off",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
            enabled = false,
        )

        assertNull(ActiveScheduleResolver.resolve(aturan(nonaktif), now, zone))
    }

    @Test
    fun `jadwal ALLOW_ONLY aktif menghasilkan info ramah anak`() {
        val now = Instant.parse("2026-12-07T11:30:00Z") // Senin 18:30 WIB
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
            allowedPackages = setOf("org.wikipedia"),
        )

        val info = ActiveScheduleResolver.resolve(aturan(belajar), now, zone)
        assertNotNull(info)
        assertEquals("belajar", info!!.scheduleId)
        assertEquals(ScheduleMode.ALLOW_ONLY, info.mode)
        assertFalse(info.isLockAll)
        assertEquals("Sedang jam belajar", info.title)
        assertEquals("18:00 sampai 20:00", info.timeRangeLabel)
        assertTrue(info.message.contains("aplikasi pilihan orang tua", ignoreCase = true))
        assertTrue(info.message.contains("18:00 sampai 20:00"))
        assertEquals("Sebagian aplikasi", info.modeChipLabel)
    }

    @Test
    fun `jadwal LOCK_ALL lintas tengah malam aktif sebelum dan sesudah tengah malam`() {
        val tidur = Schedule(
            id = "tidur",
            name = "Waktu tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )

        // Selasa 22:00 WIB -> 2026-12-08T15:00:00Z
        val selasaMalam = Instant.parse("2026-12-08T15:00:00Z")
        val infoMalam = ActiveScheduleResolver.resolve(aturan(tidur), selasaMalam, zone)
        assertNotNull(infoMalam)
        assertTrue(infoMalam!!.isLockAll)
        assertEquals("Sedang waktu tidur", infoMalam.title)
        assertEquals("21:00 sampai 06:00", infoMalam.timeRangeLabel)
        assertEquals("Semua dijeda", infoMalam.modeChipLabel)
        assertTrue(infoMalam.message.contains("dijeda sementara", ignoreCase = true))

        // Rabu 05:30 WIB -> 2026-12-08T22:30:00Z
        val rabuPagi = Instant.parse("2026-12-08T22:30:00Z")
        val infoPagi = ActiveScheduleResolver.resolve(aturan(tidur), rabuPagi, zone)
        assertNotNull(infoPagi)
        assertEquals("tidur", infoPagi!!.scheduleId)
        assertEquals("Sedang waktu tidur", infoPagi.title)
    }

    @Test
    fun `jadwal sepanjang hari menampilkan label Sepanjang hari`() {
        val seharian = Schedule(
            id = "libur",
            name = "Hari tanpa layar",
            days = setOf(DayOfWeek.SUNDAY),
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(8, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        val mingguSiang = Instant.parse("2026-12-06T05:00:00Z") // Minggu 12:00 WIB

        val info = ActiveScheduleResolver.resolve(aturan(seharian), mingguSiang, zone)
        assertNotNull(info)
        assertEquals("Sepanjang hari", info!!.timeRangeLabel)
    }

    @Test
    fun `format judul tidak menggandakan kata Sedang dan punya cadangan nama kosong`() {
        val now = Instant.parse("2026-12-07T11:30:00Z") // Senin 18:30 WIB
        val semuaHari = setOf(DayOfWeek.MONDAY)

        val sekolah = Schedule(
            id = "1",
            name = "Sekolah",
            days = semuaHari,
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        assertEquals(
            "Sedang jadwal: Sekolah",
            ActiveScheduleResolver.resolve(aturan(sekolah), now, zone)!!.title,
        )

        val sudahSedang = sekolah.copy(name = "Sedang belajar")
        assertEquals(
            "Sedang belajar",
            ActiveScheduleResolver.resolve(aturan(sudahSedang), now, zone)!!.title,
        )

        val kosongLockAll = sekolah.copy(name = "   ", mode = ScheduleMode.LOCK_ALL)
        assertEquals(
            "Sedang jadwal kunci",
            ActiveScheduleResolver.resolve(aturan(kosongLockAll), now, zone)!!.title,
        )

        val kosongAllowOnly = sekolah.copy(name = "", mode = ScheduleMode.ALLOW_ONLY)
        assertEquals(
            "Sedang jadwal khusus",
            ActiveScheduleResolver.resolve(aturan(kosongAllowOnly), now, zone)!!.title,
        )
    }

    @Test
    fun `jadwal tumpang tindih mengikuti urutan pertama sama seperti PolicyEngine`() {
        val now = Instant.parse("2026-12-07T11:30:00Z") // Senin 18:30 WIB
        val pertama = Schedule(
            id = "pertama",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        val kedua = Schedule(
            id = "kedua",
            name = "Waktu tidur",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(21, 0),
            mode = ScheduleMode.LOCK_ALL,
        )

        val info = ActiveScheduleResolver.resolve(aturan(pertama, kedua), now, zone)
        assertNotNull(info)
        assertEquals("pertama", info!!.scheduleId)
    }

    @Test
    fun `semua teks indikator bebas em dash dan karakter emoji`() {
        val now = Instant.parse("2026-12-07T11:30:00Z")
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        val tidur = belajar.copy(id = "tidur", name = "Waktu tidur", mode = ScheduleMode.LOCK_ALL)

        listOf(belajar, tidur).forEach { schedule ->
            val info = ActiveScheduleResolver.resolve(aturan(schedule), now, zone)!!
            val combined = "${info.title} ${info.message} ${info.modeChipLabel} ${info.timeRangeLabel}"
            assertFalse("tidak boleh ada em dash: $combined", combined.contains('\u2014'))
            assertFalse(
                "tidak boleh ada emoji: $combined",
                combined.codePoints().anyMatch { Character.getType(it) == Character.OTHER_SYMBOL.toInt() },
            )
        }
    }

    @Test
    fun `nextBoundaryDelayMs menghitung batas mulai dan selesai dengan tepat`() {
        assertNull(ActiveScheduleResolver.nextBoundaryDelayMs(emptyList(), Instant.parse("2026-12-07T10:00:00Z"), zone))

        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )
        val nonaktif = belajar.copy(id = "off", startTime = LocalTime.of(17, 30), enabled = false)

        // Senin 17:45 WIB -> 15 menit lagi ke 18:00 (jadwal nonaktif 17:30 diabaikan)
        val sebelum = Instant.parse("2026-12-07T10:45:00Z")
        assertEquals(
            15 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(nonaktif, belajar), sebelum, zone),
        )

        // Senin 18:30 WIB -> 90 menit lagi ke 20:00
        val saatAktif = Instant.parse("2026-12-07T11:30:00Z")
        assertEquals(
            90 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(belajar), saatAktif, zone),
        )

        // Jadwal lintas tengah malam: Selasa 21:00 -> Rabu 06:00.
        val tidur = Schedule(
            id = "tidur",
            name = "Waktu tidur",
            days = setOf(DayOfWeek.TUESDAY),
            startTime = LocalTime.of(21, 0),
            endTime = LocalTime.of(6, 0),
            mode = ScheduleMode.LOCK_ALL,
        )
        // Rabu 05:30 WIB (2026-12-08T22:30:00Z) -> 30 menit lagi ke 06:00
        val rabuPagi = Instant.parse("2026-12-08T22:30:00Z")
        assertEquals(
            30 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(tidur), rabuPagi, zone),
        )
    }

    @Test
    fun `nextBoundaryDelayMs mengembalikan null bila hanya ada jadwal nonaktif atau tanpa hari`() {
        val now = Instant.parse("2026-12-07T10:00:00Z")
        val off = Schedule(
            id = "off",
            name = "Nonaktif",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.LOCK_ALL,
            enabled = false,
        )
        val tanpaHari = off.copy(id = "empty", days = emptySet(), enabled = true)

        assertNull(ActiveScheduleResolver.nextBoundaryDelayMs(listOf(off, tanpaHari), now, zone))
    }

    @Test
    fun `nextBoundaryDelayMs jadwal sepanjang hari berbatas awal hari bukan jam mulainya`() {
        // `startTime == endTime` berarti aktif sepanjang hari kalender itu saja
        // (`Schedule.isActiveAt`), sehingga batas berikutnya adalah pukul 00:00
        // hari berikutnya. Jika dihitung sebagai "08:00 sampai 08:00 besok",
        // banner masih menyala pukul 00:00-08:00 padahal jadwal sudah berakhir.
        val seharian = Schedule(
            id = "libur",
            name = "Hari tanpa layar",
            days = setOf(DayOfWeek.SUNDAY),
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(8, 0),
            mode = ScheduleMode.LOCK_ALL,
        )

        // Minggu 12:00 WIB -> 12 jam lagi ke Senin 00:00 WIB (bukan 20 jam ke 08:00).
        val mingguSiang = Instant.parse("2026-12-06T05:00:00Z")
        assertEquals(
            12 * 60 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(seharian), mingguSiang, zone),
        )

        // Sabtu 23:00 WIB -> 1 jam lagi ke Minggu 00:00 WIB (bukan 9 jam ke 08:00).
        val sabtuMalam = Instant.parse("2026-12-05T16:00:00Z")
        assertEquals(
            60 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(seharian), sabtuMalam, zone),
        )

        // Tepat Senin 00:00 WIB: jadwal Minggu sudah berakhir, batas berikutnya
        // adalah Minggu 00:00 berikutnya (6 hari), bukan Minggu 08:00.
        val seninDiniHari = Instant.parse("2026-12-06T17:00:00Z")
        assertEquals(
            6 * 24 * 60 * 60_000L,
            ActiveScheduleResolver.nextBoundaryDelayMs(listOf(seharian), seninDiniHari, zone),
        )
    }

    @Test
    fun `nextBoundaryDelayMs selalu minimal 1 ms`() {
        val tepatBatas = Instant.parse("2026-12-07T11:00:00Z") // Senin 18:00:00.000 WIB
        val belajar = Schedule(
            id = "belajar",
            name = "Jam belajar",
            days = setOf(DayOfWeek.MONDAY),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(20, 0),
            mode = ScheduleMode.ALLOW_ONLY,
        )

        val delay = ActiveScheduleResolver.nextBoundaryDelayMs(listOf(belajar), tepatBatas, zone)
        assertNotNull(delay)
        assertTrue("delay harus >= 1 ms", delay!! >= 1L)
        assertEquals(2 * 60 * 60_000L, delay)
    }
}
