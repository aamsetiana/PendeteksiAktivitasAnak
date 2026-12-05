package id.penjagaanak.child.heartbeat

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.heartbeat.DeviceHeartbeat
import id.penjagaanak.core.data.heartbeat.HeartbeatResult
import java.util.concurrent.TimeUnit

/**
 * Lapor diri berkala dari HP anak, juga saat launcher tidak terbuka.
 *
 * **Mengapa perlu worker terpisah:** launcher sudah mengirim laporan selama ia
 * tampil, tetapi anak menghabiskan sebagian besar waktu di dalam aplikasi lain —
 * justru saat itulah server paling perlu tahu perangkatnya masih hidup. Tanpa
 * laporan, `last_seen` membeku dan cron server (`0004_cron_jobs.sql`) menandai
 * perangkat yang hidup sebagai offline, sehingga orang tua menerima peringatan
 * palsu bahwa perlindungan berhenti.
 *
 * Worker ini **tidak** menegakkan aturan apa pun; ia hanya melapor. Penegakan
 * tetap di launcher (Fase 2) dan `AccessibilityService` (Fase 4).
 */
class HeartbeatWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface HeartbeatEntryPoint {
        fun deviceHeartbeat(): DeviceHeartbeat
    }

    override suspend fun doWork(): Result {
        val heartbeat = EntryPointAccessors
            .fromApplication(applicationContext, HeartbeatEntryPoint::class.java)
            .deviceHeartbeat()

        return when (heartbeat.send()) {
            // Terkirim atau sengaja dilewati (laporan terakhir masih baru): tidak
            // ada yang perlu diulang.
            is HeartbeatResult.Sent, HeartbeatResult.Throttled -> Result.success()

            // Belum pairing: mengulang tidak akan berhasil sampai orang tua
            // menghubungkan HP ini. Worker dijadwalkan ulang saat itu terjadi.
            HeartbeatResult.NotPaired -> Result.success()

            // Tidak ada jaringan: coba lagi nanti dengan backoff.
            HeartbeatResult.Offline -> Result.retry()

            // Token ditolak: perangkat memang tidak terhubung lagi. Mengulang
            // hanya menghasilkan 401 berulang; launcher yang memberi tahu anak.
            HeartbeatResult.Rejected -> Result.success()
        }
    }

    companion object {
        /**
         * Nama pekerjaan tunggal.
         *
         * Dipakai [ExistingPeriodicWorkPolicy.KEEP] agar penjadwalan berulang
         * (mis. setiap aplikasi dibuka) tidak menumpuk banyak pekerjaan.
         */
        const val WORK_NAME = "penjaga-heartbeat"

        /**
         * Jeda antar-laporan.
         *
         * 15 menit = batas minimum WorkManager untuk pekerjaan berkala, dan masih
         * jauh di bawah ambang offline server (45 menit). Nilai yang lebih kecil
         * akan ditolak sistem.
         */
        private const val INTERVAL_MINUTES = 15L

        /**
         * Jeda sebelum laporan pertama dari worker.
         *
         * Worker dijadwalkan tepat saat pairing selesai. Tanpa jeda, ia langsung
         * melapor **sebelum** launcher sempat menyimpan aturan pertama, sehingga
         * laporan berbunyi "0 aturan, perlindungan mati" padahal aturan baru saja
         * diterapkan — dan karena laporan dibatasi 10 menit, angka salah itu
         * bertahan di HP orang tua. Terlihat di emulator: `ok=False v=0` tepat
         * setelah pairing berhasil.
         *
         * Satu interval penuh tidak membuat perangkat tampak offline: pairing
         * sendiri sudah mencatat `last_seen`, dan launcher melapor dalam hitungan
         * detik setelah aturan dimuat.
         */
        private const val INITIAL_DELAY_MINUTES = INTERVAL_MINUTES

        /** Jadwalkan laporan berkala; aman dipanggil berkali-kali. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HeartbeatWorker>(
                INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            ).setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** Hentikan laporan (mis. setelah hubungan dicabut). */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
