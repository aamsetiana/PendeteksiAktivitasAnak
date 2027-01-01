package id.penjagaanak.child.filter

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validasi URL remote dan pembacaan aliran berbatas byte untuk pembaruan blocklist.
 */
class BlocklistRemoteFetcherTest {

    @Test
    fun `BlocklistUrlValidator hanya menerima URL HTTPS publik tanpa kredensial`() {
        assertTrue(BlocklistUrlValidator.isAllowedRemoteUrl("https://aamsetiana.github.io/penjaga-anak/blocklist.txt"))
        assertTrue(BlocklistUrlValidator.isAllowedRemoteUrl("https://raw.githubusercontent.com/org/repo/main/list.txt"))

        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("http://aamsetiana.github.io/blocklist.txt"))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("file:///etc/passwd"))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("javascript:alert(1)"))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("https://example.invalid/blocklist.txt"))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("https://user:pass@aamsetiana.github.io/list.txt"))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl("   "))
        assertFalse(BlocklistUrlValidator.isAllowedRemoteUrl(""))
    }

    @Test
    fun `HttpBlocklistRemoteFetcher menolak URL tidak sah tanpa menyentuh jaringan`() = runTest {
        val fetcher = HttpBlocklistRemoteFetcher()
        assertEquals(
            RemoteFetchResult.InvalidUrl,
            fetcher.fetch("http://example.com/list.txt", etag = null),
        )
        assertEquals(
            RemoteFetchResult.InvalidUrl,
            fetcher.fetch("https://example.invalid/list.txt", etag = null),
        )
        assertEquals(
            RemoteFetchResult.InvalidUrl,
            fetcher.fetch("https://user:secret@aamsetiana.github.io/list.txt", etag = null),
        )
    }

    @Test
    fun `BoundedStreamReader menerima tepat batas maksimum dan menolak kelebihan satu byte`() {
        val exact = "1234567890".toByteArray(StandardCharsets.UTF_8)
        val ok = BoundedStreamReader.readUpTo(ByteArrayInputStream(exact), maxBytes = 10)
        assertArrayEquals(exact, ok)

        val overByOne = "12345678901".toByteArray(StandardCharsets.UTF_8)
        val rejected = BoundedStreamReader.readUpTo(ByteArrayInputStream(overByOne), maxBytes = 10)
        assertNull(rejected)
    }
}
