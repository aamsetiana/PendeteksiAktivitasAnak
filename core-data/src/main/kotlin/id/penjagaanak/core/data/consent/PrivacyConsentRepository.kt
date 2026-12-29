package id.penjagaanak.core.data.consent

import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.toReadableMessage
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.ConsentRequest
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Versi teks Kebijakan Privasi yang ditampilkan aplikasi ini.
 *
 * **Mengapa versi ada di kode, bukan diambil dari server:** yang dicatat adalah
 * versi teks yang **benar-benar dibaca** orang tua saat mencentang. Bila server
 * yang menentukan, aplikasi versi lama bisa mengirim "versi 2" padahal yang
 * tampil di layarnya teks versi 1 — catatan persetujuan yang tidak sesuai
 * kenyataan.
 *
 * Naikkan nilai ini setiap isi Kebijakan Privasi berubah, dan samakan dengan
 * `CURRENT_POLICY_VERSION` di `supabase/functions/privacy-consent/index.ts`.
 */
object PrivacyPolicy {
    const val VERSION = "1"
}

/** Satu baris persetujuan yang tersimpan di server (API.md §6a). */
data class ConsentRecord(
    val policyVersion: String,
    /** Waktu persetujuan dicatat server, ISO-8601. */
    val consentedAtIso: String,
)

/**
 * Riwayat persetujuan akun ini menurut server.
 *
 * [consents] kosong berarti **belum pernah tercatat** — bukan "sudah setuju".
 * Itu keadaan yang harus ditampilkan apa adanya (Larangan L8).
 */
data class ConsentStatus(
    val consents: List<ConsentRecord> = emptyList(),
    /**
     * Versi kebijakan terbaru menurut server; `null` bila server versi lama
     * belum mengirim field ini.
     */
    val serverPolicyVersion: String? = null,
) {
    /**
     * Apakah versi yang ditampilkan aplikasi ini sudah tercatat untuk akun ini?
     *
     * Yang dibandingkan adalah [PrivacyPolicy.VERSION] — versi teks di layar —
     * bukan versi terbaru server: orang tua hanya bisa diminta menyetujui teks
     * yang benar-benar ia baca.
     */
    val recordedForAppVersion: Boolean
        get() = consents.any { it.policyVersion == PrivacyPolicy.VERSION }
}

/**
 * Persetujuan kebijakan privasi orang tua (FR-01 AC2, RANCANGAN.md §10.1).
 *
 * **Mengapa repository sendiri, bukan bagian [id.penjagaanak.core.data.auth.AuthRepository]:**
 * masuk/daftar adalah urusan kredensial, sedangkan persetujuan adalah catatan
 * kepatuhan yang juga dibaca dan ditulis ulang dari tab Lainnya. Menyatukannya
 * membuat "gagal masuk" dan "persetujuan belum tercatat" sulit dibedakan di
 * layar — padahal tindakan yang harus dilakukan pengguna berbeda.
 */
interface PrivacyConsentRepository {
    /** Versi teks kebijakan yang ditampilkan aplikasi ini. */
    val policyVersion: String

    /**
     * Catat persetujuan untuk [policyVersion] atas nama sesi yang sedang masuk.
     *
     * Idempoten di server: mengulang setelah jaringan putus tidak menghasilkan
     * baris kembar dan tidak mengubah waktu persetujuan pertama.
     */
    suspend fun record(): LoadResult<ConsentRecord>

    /** Riwayat persetujuan akun ini menurut server. */
    suspend fun status(): LoadResult<ConsentStatus>
}

@Singleton
class DefaultPrivacyConsentRepository @Inject constructor(
    private val api: ParentApi,
    private val sessionStore: SessionStore,
) : PrivacyConsentRepository {

    override val policyVersion: String = PrivacyPolicy.VERSION

    override suspend fun record(): LoadResult<ConsentRecord> {
        // Tanpa sesi, Edge Function menjawab 401 dan pesan galatnya menyesatkan
        // ("butuh sesi orang tua") padahal pengguna hanya belum masuk.
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.recordConsent(ConsentRequest(policyVersion)) }
            .fold(
                onSuccess = { LoadResult.Success(ConsentRecord(it.policyVersion, it.consentedAt)) },
                onFailure = { LoadResult.Failure(it.toConsentMessage()) },
            )
    }

    override suspend fun status(): LoadResult<ConsentStatus> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.consentStatus() }
            .fold(
                onSuccess = { response ->
                    LoadResult.Success(
                        ConsentStatus(
                            consents = response.consents
                                .filter { it.policyVersion.isNotBlank() && it.consentedAt.isNotBlank() }
                                .map { ConsentRecord(it.policyVersion, it.consentedAt) },
                            serverPolicyVersion = response.currentPolicyVersion,
                        ),
                    )
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Persetujuan tidak dapat dicatat."
    }
}

/**
 * Pesan galat untuk kegagalan pencatatan persetujuan.
 *
 * Sengaja menyebut "belum tersimpan": pengguna harus tahu persetujuannya belum
 * tercatat dan perlu diulang — bukan mengira sudah beres (Larangan L8).
 */
private fun Throwable.toConsentMessage(): String = when (this) {
    is java.io.IOException ->
        "Persetujuan belum tersimpan: tidak dapat terhubung ke server. " +
            "Periksa koneksi lalu coba lagi."
    else -> "Persetujuan belum tersimpan di server. Coba lagi nanti."
}
