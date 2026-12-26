package id.penjagaanak.child.usage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.penjagaanak.core.data.repository.EventRepository
import id.penjagaanak.core.data.usage.UsageClock
import id.penjagaanak.core.data.usage.UsageTracker
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Titik akhir pembacaan UsageStats terakhir yang sudah dicatat.
 *
 * Disimpan di perangkat karena polling berjalan lintas proses (foreground service,
 * worker, launcher). Tanpa titik ini, setiap pembacaan akan menghitung ulang
 * seluruh sesi hari itu dan angka pemakaian membengkak.
 */
interface UsageCursorStore {
    /** Epoch ms terakhir yang sudah dicatat; `0` = belum pernah. */
    fun lastPollMs(): Long

    fun setLastPollMs(tsMs: Long)
}

@Singleton
class PrefsUsageCursorStore @Inject constructor(
    @ApplicationContext context: Context,
) : UsageCursorStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun lastPollMs(): Long = prefs.getLong(KEY_LAST_POLL, 0L)

    override fun setLastPollMs(tsMs: Long) {
        prefs.edit().putLong(KEY_LAST_POLL, tsMs).apply()
    }

    private companion object {
        const val FILE_NAME = "penjaga_usage_cursor"
        const val KEY_LAST_POLL = "last_poll_ms"
    }
}

/** Hasil satu putaran pengumpulan pemakaian. */
sealed interface CollectResult {
    /**
     * Pemakaian dicatat; [slices] potongan yang baru masuk ke `daily_usage`.
     *
     * [slices] kosong berarti tidak ada pemakaian baru — bukan kegagalan.
     */
    data class Recorded(val slices: List<UsageSlice>) : CollectResult

    /**
     * Izin Akses penggunaan belum diberikan.
     *
     * Dibedakan dari [Recorded] kosong: tanpa izin, angka pemakaian **tidak
     * diketahui**, dan launcher harus mengatakan itu apa adanya (Larangan L8).
     */
    data object NoPermission : CollectResult
}

/**
 * Mengubah pemakaian nyata di HP anak menjadi `daily_usage` + antrian event.
 *
 * **Mengapa ini ada:** sebelumnya satu-satunya sumber pemakaian adalah ketukan
 * ikon di launcher (`LauncherViewModel.openApp`). Waktu anak di dalam aplikasi
 * lain tidak pernah terhitung, sehingga "waktu bermain terpakai" selalu jauh di
 * bawah kenyataan dan batas waktu tidak pernah tercapai. Kelas ini membaca
 * `UsageStatsManager` — sumber yang sama dengan yang dipakai sistem untuk
 * statistik pemakaian — sehingga durasi yang dicatat adalah durasi nyata.
 *
 * Yang **tidak** dilakukan: tidak membaca isi layar, tidak mengirim nama paket
 * selain yang sudah tampil di `daily_usage`, dan tidak menyimpan riwayat lebih
 * dari yang dibutuhkan laporan (`UsageTracker` menyimpan 30 hari).
 */
interface UsageStatsCollector {
    /**
     * Baca pemakaian sejak pembacaan terakhir sampai [nowMs], lalu catat.
     *
     * Aman dipanggil berulang dan dari beberapa tempat sekaligus: ada kunci
     * internal dan jendela waktunya maju setelah pencatatan berhasil.
     */
    suspend fun collect(nowMs: Long = System.currentTimeMillis()): CollectResult
}

@Singleton
class DefaultUsageStatsCollector @Inject constructor(
    private val reader: UsageStatsReader,
    private val usageAccess: UsageAccess,
    private val cursorStore: UsageCursorStore,
    private val usageTracker: UsageTracker,
    private val eventRepository: EventRepository,
    private val clock: UsageClock,
    @SelfPackageName private val selfPackageName: String,
) : UsageStatsCollector {

    /**
     * Pengunci satu putaran.
     *
     * Launcher dan foreground service bisa memanggil bersamaan. Tanpa kunci,
     * keduanya membaca jendela yang sama dan mencatat durasi yang sama dua kali.
     */
    private val mutex = Mutex()

    override suspend fun collect(nowMs: Long): CollectResult = mutex.withLock {
        if (!usageAccess.isGranted()) return CollectResult.NoPermission

        // Zona waktu diambil dari `UsageClock` (sumber yang sama dengan
        // `RoomUsageTracker`), bukan `ZoneId.systemDefault()` di sini. Dulu
        // memakai zona sistem langsung: di perangkat keduanya sama, tetapi di
        // test zona sistem mengikuti mesin — test yang lolos di laptop WIB
        // gagal di runner CI yang UTC, dan yang gagal justru batas hari
        // (FR-09 AC2) yang paling mudah salah.
        val zone = clock.zone()
        val fromMs = cursorStore.lastPollMs()

        // Pembacaan pertama: mulai dari awal hari ini, bukan dari nol epoch.
        // Menghitung seluruh riwayat perangkat akan memasukkan pemakaian
        // berbulan-bulan lalu ke "hari ini".
        val windowStart = if (fromMs <= 0L) {
            UsageSessionMath.dayStartMs(nowMs, zone)
        } else {
            fromMs
        }
        if (nowMs <= windowStart) return CollectResult.Recorded(emptyList())

        val events = reader.events(windowStart, nowMs)
        val sessions = UsageSessionMath.sessionsFrom(events, nowMs)
        val slices = UsageSessionMath.slices(sessions, windowStart, nowMs, zone)
            // Aplikasi ini sendiri adalah launcher-nya: waktu anak melihat daftar
            // ikon bukan waktu bermain, dan menghitungnya membuat batas waktu
            // habis hanya karena anak memandangi layar utama.
            .filterNot { it.packageName == selfPackageName }
            .filter { it.durationMs > 0 }

        for (slice in slices) {
            // Dua tujuan, satu sumber: angka lokal untuk launcher (langsung
            // terlihat anak) dan antrian event untuk laporan orang tua.
            // `slice.day` diteruskan apa adanya: sesi lintas tengah malam sudah
            // dipecah, dan potongan kemarin harus tetap tercatat di hari kemarin.
            usageTracker.recordUsage(
                packageName = slice.packageName,
                day = slice.day,
                durationMs = slice.durationMs,
                nowMs = slice.endMs,
            )
            eventRepository.enqueueApp(
                packageName = slice.packageName,
                action = ACTION_SESSION,
                durationMs = slice.durationMs,
                tsEpochMs = slice.endMs,
                // Tanggal lokal ikut dikirim: hanya perangkat yang tahu zona
                // waktunya. Tanpa ini server mengelompokkan laporan dengan
                // tanggal UTC dan pemakaian pagi hari (WIB) tampil di hari
                // kemarin.
                localDay = slice.day,
            )
        }

        // Maju **setelah** pencatatan: bila proses mati di tengah jalan, jendela
        // yang sama dibaca ulang (event bisa terduplikasi, tetapi dedup server
        // lewat `event_id` menanganinya; angka yang hilang tidak bisa dipulihkan).
        cursorStore.setLastPollMs(nowMs)
        CollectResult.Recorded(slices)
    }

    private companion object {
        /**
         * Nilai `app_events.event` untuk potongan pemakaian.
         *
         * Bukan `open`/`close`: satu baris di sini mewakili satu **sesi** dengan
         * durasinya, dan `job_aggregate_usage_daily` menjumlahkan `duration_ms`
         * per paket. Menamainya `open` akan membuat pembaca laporan mengira itu
         * hitungan pembukaan aplikasi.
         */
        const val ACTION_SESSION = "session"
    }
}
