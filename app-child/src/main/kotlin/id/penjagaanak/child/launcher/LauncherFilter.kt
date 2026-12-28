package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.Decision
import id.penjagaanak.core.policy.PolicyEngine
import id.penjagaanak.core.policy.PolicyInput
import id.penjagaanak.core.policy.PolicyResult
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TargetType
import id.penjagaanak.core.policy.TimeGrant
import java.time.Instant
import java.time.ZoneId

/** Satu aplikasi yang boleh tampil di launcher anak. */
data class LauncherApp(
    val packageName: String,
    val label: String,
)

/**
 * Satu ikon di launcher, beserta keputusan yang berlaku **saat ini**.
 *
 * [result] dibawa-bawa supaya layar blokir bisa menyebut sebab yang sebenarnya
 * (waktu habis, jadwal, atau diblokir orang tua) alih-alih selalu "waktu bermain
 * habis" (FR-06, Larangan L8).
 */
data class LauncherEntry(
    val app: LauncherApp,
    val result: PolicyResult,
) {
    /** Boleh dibuka sekarang? */
    val isOpenable: Boolean get() = result.decision != Decision.BLOCK
}

/**
 * Menyaring aplikasi terpasang menjadi yang boleh dibuka anak.
 *
 * Keputusan memakai [PolicyEngine] yang sama dengan penegakan aturan — launcher
 * dan blokir tidak boleh berbeda pendapat (ADR-002: default allowlist).
 *
 * Prinsip ADR-002: **semua terkunci**, kecuali yang dibuka orang tua. Karena
 * onboarding (yang mengisi allowlist) belum dibangun, [defaultRules] memakai
 * daftar awal kecil yang eksplisit — bukan "semua boleh".
 *
 * Daftar awal hanya dipakai bila perangkat **belum** menerima aturan dari orang
 * tua (mis. belum pairing atau belum pernah online). Setelah aturan diterima,
 * `LauncherViewModel` memakai aturan server dan daftar ini tidak dipakai lagi.
 */
object LauncherFilter {

    /**
     * Aplikasi yang umum dipakai anak SD dan dianggap aman sebagai titik awal.
     *
     * Sengaja pendek dan mudah dibaca orang tua. Semua di luar daftar ini
     * **tidak tampil** sampai orang tua mengizinkannya.
     */
    val STARTER_ALLOWLIST: Set<String> = setOf(
        // Komunikasi keluarga
        "com.whatsapp",
        // Belajar & referensi
        "org.wikipedia",
        "com.google.android.apps.classroom",
        "com.google.android.calculator",
        "com.google.android.apps.docs",
        // Media anak
        "com.google.android.youtube",
        "com.spotify.music",
        // Kamera & galeri
        "com.google.android.apps.photos",
        // Alat dasar
        "com.android.deskclock",
        "com.google.android.keep",
    )

    /**
     * Aturan awal: semua terkunci, hanya [STARTER_ALLOWLIST] yang dibuka.
     *
     * `ageProfile = SD_AWAL` membuat default engine = BLOCK, lalu tiap aplikasi
     * dalam daftar awal diberi `ALLOWED` secara eksplisit.
     */
    fun defaultRules(): PolicyRules = PolicyRules(
        ageProfile = AgeProfile.SD_AWAL,
        appRules = STARTER_ALLOWLIST.associateWith { RuleStatus.ALLOWED },
    )

    /**
     * Evaluasi satu aplikasi dengan aturan yang sedang berlaku.
     *
     * Dipakai saat anak menekan ikon: hasilnya menentukan apakah aplikasi dibuka
     * atau layar blokir ditampilkan beserta sebabnya.
     */
    fun evaluate(
        packageName: String,
        rules: PolicyRules,
        grants: List<TimeGrant> = emptyList(),
        usageTodayMs: Long = 0L,
        /**
         * Pemakaian **semua aplikasi** hari ini, untuk batas harian total
         * (`rules.dailyLimitMs`).
         *
         * Dipisah dari [usageTodayMs] karena dua angka itu berbeda: batas aplikasi
         * dibandingkan dengan pemakaian aplikasi itu, sedangkan batas total
         * dibandingkan dengan gabungan seluruh aplikasi.
         */
        totalUsageTodayMs: Long = 0L,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): PolicyResult = PolicyEngine().evaluate(
        PolicyInput(
            now = now,
            zone = zone,
            targetType = TargetType.APP,
            target = packageName,
            category = null,
            tamperLocked = false,
            grants = grants,
            rules = rules,
            usageTodayMs = usageTodayMs,
            totalUsageTodayMs = totalUsageTodayMs,
        ),
    )

