package id.penjagaanak.child.filter

import java.util.Locale

/**
 * Normalisasi dan pencocokan batas label nama domain untuk filter web lokal.
 *
 * Pencocokan memakai batas label penuh (bukan `endsWith` biasa) agar
 * `notyoutube.com` tidak pernah dianggap sama dengan `youtube.com`.
 */
object DomainName {

    private const val MAX_DOMAIN_LENGTH = 253
    private const val MAX_LABEL_LENGTH = 63

    /**
     * Normalisasi domain menjadi huruf kecil tanpa spasi dan tanpa titik akhir FQDN.
     *
     * Mengembalikan `null` untuk input kosong, URL, path, IP berformat ilegal,
     * label kosong (`a..b`), atau panjang di luar batas RFC 1035.
     */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim().removeSuffix(".")
        if (trimmed.isEmpty() || trimmed.startsWith(".") || trimmed.length > MAX_DOMAIN_LENGTH) {
            return null
        }

        val normalized = trimmed.lowercase(Locale.ROOT)
        val labels = normalized.split('.')
        for (label in labels) {
            if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) return null
            for (ch in label) {
                val allowed = ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_'
                if (!allowed) return null
            }
        }
        return normalized
    }

    /**
     * Urutan domain dari paling spesifik ke TLD, mis.
     * `"m.sub.youtube.com"` -> `"m.sub.youtube.com"`, `"sub.youtube.com"`, `"youtube.com"`, `"com"`.
     */
    fun parentChain(normalizedDomain: String): Sequence<String> = sequence {
        var current = normalizedDomain
        while (current.isNotEmpty()) {
            yield(current)
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) break
            current = current.substring(dotIndex + 1)
        }
    }

    /**
     * Cari aturan domain paling spesifik yang cocok pada batas label.
     *
     * Mengembalikan domain aturan yang sudah dinormalisasi, atau `null` bila
     * tidak ada yang cocok.
     */
    fun matchesAny(domain: String, ruleDomains: Set<String>): String? {
        if (ruleDomains.isEmpty()) return null
        val normalized = normalize(domain) ?: return null
        val normalizedRules = ruleDomains.mapNotNullTo(HashSet(ruleDomains.size)) { normalize(it) }
        return parentChain(normalized).firstOrNull { it in normalizedRules }
    }
}
