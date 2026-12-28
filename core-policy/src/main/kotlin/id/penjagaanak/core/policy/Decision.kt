package id.penjagaanak.core.policy

/** Jenis target yang dievaluasi. */
enum class TargetType { APP, DOMAIN }

/** Hasil keputusan PolicyEngine. */
enum class Decision { ALLOW, BLOCK, LIMITED }

/**
 * Alasan keputusan — untuk audit, penjelasan ramah anak, dan pengujian.
 * Setiap nilai WAJIB punya minimal satu unit test (lihat PolicyEngineTest).
 */
enum class ReasonCode {
    TAMPER_LOCKED,
    EMERGENCY_ALLOWLIST,
    SCHEDULE_ALLOW_ONLY,
    SCHEDULE_BLOCK,
    TIME_GRANT,
    WEB_ALLOWLIST,
    WEB_BLOCKLIST,
    APP_RULE_ALLOW,
    APP_RULE_BLOCK,
    APP_RULE_LIMITED,
    CATEGORY_ALLOW,
    CATEGORY_BLOCK,
    CATEGORY_LIMITED,
    /** Batas harian **aplikasi/kategori** yang bersangkutan tercapai. */
    DAILY_LIMIT_REACHED,
    /** Batas harian **total semua aplikasi** yang ditetapkan orang tua tercapai. */
    TOTAL_DAILY_LIMIT_REACHED,
    AGE_PROFILE_DEFAULT_ALLOW,
    AGE_PROFILE_DEFAULT_BLOCK,
    UNKNOWN_TARGET,
}
