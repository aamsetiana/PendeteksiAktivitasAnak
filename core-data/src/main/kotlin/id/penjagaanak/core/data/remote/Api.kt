package id.penjagaanak.core.data.remote

import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

/** Kontrak endpoint perangkat anak (lihat API.md). */
interface ChildApi {
    @POST("pair/redeem")
    suspend fun redeem(@Body body: PairRedeemRequest): PairRedeemResponse

    @GET("policy")
    suspend fun policy(@Query("since") since: Int): PolicyResponse

    @POST("events/batch")
    suspend fun sendEvents(@Body body: EventsBatchRequest): EventsBatchResponse

    @POST("heartbeat")
    suspend fun heartbeat(@Body body: HeartbeatRequest): HeartbeatResponse

    /** Minta tambahan waktu (FR-07). */
    @POST("access-requests")
    suspend fun requestAccess(@Body body: AccessRequestCreate): AccessRequestCreated
}

@kotlinx.serialization.Serializable
data class AccessRequestCreate(
    @kotlinx.serialization.SerialName("child_id") val childId: String,
    /**
     * `app` | `domain` | `time`.
     *
     * `time` untuk "minta tambahan waktu bermain" — bukan aplikasi tertentu.
     * Memakai `app` untuk permintaan itu akan membuat server menulis baris
     * `app_rules` berisi "waktu-bermain" yang tidak cocok dengan paket apa pun.
     */
    @kotlinx.serialization.SerialName("target_type") val targetType: String = "app",
    val target: String,
    val reason: String? = null,
)

@kotlinx.serialization.Serializable
data class AccessRequestCreated(
    @kotlinx.serialization.SerialName("request_id") val requestId: String,
    val status: String,
    @kotlinx.serialization.SerialName("expires_at") val expiresAt: String? = null,
)

/** Kontrak endpoint orang tua. */
interface ParentApi {
    /** Daftar profil anak milik akun ini (API.md §1). */
    @GET("children")
    suspend fun children(): ChildrenResponse

    /** Buat profil anak; keluarga dibuat otomatis bila belum ada. */
    @POST("children")
    suspend fun createChild(@Body body: CreateChildRequest): ChildDto

    @POST("pair/create")
    suspend fun createPairing(@Body body: PairCreateRequest): PairCreateResponse

    @GET("access-requests")
    suspend fun accessRequests(@Query("status") status: String = "pending"): AccessRequestsResponse

    @POST("access-requests/{id}/decision")
    suspend fun decide(
        @retrofit2.http.Path("id") id: String,
        @Body body: DecisionRequest,
    ): DecisionResponse

    @GET("reports/daily")
    suspend fun dailyReport(
        @Query("child_id") childId: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): DailyReportResponse

    /**
     * Snapshot aturan terkini untuk satu anak (API.md §2).
     *
     * `since = 0` memaksa server mengembalikan isi lengkap. Orang tua tidak perlu
     * versi: aplikasi hanya menampilkan, bukan menegakkan aturan.
     */
    @GET("policy")
    suspend fun policy(
        @Query("child_id") childId: String,
        @Query("since") since: Int = 0,
    ): PolicyResponse

    /**
     * Simpan aturan aplikasi (API.md §2, `PUT /policy/app-rules`).
     *
     * Mengirim **satu paket** hanya untuk aplikasi yang diubah — bukan seluruh
     * daftar — agar perubahan tidak saling menimpa bila dua orang tua membuka
     * layar bersamaan.
     */
    @PUT("policy/app-rules")
    suspend fun upsertAppRule(
        @Query("child_id") childId: String,
        @Body rules: List<AppRuleUpdate>,
    ): PolicyVersionResponse

    /**
     * Atur batas pemakaian **total semua aplikasi** per hari (API.md §2,
     * `PUT /policy/daily-limit`).
     *
     * `daily_limit_min = null` menghapus batas total. Nilai tidak dikirim
     * (`explicitNulls = false`) berarti "hapus batas", bukan "pertahankan".
     */
    @PUT("policy/daily-limit")
    suspend fun setDailyLimit(
        @Query("child_id") childId: String,
        @Body body: DailyLimitUpdate,
    ): PolicyVersionResponse

    /**
     * Buat jadwal baru (API.md §2, `POST /schedules?child_id=`).
     *
     * Mengembalikan `id` jadwal yang dibuat supaya klien bisa langsung
     * menyalakan/mematikan atau menghapusnya tanpa memuat ulang seluruh aturan.
     */
    @POST("schedules")
    suspend fun createSchedule(
        @Query("child_id") childId: String,
        @Body body: ScheduleUpdate,
    ): ScheduleWriteResponse

