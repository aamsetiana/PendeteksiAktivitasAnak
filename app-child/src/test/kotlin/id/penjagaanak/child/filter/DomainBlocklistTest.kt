package id.penjagaanak.child.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uji blocklist domain berbasis reverse-label trie.
 *
 * **Risiko bila salah:** subdomain situs terlarang bisa lolos melewati filter,
 * atau situs aman seperti `antijudi.com` ikut diblokir secara keliru.
 */
class DomainBlocklistTest {

    @Test
    fun `pencocokan exact dan subdomain bekerja tanpa false positive sufiks`() {
        val list = DomainBlocklist.Builder()
            .add("Judi.COM.", category = "gambling")
            .add("ads.example.net", category = "ads")
            .build()

        assertEquals(2, list.size)

        val exact = list.match("judi.com")
        assertNotNull(exact)
        assertEquals("judi.com", exact!!.matchedDomain)
        assertEquals("gambling", exact.category)

        val sub = list.match("a.b.JUDI.com.")
        assertNotNull(sub)
        assertEquals("judi.com", sub!!.matchedDomain)
        assertEquals("gambling", sub.category)

        assertTrue("sub.ads.example.net" in list)
        assertFalse("example.net" in list)
        assertFalse("antijudi.com" in list)
        assertNull(list.match("antijudi.com"))
    }

    @Test
    fun `parse mendukung format polos hosts adblock komentar dan abaikan localhost atau IP`() {
        val lines = sequenceOf(
            "",
            "   # komentar hash",
            "! komentar adblock",
            "plain-bad.example # komentar inline",
            "0.0.0.0 host-one.example host-two.example # multi domain",
            "127.0.0.1 local-blocked.example",
            "0.0.0.0 localhost",
            "127.0.0.1 localhost.localdomain",
            "0.0.0.0 broadcasthost",
            "||tracker.example^\$third-party",
            "||ads-plain.example^",
            "192.168.1.1",
            "2001:db8::1",
        )

        val list = DomainBlocklist.parse(lines, defaultCategory = "adult")

        assertEquals(6, list.size)
        assertEquals(BlocklistMatch("plain-bad.example", "adult"), list.match("plain-bad.example"))
        assertEquals(BlocklistMatch("host-one.example", "adult"), list.match("www.host-one.example"))
        assertEquals(BlocklistMatch("host-two.example", "adult"), list.match("host-two.example"))
        assertEquals(BlocklistMatch("local-blocked.example", "adult"), list.match("local-blocked.example"))
        assertEquals(BlocklistMatch("tracker.example", "adult"), list.match("pixel.tracker.example"))
        assertEquals(BlocklistMatch("ads-plain.example", "adult"), list.match("ads-plain.example"))

        assertFalse("localhost" in list)
        assertFalse("localhost.localdomain" in list)
        assertFalse("broadcasthost" in list)
        assertFalse("192.168.1.1" in list)
    }

    @Test
    fun `blocklist kosong tidak memblokir apa pun`() {
        assertEquals(0, DomainBlocklist.EMPTY.size)
        assertNull(DomainBlocklist.EMPTY.match("example.com"))
    }

    @Test
    fun `entri paling spesifik menang saat induk dan subdomain sama-sama terdaftar`() {
        // Penelusuran trie berjalan dari TLD ke dalam, sehingga kecocokan pertama
        // yang ditemukan justru yang paling umum. Mengembalikannya membuat kategori
        // `adult` pada subdomain tertutup oleh kategori `ads` milik induknya.
        val list = DomainBlocklist.Builder()
            .add("example.com", category = "ads")
            .add("badsite.example.com", category = "adult")
            .build()

        assertEquals(
            BlocklistMatch("badsite.example.com", "adult"),
            list.match("badsite.example.com"),
        )
        assertEquals(
            BlocklistMatch("badsite.example.com", "adult"),
            list.match("cdn.badsite.example.com"),
        )
        assertEquals(
            BlocklistMatch("example.com", "ads"),
            list.match("lain.example.com"),
        )
    }
}
