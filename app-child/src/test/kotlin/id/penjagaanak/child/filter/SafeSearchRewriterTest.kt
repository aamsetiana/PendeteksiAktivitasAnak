package id.penjagaanak.child.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Uji penulis ulang DNS SafeSearch.
 *
 * **Risiko bila salah:** pencarian anak tidak dipaksa ke mode aman, atau
 * layanan belajar seperti Google Classroom/Docs ikut rusak karena semua
 * subdomain `google.com` ditulis ulang secara serampangan.
 */
class SafeSearchRewriterTest {

    @Test
    fun `menulis ulang domain pencarian google regional dan www`() {
        listOf("google.com", "www.google.com", "GOOGLE.CO.ID.", "www.google.co.id", "google.com.sg").forEach { d ->
            val target = SafeSearchRewriter.rewrite(d)
            assertNotNull("Seharusnya rewrite: $d", target)
            assertEquals(SafeSearchRewriter.GOOGLE_SAFE_HOST, target!!.rewriteHost)
            assertEquals(SafeSearchProvider.GOOGLE, target.provider)
        }
    }

    @Test
    fun `tidak menulis ulang subdomain layanan belajar dan akun google`() {
        listOf(
            "classroom.google.com",
            "docs.google.com",
            "accounts.google.com",
            "play.google.com",
            "mail.google.com",
            "drive.google.com",
        ).forEach { d ->
            assertNull("Tidak boleh merusak layanan Google: $d", SafeSearchRewriter.rewrite(d))
        }
    }

    @Test
    fun `menulis ulang bing duckduckgo dan pixabay`() {
        assertEquals(
            SafeSearchTarget("www.bing.com", SafeSearchRewriter.BING_SAFE_HOST, SafeSearchProvider.BING),
            SafeSearchRewriter.rewrite("www.bing.com"),
        )
        assertEquals(
            SafeSearchTarget("bing.com", SafeSearchRewriter.BING_SAFE_HOST, SafeSearchProvider.BING),
            SafeSearchRewriter.rewrite("bing.com"),
        )
        listOf("duckduckgo.com", "www.duckduckgo.com", "start.duckduckgo.com", "html.duckduckgo.com", "lite.duckduckgo.com")
            .forEach { d ->
                val target = SafeSearchRewriter.rewrite(d)
                assertNotNull(target)
                assertEquals(SafeSearchRewriter.DUCKDUCKGO_SAFE_HOST, target!!.rewriteHost)
                assertEquals(SafeSearchProvider.DUCKDUCKGO, target.provider)
            }
        assertEquals(
            SafeSearchTarget("pixabay.com", SafeSearchRewriter.PIXABAY_SAFE_HOST, SafeSearchProvider.PIXABAY),
            SafeSearchRewriter.rewrite("pixabay.com"),
        )
        assertEquals(
            SafeSearchTarget("www.pixabay.com", SafeSearchRewriter.PIXABAY_SAFE_HOST, SafeSearchProvider.PIXABAY),
            SafeSearchRewriter.rewrite("www.pixabay.com"),
        )
    }

    @Test
    fun `youtube mengikuti flag enforceYoutubeRestricted`() {
        listOf(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com",
            "youtubei.googleapis.com",
            "youtube.googleapis.com",
            "youtube-nocookie.com",
            "www.youtube-nocookie.com",
        )
            .forEach { d ->
                val strict = SafeSearchRewriter.rewrite(d, enforceYoutubeRestricted = true)
                assertNotNull("Seharusnya rewrite saat strict aktif: $d", strict)
                assertEquals(SafeSearchRewriter.YOUTUBE_STRICT_HOST, strict!!.rewriteHost)
                assertEquals(SafeSearchProvider.YOUTUBE, strict.provider)

                assertNull(
                    "Tidak boleh rewrite saat enforceYoutubeRestricted=false: $d",
                    SafeSearchRewriter.rewrite(d, enforceYoutubeRestricted = false),
                )
            }
    }

    @Test
    fun `domain biasa dan input rusak mengembalikan null`() {
        assertNull(SafeSearchRewriter.rewrite("wikipedia.org"))
        assertNull(SafeSearchRewriter.rewrite("notgoogle.com"))
        assertNull(SafeSearchRewriter.rewrite(""))
    }
}
