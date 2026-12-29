package id.penjagaanak.core.data.privacy

import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.local.ProfileStore
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.ChildDataDeleteResponse
import id.penjagaanak.core.data.remote.ParentApi
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Berkas ekspor data anak yang siap dibagikan/disimpan orang tua. */
data class ChildDataExport(
    /** Isi JSON apa adanya dari server. */
    val json: String,
    /** Nama berkas yang disarankan, mis. `penjaga-anak-aisyah-2026-12-29.json`. */
    val fileName: String,
)

/** Hasil penghapusan permanen data anak (FR-15 AC2). */
data class ChildDataDeletion(
    /** Jumlah baris terhapus, nama tabel → jumlah. */
    val deletedRows: Map<String, Int>,
    /** Akun auth perangkat yang ikut dihapus. */
    val deviceAccountsDeleted: Int,
    /**
     * Akun auth perangkat yang **gagal** dihapus.
     *
     * Bukan nol berarti token perangkat yang sudah bocor masih bisa diperbarui.
     * Layar wajib menyebut angka ini apa adanya (Larangan L8).
     */
    val deviceAccountsFailed: Int,
) {
    /** Total baris yang dihapus di seluruh tabel. */
    val totalRows: Int get() = deletedRows.values.sum()

    /**
     * Semua bagian penghapusan berhasil?
     *
     * `false` bila ada akun perangkat yang tertinggal — data anak sudah hilang,
     * tetapi kredensial perangkatnya belum.
     */
    val fullyComplete: Boolean get() = deviceAccountsFailed == 0
}

/**
 * Nama berkas ekspor: `penjaga-anak-<nama>-<tanggal>.json`.
 *
 * **Mengapa nama anak dibersihkan:** ia berasal dari isian orang tua, bukan dari
 * kode yang kita kendalikan. Spasi, garis miring, dan tanda kutip di nama anak
 * menghasilkan nama berkas yang ditolak sistem berkas atau — untuk `../` —
 * menulis ke luar folder yang dimaksud.
 *
 * Tanggal disuntik lewat parameter (bukan `LocalDate.now()` di dalam) supaya
 * hasilnya bisa diuji tanpa bergantung jam mesin.
 */
object ExportFileName {
    fun of(childName: String?, today: String): String {
        val bersih = childName
            ?.trim()
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9]+"), "-")
            ?.trim('-')
            ?.takeIf { it.isNotEmpty() }
        return if (bersih == null) {
            "penjaga-anak-$today.json"
        } else {
            "penjaga-anak-$bersih-$today.json"
        }
    }
}

/**
 * Hak subjek data orang tua atas data anaknya (FR-15, UU PDP No. 27/2022).
 *
 * **Mengapa repository sendiri:** ekspor dan hapus adalah hak yang dijamin
 * undang-undang, bukan sekadar fitur pengaturan. Menyatukannya dengan
 * `ParentPairingRepository` membuatnya ikut terbawa perubahan alur pairing.
 */
interface ChildDataRepository {
    /**
     * Ekspor seluruh data satu anak sebagai JSON (FR-15 AC1).
     *
     * @param childId anak yang diekspor; kepemilikan diperiksa server.
     * @param childName nama anak untuk nama berkas; boleh `null`.
     */
    suspend fun export(childId: String, childName: String?): LoadResult<ChildDataExport>

    /**
     * Hapus permanen seluruh data satu anak (FR-15 AC2).
     *
     * Setelah berhasil, profil lokal yang menunjuk anak ini ikut dikosongkan —
     * membiarkannya membuat Beranda memuat data anak yang sudah tidak ada dan
     * menampilkan galat yang tidak bisa dijelaskan orang tua.
     */
    suspend fun delete(childId: String): LoadResult<ChildDataDeletion>
}

@Singleton
class DefaultChildDataRepository @Inject constructor(
    private val api: ParentApi,
    private val sessionStore: SessionStore,
    private val profileStore: ProfileStore,
) : ChildDataRepository {

    override suspend fun export(
        childId: String,
        childName: String?,
    ): LoadResult<ChildDataExport> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.childDataExport(childId) }
            .fold(
                onSuccess = { body ->
                    val teks = body.string()
                    // Berkas kosong atau bukan JSON tidak boleh diserahkan ke
                    // orang tua sebagai "ekspor data": ia akan mengira datanya
                    // memang kosong (Larangan L8).
                    if (teks.isBlank() || !teks.trimStart().startsWith("{")) {
                        LoadResult.Failure(EXPORT_UNREADABLE)
                    } else {
                        LoadResult.Success(
                            ChildDataExport(
                                json = teks,
                                fileName = ExportFileName.of(childName, LocalDate.now().toString()),
                            ),
                        )
                    }
                },
                onFailure = { LoadResult.Failure(it.toExportMessage()) },
            )
    }

    override suspend fun delete(childId: String): LoadResult<ChildDataDeletion> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.deleteChildData(childId) }
            .fold(
                onSuccess = { response ->
                    // Profil lokal menunjuk anak yang sudah tidak ada di server.
                    // Tanpa pengosongan ini Beranda terus meminta laporan untuk
                    // anak itu dan menampilkan galat yang tidak bisa dijelaskan.
                    profileStore.setChild(null, null)
                    LoadResult.Success(response.toDeletion())
                },
                onFailure = { LoadResult.Failure(it.toDeleteMessage()) },
            )
    }

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Data anak tidak dapat diakses."
        const val EXPORT_UNREADABLE =
            "Ekspor tidak berisi data yang bisa dibaca. Coba lagi nanti."
    }
}

private fun ChildDataDeleteResponse.toDeletion(): ChildDataDeletion = ChildDataDeletion(
    // `intOrNull` (bukan `toString().toInt()`): angka yang tiba sebagai string
    // tetap terbaca, dan bentuk lain jatuh ke 0 alih-alih melempar — berkas
    // respons yang aneh tidak boleh membuat layar menampilkan galat palsu.
    deletedRows = deleted.mapValues { (_, v) -> v.jsonPrimitive.intOrNull ?: 0 },
    deviceAccountsDeleted = deviceAccountsDeleted,
    deviceAccountsFailed = deviceAccountsFailed,
)

/**
 * Pesan galat ekspor.
 *
 * Menyebut "belum berhasil" dan langkah berikutnya: orang tua yang mengira
 * ekspornya sudah jadi akan menyimpan berkas kosong.
 */
private fun Throwable.toExportMessage(): String = when (this) {
    is IOException ->
        "Ekspor belum berhasil: tidak dapat terhubung ke server. Periksa koneksi lalu coba lagi."
    else -> "Ekspor belum berhasil. Coba lagi nanti."
}

/**
 * Pesan galat penghapusan.
 *
 * Tidak pernah menyebut "sudah terhapus" bila permintaan gagal: orang tua yang
 * mengira data anaknya sudah hilang tidak akan mengulang, dan data itu tetap
 * tersimpan (Larangan L8).
 */
private fun Throwable.toDeleteMessage(): String = when (this) {
    is IOException ->
        "Data belum terhapus: tidak dapat terhubung ke server. Periksa koneksi lalu coba lagi."
    else -> "Data belum terhapus. Coba lagi nanti."
}
