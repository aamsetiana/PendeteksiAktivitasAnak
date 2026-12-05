package id.penjagaanak.core.policy.format

/**
 * Mengubah nama paket menjadi label yang enak dibaca.
 *
 * Contoh: `com.google.android.youtube` → `Youtube`, `com.whatsapp` → `Whatsapp`,
 * `com.mojang.minecraftpe` → `Minecraft`, `com.instagram.android` → `Instagram`.
 *
 * Cara kerja: ambil segmen terakhir; bila segmen itu kata teknis (`android`,
 * `lite`, `pe`), mundur ke segmen sebelumnya. Pendekatan ini penting karena nama
 * paket seperti `com.instagram.android` berakhir dengan kata teknis sehingga
 * mengambil segmen terakhir saja menghasilkan "Android" — menyesatkan.
 *
 * Nama sebenarnya butuh `PackageManager` di perangkat anak, jadi ini penyederhanaan
 * yang jujur — bukan nama karangan.
 */
object AppNameFormat {

    /** Segmen paket teknis yang tidak perlu dibaca orang tua. */
    private val TECHNICAL_SEGMENTS = setOf("android", "lite", "pe", "app")

    /** Segmen pembalik domain — tidak pernah dipakai sebagai nama aplikasi. */
    private val DOMAIN_SEGMENTS = setOf("com", "org", "net", "io", "id", "co", "dev")

    fun display(packageName: String): String {
        if (packageName.isBlank()) return "Aplikasi"

        val segments = packageName.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) return "Aplikasi"

        // Mundur dari segmen terakhir melewati kata teknis, tetapi jangan pernah
        // berhenti di segmen pembalik domain dan selalu sisakan minimal satu segmen.
        var index = segments.lastIndex
        while (
            index > 0 &&
            segments[index].lowercase() in TECHNICAL_SEGMENTS &&
            segments[index - 1].lowercase() !in DOMAIN_SEGMENTS
        ) {
            index--
        }
        var name = segments[index]

        // `minecraftpe` tidak terpisah titik; buang akhiran teknis yang menempel
        // hanya bila masih menyisakan nama bermakna.
        for (suffix in listOf("pe", "lite")) {
            if (name.endsWith(suffix, ignoreCase = true) && name.length - suffix.length >= 3) {
                name = name.dropLast(suffix.length)
                break
            }
        }

        return name
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
            .ifBlank { "Aplikasi" }
    }
}
