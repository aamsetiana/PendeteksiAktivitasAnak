package id.penjagaanak.child.usage

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Satu kejadian foreground/background dari `UsageStatsManager`.
 *
 * Dipisah dari kelas Android-nya supaya perhitungan durasi bisa diuji tanpa
 * perangkat — dan perhitungan itulah bagian yang paling mudah salah.
 */
data class ForegroundEvent(
    val packageName: String,
    val tsMs: Long,
    /** `true` = aplikasi masuk ke depan, `false` = keluar ke belakang. */
    val foreground: Boolean,
)

/**
 * Satu rentang waktu satu aplikasi berada di depan.
 *
 * [endMs] `null` berarti sesi masih berjalan pada saat pembacaan.
 */
data class ForegroundSession(
    val packageName: String,
    val startMs: Long,
    val endMs: Long?,
)

/**
 * Potongan pemakaian yang siap dicatat: satu aplikasi, satu hari, satu durasi.
 *
 * [day] memakai format ISO (`2026-12-05`) sesuai zona waktu perangkat, sama
 * dengan kunci tabel `daily_usage`.
 */
data class UsageSlice(
    val packageName: String,
    val day: String,
    val durationMs: Long,
    /** Waktu akhir potongan; dipakai sebagai `ts` event dan `nowMs` pencatatan. */
    val endMs: Long,
)

/**
 * Perhitungan murni: event UsageStats → sesi → potongan pemakaian per hari.
 *
 * **Mengapa tidak memakai `totalTimeInForeground` dari `queryUsageStats`:**
 * angka itu terikat pada *bucket* interval sistem (harian/mingguan), bukan pada
 * rentang yang kita minta, sehingga tidak bisa dipotong ke jendela "sejak
 * pembacaan terakhir". Dengan menghitung sendiri dari event, setiap milidetik
 * dihitung tepat satu kali — tidak dobel antar-polling dan tidak hilang saat
 * perangkat dimatikan.
 *
 * Aturan yang dijaga:
 * 1. Satu sesi tidak pernah dihitung dua kali (jendela polling berurutan).
 * 2. Sesi yang masih berjalan dihitung sampai [toMs], bukan diabaikan.
 * 3. Sesi yang menyeberang tengah malam dipecah ke dua hari.
 * 4. Jam mundur / event tidak berurutan tidak menghasilkan durasi negatif.
 */
object UsageSessionMath {

    /**
     * Ubah event mentah menjadi sesi.
     *
     * Event foreground tanpa pasangan background (mis. aplikasi masih terbuka
     * saat dibaca) menghasilkan sesi dengan `endMs = null`. Event background
     * tanpa foreground sebelumnya diabaikan: tanpa titik awal, durasinya tidak
     * bisa diketahui dan menebaknya akan menciptakan angka palsu (Larangan L8).
     */
    fun sessionsFrom(events: List<ForegroundEvent>, toMs: Long): List<ForegroundSession> {
        val sorted = events.sortedBy { it.tsMs }
        val sessions = mutableListOf<ForegroundSession>()
        var openPackage: String? = null
        var openStartMs = 0L

        for (event in sorted) {
            if (event.foreground) {
                // Dua foreground berurutan tanpa background: sesi sebelumnya
                // berakhir saat aplikasi lain mengambil alih layar.
                if (openPackage != null && openPackage != event.packageName) {
                    sessions += ForegroundSession(openPackage, openStartMs, event.tsMs)
                    openPackage = event.packageName
                    openStartMs = event.tsMs
                } else if (openPackage == null) {
                    openPackage = event.packageName
                    openStartMs = event.tsMs
                }
            } else if (openPackage == event.packageName) {
                sessions += ForegroundSession(openPackage, openStartMs, event.tsMs)
                openPackage = null
            }
        }

        // Masih di depan saat dibaca: hitung sampai sekarang. Bukan `toMs` yang
        // dikarang — `toMs` adalah waktu pembacaan itu sendiri.
        if (openPackage != null) {
            sessions += ForegroundSession(openPackage, openStartMs, null)
        }

        return sessions
    }

    /**
     * Potong sesi ke jendela `[fromMs, toMs]`, lalu pecah per hari lokal.
     *
     * Hanya bagian yang **belum pernah dicatat** yang dikembalikan: pemanggil
     * memajukan `fromMs` ke `toMs` setiap selesai mencatat. Tanpa pemotongan ini,
     * setiap polling akan menghitung ulang seluruh sesi hari itu dan angka
     * "waktu bermain" membengkak berkali-kali.
     */
    fun slices(
        sessions: List<ForegroundSession>,
        fromMs: Long,
        toMs: Long,
        zone: ZoneId,
    ): List<UsageSlice> {
        if (toMs <= fromMs) return emptyList()

        val perDay = linkedMapOf<Pair<String, String>, UsageSlice>()

        for (session in sessions) {
            val rawEnd = session.endMs ?: toMs
            val start = maxOf(session.startMs, fromMs)
            val end = minOf(rawEnd, toMs)
            if (end <= start) continue

            var cursor = start
            while (cursor < end) {
                val day = dayKey(cursor, zone)
                val nextMidnight = nextDayStartMs(cursor, zone)
                val pieceEnd = minOf(end, nextMidnight)
                val duration = pieceEnd - cursor
                if (duration > 0) {
                    val key = day to session.packageName
                    val existing = perDay[key]
                    perDay[key] = UsageSlice(
                        packageName = session.packageName,
                        day = day,
                        durationMs = (existing?.durationMs ?: 0L) + duration,
                        endMs = pieceEnd,
                    )
                }
                cursor = pieceEnd
            }
        }

        return perDay.values.toList()
    }

    /** Awal hari lokal untuk [nowMs] (00:00). */
    fun dayStartMs(nowMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /** Kunci hari ISO (`2026-12-05`) untuk [nowMs] di [zone]. */
    fun dayKey(nowMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString()

    /** Tanggal untuk [nowMs] di [zone]. */
    fun date(nowMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

    /** Hari dalam seminggu untuk [nowMs] di [zone]. */
    fun dayOfWeek(nowMs: Long, zone: ZoneId): DayOfWeek =
        date(nowMs, zone).dayOfWeek

    private fun nextDayStartMs(nowMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
