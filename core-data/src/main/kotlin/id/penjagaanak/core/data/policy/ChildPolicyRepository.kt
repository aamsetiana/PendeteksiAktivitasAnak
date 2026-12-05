package id.penjagaanak.core.data.policy

import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.toReadableMessage
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.local.PolicySnapshotEntity
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.TimeGrantDto
import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Aturan yang sedang berlaku di HP anak, beserta asal-usulnya. */
data class ActivePolicy(
    val rules: PolicyRules,
    val grants: List<TimeGrant>,
    /**
     * Versi aturan. `0` berarti **belum pernah** menerima aturan dari server —
     * launcher lalu memakai daftar awal. Ini ditampilkan apa adanya kepada orang
     * tua agar tidak mengira aturannya sudah berlaku.
     */
    val version: Int,
) {
    /** Aturan ini berasal dari server (bukan daftar awal bawaan)? */
    val isFromServer: Boolean get() = version > 0
}

/**
 * Sumber aturan untuk HP anak.
 *
 * Alur: coba server → bila berhasil, simpan ke Room → bila gagal, pakai simpanan
 * terakhir. Bila keduanya tidak ada, [LoadResult.Failure] dikembalikan dan
 * pemanggil memakai aturan paling ketat.
 *
 * Aturan **tidak** boleh "hilang" saat offline: itu akan membuka semua aplikasi.
 */
interface ChildPolicyRepository {
    /**
     * Aturan yang berlaku sekarang.
     *
     * @param refresh `true` untuk memaksa menghubungi server (mis. saat resume).
     *   `false` hanya membaca simpanan lokal.
     */
    suspend fun activePolicy(refresh: Boolean = true): LoadResult<ActivePolicy>
}

@Singleton
class DefaultChildPolicyRepository @Inject constructor(
    private val api: ChildApi,
    private val sessionStore: DeviceSessionStore,
    private val snapshotDao: PolicySnapshotDao,
    private val tokenRefresher: DeviceTokenRefresher,
) : ChildPolicyRepository {

    override suspend fun activePolicy(refresh: Boolean): LoadResult<ActivePolicy> {
        val childId = childIdOrNull()

        // Tanpa sesi perangkat, hanya simpanan lokal yang bisa dipakai.
        if (childId == null) {
            return LoadResult.Failure(NOT_PAIRED)
        }

        if (refresh) {
            // Token perangkat berumur ±1 jam. Tanpa penyegaran, permintaan aturan
            // mulai dijawab 401 dan aturan orang tua berhenti sampai tanpa galat
            // yang terlihat (launcher diam-diam memakai simpanan terakhir).
            //
            // `false` di sini berarti hubungannya **dicabut/ditolak server**, bukan
            // sekadar offline (offline tetap dianggap `true` oleh penyegar). Karena
            // itu tidak ada jalan kembali ke simpanan: aturan yang membeku membuat
            // perangkat tampak terlindungi padahal orang tua sudah tidak mengatur
            // HP ini.
            if (!tokenRefresher.refreshIfNeeded()) {
                return LoadResult.Failure(NEEDS_REPAIR)
            }
            val attempt = runCatching { api.policy(since = 0) }
            // 401 = server menolak token perangkat (mis. hubungan dicabut dari HP
            // orang tua). Jangan diam-diam memakai simpanan: aturan yang membeku
            // membuat perangkat tampak terlindungi padahal tidak ada yang mengatur.
            //
            // Sesi perangkat ikut dihapus supaya keadaan "tidak terhubung" terlihat
            // di seluruh aplikasi — bukan hanya di launcher — dan HP ini meminta
            // dihubungkan ulang saat dibuka berikutnya.
            val http = attempt.exceptionOrNull() as? retrofit2.HttpException
            if (http?.code() == 401) {
                sessionStore.clear()
                return LoadResult.Failure(NEEDS_REPAIR)
            }

            attempt
                .onSuccess { response ->
                    val rules = PolicyMapper.toRules(response)
                    // Simpan dulu, baru pakai: bila penyimpanan gagal, aturan lama
                    // tetap yang berlaku dan tidak ada perubahan diam-diam.
                    runCatching {
                        snapshotDao.save(
                            PolicySnapshotEntity(
                                childId = childId,
                                version = response.policyVersion,
                                rulesJson = PolicySnapshotCodec.encode(rules),
                                updatedAtEpochMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    return LoadResult.Success(
                        ActivePolicy(
                            rules = rules,
                            grants = response.timeGrants.toGrants(),
                            version = response.policyVersion,
                        ),
                    )
                }
        }

        // Jaringan gagal atau data tidak diminta: pakai simpanan terakhir.
        val snapshot = runCatching { snapshotDao.get(childId) }.getOrNull()
            ?: return LoadResult.Failure(
                if (refresh) OFFLINE_NO_CACHE else NO_CACHE,
            )

        val rules = PolicySnapshotCodec.decode(snapshot.rulesJson)
            ?: return LoadResult.Failure(SNAPSHOT_RUSAK)

        return LoadResult.Success(
            ActivePolicy(rules = rules, grants = emptyList(), version = snapshot.version),
        )
    }

    /**
     * ID anak yang terhubung, atau `null` bila belum pairing.
     *
     * Diambil dari simpanan perangkat (bukan dari profil): profil bisa diubah
     * pengguna, sedangkan ID ini harus ikut sesi perangkat.
     */
    private fun childIdOrNull(): String? =
        if (sessionStore.current().isNullOrBlank()) null else sessionStore.childId()

    private fun List<TimeGrantDto>.toGrants(): List<TimeGrant> {
        val now = Instant.now()
        return mapNotNull { dto ->
            val target = dto.target.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val expires = runCatching { Instant.parse(dto.expiresAt) }.getOrNull() ?: return@mapNotNull null
            // Grant yang sudah lewat tidak perlu dibawa-bawa.
            if (isExpired(expires, now)) null else TimeGrant(target = target, expiresAt = expires)
        }
    }

    private companion object {
        const val NOT_PAIRED = "Perangkat ini belum terhubung ke akun orang tua."
        const val NEEDS_REPAIR =
            "Hubungan dengan akun orang tua sudah tidak berlaku. Minta orang tua " +
                "menghubungkan ulang HP ini."
        const val OFFLINE_NO_CACHE = "Tidak dapat terhubung ke server dan belum ada aturan tersimpan."
        const val NO_CACHE = "Belum ada aturan tersimpan di perangkat ini."
        const val SNAPSHOT_RUSAK = "Aturan tersimpan tidak dapat dibaca. Hubungkan ke internet."
    }
}

/** Aturan paling ketat — dipakai bila tidak ada aturan tepercaya sama sekali. */
fun strictestRules(): PolicyRules = PolicyRules(ageProfile = AgeProfile.SD_AWAL)
