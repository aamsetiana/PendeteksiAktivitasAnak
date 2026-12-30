package id.penjagaanak.child.filter

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Pekerja periodik mingguan untuk memperbarui daftar domain blocklist lokal dari
 * CDN statis (`RANCANGAN.md` §3.3, `ADR/005-dns-web-filter.md`).
 *
 * Aman dijalankan meski sumber CDN belum dikonfigurasi: [BlocklistRepository.sync]
 * mengembalikan `SourceNotConfigured` tanpa melakukan permintaan jaringan.
 */
class BlocklistSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BlocklistEntryPoint {
        fun blocklistRepository(): BlocklistRepository
    }

    override suspend fun doWork(): Result {
        val repository = EntryPointAccessors
            .fromApplication(applicationContext, BlocklistEntryPoint::class.java)
            .blocklistRepository()

        repository.loadInitial()
        return when (repository.sync()) {
            is BlocklistSyncResult.Updated,
            BlocklistSyncResult.NotModified,
            BlocklistSyncResult.SourceNotConfigured,
            is BlocklistSyncResult.Rejected,
            -> Result.success()

            BlocklistSyncResult.NetworkError -> Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "penjaga-blocklist-sync"
        private const val INTERVAL_DAYS = 7L

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<BlocklistSyncWorker>(
                INTERVAL_DAYS,
                TimeUnit.DAYS,
            ).setConstraints(constraints).build()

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
