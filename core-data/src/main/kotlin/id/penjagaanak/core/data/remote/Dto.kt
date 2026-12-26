package id.penjagaanak.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTO kontrak API (lihat API.md). Jangan ubah tanpa memperbarui API.md.

@Serializable
data class DeviceInfo(
    val model: String,
    @SerialName("agent_version") val agentVersion: String,
    val android: Int,
)

@Serializable
data class PairRedeemRequest(val code: String, val device: DeviceInfo)

@Serializable
data class PairRedeemResponse(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_token") val deviceToken: String,
    @SerialName("child_id") val childId: String,
    @SerialName("policy_version") val policyVersion: Int,
    /**
     * Refresh token perangkat, bila server mengirimnya.
     *
     * Token dari `pair-redeem` adalah *access token* Supabase yang berumur ±1 jam.
     * Tanpa refresh token, HP anak kehilangan akses aturan setelah satu jam dan
     * diam-diam memakai simpanan terakhir. `null` = server versi lama belum
     * mengirimnya; perangkat lalu meminta pairing ulang saat token mati.
     */
    @SerialName("refresh_token") val refreshToken: String? = null,
    /** Umur access token dalam detik, bila diketahui. */
    @SerialName("expires_in") val expiresInSeconds: Long? = null,
)

@Serializable
data class EventItem(
    @SerialName("event_id") val eventId: String,
    val ts: String,
    val type: String,
    /**
     * Nama paket untuk `type = "app"`.
     *
     * Dikirim sebagai `package_name` karena itulah nama yang dibaca Edge Function
     * `events-batch` dan kolom `app_events.package_name`. Sebelumnya field ini
     * terserialisasi sebagai `packageName` sehingga server menerima `undefined`
     * dan insert gagal — event tidak pernah sampai.
     */
    @SerialName("package_name") val packageName: String? = null,
    val domain: String? = null,
    val action: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    /**
     * Tanggal lokal perangkat (`YYYY-MM-DD`) saat event terjadi.
     *
     * Dikirim agar server mengelompokkan laporan memakai hari **anak**, bukan
     * tanggal UTC. Tanpa ini pemakaian 00:00–07:00 WIB tercatat di hari kemarin.
     * `null` untuk event lama yang belum punya tanggal lokal; server memakai
     * perkiraan tanggal UTC.
     */
    @SerialName("local_day") val localDay: String? = null,
)

@Serializable
data class EventsBatchRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("policy_version") val policyVersion: Int,
    val events: List<EventItem>,
)

@Serializable
data class EventsBatchResponse(
    val accepted: Int,
    val duplicates: Int,
    @SerialName("policy_version") val policyVersion: Int,
)

@Serializable
data class HeartbeatRequest(
    @SerialName("device_id") val deviceId: String,
    /**
     * Persentase baterai, `null` bila sistem tidak melaporkannya.
     *
     * Server menyimpannya sebagai `null` (API.md §3). Mengirim `0` atau `100`
     * sebagai pengganti akan tampil di HP orang tua sebagai angka nyata padahal
     * karangan (Larangan L8). Dengan `explicitNulls = false`, field ini hilang
     * dari JSON dan server memakai `?? null`.
     */
    @SerialName("battery_pct") val batteryPct: Int?,
    @SerialName("protection_ok") val protectionOk: Boolean,
    @SerialName("agent_version") val agentVersion: String,
    @SerialName("applied_policy_version") val appliedPolicyVersion: Int,
)

@Serializable
data class HeartbeatResponse(@SerialName("policy_version") val policyVersion: Int)
