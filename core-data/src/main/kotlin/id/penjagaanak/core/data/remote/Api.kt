package id.penjagaanak.core.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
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
}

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
    // Placeholder: isi sesuai API.md §2 saat fitur sinkron dibangun (Fase 2).
    @kotlinx.serialization.SerialName("age_profile") val ageProfile: String? = null,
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
