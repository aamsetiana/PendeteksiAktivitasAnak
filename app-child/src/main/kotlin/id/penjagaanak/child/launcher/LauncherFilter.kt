package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.AgeProfile
import id.penjagaanak.core.policy.Decision
import id.penjagaanak.core.policy.PolicyEngine
import id.penjagaanak.core.policy.PolicyInput
import id.penjagaanak.core.policy.PolicyRules
import id.penjagaanak.core.policy.RuleStatus
import id.penjagaanak.core.policy.TargetType
import java.time.Instant
import java.time.ZoneId

/** Satu aplikasi yang boleh tampil di launcher anak. */
data class LauncherApp(
    val packageName: String,
    val label: String,
)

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

    fun allowed(
        installed: List<LauncherApp>,
        rules: PolicyRules = defaultRules(),
        /** Izin sementara dari orang tua (mis. "Izinkan 15 mnt"). */
        grants: List<id.penjagaanak.core.policy.TimeGrant> = emptyList(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LauncherApp> {
        val engine = PolicyEngine()
        return installed
            .distinctBy { it.packageName }
            .filter { app ->
                engine.evaluate(
                    PolicyInput(
                        now = now,
                        zone = zone,
                        targetType = TargetType.APP,
                        target = app.packageName,
                        category = null,
                        tamperLocked = false,
                        grants = grants,
                        rules = rules,
                        usageTodayMs = 0,
                        dailyLimitMs = null,
                    ),
                ).decision == Decision.ALLOW
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
}
