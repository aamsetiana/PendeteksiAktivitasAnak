package id.penjagaanak.child

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.PenjagaDatabase
import id.penjagaanak.core.data.usage.RoomUsageTracker
import id.penjagaanak.core.data.usage.SystemUsageClock
import androidx.room.Room
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Uji [RoomUsageTracker] di perangkat sungguhan: pastikan pemakaian tersimpan,
 * terbaca kembali, dan tidak menambah waktu ganda saat laporan berulang.
 */
@RunWith(AndroidJUnit4::class)
class UsageTrackerInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: PenjagaDatabase
    private lateinit var tracker: RoomUsageTracker

    @Before
    fun siapkan() {
        // Database yang sama dengan aplikasi agar data yang diuji nyata.
        db = Room.databaseBuilder(context, PenjagaDatabase::class.java, "penjaga.db")
            .fallbackToDestructiveMigration()
            .build()
        tracker = RoomUsageTracker(db.dailyUsageDao(), SystemUsageClock())
        runBlocking { db.dailyUsageDao().deleteBefore("9999-12-31") }
    }

    @After
    fun bersihkan() {
        runBlocking { db.dailyUsageDao().deleteBefore("9999-12-31") }
        db.close()
    }

    @Test
    fun laporanBerulangMenambahSelisihWaktu() = runBlocking {
        val start = Instant.now().toEpochMilli()

        tracker.reportForeground("com.contoh.app", start)
        // Laporan pertama hanya menetapkan titik acuan.
        assertEquals(0L, tracker.todayTotal().first())

        tracker.reportForeground("com.contoh.app", start + 60_000)
        assertEquals(60_000L, tracker.todayTotal().first())

        tracker.reportForeground("com.contoh.app", start + 90_000)
        assertEquals(90_000L, tracker.todayTotal().first())
    }

    @Test
    fun pemakaianTerpisahPerAplikasi() = runBlocking {
        val start = Instant.now().toEpochMilli()
        tracker.reportForeground("com.satu", start)
        tracker.reportForeground("com.dua", start + 1_000)
        tracker.reportForeground("com.satu", start + 20_000)
        // com.dua juga melapor lagi, agar durasinya bukan nol.
        tracker.reportForeground("com.dua", start + 25_000)

        val perApp = tracker.todayByApp().first().associate { it.packageName to it.totalMs }
        // com.satu: (start) lalu (start + 20.000) = 20 detik.
        assertEquals(20_000L, perApp["com.satu"])
        // com.dua: 1.000 -> 25.000 = 24 detik, dihitung dari laporan sebelumnya.
        assertEquals(24_000L, perApp["com.dua"])
        // Total adalah jumlah semuanya, bukan hanya satu aplikasi.
        assertEquals(44_000L, tracker.todayTotal().first())
    }

    @Test
    fun hariBerbedaTidakSalingMencampur() = runBlocking {
        val kemarin = LocalDate.now(ZoneId.systemDefault()).minusDays(1)
        val kemarinMs = kemarin.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        tracker.reportForeground("com.contoh.app", kemarinMs)
        tracker.reportForeground("com.contoh.app", kemarinMs + 120_000)

        // Pemakaian hari ini harus tetap nol.
        assertEquals(0L, tracker.todayTotal().first())
        // Tetapi tersimpan untuk hari kemarin.
        val rows = db.dailyUsageDao().forDay(kemarin.toString())
        assertEquals(120_000L, rows.first { it.packageName == "com.contoh.app" }.totalMs)
    }
}