    /**
     * Ganti seluruh isi satu jadwal (API.md §2, `PUT /schedules/{id}`).
     *
     * Keadaan lengkap, termasuk `enabled` — mengirim sebagian membuat dua orang
     * tua yang membuka layar bersamaan bisa saling menimpa isi jadwal.
     */
    @PUT("schedules/{id}")
    suspend fun updateSchedule(
        @retrofit2.http.Path("id") id: String,
        @Body body: ScheduleUpdate,
    ): ScheduleWriteResponse

    /** Hapus satu jadwal (API.md §2, `DELETE /schedules/{id}`). */
    @DELETE("schedules/{id}")
    suspend fun deleteSchedule(
        @retrofit2.http.Path("id") id: String,
    ): ScheduleWriteResponse

    /**
     * Riwayat persetujuan kebijakan privasi akun ini (API.md §6a).
     *
     * Dipakai tab "Privasi & persetujuan": orang tua berhak melihat apa yang
     * sudah ia setujui dan kapan.
     */
    @GET("privacy-consent")
    suspend fun consentStatus(): ConsentStatusResponse

    /**
     * Catat persetujuan kebijakan privasi (FR-01 AC2).
     *
     * Versi dikirim dari klien — versi teks yang **benar-benar dibaca** orang
     * tua. Server tidak boleh menaikkannya sendiri ke versi terbaru.
     */
    @POST("privacy-consent")
    suspend fun recordConsent(@Body body: ConsentRequest): ConsentRecordResponse

    /**
     * Ekspor seluruh data anak (FR-15 AC1, API.md §6b).
     *
     * Dikembalikan sebagai teks mentah, bukan DTO: berkas ekspor harus memuat
     * **semua** yang dikirim server. DTO dengan `ignoreUnknownKeys` akan
     * membuang field yang belum dikenal aplikasi versi ini — berkas yang tampak
     * lengkap padahal ada yang hilang.
     */
    @GET("child-data")
    suspend fun childDataExport(@Query("child_id") childId: String): ResponseBody

    /**
     * Hapus permanen seluruh data anak (FR-15 AC2).
     *
     * Mengembalikan jumlah baris yang dihapus + berapa akun perangkat yang
     * gagal dihapus, supaya layar bisa menyebut angka sebenarnya (Larangan L8).
     */
    @DELETE("child-data")
    suspend fun deleteChildData(@Query("child_id") childId: String): ChildDataDeleteResponse
}

/** Respons `DELETE /child-data` (API.md §6b). */
@kotlinx.serialization.Serializable
data class ChildDataDeleteResponse(
    /** Jumlah baris terhapus per tabel; nama tabel → jumlah. */
    val deleted: JsonObject = JsonObject(emptyMap()),
    @kotlinx.serialization.SerialName("device_accounts_deleted")
    val deviceAccountsDeleted: Int = 0,
    /**
     * Akun auth perangkat yang gagal dihapus.
     *
     * Bukan nol berarti token perangkat yang sudah bocor masih bisa diperbarui —
     * layar wajib menyebutkannya, bukan mengklaim penghapusan tuntas.
     */
    @kotlinx.serialization.SerialName("device_accounts_failed")
    val deviceAccountsFailed: Int = 0,
)

/** Payload `POST /privacy-consent` (API.md §6a). */
@kotlinx.serialization.Serializable
data class ConsentRequest(
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: String,
)

/** Respons `POST /privacy-consent`. */
@kotlinx.serialization.Serializable
data class ConsentRecordResponse(
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: String,
    @kotlinx.serialization.SerialName("consented_at") val consentedAt: String,
    @kotlinx.serialization.SerialName("current_policy_version") val currentPolicyVersion: String? = null,
)

/** Respons `GET /privacy-consent`. */
@kotlinx.serialization.Serializable
data class ConsentStatusResponse(
    @kotlinx.serialization.SerialName("current_policy_version") val currentPolicyVersion: String? = null,
    val consents: List<ConsentEntry> = emptyList(),
)

/** Satu baris riwayat persetujuan. */
@kotlinx.serialization.Serializable
data class ConsentEntry(
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: String,
    @kotlinx.serialization.SerialName("consented_at") val consentedAt: String,
)

