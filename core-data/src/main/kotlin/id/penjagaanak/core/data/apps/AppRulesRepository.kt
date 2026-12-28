package id.penjagaanak.core.data.apps

import id.penjagaanak.core.policy.format.AppNameFormat
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.toReadableMessage
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.AppRuleDto
import id.penjagaanak.core.data.remote.AppRuleUpdate
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Status aturan satu aplikasi seperti yang dilihat orang tua.
 *
 * `Dibatasi` berarti "boleh dibuka sampai batas harian" (`limited` di server) —
 * bukan "diblokir sebagian". Karena itu sakelarnya tetap menyala, dan keterangannya
 * menyebut angka batasnya.
 */
enum class AppRuleStatus {
    Diizinkan,
    Diblokir,
    Dibatasi,
    BelumDiatur,
}

/** Satu aplikasi beserta aturannya. */
data class AppRule(
    val packageName: String,
    val label: String?,
    val status: AppRuleStatus,
    /**
     * Batas pemakaian per hari dalam menit; `null` = tanpa batas.
     *
     * Hanya bermakna untuk [AppRuleStatus.Dibatasi]. Aplikasi yang diizinkan
     * tanpa batas menyimpan `null` — bukan angka bawaan — supaya layar tidak
     * menampilkan batas yang tidak pernah ditetapkan orang tua (Larangan L8).
     */
    val dailyLimitMin: Int? = null,
)

/**
 * Sumber data tab Aplikasi orang tua.
 *
 * Aturan disimpan di server (`app_rules`) dan ditegakkan di HP anak; aplikasi
 * orang tua hanya membaca dan mengubahnya.
 */
interface AppRulesRepository {
    /** Semua aturan aplikasi untuk anak ini. */
    suspend fun rules(childId: String): LoadResult<List<AppRule>>

    /**
     * Izinkan atau blokir satu aplikasi. Mengembalikan [LoadResult.Failure] bila
     * server menolak — pemanggil **tidak** boleh menganggap perubahan berhasil.
     *
     * Batas harian yang tersimpan ikut dihapus: aplikasi yang baru diizinkan
     * harus terbuka tanpa batas sampai orang tua menetapkannya lagi, dan
     * aplikasi yang diblokir tidak butuh angka batas.
     */
    suspend fun setStatus(childId: String, packageName: String, status: AppRuleStatus): LoadResult<AppRule>

    /**
     * Atur batas pemakaian harian satu aplikasi.
     *
     * @param limitMinutes `null` = tanpa batas (status kembali `Diizinkan`).
     *   Nilai 1..[MAX_DAILY_LIMIT_MIN] membuat aplikasi berstatus `Dibatasi`.
     */
    suspend fun setLimit(
        childId: String,
        packageName: String,
        limitMinutes: Int?,
    ): LoadResult<AppRule>

    companion object {
        /** Batas atas yang diterima server (24 jam) — lihat API.md §2. */
        const val MAX_DAILY_LIMIT_MIN = 1440
    }
}

@Singleton
class DefaultAppRulesRepository @Inject constructor(
    private val api: ParentApi,
    private val sessionStore: SessionStore,
) : AppRulesRepository {

    override suspend fun rules(childId: String): LoadResult<List<AppRule>> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.policy(childId = childId, since = 0) }
            .fold(
                onSuccess = { response ->
                    LoadResult.Success(response.appRules.map { it.toRule() })
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    override suspend fun setStatus(
        childId: String,
        packageName: String,
        status: AppRuleStatus,
    ): LoadResult<AppRule> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)

        // Status `limited` tidak bisa dikirim lewat jalur ini: server menolak
        // `limited` tanpa angka batas, dan mengarang angka (mis. 60) berarti
        // menetapkan batas yang tidak pernah dipilih orang tua. Batas diatur
        // lewat [setLimit].
        if (status == AppRuleStatus.Dibatasi) {
            return LoadResult.Failure(LIMIT_NEEDS_MINUTES)
        }

        return upsert(
            childId = childId,
            packageName = packageName,
            status = status,
            limitMinutes = null,
        )
    }

    override suspend fun setLimit(
        childId: String,
        packageName: String,
        limitMinutes: Int?,
    ): LoadResult<AppRule> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)

        if (limitMinutes != null && limitMinutes !in 1..AppRulesRepository.MAX_DAILY_LIMIT_MIN) {
            return LoadResult.Failure(LIMIT_OUT_OF_RANGE)
        }

        return upsert(
            childId = childId,
            packageName = packageName,
            // `null` = tanpa batas: aplikasi kembali "diizinkan" penuh.
            status = if (limitMinutes == null) AppRuleStatus.Diizinkan else AppRuleStatus.Dibatasi,
            limitMinutes = limitMinutes,
        )
    }

    /**
     * Kirim satu perubahan aturan ke server.
     *
     * `limitMinutes = null` tidak disertakan di JSON (`explicitNulls = false`),
     * dan server memperlakukannya sebagai "hapus batas" — lihat API.md §2.
     */
    private suspend fun upsert(
        childId: String,
        packageName: String,
        status: AppRuleStatus,
        limitMinutes: Int?,
    ): LoadResult<AppRule> {
        val dto = AppRuleUpdate(
            packageName = packageName,
            status = status.toWire(),
            dailyLimitMin = limitMinutes,
        )
        return runCatching { api.upsertAppRule(childId, listOf(dto)) }
            .fold(
                onSuccess = {
                    LoadResult.Success(
                        AppRule(
                            packageName = packageName,
                            label = null,
                            status = status,
                            dailyLimitMin = limitMinutes,
                        ),
                    )
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Aturan aplikasi tidak dapat diubah."
        const val LIMIT_NEEDS_MINUTES = "Pilih dulu berapa menit batasnya."
        const val LIMIT_OUT_OF_RANGE =
            "Batas harian harus antara 1 dan ${AppRulesRepository.MAX_DAILY_LIMIT_MIN} menit."
    }
}

/** Terjemahan status dari server ke status yang dipakai layar. */
internal fun String.toAppRuleStatus(): AppRuleStatus = when (lowercase()) {
    "allowed" -> AppRuleStatus.Diizinkan
    "blocked" -> AppRuleStatus.Diblokir
    "limited" -> AppRuleStatus.Dibatasi
    else -> AppRuleStatus.BelumDiatur
}

/** Terjemahan balik: status layar → nilai yang diterima server. */
internal fun AppRuleStatus.toWire(): String = when (this) {
    AppRuleStatus.Diizinkan -> "allowed"
    AppRuleStatus.Diblokir -> "blocked"
    AppRuleStatus.Dibatasi -> "limited"
    AppRuleStatus.BelumDiatur -> "pending"
}

/**
 * Nama yang layak ditampilkan ke orang tua.
 *
 * Label dari server dipakai bila ada; bila kosong, nama paket dirapikan. Tidak
 * pernah mengembalikan teks kosong — daftar aturan tanpa nama tidak bisa dipakai.
 */
fun AppRule.displayName(): String =
    label?.takeIf { it.isNotBlank() } ?: AppNameFormat.display(packageName)

internal fun AppRuleDto.toRule(): AppRule = AppRule(
    packageName = packageName,
    label = appLabel,
    status = status.toAppRuleStatus(),
    dailyLimitMin = dailyLimitMin,
)
