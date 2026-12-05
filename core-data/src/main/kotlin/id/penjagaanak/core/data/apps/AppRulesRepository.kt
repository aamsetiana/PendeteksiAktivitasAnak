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
 * `BelumDiatur` sengaja dipisahkan dari `Dibatasi`: server punya status `limited`,
 * tetapi layar untuk mengatur batas menit per aplikasi belum dibangun. Menampilkan
 * keduanya sebagai satu hal akan menjanjikan kemampuan yang belum ada.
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
     * Ubah status satu aplikasi. Mengembalikan [LoadResult.Failure] bila server
     * menolak — pemanggil **tidak** boleh menganggap perubahan berhasil.
     */
    suspend fun setStatus(childId: String, packageName: String, status: AppRuleStatus): LoadResult<AppRule>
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

        val dto = AppRuleUpdate(
            packageName = packageName,
            status = status.toWire(),
            // Batas menit per aplikasi belum dapat diatur dari aplikasi.
            dailyLimitMin = null,
        )
        return runCatching { api.upsertAppRule(childId, listOf(dto)) }
            .fold(
                onSuccess = {
                    LoadResult.Success(
                        AppRule(
                            packageName = packageName,
                            label = null,
                            status = status,
                            dailyLimitMin = null,
                        ),
                    )
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Aturan aplikasi tidak dapat diubah."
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
