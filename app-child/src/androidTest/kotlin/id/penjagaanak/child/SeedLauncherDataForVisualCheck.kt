package id.penjagaanak.child

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.penjagaanak.core.data.local.PenjagaDatabase
import id.penjagaanak.core.data.usage.RoomUsageTracker
import id.penjagaanak.core.data.usage.SystemUsageClock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Helper verifikasi visual — **bukan** test berisi asersi.
 *
 * Mengisi data nyata ke penyimpanan aplikasi agar layar bisa diperiksa pada
 * keadaan yang sulit dipicu manual (pemakaian hampir habis / sudah habis).
 * Tidak dijalankan di CI (tidak ada asersi yang bisa gagal).
 */
@RunWith(AndroidJUnit4::class)
class SeedLauncherDataForVisualCheck {

    @Test
    fun isiDataPemakaianWajar() = isi(menitTerpakai = 40)

    @Test
    fun isiDataWaktuHabis() = isi(menitTerpakai = 70)

    private fun isi(menitTerpakai: Int) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = bukaDatabase(context)
        val tracker = RoomUsageTracker(db.dailyUsageDao(), SystemUsageClock())

        // Bersihkan dulu: dua test di kelas yang sama berbagi satu database,
        // sehingga sisa data test sebelumnya akan menggandakan angka.
        val hariIni = LocalDate.now(ZoneId.systemDefault()).toString()
        db.dailyUsageDao().deleteBefore("9999-12-31")

        val now = System.currentTimeMillis()

        // Susun sesi 5 menit mundur dari sekarang, sehingga perhitungan selisih
        // menghasilkan total yang diinginkan tanpa memalsukan angka.
        var t: Long = now - (menitTerpakai + 5) * 60_000L
        tracker.reportForeground("com.google.android.youtube", t)
        repeat(menitTerpakai / 5) {
            t += 5 * 60_000L
            tracker.reportForeground("com.google.android.youtube", t)
        }

        // Laporkan hasilnya agar tidak perlu menebak lewat tangkapan layar.
        val rows = db.dailyUsageDao().forDay(hariIni)
        println("[seed] hari=$hariIni menitDiminta=$menitTerpakai totalMs=${tracker.todayTotal().first()}")
        rows.forEach { println("[seed]   ${it.packageName} totalMs=${it.totalMs} last=${it.lastForegroundMs}") }
        db.close()
    }

    private fun bukaDatabase(context: Context): PenjagaDatabase =
        Room.databaseBuilder(context, PenjagaDatabase::class.java, "penjaga.db")
            .fallbackToDestructiveMigration()
            .build()
}
