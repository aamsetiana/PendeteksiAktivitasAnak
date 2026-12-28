package id.penjagaanak.child.launcher

import id.penjagaanak.core.policy.ReasonCode

/**
 * Teks layar blokir untuk satu sebab.
 *
 * **Mengapa dipisah dan diuji:** layar blokir dulu selalu berjudul "Waktu bermain
 * habis" apa pun sebabnya. Anak yang aplikasinya diblokir orang tua lalu membaca
 * "waktumu habis" akan menunggu sampai besok untuk hal yang tidak akan berubah —
 * dan orang tua dikira sudah memberi batas waktu yang tidak pernah ia atur
 * (Larangan L8). Sebabnya harus disebut apa adanya.
 */
data class BlockReasonText(
    val title: String,
    val reason: String,
)

/**
 * Terjemahkan [ReasonCode] menjadi kalimat untuk anak.
 *
 * Nada bahasa mengikuti `DESIGN.md` §6 no. 3: tidak menyalahkan, menjelaskan, dan
 * selalu menyebut jalan keluar (minta izin ke orang tua).
 */
fun blockReasonText(reason: ReasonCode): BlockReasonText = when (reason) {
    ReasonCode.DAILY_LIMIT_REACHED -> BlockReasonText(
        title = "Waktu bermain habis",
        reason = "Waktu bermainmu untuk hari ini sudah habis.",
    )

    // Batas **total** semua aplikasi, bukan batas aplikasi ini. Disebut apa
    // adanya supaya anak tidak mengira aplikasi ini punya batas sendiri.
    ReasonCode.TOTAL_DAILY_LIMIT_REACHED -> BlockReasonText(
        title = "Waktu bermain hari ini habis",
        reason = "Total waktu bermainmu hari ini sudah habis. Besok bisa dipakai lagi, " +
            "atau minta tambahan waktu ke orang tua.",
    )

    ReasonCode.SCHEDULE_BLOCK -> BlockReasonText(
        title = "Sekarang jam belajar",
        reason = "Jadwal dari orang tua sedang berlaku, jadi aplikasi ini belum bisa dibuka.",
    )

    ReasonCode.APP_RULE_BLOCK,
    ReasonCode.CATEGORY_BLOCK,
    ReasonCode.AGE_PROFILE_DEFAULT_BLOCK,
    ReasonCode.UNKNOWN_TARGET,
    -> BlockReasonText(
        title = "Aplikasi ini dikunci",
        reason = "Orang tua belum mengizinkan aplikasi ini.",
    )

    ReasonCode.WEB_BLOCKLIST -> BlockReasonText(
        title = "Situs ini diblokir",
        reason = "Situs ini masuk daftar yang tidak diizinkan orang tua.",
    )

    ReasonCode.TAMPER_LOCKED -> BlockReasonText(
        title = "HP sedang dikunci",
        reason = "Pengaturan perlindungan sedang tidak aktif, jadi semua aplikasi dikunci " +
            "sementara.",
    )

    // Alasan yang sebenarnya berarti "boleh". Layar blokir tidak seharusnya
    // dipanggil untuk ini; kalau sampai terjadi, jangan mengarang sebab.
    ReasonCode.EMERGENCY_ALLOWLIST,
    ReasonCode.SCHEDULE_ALLOW_ONLY,
    ReasonCode.TIME_GRANT,
    ReasonCode.WEB_ALLOWLIST,
    ReasonCode.APP_RULE_ALLOW,
    ReasonCode.CATEGORY_ALLOW,
    ReasonCode.AGE_PROFILE_DEFAULT_ALLOW,
    ReasonCode.APP_RULE_LIMITED,
    ReasonCode.CATEGORY_LIMITED,
    -> BlockReasonText(
        title = "Aplikasi ini belum bisa dibuka",
        reason = "Coba lagi sebentar lagi, ya.",
    )
}
