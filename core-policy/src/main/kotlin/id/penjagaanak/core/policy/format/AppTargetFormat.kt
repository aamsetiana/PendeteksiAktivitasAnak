package id.penjagaanak.core.policy.format

/**
 * Nama yang layak dibaca orang tua untuk **target** aturan — aplikasi atau domain.
 *
 * **Mengapa perlu dipisah dari [AppNameFormat]:** permintaan izin bisa menyangkut
 * domain (`target_type = "domain"`). Domain yang diproses sebagai nama paket akan
 * kehilangan bagian pentingnya: `contoh.com` menjadi **"Com"**, dan
 * `belajar.kemdikbud.go.id` menjadi **"Id"** — dua-duanya menyesatkan, karena
 * orang tua tidak bisa tahu situs apa yang sedang diminta anaknya.
 *
 * Aturannya sederhana dan bisa diperiksa:
 * - domain → tampilkan apa adanya (huruf kecil, tanpa `www.`), karena domain
 *   memang sudah nama yang dibaca manusia;
 * - aplikasi → rapikan nama paket lewat [AppNameFormat];
 * - kosong → sebut jenisnya ("Aplikasi"/"Situs"), bukan teks kosong.
 */
object AppTargetFormat {

    fun display(targetType: String?, target: String): String {
        val bersih = target.trim()
        return when {
            isTime(targetType) -> "Tambahan waktu bermain"
            bersih.isEmpty() -> if (isDomain(targetType)) "Situs" else "Aplikasi"
            isDomain(targetType) -> domain(bersih)
            else -> AppNameFormat.display(bersih)
        }
    }

    private fun isTime(targetType: String?): Boolean =
        targetType?.trim()?.lowercase() == "time"

    private fun isDomain(targetType: String?): Boolean =
        targetType?.trim()?.lowercase() == "domain"

    /**
     * Domain tanpa skema dan tanpa `www.`, huruf kecil.
     *
     * Server bisa saja mengirim `https://www.contoh.com/path`; yang ditampilkan
     * cukup `contoh.com` agar tidak melebar di layar.
     */
    private fun domain(raw: String): String = raw
        .substringAfter("://", raw)
        .substringBefore('/')
        .removePrefix("www.")
        .lowercase()
        .ifBlank { "Situs" }
}
