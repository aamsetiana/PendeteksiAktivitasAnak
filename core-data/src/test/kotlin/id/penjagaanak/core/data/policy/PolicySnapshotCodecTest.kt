package id.penjagaanak.core.data.policy

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.Schedule
import id.penjagaanak.core.policy.ScheduleMode
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simpanan aturan untuk dipakai offline.
 *
 * **Risiko bila salah:** HP anak kehilangan internet, snapshot gagal dibaca, dan
 * aturan jatuh ke "tanpa aturan" — yang berarti anak bisa membuka apa saja.
 * Karena itu selain "pulang-pergi sama", test ini memastikan data rusak
 * menghasilkan `null` (pemanggil memakai aturan paling ketat), bukan aturan kosong.
 */
class PolicySnapshotCodecTest {

    private val lengkap = PolicyRules(
        ageProfile = AgeProfile.SD_AKHIR,
        appRules = mapOf(
            "com.whatsapp" to RuleStatus.ALLOWED,
            "com.instagram.android" to RuleStatus.BLOCKED,
            "com.mojang.minecraftpe" to RuleStatus.LIMITED,
        ),
        appLimitsMs = mapOf("com.mojang.minecraftpe" to 30 * 60_000L),
        categoryRules = mapOf("social" to RuleStatus.BLOCKED),
        categoryLimitsMs = mapOf("media" to 45 * 60_000L),
        dailyLimitMs = 2 * 60 * 60_000L,
        schedules = listOf(
            Schedule(
                id = "s1",
                name = "Jam Belajar",
                days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
                startTime = LocalTime.of(18, 0),
                endTime = LocalTime.of(20, 0),
                mode = ScheduleMode.ALLOW_ONLY,
                allowedPackages = setOf("com.duolingo"),
            ),
        ),
    )

    @Test
    fun `pulang pergi tidak mengubah aturan`() {
        val hasil = PolicySnapshotCodec.decode(PolicySnapshotCodec.encode(lengkap))

        assertEquals(lengkap, hasil)
    }

    @Test
    fun `aturan kosong tetap kosong, bukan null`() {
        // Bedanya penting: kosong = "semua terkunci", null = "tidak tahu".
        val kosong = PolicyRules(ageProfile = AgeProfile.SD_AWAL)
        assertEquals(kosong, PolicySnapshotCodec.decode(PolicySnapshotCodec.encode(kosong)))
    }

    @Test
    fun `JSON rusak menghasilkan null`() {
        assertNull(PolicySnapshotCodec.decode("{bukan json"))
        assertNull(PolicySnapshotCodec.decode(""))
        assertNull(PolicySnapshotCodec.decode(null))
        assertNull(PolicySnapshotCodec.decode("[]"))
    }

    @Test
    fun `field tak dikenal diabaikan agar snapshot lama tetap terbaca`() {
        // Versi aplikasi baru bisa menambah field; snapshot lama tidak boleh gagal.
        val json = """{"age_profile":"SD_AWAL","app_rules":{"com.a":"ALLOWED"},"field_baru":123}"""
        val hasil = PolicySnapshotCodec.decode(json)

        assertEquals(RuleStatus.ALLOWED, hasil?.appRules?.get("com.a"))
    }

    @Test
    fun `status tak dikenal di snapshot dibuang, bukan dibuka`() {
        val json = """{"age_profile":"SD_AWAL","app_rules":{"com.a":"STATUS_ASING","com.b":"ALLOWED"}}"""
        val hasil = PolicySnapshotCodec.decode(json)

        assertEquals(null, hasil?.appRules?.get("com.a"))
        assertEquals(RuleStatus.ALLOWED, hasil?.appRules?.get("com.b"))
    }

    @Test
    fun `jadwal rusak di snapshot dilewati`() {
        val json = """{"age_profile":"SD_AWAL","schedules":[
            {"id":"ok","name":"A","days":[1],"start_time":"18:00","end_time":"20:00","mode":"LOCK_ALL"},
            {"id":"rusak","name":"B","days":[],"start_time":"18:00","end_time":"20:00","mode":"LOCK_ALL"}
        ]}"""
        val hasil = PolicySnapshotCodec.decode(json)

        assertEquals(listOf("ok"), hasil?.schedules?.map { it.id })
    }

    @Test
    fun `profil usia tak dikenal jatuh ke paling ketat`() {
        val json = """{"age_profile":"PROFIL_BARU","app_rules":{}}"""
        assertEquals(AgeProfile.SD_AWAL, PolicySnapshotCodec.decode(json)?.ageProfile)
    }

    @Test
    fun `JSON yang dihasilkan stabil dan bisa dibaca ulang`() {
        val sekali = PolicySnapshotCodec.encode(lengkap)
        val duaKali = PolicySnapshotCodec.encode(PolicySnapshotCodec.decode(sekali)!!)

        // Snapshot harus idempoten: menyimpan ulang tidak mengubah isinya.
        assertEquals(sekali, duaKali)
        assertTrue(sekali.contains("com.mojang.minecraftpe"))
    }

    @Test
    fun `snapshot lama tanpa batas total terbaca sebagai belum ditetapkan`() {
        // Snapshot yang disimpan versi aplikasi sebelum batas total ada. Bila
        // gagal dibaca, launcher jatuh ke aturan paling ketat (semua terkunci) —
        // atau lebih buruk, membuka semuanya.
        val json = """{"age_profile":"SD_AWAL","app_rules":{"com.a":"ALLOWED"}}"""
        val hasil = PolicySnapshotCodec.decode(json)

        assertEquals(RuleStatus.ALLOWED, hasil?.appRules?.get("com.a"))
        assertNull(hasil?.dailyLimitMs)
    }

    @Test
    fun `batas total nol di snapshot dianggap belum ditetapkan`() {
        // Angka nol akan mengunci semua aplikasi sepanjang hari.
        val json = """{"age_profile":"SD_AWAL","daily_limit_ms":0}"""
        assertNull(PolicySnapshotCodec.decode(json)?.dailyLimitMs)
    }

    @Test
    fun `jadwal nonaktif tetap nonaktif setelah disimpan ke snapshot`() {
        // Sakelar nonaktif harus bertahan saat HP anak offline: tanpa ini, jadwal
        // yang sengaja dimatikan orang tua kembali mengunci HP di luar jaringan.
        val rules = PolicyRules(
            ageProfile = AgeProfile.SD_AWAL,
            schedules = listOf(
                Schedule(
                    id = "s1",
                    name = "Jam tidur",
                    days = setOf(DayOfWeek.MONDAY),
                    startTime = LocalTime.of(21, 0),
                    endTime = LocalTime.of(6, 0),
                    mode = ScheduleMode.LOCK_ALL,
                    enabled = false,
                ),
            ),
        )

        val hasil = PolicySnapshotCodec.decode(PolicySnapshotCodec.encode(rules))

        assertEquals(false, hasil?.schedules?.single()?.enabled)
    }

    @Test
    fun `snapshot lama tanpa field enabled dibaca sebagai jadwal aktif`() {
        // Snapshot dari versi aplikasi sebelum sakelar ada: jadwal di dalamnya
        // memang berlaku saat disimpan. Membacanya sebagai nonaktif akan
        // membebaskan anak dari jadwal yang masih diinginkan orang tua.
        val json = """{"age_profile":"SD_AWAL","schedules":[
            {"id":"s1","name":"Jam belajar","days":[1],"start_time":"18:00","end_time":"20:00","mode":"LOCK_ALL"}
        ]}"""

        assertEquals(true, PolicySnapshotCodec.decode(json)?.schedules?.single()?.enabled)
    }
}
