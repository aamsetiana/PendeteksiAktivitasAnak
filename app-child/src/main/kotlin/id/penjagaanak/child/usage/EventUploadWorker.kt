package id.penjagaanak.child.usage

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
import id.penjagaanak.core.data.repository.EventUploadResult
import id.penjagaanak.core.data.repository.EventUploader
import java.util.concurrent.TimeUnit

/**
 * Mengirim antrian event ke server secara berkala (FR-04 AC2: < 5 menit).
 *
 * **Mengapa worker terpisah dari [id.penjagaanak.child.service.MonitorService]:**
 * layanan pemantau sudah mengirim tiap putaran, tetapi layanan bisa dimatikan
 * sistem pada merek yang agresif (Xiaomi/Oppo/Vivo). Worker ini adalah jaring
 * pengaman: begitu sistem memberi kesempatan berjalan, antrian yang menumpuk
 * dikirim — tanpa perlu menunggu anak membuka launcher.
 *
 * Jeda 15 menit adalah batas minimum WorkManager. Itu **tidak** memenuhi target
 * "< 5 menit" sendirian; target itu dipenuhi oleh layanan pemantau yang berjalan
 * tiap 60 detik. Worker ini menutup celah saat layanan mati.
 */
class EventUploadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface UploadEntryPoint {
        fun eventUploader(): EventUploader
    }

    override suspend fun doWork(): Result {
        val uploader = EntryPointAccessors
            .fromApplication(applicationContext, UploadEntryPoint::class.java)
            .eventUploader()

        return when (uploader.uploadPending()) {
            // Terkirim atau tidak ada yang perlu dikirim: selesai.
            is EventUploadResult.Sent, EventUploadResult.Empty -> Result.success()

            // Belum pairing: mengulang tidak akan berhasil sampai orang tua
            // menghubungkan HP ini.
            EventUploadResult.NotPaired -> Result.success()

            // Tidak ada jaringan: coba lagi dengan backoff. Event tetap di antrian.
            EventUploadResult.Offline -> Result.retry()

            // Token ditolak: mengulang hanya menghasilkan 401 berulang.
            EventUploadResult.Rejected -> Result.success()
        }
    }

    companion object {
        const val WORK_NAME = "penjaga-event-upload"

        private const val INTERVAL_MINUTES = 15L

        /** Jadwalkan pengiriman berkala; aman dipanggil berkali-kali. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<EventUploadWorker>(
                INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
