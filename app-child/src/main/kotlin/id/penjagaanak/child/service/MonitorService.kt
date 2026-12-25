package id.penjagaanak.child.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import id.penjagaanak.child.MainActivity
import id.penjagaanak.child.R
import id.penjagaanak.child.usage.CollectResult
import id.penjagaanak.child.usage.UsageStatsCollector
import id.penjagaanak.core.data.pairing.ChildPairingRepository
import id.penjagaanak.core.data.repository.EventUploader
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Layanan latar depan yang mencatat pemakaian HP anak.
 *
 * **Mengapa perlu layanan, bukan hanya launcher:** launcher hanya hidup saat
 * anak berada di layar utama. Selama anak di dalam aplikasi lain, tidak ada yang
 * membaca `UsageStatsManager` — dan justru di situlah pemakaian sebenarnya
 * terjadi. Tanpa layanan ini "waktu bermain terpakai" hanya menghitung ketukan
 * ikon, batas waktu tidak pernah tercapai, dan laporan orang tua kosong.
 *
 * **Mengapa latar depan (notifikasi tetap):** RANCANGAN §3.1 mewajibkannya, dan
 * prinsip transparansi (`RANCANGAN` §1.3) melarang penyembunyian: anak berhak
 * tahu HP-nya sedang dijaga. Notifikasi ini juga yang membuat sistem tidak
 * membekukan layanan saat perangkat sibuk.
 *
 * Yang dilakukan tiap putaran: baca pemakaian baru → catat ke `daily_usage` +
 * antrian event → kirim antrian ke server. Yang **tidak** dilakukan: memblokir
 * aplikasi (itu tugas launcher sekarang dan `AccessibilityService` di Fase 4).
 */
@AndroidEntryPoint
class MonitorService : Service() {

    @Inject
    lateinit var collector: UsageStatsCollector

    @Inject
    lateinit var uploader: EventUploader

    @Inject
    lateinit var pairingRepository: ChildPairingRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // `startForeground` harus dipanggil dalam beberapa detik setelah
        // `startForegroundService`, atau sistem melempar `ForegroundServiceDidNotStartInTimeException`.
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // START_STICKY: bila sistem membunuh layanan karena memori, ia dijalankan
        // kembali tanpa perlu intent. Tanpa ini pencatatan berhenti diam-diam
        // sampai anak membuka launcher lagi.
        startLoopIfNeeded()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun startLoopIfNeeded() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                runCatching { pollOnce() }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    /**
     * Satu putaran: catat pemakaian, lalu kirim antrian event.
     *
     * Urutan ini penting. Mengirim lebih dulu berarti event yang baru dibaca
     * menunggu putaran berikutnya; mencatat lebih dulu membuat laporan orang tua
     * memuat aktivitas paling baru.
     */
    private suspend fun pollOnce() {
        if (!pairingRepository.isPaired()) {
            // Perangkat tidak terhubung ke akun orang tua: tidak ada yang boleh
            // dikirim, dan tidak ada aturan yang perlu ditegakkan. Layanan berhenti
            // sendiri agar tidak menjadi proses tanpa guna.
            stopSelf()
            return
        }

        val result = collector.collect()
        if (result is CollectResult.NoPermission) {
            // Tanpa izin, angka pemakaian tidak diketahui. Layanan tetap hidup
            // supaya begitu izin diberikan, pencatatan langsung jalan — tetapi
            // notifikasi menyebut keadaannya apa adanya, bukan "aktif".
            updateNotification(permissionMissing = true)
            return
        }

        updateNotification(permissionMissing = false)
        uploader.uploadPending()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.monitor_channel_name),
            // LOW: notifikasi tetap ada (syarat layanan latar depan) tetapi tidak
            // berbunyi atau bergetar. Anak tidak boleh terganggu olehnya.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.monitor_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundCompat() {
        val notification = buildNotification(permissionMissing = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(permissionMissing: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(permissionMissing)) }
    }

    private fun buildNotification(permissionMissing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        // Isi notifikasi menyebut keadaan yang sebenarnya. Menulis "aktif"
        // padahal izin Akses penggunaan belum ada adalah klaim kosong (Larangan L8).
        val text = if (permissionMissing) {
            getString(R.string.monitor_notification_no_permission)
        } else {
            getString(R.string.monitor_notification_text)
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_monitor)
            .setContentTitle(getString(R.string.monitor_notification_title))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "penjaga-monitor"
        private const val NOTIFICATION_ID = 1001

        /**
         * Jeda antar-pembacaan pemakaian.
         *
         * 60 detik: cukup rapat agar batas waktu terasa adil bagi anak (blokir
         * paling lambat satu menit setelah batas tercapai), cukup longgar agar
         * tidak membangunkan CPU terus-menerus (NFR-05: < 5% baterai/24 jam).
         */
        const val POLL_INTERVAL_MS: Long = 60_000L

        /** Jalankan layanan; aman dipanggil berulang. */
        fun start(context: Context) {
            val intent = Intent(context, MonitorService::class.java)
            runCatching {
                // `minSdk = 26`, jadi `startForegroundService` selalu tersedia;
                // tanpa itu layanan bisa dibunuh sistem sebelum sempat berjalan.
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}