/** Payload tulis jadwal (API.md §2). Keadaan lengkap, bukan tambalan. */
@kotlinx.serialization.Serializable
data class ScheduleUpdate(
    val name: String,
    /** Hari ISO 1..7 (Senin = 1); server membuang duplikat dan mengurutkannya. */
    val days: List<Int>,
    @kotlinx.serialization.SerialName("start_time") val startTime: String,
    @kotlinx.serialization.SerialName("end_time") val endTime: String,
    /** `lock_all` | `allow_only`. */
    val mode: String,
    /** Hanya bermakna untuk `allow_only`; untuk `lock_all` wajib kosong. */
    @kotlinx.serialization.SerialName("allowed_packages") val allowedPackages: List<String> = emptyList(),
    /** `false` = jadwal disimpan tetapi tidak ditegakkan. */
    val enabled: Boolean = true,
)

/** Respons tulis jadwal: `id` jadwal + versi kebijakan setelah perubahan. */
@kotlinx.serialization.Serializable
data class ScheduleWriteResponse(
    val id: String,
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: Int,
)

/** Payload `PUT /policy/daily-limit` (API.md §2). */
@kotlinx.serialization.Serializable
data class DailyLimitUpdate(
    @kotlinx.serialization.SerialName("daily_limit_min") val dailyLimitMin: Int? = null,
)

@kotlinx.serialization.Serializable
data class PolicyVersionResponse(
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: Int,
)

/**
 * Snapshot aturan (API.md §2). Hanya field yang dipakai aplikasi orang tua
 * di Fase 1; sisanya menyusul bersama fitur jadwal & filter web.
 */
@kotlinx.serialization.Serializable
data class AppRuleDto(
    @kotlinx.serialization.SerialName("package_name") val packageName: String,
    @kotlinx.serialization.SerialName("app_label") val appLabel: String? = null,
    val category: String? = null,
    /** `allowed` | `blocked` | `pending` | `limited`. */
    val status: String,
    @kotlinx.serialization.SerialName("daily_limit_min") val dailyLimitMin: Int? = null,
)

@kotlinx.serialization.Serializable
data class CategoryRuleDto(
    val category: String,
    /** `allowed` | `blocked` | `limited`. */
    val status: String,
    @kotlinx.serialization.SerialName("daily_limit_min") val dailyLimitMin: Int? = null,
)

/**
 * Satu perubahan aturan aplikasi yang dikirim ke server.
 *
 * Server menerapkan lewat `upsert` ke `app_rules`, jadi satu paket hanya butuh
 * satu baris. `status = "pending"` berarti "belum diatur" (default allowlist).
 */
@kotlinx.serialization.Serializable
data class AppRuleUpdate(
    @kotlinx.serialization.SerialName("package_name") val packageName: String,
    val status: String,
    @kotlinx.serialization.SerialName("daily_limit_min") val dailyLimitMin: Int? = null,
)

/** Laporan pemakaian harian (API.md §5). */
@kotlinx.serialization.Serializable
data class DailyReportResponse(val days: List<DailyReportDay> = emptyList())

@kotlinx.serialization.Serializable
data class DailyReportDay(
    val day: String,
    @kotlinx.serialization.SerialName("total_ms") val totalMs: Long = 0,
    @kotlinx.serialization.SerialName("by_package") val byPackage: List<PackageUsage> = emptyList(),
)

@kotlinx.serialization.Serializable
data class PackageUsage(
    @kotlinx.serialization.SerialName("package_name") val packageName: String,
    @kotlinx.serialization.SerialName("total_ms") val totalMs: Long,
)

@kotlinx.serialization.Serializable
data class ChildrenResponse(val children: List<ChildDto> = emptyList())

/** Satu profil anak (API.md §1). */
@kotlinx.serialization.Serializable
data class ChildDto(
    val id: String,
    val name: String? = null,
    @kotlinx.serialization.SerialName("birth_year") val birthYear: Int? = null,
    @kotlinx.serialization.SerialName("age_profile") val ageProfile: String? = null,
    /**
     * Jumlah HP anak yang sudah pairing ke profil ini.
     *
     * `null` = server versi lama belum mengirim informasi ini. Dibedakan dari `0`
     * supaya aplikasi tidak menyimpulkan "belum terhubung" hanya karena field-nya
     * belum ada.
     */
    @kotlinx.serialization.SerialName("device_count") val deviceCount: Int? = null,
    /**
     * Waktu laporan terakhir dari HP anak (ISO-8601), `null` bila belum pernah.
     *
     * Diperbarui oleh `POST /heartbeat` dari perangkat. Aplikasi menyebutnya
     * "terakhir melapor", bukan "terakhir terlihat": tidak ada pemantauan layar
     * di aplikasi ini (`ADR-008`).
     */
    @kotlinx.serialization.SerialName("last_seen_at") val lastSeenAt: String? = null,
    /**
     * Klaim **perangkat** bahwa perlindungan masih utuh: aturan orang tua sudah
     * diterapkan dan izin Akses penggunaan + notifikasi masih ada.
     *
     * `null` = belum ada perangkat yang pernah melapor (server versi lama atau
     * belum pairing). Dibedakan dari `false` supaya layar tidak menyimpulkan
     * "tidak terlindungi" dari ketiadaan data.
     */
    @kotlinx.serialization.SerialName("protection_ok") val protectionOk: Boolean? = null,
)

