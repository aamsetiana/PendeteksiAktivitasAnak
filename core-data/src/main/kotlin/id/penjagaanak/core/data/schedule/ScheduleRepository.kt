package id.penjagaanak.core.data.schedule

import id.penjagaanak.core.data.home.LoadResult
import id.penjagaanak.core.data.home.toReadableMessage
import id.penjagaanak.core.data.local.SessionStore
import id.penjagaanak.core.data.remote.DailyLimitUpdate
import id.penjagaanak.core.data.remote.ParentApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Satu jadwal seperti yang dilihat orang tua di tab Jadwal.
 *
 * [days] memakai nomor hari ISO (Senin = 1 … Minggu = 7) — sama dengan kolom
 * `schedules.days` dan yang dipetakan `PolicyMapper` di HP anak.
 */
data class ParentSchedule(
    val id: String,
    val name: String,
    val days: Set<Int>,
    val startTime: String,
    val endTime: String,
    val mode: ScheduleMode,
    val allowedPackages: List<String> = emptyList(),
)

/** Mode jadwal, sama dengan nilai `schedules.mode` di server. */
enum class ScheduleMode {
    /** Semua aplikasi dikunci. */
    KunciSemua,

    /** Hanya aplikasi di allowlist yang boleh dibuka. */
    HanyaYangDiizinkan,
}

/** Keadaan tab Jadwal: batas total harian + daftar jadwal. */
data class ScheduleSettings(
    /**
     * Batas pemakaian **total semua aplikasi** per hari, dalam menit.
     *
     * `null` = orang tua belum menetapkan. Jangan diganti angka bawaan di klien:
     * layar lalu menampilkan batas yang tidak pernah dipilih orang tua (L8).
     */
    val dailyLimitMin: Int?,
    val schedules: List<ParentSchedule>,
)

/**
 * Sumber data tab Jadwal orang tua.
 *
 * Batas total dan jadwal dibaca dari snapshot `/policy` yang sama dengan yang
 * dipakai HP anak, sehingga yang tampil di layar orang tua adalah aturan yang
 * benar-benar ditegakkan — bukan salinan terpisah yang bisa berbeda.
 */
interface ScheduleRepository {
    suspend fun settings(childId: String): LoadResult<ScheduleSettings>

    /**
     * Simpan batas pemakaian total semua aplikasi.
     *
     * @param minutes `null` = hapus batas total. Nilai 1..[MAX_DAILY_LIMIT_MIN].
     */
    suspend fun setDailyLimit(childId: String, minutes: Int?): LoadResult<Unit>

    companion object {
        /** Batas atas yang diterima server (24 jam) — lihat API.md §2. */
        const val MAX_DAILY_LIMIT_MIN = 1440
    }
}

@Singleton
class DefaultScheduleRepository @Inject constructor(
    private val api: ParentApi,
    private val sessionStore: SessionStore,
) : ScheduleRepository {

    override suspend fun settings(childId: String): LoadResult<ScheduleSettings> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.policy(childId = childId, since = 0) }
            .fold(
                onSuccess = { response ->
                    LoadResult.Success(
                        ScheduleSettings(
                            // Nilai ≤ 0 dari server dianggap "belum ditetapkan":
                            // menampilkannya sebagai "0 menit" akan mengunci semua
                            // aplikasi sepanjang hari.
                            dailyLimitMin = response.dailyLimitMin?.takeIf { it > 0 },
                            schedules = response.schedules.mapNotNull { it.toParentSchedule() },
                        ),
                    )
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    override suspend fun setDailyLimit(childId: String, minutes: Int?): LoadResult<Unit> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        if (minutes != null && minutes !in 1..ScheduleRepository.MAX_DAILY_LIMIT_MIN) {
            return LoadResult.Failure(LIMIT_OUT_OF_RANGE)
        }
        return runCatching {
            api.setDailyLimit(childId, DailyLimitUpdate(dailyLimitMin = minutes))
        }.fold(
            onSuccess = { LoadResult.Success(Unit) },
            onFailure = { LoadResult.Failure(it.toReadableMessage()) },
        )
    }

    private companion object {
        const val NOT_SIGNED_IN = "Anda belum masuk. Batas harian tidak dapat diubah."
        const val LIMIT_OUT_OF_RANGE =
            "Batas harian harus antara 1 dan ${ScheduleRepository.MAX_DAILY_LIMIT_MIN} menit."
    }
}

/**
 * Jadwal dari `/policy` → bentuk yang dipakai layar orang tua.
 *
 * Jadwal yang datanya tidak masuk akal dilewati, sama seperti `PolicyMapper` di
 * HP anak: menampilkan jadwal yang tidak pernah ditegakkan berarti menjanjikan
 * aturan yang tidak berjalan (Larangan L8).
 */
private fun id.penjagaanak.core.data.remote.ScheduleDto.toParentSchedule(): ParentSchedule? {
    val id = this.id?.trim().orEmpty()
    if (id.isEmpty()) return null
    val mulai = startTime?.takeIf { it.isNotBlank() } ?: return null
    val selesai = endTime?.takeIf { it.isNotBlank() } ?: return null
    val mode = when (this.mode?.trim()?.lowercase()) {
        "lock_all" -> ScheduleMode.KunciSemua
        "allow_only" -> ScheduleMode.HanyaYangDiizinkan
        else -> return null
    }
    val hari = (this.days ?: emptyList()).filter { it in 1..7 }.toSet()
    if (hari.isEmpty()) return null

    return ParentSchedule(
        id = id,
        name = name?.takeIf { it.isNotBlank() } ?: "Jadwal",
        days = hari,
        startTime = mulai.take(5),
        endTime = selesai.take(5),
        mode = mode,
        allowedPackages = allowedPackages.orEmpty().filter { it.isNotBlank() },
    )
}
