package id.penjagaanak.core.data.pairing

import id.penjagaanak.core.data.auth.AuthRepository
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.toReadableMessage
import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.ChildDto
import id.penjagaanak.core.data.remote.CreateChildRequest
import id.penjagaanak.core.data.remote.DeviceInfo
import id.penjagaanak.core.data.remote.PairCreateRequest
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Profil anak seperti yang dilihat orang tua. */
data class ChildProfile(
    val id: String,
    val name: String,
    val ageProfile: String? = null,
)

/**
 * Kode pairing yang siap ditunjukkan ke HP anak.
 *
 * [expiresAtIso] dibawa apa adanya dari server; layar menghitung sisa waktunya
 * sendiri. Menyimpan durasi tetap (mis. "10 menit") akan salah bila server
 * mengubah kebijakannya.
 */
data class PairingCode(
    val code: String,
    val qrPayload: String,
    val expiresAtIso: String,
)

/** Sumber data pairing di sisi orang tua. */
interface ParentPairingRepository {
    /** Anak milik akun ini. Daftar kosong = belum ada profil anak. */
    suspend fun children(): LoadResult<List<ChildProfile>>

    suspend fun createChild(name: String, birthYear: Int?): LoadResult<ChildProfile>

    /** Buat kode pairing untuk satu anak (berlaku ±10 menit, sekali pakai). */
    suspend fun createCode(childId: String): LoadResult<PairingCode>
}

/**
 * Sumber data pairing di sisi anak.
 *
 * [redeem] adalah satu-satunya tempat token perangkat ditulis. Setelah berhasil,
 * launcher otomatis memakai aturan dari server (lihat `ChildPolicyRepository`).
 */
interface ChildPairingRepository {
    /** Apakah perangkat sudah terhubung ke akun orang tua. */
    fun isPaired(): Boolean

    /**
     * Keadaan terhubung sebagai aliran, untuk layar induk.
     *
     * **Mengapa perlu aliran, bukan sekali baca:** hubungan bisa berakhir saat
     * aplikasi sedang berjalan (token perangkat ditolak server). Tanpa aliran,
     * layar induk tetap menampilkan launcher sampai aplikasi dibuka ulang —
     * anak bisa terus membuka aplikasi yang sudah tidak diatur orang tua.
     */
    val paired: Flow<Boolean>

    /**
     * Tukar kode 6 digit menjadi token perangkat.
     *
     * Kode dinormalisasi (spasi/strip dibuang) karena orang tua sering mengetik
     * "483 920" atau menyalinnya dengan tanda hubung.
     */
    suspend fun redeem(code: String, device: DeviceInfo): LoadResult<Unit>

    /** Putuskan hubungan perangkat (mis. HP anak dijual atau diganti). */
    suspend fun unpair()
}

@Singleton
class DefaultParentPairingRepository @Inject constructor(
    private val api: ParentApi,
    private val sessionStore: SessionStore,
    private val profileStore: ProfileStore,
) : ParentPairingRepository {

    override suspend fun children(): LoadResult<List<ChildProfile>> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.children() }.fold(
            onSuccess = { response ->
                val daftar = response.children.map { it.toProfile() }
                // Profil lokal ikut diisi bila masih kosong. Tanpa ini, orang tua
                // yang masuk di perangkat baru melihat "Belum terhubung" di Beranda
                // padahal anaknya sudah ada di server — dan aktivitasnya tidak
                // pernah dimuat.
                val pertama = daftar.firstOrNull()
                if (pertama != null && profileStore.profile.first().childId.isNullOrBlank()) {
                    profileStore.setChild(pertama.id, pertama.name)
                }
                LoadResult.Success(daftar)
            },
            onFailure = { LoadResult.Failure(it.toReadableMessage()) },
        )
    }

    override suspend fun createChild(name: String, birthYear: Int?): LoadResult<ChildProfile> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return LoadResult.Failure("Nama anak belum diisi.")

        return runCatching { api.createChild(CreateChildRequest(cleanName, birthYear)) }.fold(
            onSuccess = { dto ->
                // Profil lokal ikut diperbarui: Beranda memakainya untuk memuat
                // aktivitas, dan tanpa ini layar tetap menampilkan "belum terhubung".
                profileStore.setChild(dto.id, dto.name)
                LoadResult.Success(dto.toProfile())
            },
            onFailure = { LoadResult.Failure(it.toReadableMessage()) },
        )
    }

    override suspend fun createCode(childId: String): LoadResult<PairingCode> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        if (childId.isBlank()) return LoadResult.Failure("Pilih anak terlebih dahulu.")

        return runCatching { api.createPairing(PairCreateRequest(childId)) }.fold(
            onSuccess = { response ->
                LoadResult.Success(
                    PairingCode(
                        code = response.code,
                        qrPayload = response.qrPayload,
                        expiresAtIso = response.expiresAt,
                    ),
                )
            },
            onFailure = { LoadResult.Failure(it.toReadableMessage()) },
        )
    }

    private fun ChildDto.toProfile() = ChildProfile(
        id = id,
        name = name?.takeIf { it.isNotBlank() } ?: "Anak",
        ageProfile = ageProfile,
    )

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Masuk dulu untuk menghubungkan HP anak."
    }
}

