package id.penjagaanak.child.filter

import java.io.File
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Parser berkategori, verifikasi SHA-256, dan cache atomik blocklist lokal
 * (`RANCANGAN.md` §3.3, `PRD.md` FR-10 AC1).
 */
class BlocklistStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parser mendukung direktif kategori serta tiga format daftar domain`() {
        val lines = sequenceOf(
            "# header komentar umum",
            "",
            "uncategorized.example",
            "# category: malware",
            "bad-malware.example",
            "0.0.0.0 host-malware.example # catatan",
            "# category: adult",
            "||adult-site.example^",
            "# category: gambling",
            "127.0.0.1 slot-demo.example",
            "localhost",
            "127.0.0.1",
            "2001:db8::1",
            "! komentar adblock",
        )

        val blocklist = CategorizedBlocklistParser.parse(lines)

        assertEquals(DomainBlocklist.DEFAULT_CATEGORY, blocklist.match("uncategorized.example")?.category)
        assertEquals("malware", blocklist.match("sub.bad-malware.example")?.category)
        assertEquals("malware", blocklist.match("host-malware.example")?.category)
        assertEquals("adult", blocklist.match("www.adult-site.example")?.category)
        assertEquals("gambling", blocklist.match("slot-demo.example")?.category)
        assertNull(blocklist.match("localhost"))
        assertNull(blocklist.match("127.0.0.1"))
        assertEquals(5, blocklist.size)
    }

    @Test
    fun `parser membatasi jumlah baris maksimum agar memori aman`() {
        val oversized = sequence {
            yield("# category: malware")
            var i = 0
            while (i < 10) {
                yield("d$i.example")
                i++
            }
        }

        val limited = CategorizedBlocklistParser.parse(oversized, maxLines = 4)
        assertEquals(3, limited.size)
        assertNotNull(limited.match("d0.example"))
        assertNotNull(limited.match("d2.example"))
        assertNull(limited.match("d3.example"))
    }

    @Test
    fun `integritas sha256 cocok tanpa peka huruf besar dan menolak hash rusak`() {
        val bytes = "bad.example\n".toByteArray(StandardCharsets.UTF_8)
        val digest = BlocklistIntegrity.sha256Hex(bytes)

        assertEquals(64, digest.length)
        assertTrue(BlocklistIntegrity.matchesSha256(digest, digest.uppercase()))
        assertFalse(BlocklistIntegrity.matchesSha256(digest, "0".repeat(64)))
        assertFalse(BlocklistIntegrity.matchesSha256(digest, ""))
        assertFalse(BlocklistIntegrity.matchesSha256(digest, "not-a-sha256"))
    }

    @Test
    fun `FileBlocklistCacheStore menyimpan dan membaca ulang secara atomik beserta metadata`() {
        val dir = tempFolder.newFolder("blocklist")
        val store = FileBlocklistCacheStore(dir)
        val rawText = "# category: phishing\nphish.example\n"
        val rawBytes = rawText.toByteArray(StandardCharsets.UTF_8)
        val hash = BlocklistIntegrity.sha256Hex(rawBytes)
        val meta = BlocklistMetadata(
            source = BlocklistSource.LOCAL_CACHE,
            etag = "\"v1-etag\"",
            sha256 = hash,
            domainCount = 1,
            updatedAtEpochMs = 1_767_000_000_000L,
        )

        assertTrue(store.write(rawBytes, meta))
        val loaded = store.read()
        assertNotNull(loaded)
        assertEquals(rawText, loaded!!.rawText)
        assertEquals(meta, loaded.metadata)

        val tempFiles = dir.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }
        assertTrue("file sementara harus sudah bersih", tempFiles.isEmpty())
    }

    @Test
    fun `FileBlocklistCacheStore mengembalikan null saat metadata rusak`() {
        val dir = tempFolder.newFolder("blocklist-corrupt")
        val store = FileBlocklistCacheStore(dir)
        val rawBytes = "bad.example\n".toByteArray(StandardCharsets.UTF_8)
        assertTrue(
            store.write(
                rawBytes,
                BlocklistMetadata(
                    source = BlocklistSource.LOCAL_CACHE,
                    etag = "e1",
                    sha256 = BlocklistIntegrity.sha256Hex(rawBytes),
                    domainCount = 1,
                    updatedAtEpochMs = 100L,
                ),
            ),
        )

        File(dir, FileBlocklistCacheStore.META_FILE_NAME).writeText("domainCount=bukan-angka\n")
        assertNull(store.read())
    }

    @Test
    fun `FileBlocklistCacheStore menolak muatan melebihi batas tanpa menimpa cache lama`() {
        val dir = tempFolder.newFolder("blocklist-oversize")
        val store = FileBlocklistCacheStore(dir)
        val validBytes = "valid.example\n".toByteArray(StandardCharsets.UTF_8)
        val validMeta = BlocklistMetadata(
            source = BlocklistSource.LOCAL_CACHE,
            etag = "v1",
            sha256 = BlocklistIntegrity.sha256Hex(validBytes),
            domainCount = 1,
            updatedAtEpochMs = 123L,
        )
        assertTrue(store.write(validBytes, validMeta))

        val huge = ByteArray(CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES + 1) { 'a'.code.toByte() }
        assertFalse(store.write(huge, validMeta.copy(etag = "v2")))

        val loaded = store.read()
        assertNotNull(loaded)
        assertEquals("v1", loaded!!.metadata.etag)
        assertEquals("valid.example\n", loaded.rawText)
    }
}
