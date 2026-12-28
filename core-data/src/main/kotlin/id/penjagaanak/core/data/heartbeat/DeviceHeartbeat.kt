package id.penjagaanak.core.data.heartbeat

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.HeartbeatRequest
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Hasil satu kali lapor diri. */
sealed interface HeartbeatResult {
    /** Server menerima; [policyVersion] versi aturan terkini di server. */
    data class Sent(val policyVersion: Int) : HeartbeatResult

    /** Belum pairing — tidak ada identitas perangkat untuk dilaporkan. */
    data object NotPaired : HeartbeatResult

    /** Tidak ada jaringan. Laporan **tidak** dianggap terkirim. */
    data object Offline : HeartbeatResult

    /** Ditolak server (mis. token perangkat tidak berlaku lagi). */
    data object Rejected : HeartbeatResult

    /**
     * Dilewati karena laporan terakhir masih cukup baru.
     *
     * Bukan kegagalan: launcher memanggil lapor diri tiap beberapa detik, sedangkan
     * server hanya perlu tahu perangkat masih hidup setiap beberapa menit.
     */
    data object Throttled : HeartbeatResult
}

/**
 * Lapor diri berkala dari HP anak.
 *
 * **Mengapa perlu:** tanpa laporan, `last_seen` di server hanya terisi sekali saat
 * pairing lalu membeku. Cron server memakai kolom itu untuk menandai perangkat
 * offline (`0004_cron_jobs.sql`), jadi perangkat yang sebenarnya hidup bisa
 * dianggap mati — atau sebaliknya, HP yang sudah lama tidak dipakai tampak aktif.
 * Orang tua juga butuh `protection_ok` untuk tahu apakah perlindungan masih
 * berjalan.
 *
 * Prinsip: **jangan mengarang angka**. Baterai yang tidak terbaca dikirim `null`
 * (server menyimpannya sebagai `null`), bukan `0` atau `100`.
 */
interface DeviceHeartbeat {
    /**
     * Kirim satu laporan. Tidak pernah melempar; kegagalan jadi nilai balik.
     *
     * Versi aturan yang dilaporkan **dibaca sendiri** dari snapshot aturan yang
     * tersimpan — bukan dari argumen pemanggil. Angka yang dikirim dengan cara itu
     * selalu mencerminkan aturan yang benar-benar diterapkan di perangkat ini.
     */
    suspend fun send(): HeartbeatResult

    companion object {
        /**
         * Jeda minimum antar-laporan.
         *
         * Launcher menarik aturan tiap 5 detik; mengirim laporan sesering itu hanya
         * membebani server tanpa menambah informasi. 10 menit masih jauh di bawah
         * ambang offline server (45 menit di `0004_cron_jobs.sql`), jadi perangkat
         * yang hidup tidak akan pernah ditandai mati.
         */
        const val MIN_INTERVAL_MS: Long = 10 * 60_000L
    }
}

/**
 * Keadaan perangkat yang dilaporkan ke server.
 *
 * Dipisah dari [DefaultDeviceHeartbeat] supaya logika "kapan melapor dan apa yang
 * dikirim" bisa diuji tanpa Android. Nilai `null` berarti **tidak terbaca** dan
 * harus tetap `null` — bukan ditebak.
 */
interface DeviceStatusSource {
    /** Persentase baterai 0..100, atau `null` bila sistem tidak melaporkannya. */
    fun batteryPercent(): Int?

    /** Versi aplikasi yang sedang berjalan. */
    fun agentVersion(): String

    /**
     * Izin **Akses penggunaan** masih diberikan?
     *
     * Wajib: tanpa izin ini durasi pemakaian tidak bisa dibaca, sehingga batas
     * waktu tidak bisa ditegakkan sama sekali. Dicabut = perlindungan bocor,
     * bukan sekadar tidak nyaman.
     */
    fun usageAccessGranted(): Boolean

    /**
     * Notifikasi aplikasi masih diizinkan?
     *
     * Layanan latar depan wajib terlihat oleh anak (`RANCANGAN` §1.3). Bila
     * notifikasinya dimatikan, pencatatan mungkin masih jalan — tetapi anak tidak
     * bisa tahu HP-nya sedang dijaga, jadi perlindungan tidak utuh.
     */
    fun notificationsEnabled(): Boolean
}

@Singleton
class AndroidDeviceStatusSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceStatusSource {

