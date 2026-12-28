package id.penjagaanak.core.data.home

import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.remote.AccessRequestItem
import id.penjagaanak.core.data.remote.DailyReportDay
import id.penjagaanak.core.data.remote.DecisionRequest
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** Hasil pemuatan data Beranda — membedakan "belum ada data" dari "gagal memuat". */
sealed interface LoadResult<out T> {
    data class Success<T>(val data: T) : LoadResult<T>

    /** Tidak ada koneksi / server menolak. Ditampilkan sebagai galat, bukan data kosong. */
    data class Failure(val message: String) : LoadResult<Nothing>
}

/** Satu permintaan izin yang menunggu keputusan orang tua (FR-07). */
data class PendingRequest(
    val id: String,
    val targetType: String,
    val target: String,
    val reason: String?,
)

/**
 * Permintaan yang menyangkut **satu aplikasi**.
 *
 * Tab Aplikasi hanya menampilkan ini: permintaan domain (`target_type = domain`)
 * dan tambahan waktu (`time`) bukan aturan aplikasi, dan menampilkannya di sana
 * akan membuat orang tua mengira sedang mengatur aplikasi.
 *
 * Perbandingan dibuat tidak peka huruf besar/kecil dan spasi karena nilai ini
 * datang dari server, bukan dari kode yang kita kendalikan.
 */
fun List<PendingRequest>.appRequests(): List<PendingRequest> =
    filter { it.targetType.trim().equals("app", ignoreCase = true) }

/** Pemakaian satu aplikasi dalam sehari. */
data class AppUsage(
    val packageName: String,
    val totalMs: Long,
)

/**
 * Keadaan HP anak menurut server.
 *
 * Kedua nilai boleh `null` — artinya **tidak diketahui**, bukan nol. Server versi
 * lama belum mengirim field ini, dan menebaknya membuat aplikasi menampilkan klaim
 * yang belum tentu benar (Larangan L8).
 */
data class ChildDeviceStatus(
    /** Jumlah HP anak yang sudah pairing. */
    val deviceCount: Int?,
    /**
     * Waktu laporan terakhir dari HP anak (ISO-8601), `null` bila belum pernah.
     *
     * Diperbarui oleh heartbeat perangkat. **Bukan** "terakhir terlihat": aplikasi
     * ini tidak memantau layar anak (`ADR-008`).
     */
    val lastSeenAt: String?,
    /**
     * Klaim perangkat bahwa perlindungan masih utuh (aturan diterapkan + izin
     * Akses penggunaan & notifikasi masih ada).
     *
     * `null` = belum diketahui (belum ada perangkat melapor / server versi lama).
     * **Jangan** dianggap `true`: klaim kosong adalah Larangan L8.
     */
    val protectionOk: Boolean? = null,
)

/** Ringkasan aktivitas anak hari ini. `null` = belum ada data. */
data class DailyActivity(
    val totalMs: Long,
    val byApp: List<AppUsage>,
)

/**
 * Sumber data Beranda orang tua.
 *
 * Sengaja **tidak** menyediakan data contoh: bila server tidak dapat dihubungi,
 * kembalikan [LoadResult.Failure] (Larangan L8).
 */
interface HomeRepository {
    /** Profil lokal (nama panggilan + anak). */
    val profile: Flow<id.penjagaanak.core.data.local.ParentProfile>

    suspend fun pendingRequests(): LoadResult<List<PendingRequest>>

    suspend fun dailyActivity(childId: String, day: String): LoadResult<DailyActivity?>

    /**
     * Keadaan HP anak menurut server.
     *
     * Dipakai kartu status di Beranda: "terlindungi" hanya boleh ditampilkan bila
     * ada perangkat yang benar-benar menjalankan aturan. `Success(null)` = server
     * tidak mengenal profil ini; field `null` di dalamnya = server belum mengirim
     * informasi tersebut (versi lama) — jangan dianggap nol.
     */
    suspend fun deviceStatus(childId: String): LoadResult<ChildDeviceStatus?>

    suspend fun decide(requestId: String, approve: Boolean, grantMinutes: Int?): LoadResult<Unit>
}

@Singleton
class DefaultHomeRepository @Inject constructor(
    private val api: ParentApi,
    private val profileStore: ProfileStore,
) : HomeRepository {

    override val profile: Flow<id.penjagaanak.core.data.local.ParentProfile> =
        flow { emitAll(profileStore.profile) }

    override suspend fun pendingRequests(): LoadResult<List<PendingRequest>> =
        runCatching { api.accessRequests("pending") }
            .fold(
                onSuccess = { response ->
                    LoadResult.Success(response.items.map { it.toPending() })
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )

    override suspend fun dailyActivity(childId: String, day: String): LoadResult<DailyActivity?> =
        runCatching { api.dailyReport(childId = childId, from = day, to = day) }
            .fold(
                onSuccess = { response ->
                    LoadResult.Success(response.days.firstOrNull()?.toActivity())
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )

    override suspend fun deviceStatus(childId: String): LoadResult<ChildDeviceStatus?> =
        runCatching { api.children() }
            .fold(
                onSuccess = { response ->
                    // `null` diteruskan apa adanya: server versi lama tidak mengirim
                    // `device_count`, dan menebaknya nol akan menampilkan "belum
                    // terhubung" untuk perangkat yang sebenarnya sudah terhubung.
                    LoadResult.Success(
                        response.children.firstOrNull { it.id == childId }?.let {
                            ChildDeviceStatus(
                                deviceCount = it.deviceCount,
                                lastSeenAt = it.lastSeenAt,
                                protectionOk = it.protectionOk,
                            )
                        },
                    )
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )

    override suspend fun decide(requestId: String, approve: Boolean, grantMinutes: Int?): LoadResult<Unit> =
        runCatching {
            api.decide(
                id = requestId,
                body = DecisionRequest(
                    decision = if (approve) "approve" else "reject",
                    grantMinutes = if (approve) grantMinutes else null,
                ),
            )
        }.fold(
            onSuccess = { LoadResult.Success(Unit) },
            onFailure = { LoadResult.Failure(it.toReadableMessage()) },
        )

    private fun AccessRequestItem.toPending() = PendingRequest(
        id = id,
        targetType = targetType,
        target = target,
        reason = reason,
    )

    private fun DailyReportDay.toActivity(): DailyActivity? {
        if (totalMs <= 0 && byPackage.isEmpty()) return null
        return DailyActivity(
            totalMs = totalMs,
            byApp = byPackage.map { AppUsage(it.packageName, it.totalMs) },
        )
    }
}

/** Pesan galat ramah pengguna — tidak membocorkan detail teknis (SECURITY-PRIVACY.md). */
internal fun Throwable.toReadableMessage(): String = when (this) {
    is java.io.IOException -> "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
    else -> "Data belum dapat dimuat. Coba lagi nanti."
}
