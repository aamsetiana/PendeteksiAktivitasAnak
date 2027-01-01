package id.penjagaanak.child.filter

import java.util.Locale

/** Hasil kecocokan domain terhadap blocklist lokal. */
data class BlocklistMatch(
    val matchedDomain: String,
    val category: String,
)

/**
 * Blocklist domain di memori berbasis reverse-label suffix Trie (RANCANGAN §3.3).
 *
 * Penelusuran dimulai dari label paling kanan (TLD -> domain utama -> subdomain)
 * sehingga pencocokan subdomain cepat dan tidak pernah salah cocok pada sufiks
 * tanpa batas label (mis. `antijudi.com` tidak cocok dengan `judi.com`).
 */
class DomainBlocklist private constructor(
    private val root: Node,
    val size: Int,
) {

    /**
     * Kembalikan entri blocklist **paling spesifik** yang cocok pada batas label,
     * atau `null` bila tidak ada.
     *
     * Penelusuran berjalan dari TLD ke dalam, jadi kecocokan yang ditemukan lebih
     * dulu justru yang paling umum (`example.com`). Mengembalikannya begitu saja
     * membuat entri khusus (`badsite.example.com` berkategori `adult`) tertutup
     * oleh induknya yang berkategori `ads` — kategori salah, dan pengecualian
     * `ALLOWED` untuk kategori `adult` tidak pernah berlaku.
     */
    fun match(domain: String): BlocklistMatch? {
        val normalized = DomainName.normalize(domain) ?: return null
        val labels = normalized.split('.')
        var node = root
        var matchedLabels = 0
        var best: BlocklistMatch? = null
        for (i in labels.lastIndex downTo 0) {
            // Label yang tidak ada di trie berarti tidak ada kecocokan lebih dalam.
            val next = node.children[labels[i]] ?: return best
            node = next
            matchedLabels++
            val category = node.category
            if (category != null) {
                val matchedDomain = labels.subList(labels.size - matchedLabels, labels.size)
                    .joinToString(".")
                best = BlocklistMatch(matchedDomain = matchedDomain, category = category)
            }
        }
        return best
    }

    operator fun contains(domain: String): Boolean = match(domain) != null

    private class Node(
        val children: HashMap<String, Node> = HashMap(),
        var category: String? = null,
    )

    class Builder {
        private val root = Node()
        private var count = 0

        fun add(domain: String, category: String = DEFAULT_CATEGORY): Builder {
            val normalized = DomainName.normalize(domain) ?: return this
            val labels = normalized.split('.')
            var node = root
            for (i in labels.lastIndex downTo 0) {
                node = node.children.getOrPut(labels[i]) { Node() }
            }
            if (node.category == null) {
                count++
            }
            node.category = category
            return this
        }

        fun addAll(domains: Iterable<String>, category: String = DEFAULT_CATEGORY): Builder {
            domains.forEach { add(it, category) }
            return this
        }

        fun build(): DomainBlocklist = DomainBlocklist(root = root, size = count)
    }

    companion object {
        const val DEFAULT_CATEGORY = "blocklist"

        val EMPTY: DomainBlocklist = Builder().build()

        private val IGNORED_HOSTS = setOf(
            "localhost",
            "localhost.localdomain",
            "broadcasthost",
        )

        private val IPV4_PATTERN = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

        /**
         * Parse daftar domain dalam tiga format umum: domain polos, format hosts
         * (`0.0.0.0 bad.example`), dan aturan AdBlock (`||bad.example^`).
         */
        fun parse(
            lines: Sequence<String>,
            defaultCategory: String = DEFAULT_CATEGORY,
        ): DomainBlocklist {
            val builder = Builder()
            for (rawLine in lines) {
                val withoutComment = rawLine.substringBefore('#').trim()
                if (withoutComment.isEmpty() || withoutComment.startsWith('!')) continue

                if (withoutComment.startsWith("||")) {
                    val candidate = withoutComment
                        .removePrefix("||")
                        .substringBefore('^')
                        .trim()
                    if (isBlockableDomain(candidate)) {
                        builder.add(candidate, defaultCategory)
                    }
                    continue
                }

                val tokens = withoutComment.split(Regex("""\s+"""))
                if (tokens.isEmpty()) continue

                val domains = if (isIpLiteral(tokens.first())) tokens.drop(1) else tokens
                for (token in domains) {
                    if (isBlockableDomain(token)) {
                        builder.add(token, defaultCategory)
                    }
                }
            }
            return builder.build()
        }

        private fun isBlockableDomain(candidate: String): Boolean {
            if (isIpLiteral(candidate)) return false
            val normalized = DomainName.normalize(candidate) ?: return false
            return normalized !in IGNORED_HOSTS
        }

        private fun isIpLiteral(value: String): Boolean {
            val lower = value.trim().lowercase(Locale.ROOT)
            return ':' in lower || IPV4_PATTERN.matches(lower)
        }
    }
}