    /**
     * Ikon yang tampil di launcher, beserta keputusan saat ini.
     *
     * Yang tampil **hanya** aplikasi yang sudah diberi aturan eksplisit
     * (`ALLOWED`/`LIMITED`) — yaitu yang memang dipilih orang tua (atau daftar
     * awal). Aplikasi lain tetap tersembunyi: menampilkan seluruh aplikasi
     * terpasang (Play Store, Pengaturan) sebagai "terkunci" hanya membuat launcher
     * penuh hal yang tidak bisa dipakai.
     *
     * Aplikasi `LIMITED` yang waktunya sudah habis **tetap tampil** dengan
     * keputusan `BLOCK`. Sebelumnya aplikasi seperti itu hilang sama sekali:
     * anak melihat ikonnya lenyap tanpa penjelasan dan tidak punya jalan untuk
     * meminta tambahan waktu (FR-06/FR-07).
     */
    fun entries(
        installed: List<LauncherApp>,
        rules: PolicyRules = defaultRules(),
        grants: List<TimeGrant> = emptyList(),
        /** Pemakaian per aplikasi hari ini; dipakai aturan `LIMITED`. */
        usageByPackage: Map<String, Long> = emptyMap(),
        /**
         * Total pemakaian semua aplikasi hari ini; dipakai batas harian total.
         *
         * Default `0` berarti "tidak diketahui" — pemanggil yang punya angkanya
         * (launcher) wajib mengisinya, karena tanpa angka ini batas total tidak
         * pernah tercapai.
         */
        totalUsageTodayMs: Long = 0L,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LauncherEntry> = installed
        .distinctBy { it.packageName }
        .filter { app -> isChosenByParent(app.packageName, rules, grants, now) }
        .map { app ->
            LauncherEntry(
                app = app,
                result = evaluate(
                    packageName = app.packageName,
                    rules = rules,
                    grants = grants,
                    usageTodayMs = usageByPackage[app.packageName] ?: 0L,
                    totalUsageTodayMs = totalUsageTodayMs,
                    now = now,
                    zone = zone,
                ),
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.app.label })

    /** Aplikasi yang boleh dibuka sekarang (dipakai test & pemanggil sederhana). */
    fun allowed(
        installed: List<LauncherApp>,
        rules: PolicyRules = defaultRules(),
        grants: List<TimeGrant> = emptyList(),
        usageByPackage: Map<String, Long> = emptyMap(),
        totalUsageTodayMs: Long = 0L,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LauncherApp> = entries(
        installed = installed,
        rules = rules,
        grants = grants,
        usageByPackage = usageByPackage,
        totalUsageTodayMs = totalUsageTodayMs,
        now = now,
        zone = zone,
    ).filter { it.isOpenable }.map { it.app }

    /**
     * Batas waktu yang berlaku untuk satu aplikasi, bila orang tua menetapkannya.
     *
     * Tidak dipakai layar blokir: layar blokir memakai [blockedTimeFacts] agar
     * angka yang ditampilkan cocok dengan sebab blokirnya (batas aplikasi vs
     * batas total). Fungsi ini hanya untuk pemanggil yang memang ingin batas satu
     * aplikasi tanpa memedulikan sebab blokir.
     */
    fun appLimitMs(packageName: String, rules: PolicyRules): Long? =
        rules.appLimitsMs[packageName]

    /** Status aturan yang membuat aplikasi tampil di launcher. */
    private val VISIBLE_STATUSES = setOf(RuleStatus.ALLOWED, RuleStatus.LIMITED)

    /**
     * Apakah aplikasi ini dipilih orang tua (atau daftar awal) sehingga pantas
     * tampil?
     *
     * Izin sementara ikut dihitung: orang tua yang menyetujui permintaan untuk
     * aplikasi yang diblokir mengharapkan ikonnya muncul, bukan tetap tersembunyi
     * sampai aturan permanen diubah.
     */
    private fun isChosenByParent(
        packageName: String,
        rules: PolicyRules,
        grants: List<TimeGrant>,
        now: Instant,
    ): Boolean = rules.appRules[packageName] in VISIBLE_STATUSES ||
        grants.any { it.target == packageName && it.expiresAt.isAfter(now) }
}
