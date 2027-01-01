package id.penjagaanak.child.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Uji normalisasi dan pencocokan batas label nama domain.
 *
 * **Risiko bila salah:** pencocokan sufiks tanpa batas label membuat
 * `notyoutube.com` ikut cocok dengan aturan `youtube.com` (salah blokir atau
 * salah izinkan), sedangkan domain dengan titik akhir FQDN atau huruf besar
 * dapat melewati aturan blokir orang tua (bypass filter web).
 */
class DomainNameTest {

    @Test
    fun `normalisasi memangkas spasi huruf kecil dan titik akhir FQDN`() {
        assertEquals("www.youtube.com", DomainName.normalize("  WWW.YouTube.COM.  "))
        assertEquals("sekolah.go.id", DomainName.normalize("Sekolah.Go.Id"))
    }

    @Test
    fun `normalisasi menolak input kosong titik awal label kosong dan karakter ilegal`() {
        val invalid = listOf(
            "",
            "   ",
            ".",
            ".example.com",
            "a..b.com",
            "https://example.com",
            "example.com/path",
            "bad domain.com",
            "ex@mple.com",
            "example.com:443",
        )
        invalid.forEach { raw ->
            assertNull("Seharusnya ditolak: '$raw'", DomainName.normalize(raw))
        }
    }

    @Test
    fun `normalisasi menolak label lebih dari 63 karakter dan domain lebih dari 253 karakter`() {
        val label63 = "a".repeat(63)
        val label64 = "a".repeat(64)
        assertEquals("$label63.com", DomainName.normalize("$label63.com"))
        assertNull(DomainName.normalize("$label64.com"))

        // 4 label x 62 + 3 titik + "co" = 253 (sah) vs + "m" = 254 (terlalu panjang).
        val seg = "a".repeat(62)
        val len253 = "$seg.$seg.$seg.$seg.c"
        val len254 = "$seg.$seg.$seg.$seg.co"
        assertEquals(253, len253.length)
        assertEquals(len253, DomainName.normalize(len253))
        assertEquals(254, len254.length)
        assertNull(DomainName.normalize(len254))
    }

    @Test
    fun `parentChain menghasilkan domain dari paling spesifik ke TLD`() {
        val chain = DomainName.parentChain("m.sub.youtube.com").toList()
        assertEquals(
            listOf("m.sub.youtube.com", "sub.youtube.com", "youtube.com", "com"),
            chain,
        )
    }

    @Test
    fun `matchesAny cocok pada batas label dan menolak sufiks palsu`() {
        val rules = setOf("YouTube.com.")

        assertEquals("youtube.com", DomainName.matchesAny("youtube.com", rules))
        assertEquals("youtube.com", DomainName.matchesAny("www.youtube.com", rules))
        assertEquals("youtube.com", DomainName.matchesAny("m.sub.youtube.com.", rules))
        assertNull(
            "notyoutube.com bukan subdomain dari youtube.com",
            DomainName.matchesAny("notyoutube.com", rules),
        )
    }

    @Test
    fun `matchesAny mengembalikan aturan yang paling spesifik`() {
        val rules = setOf("example.com", "edu.example.com", "id")

        assertEquals("edu.example.com", DomainName.matchesAny("app.edu.example.com", rules))
        assertEquals("example.com", DomainName.matchesAny("blog.example.com", rules))
    }
}