@Singleton
class DefaultChildPairingRepository @Inject constructor(
    private val api: ChildApi,
    private val deviceSessionStore: DeviceSessionStore,
    private val authRepository: AuthRepository,
) : ChildPairingRepository {

    override fun isPaired(): Boolean = !deviceSessionStore.current().isNullOrBlank()

    override val paired: Flow<Boolean> = deviceSessionStore.isPaired

    override suspend fun redeem(code: String, device: DeviceInfo): LoadResult<Unit> {
        val clean = code.filter { it.isDigit() }
        if (clean.length != CODE_LENGTH) {
            return LoadResult.Failure("Kode pairing terdiri dari $CODE_LENGTH angka.")
        }

        return runCatching { api.redeem(PairRedeemRequest(clean, device)) }.fold(
            onSuccess = { response ->
                // Simpan token + child_id bersama: ID anak dipakai sebagai kunci
                // snapshot aturan, dan tidak boleh diurai dari bentuk token.
                //
                // Refresh token + kedaluwarsa ikut disimpan: tanpa itu, akses
                // perangkat mati ±1 jam setelah pairing dan aturan orang tua
                // berhenti sampai tanpa galat yang terlihat.
                deviceSessionStore.setSession(
                    DeviceSession(
                        accessToken = response.deviceToken,
                        refreshToken = response.refreshToken,
                        expiresAtEpochMs = response.expiresInSeconds
                            ?.takeIf { it > 0 }
                            ?.let { System.currentTimeMillis() + it * 1000L }
                            ?: 0L,
                        childId = response.childId,
                        deviceId = response.deviceId,
                    ),
                )
                LoadResult.Success(Unit)
            },
            onFailure = { error -> LoadResult.Failure(error.toRedeemMessage()) },
        )
    }

    override suspend fun unpair() {
        deviceSessionStore.clear()
        // Sesi orang tua tidak mungkin ada di HP anak, tetapi dibersihkan juga
        // agar tidak ada sisa kredensial bila satu perangkat dipakai bergantian.
        authRepository.signOut()
    }

    /**
     * Pesan galat pairing.
     *
     * Server membedakan "kode tidak ada", "sudah dipakai", dan "kedaluwarsa"
     * (API.md §1) — dan orang tua perlu tahu yang mana, karena tindakannya
     * berbeda: periksa angka, minta kode baru, atau minta kode baru.
     */
    private fun Throwable.toRedeemMessage(): String {
        if (this !is retrofit2.HttpException) {
            return "Tidak dapat terhubung ke server. Periksa koneksi internet."
        }
        return when (code()) {
            404 -> "Kode tidak ditemukan. Periksa kembali angka di HP orang tua."
            409 -> "Kode ini sudah dipakai. Minta orang tua membuat kode baru."
            410 -> "Kode sudah kedaluwarsa. Minta orang tua membuat kode baru."
            429 -> "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi."
            else -> "Kode tidak dapat dipakai. Minta orang tua membuat kode baru."
        }
    }

    private companion object {
        const val CODE_LENGTH = 6
    }
}
