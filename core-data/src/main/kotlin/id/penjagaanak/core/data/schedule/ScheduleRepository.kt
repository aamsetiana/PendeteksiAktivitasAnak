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
    /**
     * `false` = jadwal disimpan tetapi **tidak ditegakkan** (sakelar di tab
     * Jadwal). Bawaannya `true` supaya server versi lama yang belum mengenal
     * field ini tetap dianggap menyalakan jadwalnya.
     */
    val enabled: Boolean = true,
)

/** Mode jadwal, sama dengan nilai `schedules.mode` di server. */
enum class ScheduleMode {
    /** Semua aplikasi dikunci. */
    KunciSemua,

    /** Hanya aplikasi di allowlist yang boleh dibuka. */
    HanyaYangDiizinkan,
}

/** Aplikasi yang boleh dibuka (status `allowed`), untuk mode `allow_only`. */
data class AllowedApp(val packageName: String, val label: String?)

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
    /**
     * Aplikasi berstatus `allowed` di `/policy`.
     *
     * Dipakai dialog jadwal untuk mode "hanya aplikasi yang diizinkan", supaya
     * orang tua memilih dari aplikasi yang sudah pernah diizinkan — bukan
     * mengetik nama paket yang tidak pernah ia lihat di tab Aplikasi.
     *
     * Catatan penting: jadwal diperiksa **sebelum** aturan per-aplikasi
     * (`PolicyEngine` langkah 3), jadi paket yang masuk allowlist jadwal akan
     * terbuka selama jadwal berlaku meskipun di tab Aplikasi statusnya
     * `blocked`. Karena itu daftar ini sengaja dibatasi ke aplikasi `allowed`.
     */
    val allowedApps: List<AllowedApp> = emptyList(),
)

/**
 * Data satu jadwal yang ditulis orang tua (API.md §2).
 *
 * Keadaan **lengkap** — bukan tambalan: mengirim sebagian membuat dua orang tua
 * yang membuka layar bersamaan bisa menghasilkan jadwal yang tidak pernah
 * dipilih siapa pun (nama baru dengan jam lama, atau sebaliknya).
 */