    override fun batteryPercent(): Int? = runCatching {
        // `registerReceiver(null, …)` hanya membaca siaran melekat; tidak ada
        // receiver yang benar-benar didaftarkan.
        val intent: Intent? = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level < 0 || scale <= 0) return null
        (level * 100 / scale).coerceIn(0, 100)
    }.getOrNull()

    override fun agentVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: TIDAK_DIKETAHUI

    /**
     * Sama dengan pemeriksaan di layar onboarding (`AndroidPermissionChecker`):
     * izin ini dibaca dari `AppOpsManager`, bukan dari `checkSelfPermission`.
     *
     * Mengembalikan `false` bila sistem tidak bisa ditanya: "tidak tahu" tidak
     * boleh dilaporkan sebagai "aman".
     */
    override fun usageAccessGranted(): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    override fun notificationsEnabled(): Boolean = runCatching {
        // Di bawah Android 13 tidak ada izin notifikasi runtime, jadi
        // mengembalikan `false` di sana akan melaporkan izin yang tidak ada.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        manager.areNotificationsEnabled()
    }.getOrDefault(false)

    companion object {
        const val TIDAK_DIKETAHUI = "tidak diketahui"
    }
}

@Singleton
class DefaultDeviceHeartbeat @Inject constructor(
    private val api: ChildApi,
    private val sessionStore: DeviceSessionStore,
    private val snapshotDao: PolicySnapshotDao,
    private val tokenRefresher: DeviceTokenRefresher,
    private val status: DeviceStatusSource,
) : DeviceHeartbeat {

    /** Waktu laporan terakhir yang **diterima server** (epoch ms); `0` = belum pernah. */
    @Volatile
    private var lastSentAtEpochMs: Long = 0L

    /**
     * Pengunci satu laporan.
     *
     * Launcher memicu laporan dari beberapa jalur sekaligus (muat awal, resume,
     * polling). Tanpa kunci, dua panggilan bisa sama-sama lolos pemeriksaan jeda
     * sebelum yang pertama selesai — dan server menerima laporan ganda.
     */
    private val sendMutex = Mutex()

    override suspend fun send(): HeartbeatResult = sendMutex.withLock {
        sendLocked()
    }

    private suspend fun sendLocked(): HeartbeatResult {
        val session = sessionStore.session() ?: return HeartbeatResult.NotPaired
        val deviceId = session.deviceId ?: return HeartbeatResult.NotPaired
        val childId = session.childId ?: return HeartbeatResult.NotPaired

        val now = System.currentTimeMillis()
        if (lastSentAtEpochMs > 0L && now - lastSentAtEpochMs < DeviceHeartbeat.MIN_INTERVAL_MS) {
            return HeartbeatResult.Throttled
        }

        // Token perangkat berumur ±1 jam. Laporan bisa dikirim dari worker saat
        // launcher tidak terbuka, sehingga tidak ada yang menyegarkan token lebih
        // dulu. Tanpa ini, laporan pertama setelah satu jam dijawab 401 dan server
        // mengira perangkat sudah mati.
        if (!tokenRefresher.refreshIfNeeded()) {
            return HeartbeatResult.Rejected
        }

        // Versi aturan yang benar-benar diterapkan: dibaca dari snapshot yang
        // tersimpan. `0` berarti belum pernah ada aturan dari server — dikirim apa
        // adanya, bukan dinaikkan agar terlihat sehat.
        val appliedVersion = runCatching { snapshotDao.get(childId)?.version }.getOrNull() ?: 0

        // Perlindungan hanya "ok" bila aturan orang tua **dan** izin yang
        // dibutuhkan masih ada. Aturan yang tersimpan tidak berguna bila izin
        // Akses penggunaan sudah dicabut: durasi pemakaian tidak bisa dibaca,
        // batas waktu tidak pernah tercapai, dan anak bebas memakai HP. Notifikasi
        // layanan latar depan adalah janji transparansi (RANCANGAN §1.4 no. 3) —
        // tanpa itu anak tidak bisa tahu HP-nya sedang dijaga.
        //
        // Semua syarat diperiksa di perangkat, bukan diasumsikan: "tidak tahu"
        // (izin tidak bisa ditanya) dilaporkan sebagai `false`, bukan `true`.
        val izinUtuh = status.usageAccessGranted() && status.notificationsEnabled()
        val protectionOk = appliedVersion > 0 && izinUtuh

        return try {
            val response = api.heartbeat(
                HeartbeatRequest(
                    deviceId = deviceId,
                    // `null` bila baterai tidak terbaca: lebih baik "tidak diketahui"
                    // daripada angka karangan yang tampil sebagai data nyata.
                    batteryPct = status.batteryPercent(),
                    protectionOk = protectionOk,
                    agentVersion = status.agentVersion(),
                    appliedPolicyVersion = appliedVersion,
                ),
            )
            lastSentAtEpochMs = now
            HeartbeatResult.Sent(response.policyVersion)
        } catch (e: IOException) {
            HeartbeatResult.Offline
        } catch (e: retrofit2.HttpException) {
            HeartbeatResult.Rejected
        } catch (e: Exception) {
            HeartbeatResult.Rejected
        }
    }

}