@kotlinx.serialization.Serializable
data class CreateChildRequest(
    val name: String,
    @kotlinx.serialization.SerialName("birth_year") val birthYear: Int? = null,
)

@kotlinx.serialization.Serializable
data class PairCreateRequest(@kotlinx.serialization.SerialName("child_id") val childId: String)

@kotlinx.serialization.Serializable
data class PairCreateResponse(
    val code: String,
    @kotlinx.serialization.SerialName("qr_payload") val qrPayload: String,
    @kotlinx.serialization.SerialName("expires_at") val expiresAt: String,
)

@kotlinx.serialization.Serializable
data class PolicyResponse(
    @kotlinx.serialization.SerialName("policy_version") val policyVersion: Int,
    @kotlinx.serialization.SerialName("age_profile") val ageProfile: String? = null,
    /**
     * Batas pemakaian **total semua aplikasi** per hari, dalam menit.
     *
     * `null` = orang tua belum menetapkan batas total. Jangan diganti angka
     * bawaan di klien: launcher lalu menampilkan "1 jam tersisa" untuk batas yang
     * tidak pernah dipilih orang tua (Larangan L8).
     */
    @kotlinx.serialization.SerialName("daily_limit_min") val dailyLimitMin: Int? = null,
    @kotlinx.serialization.SerialName("app_rules") val appRules: List<AppRuleDto> = emptyList(),
    @kotlinx.serialization.SerialName("category_rules") val categoryRules: List<CategoryRuleDto> = emptyList(),
    /** Jadwal (API.md §2). Kosong di Fase 1; sudah dipetakan agar tidak perlu diubah lagi. */
    val schedules: List<ScheduleDto> = emptyList(),
    /** Izin sementara dari orang tua. */
    @kotlinx.serialization.SerialName("time_grants") val timeGrants: List<TimeGrantDto> = emptyList(),
)

/** Satu jadwal di JSON `/policy` (API.md §2). Jam berformat `"18:00"`/`"18:00:00"`. */
@kotlinx.serialization.Serializable
data class ScheduleDto(
    val id: String? = null,
    val name: String? = null,
    /** Hari ISO 1..7 (Senin=1). */
    val days: List<Int>? = null,
    @kotlinx.serialization.SerialName("start_time") val startTime: String? = null,
    @kotlinx.serialization.SerialName("end_time") val endTime: String? = null,
    /** `lock_all` | `allow_only`. */
    val mode: String? = null,
    @kotlinx.serialization.SerialName("allowed_packages") val allowedPackages: List<String>? = null,
    /**
     * `false` = jadwal disimpan tetapi tidak ditegakkan.
     *
     * Bawaannya `null` (bukan `true`) supaya server versi lama yang belum
     * mengirim field ini dibedakan dari "orang tua menyalakan jadwal".
     */
    val enabled: Boolean? = null,
)

@kotlinx.serialization.Serializable
data class TimeGrantDto(
    val target: String,
    @kotlinx.serialization.SerialName("expires_at") val expiresAt: String,
)

@kotlinx.serialization.Serializable
data class AccessRequestsResponse(val items: List<AccessRequestItem> = emptyList())

@kotlinx.serialization.Serializable
data class AccessRequestItem(
    val id: String,
    @kotlinx.serialization.SerialName("child_id") val childId: String,
    @kotlinx.serialization.SerialName("target_type") val targetType: String,
    val target: String,
    val reason: String? = null,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String,
)

@kotlinx.serialization.Serializable
data class DecisionRequest(
    val decision: String,
    @kotlinx.serialization.SerialName("grant_minutes") val grantMinutes: Int? = null,
)

@kotlinx.serialization.Serializable
data class DecisionResponse(
    val status: String,
    @kotlinx.serialization.SerialName("grant_expires_at") val grantExpiresAt: String? = null,
)
