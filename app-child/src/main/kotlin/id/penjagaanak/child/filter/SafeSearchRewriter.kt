package id.penjagaanak.child.filter

/** Penyedia pencarian/video yang mendukung mode aman berbasis DNS. */
enum class SafeSearchProvider {
    GOOGLE,
    BING,
    DUCKDUCKGO,
    YOUTUBE,
    PIXABAY,
}

/** Hasil penulisan ulang domain ke host SafeSearch resmi penyedia. */
data class SafeSearchTarget(
    val originalDomain: String,
    val rewriteHost: String,
    val provider: SafeSearchProvider,
)

/**
 * Penulis ulang DNS SafeSearch (RANCANGAN §3.3, PRD FR-10 AC3).
 *
 * Untuk Google, hanya host pencarian eksak (`google.<tld>` dan `www.google.<tld>`)
 * yang ditulis ulang. Subdomain layanan belajar dan akun (`classroom.google.com`,
 * `docs.google.com`, `accounts.google.com`, `play.google.com`, `mail.google.com`)
 * sengaja dibiarkan agar tidak merusak akses sekolah anak.
 */
object SafeSearchRewriter {

    const val GOOGLE_SAFE_HOST = "forcesafesearch.google.com"
    const val BING_SAFE_HOST = "strict.bing.com"
    const val DUCKDUCKGO_SAFE_HOST = "safe.duckduckgo.com"
    const val YOUTUBE_STRICT_HOST = "restrict.youtube.com"
    const val PIXABAY_SAFE_HOST = "safesearch.pixabay.com"

    private val GOOGLE_SEARCH_DOMAINS: Set<String> = setOf(
        "com",
        "co.id",
        "com.sg",
        "com.my",
        "co.uk",
        "com.au",
        "co.jp",
        "de",
        "fr",
        "ca",
        "co.in",
        "com.br",
        "com.ph",
        "co.th",
        "com.vn",
    ).flatMapTo(HashSet()) { tld -> listOf("google.$tld", "www.google.$tld") }

    private val BING_SEARCH_DOMAINS: Set<String> = setOf(
        "bing.com",
        "www.bing.com",
    )

    private val DUCKDUCKGO_DOMAINS: Set<String> = setOf(
        "duckduckgo.com",
        "www.duckduckgo.com",
        "start.duckduckgo.com",
        "html.duckduckgo.com",
        "lite.duckduckgo.com",
    )

    private val YOUTUBE_DOMAINS: Set<String> = setOf(
        // Apex wajib ikut: tanpa ini anak cukup mengetik `youtube.com` (tanpa
        // `www.`) untuk melewati pembatasan video.
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtubei.googleapis.com",
        "youtube.googleapis.com",
        "www.youtube-nocookie.com",
        "youtube-nocookie.com",
    )

    private val PIXABAY_DOMAINS: Set<String> = setOf(
        "pixabay.com",
        "www.pixabay.com",
    )

    /**
     * Kembalikan host SafeSearch untuk [domain], atau `null` bila bukan target
     * penulisan ulang.
     */
    fun rewrite(
        domain: String,
        enforceYoutubeRestricted: Boolean = true,
    ): SafeSearchTarget? {
        val normalized = DomainName.normalize(domain) ?: return null
        return when {
            normalized in GOOGLE_SEARCH_DOMAINS ->
                SafeSearchTarget(normalized, GOOGLE_SAFE_HOST, SafeSearchProvider.GOOGLE)

            normalized in BING_SEARCH_DOMAINS ->
                SafeSearchTarget(normalized, BING_SAFE_HOST, SafeSearchProvider.BING)

            normalized in DUCKDUCKGO_DOMAINS ->
                SafeSearchTarget(normalized, DUCKDUCKGO_SAFE_HOST, SafeSearchProvider.DUCKDUCKGO)

            enforceYoutubeRestricted && normalized in YOUTUBE_DOMAINS ->
                SafeSearchTarget(normalized, YOUTUBE_STRICT_HOST, SafeSearchProvider.YOUTUBE)

            normalized in PIXABAY_DOMAINS ->
                SafeSearchTarget(normalized, PIXABAY_SAFE_HOST, SafeSearchProvider.PIXABAY)

            else -> null
        }
    }
}