data class ScheduleDraft(
    val name: String,
    /** Hari ISO 1..7 (Senin = 1). */
    val days: Set<Int>,
    /** Jam `HH:MM` 24 jam, mis. `"18:00"`. */
    val startTime: String,
    val endTime: String,
    val mode: ScheduleMode,
    /** Hanya bermakna untuk [ScheduleMode.HanyaYangDiizinkan]. */
    val allowedPackages: List<String> = emptyList(),
    val enabled: Boolean = true,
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

    /**
     * Buat jadwal baru. Mengembalikan jadwal yang tersimpan (dengan `id` dari
     * server) — layar membutuhkannya untuk sakelar dan tombol hapus.
     */
    suspend fun createSchedule(childId: String, draft: ScheduleDraft): LoadResult<ParentSchedule>

    /**
     * Ganti seluruh isi jadwal yang sudah ada.
     *
     * Keadaan lengkap, termasuk [ScheduleDraft.enabled]; mengirim sebagian
     * membuat dua orang tua yang membuka layar bersamaan saling menimpa.
     */
    suspend fun updateSchedule(scheduleId: String, draft: ScheduleDraft): LoadResult<ParentSchedule>

    /** Hapus satu jadwal. */
    suspend fun deleteSchedule(scheduleId: String): LoadResult<Unit>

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
                            allowedApps = response.appRules
                                .filter { it.status.equals("allowed", ignoreCase = true) }
                                .map { AllowedApp(packageName = it.packageName, label = it.appLabel) },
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

    override suspend fun createSchedule(
        childId: String,
        draft: ScheduleDraft,
    ): LoadResult<ParentSchedule> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        // Validasi yang sama dengan server, dijalankan di sini supaya kesalahan
        // ketik tidak perlu menunggu jawaban jaringan — dan supaya pesannya jelas.
        draft.validate()?.let { return LoadResult.Failure(it) }
        return runCatching { api.createSchedule(childId, draft.toUpdate()) }
            .fold(
                onSuccess = { created ->
                    // Server hanya mengembalikan `id`; bentuk lengkapnya dirakit
                    // dari draf yang baru saja dikirim. Tanpa ini layar harus
                    // memuat ulang seluruh `/policy` hanya untuk satu baris baru.
                    LoadResult.Success(draft.toParentSchedule(created.id))
                },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    override suspend fun updateSchedule(
        scheduleId: String,
        draft: ScheduleDraft,
    ): LoadResult<ParentSchedule> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        draft.validate()?.let { return LoadResult.Failure(it) }
        return runCatching { api.updateSchedule(scheduleId, draft.toUpdate()) }
            .fold(
                onSuccess = { LoadResult.Success(draft.toParentSchedule(scheduleId)) },
                onFailure = { LoadResult.Failure(it.toReadableMessage()) },
            )
    }

    override suspend fun deleteSchedule(scheduleId: String): LoadResult<Unit> {
        if (sessionStore.current().isNullOrBlank()) return LoadResult.Failure(NOT_SIGNED_IN)
        return runCatching { api.deleteSchedule(scheduleId) }
            .fold(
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

/** Jam `HH:MM` 24 jam — sama dengan `TIME_RE` di Edge Function `schedules`. */
private val TIME_HHMM = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

/**
 * Periksa draf sebelum dikirim. `null` = valid; selain itu pesan untuk orang tua.
 *
 * Aturannya sengaja **sama** dengan server (`supabase/functions/schedules`):
 * menolak di satu sisi saja berarti orang tua baru tahu kesalahannya setelah
 * menunggu jawaban jaringan, atau lebih buruk, jadwal tersimpan tetapi tidak
 * pernah ditegakkan.
 *
 * Publik (bukan `internal`) karena dipakai dialog di modul `app-parent` untuk
 * mematikan tombol Simpan selama isian belum sah.
 */
fun ScheduleDraft.validate(): String? {
    if (name.isBlank()) return "Nama jadwal wajib diisi."
    if (days.isEmpty()) return "Pilih minimal satu hari."
    if (days.any { it !in 1..7 }) return "Hari jadwal tidak dikenal."
    if (!TIME_HHMM.matches(startTime)) return "Jam mulai harus berformat HH:MM."
    if (!TIME_HHMM.matches(endTime)) return "Jam selesai harus berformat HH:MM."
    // Mode `lock_all` mengunci semua aplikasi; allowlist tidak akan pernah
    // dibaca `PolicyEngine`, jadi menyimpannya berarti aturan yang tidak jalan.
    if (mode == ScheduleMode.KunciSemua && allowedPackages.isNotEmpty()) {
        return "Daftar aplikasi hanya berlaku untuk mode \"hanya aplikasi yang diizinkan\"."
    }
    // `allow_only` tanpa satu paket pun mengunci semuanya — sama dengan
    // `lock_all`, tetapi dengan nama yang menjanjikan sebaliknya.
    if (mode == ScheduleMode.HanyaYangDiizinkan &&
        allowedPackages.none { it.isNotBlank() }
    ) {
        return "Pilih minimal satu aplikasi untuk mode \"hanya aplikasi yang diizinkan\"."
    }
    return null
}

internal fun ScheduleDraft.toUpdate() = id.penjagaanak.core.data.remote.ScheduleUpdate(
    name = name.trim(),
    days = days.sorted(),
    startTime = startTime,
    endTime = endTime,
    mode = when (mode) {
        ScheduleMode.KunciSemua -> "lock_all"
        ScheduleMode.HanyaYangDiizinkan -> "allow_only"
    },
    allowedPackages = if (mode == ScheduleMode.HanyaYangDiizinkan) {
        allowedPackages.map { it.trim() }.filter { it.isNotEmpty() }
    } else {
        emptyList()
    },
    enabled = enabled,
)

/**
 * Bentuk [ParentSchedule] dari draf.
 *
 * Publik karena dipakai dua modul: repository (merakit jadwal yang baru dibuat
 * dari `id` yang dikembalikan server) dan test layar.
 */
fun ScheduleDraft.toParentSchedule(id: String) = ParentSchedule(
    id = id,
    name = name.trim().ifBlank { "Jadwal" },
    days = days.filter { it in 1..7 }.toSet(),
    startTime = startTime,
    endTime = endTime,
    mode = mode,
    allowedPackages = if (mode == ScheduleMode.HanyaYangDiizinkan) {
        allowedPackages.map { it.trim() }.filter { it.isNotEmpty() }
    } else {
        emptyList()
    },
    enabled = enabled,
)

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
        // Server versi lama tidak mengirim `enabled`; jadwal yang tersimpan saat
        // itu memang berlaku, jadi `null` dibaca sebagai `true`.
        enabled = enabled ?: true,
    )
}
