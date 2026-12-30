package id.penjagaanak.child.filter

import id.penjagaanak.core.policy.PolicyRules
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Siklus hidup [DefaultBlocklistRepository]: cache lokal -> aset bawaan -> sinkronisasi
 * HTTPS fail-safe yang tidak pernah merusak blocklist aktif.
 */
class BlocklistRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeBundledSource(
        private val lines: List<String>?,
    ) : BundledBlocklistSource {
        override fun readLines(): List<String>? = lines
    }

    private class FakeRemoteFetcher(
        var result: RemoteFetchResult,
    ) : BlocklistRemoteFetcher {
        var lastUrl: String? = null
        var lastEtag: String? = null
        var calls: Int = 0

        override suspend fun fetch(url: String, etag: String?): RemoteFetchResult {
            calls++
            lastUrl = url
            lastEtag = etag
            return result
        }
    }

    private class FakeConfig(
        var url: String? = null,
        var sha256: String? = null,
    ) : BlocklistSyncConfig {
        override fun remoteUrl(): String? = url
        override fun expectedSha256(): String? = sha256
    }

    private fun newRepo(
        cacheDir: File = tempFolder.newFolder(),
        bundled: List<String>? = listOf("# category: malware", "bundled-bad.example"),
        fetcher: BlocklistRemoteFetcher = FakeRemoteFetcher(RemoteFetchResult.NotModified),
        config: BlocklistSyncConfig = FakeConfig(),
        clockMs: () -> Long = { 1_767_000_000_000L },
    ): DefaultBlocklistRepository = DefaultBlocklistRepository(
        bundledSource = FakeBundledSource(bundled),
        cacheStore = FileBlocklistCacheStore(cacheDir),
        remoteFetcher = fetcher,
        syncConfig = config,
        clockMs = clockMs,
    )

    @Test
    fun `loadInitial memakai cache lokal yang sah sebelum aset bawaan`() = runTest {
        val dir = tempFolder.newFolder("pref-cache")
        val store = FileBlocklistCacheStore(dir)
        val cachedBytes = "# category: adult\ncached-bad.example\n".toByteArray(StandardCharsets.UTF_8)
        assertTrue(
            store.write(
                cachedBytes,
                BlocklistMetadata(
                    source = BlocklistSource.LOCAL_CACHE,
                    etag = "\"etag-1\"",
                    sha256 = BlocklistIntegrity.sha256Hex(cachedBytes),
                    domainCount = 1,
                    updatedAtEpochMs = 1000L,
                ),
            ),
        )

        val repo = newRepo(cacheDir = dir)
        val active = repo.loadInitial()

        assertEquals(BlocklistSource.LOCAL_CACHE, repo.metadata.value.source)
        assertEquals("\"etag-1\"", repo.metadata.value.etag)
        assertNotNull(active.match("cached-bad.example"))
        assertNull(active.match("bundled-bad.example"))
    }

    @Test
    fun `loadInitial jatuh ke aset bawaan bila cache hilang atau rusak`() = runTest {
        val dir = tempFolder.newFolder("bad-cache")
        File(dir, FileBlocklistCacheStore.LIST_FILE_NAME).writeText("rusak.example\n")
        File(dir, FileBlocklistCacheStore.META_FILE_NAME).writeText("sha256=tidak-cocok\n")

        val repo = newRepo(cacheDir = dir)
        val active = repo.loadInitial()

        assertEquals(BlocklistSource.BUNDLED_ASSET, repo.metadata.value.source)
        assertNotNull(active.match("bundled-bad.example"))
    }

    @Test
    fun `sync valid menyimpan cache atomik dan langsung dipakai WebFilterEngine`() = runTest {
        val remoteText = "# category: phishing\nnew-phish.example\n"
        val remoteBytes = remoteText.toByteArray(StandardCharsets.UTF_8)
        val sha = BlocklistIntegrity.sha256Hex(remoteBytes)
        val fetcher = FakeRemoteFetcher(RemoteFetchResult.Updated(remoteBytes, etag = "\"v2\""))
        val config = FakeConfig(
            url = "https://aamsetiana.github.io/penjaga-anak/blocklist.txt",
            sha256 = sha,
        )
        val dir = tempFolder.newFolder("sync-ok")
        val repo = newRepo(cacheDir = dir, fetcher = fetcher, config = config)
        repo.loadInitial()

        val result = repo.sync()
        assertEquals(BlocklistSyncResult.Updated(domainCount = 1, sha256 = sha), result)
        assertEquals(BlocklistSource.LOCAL_CACHE, repo.metadata.value.source)
        assertEquals("\"v2\"", repo.metadata.value.etag)

        val engine = WebFilterEngine(blocklist = repo.current.value)
        val decision = engine.evaluate(
            WebFilterInput(
                domain = "login.new-phish.example",
                rules = PolicyRules(),
                now = Instant.parse("2026-12-30T08:00:00Z"),
                zone = ZoneId.of("Asia/Jakarta"),
            ),
        )
        assertTrue(decision is WebFilterDecision.Block)
    }

    @Test
    fun `sync mengirim ETag lama dan menangani 304 NotModified tanpa menimpa cache`() = runTest {
        val dir = tempFolder.newFolder("sync-304")
        val store = FileBlocklistCacheStore(dir)
        val cachedBytes = "# category: malware\nkeep-me.example\n".toByteArray(StandardCharsets.UTF_8)
        assertTrue(
            store.write(
                cachedBytes,
                BlocklistMetadata(
                    source = BlocklistSource.LOCAL_CACHE,
                    etag = "\"etag-keep\"",
                    sha256 = BlocklistIntegrity.sha256Hex(cachedBytes),
                    domainCount = 1,
                    updatedAtEpochMs = 500L,
                ),
            ),
        )
        val fetcher = FakeRemoteFetcher(RemoteFetchResult.NotModified)
        val repo = newRepo(
            cacheDir = dir,
            fetcher = fetcher,
            config = FakeConfig(url = "https://aamsetiana.github.io/penjaga-anak/blocklist.txt"),
        )
        repo.loadInitial()

        assertEquals(BlocklistSyncResult.NotModified, repo.sync())
        assertEquals("\"etag-keep\"", fetcher.lastEtag)
        assertNotNull(repo.current.value.match("keep-me.example"))
    }

    @Test
    fun `sync menolak payload kosong atau sha256 tidak cocok tanpa menghapus blocklist aktif`() = runTest {
        val dir = tempFolder.newFolder("sync-fail-safe")
        val fetcher = FakeRemoteFetcher(RemoteFetchResult.Updated("# hanya komentar\n".toByteArray(), "v2"))
        val repo = newRepo(
            cacheDir = dir,
            fetcher = fetcher,
            config = FakeConfig(url = "https://aamsetiana.github.io/penjaga-anak/blocklist.txt"),
        )
        repo.loadInitial()

        val emptyRes = repo.sync()
        assertTrue(emptyRes is BlocklistSyncResult.Rejected)
        assertNotNull("blocklist aktif wajib utuh", repo.current.value.match("bundled-bad.example"))

        val validBytes = "# category: malware\nnew-bad.example\n".toByteArray(StandardCharsets.UTF_8)
        fetcher.result = RemoteFetchResult.Updated(validBytes, "v3")
        val badHashRes = repo.sync(expectedSha256 = "f".repeat(64))
        assertTrue(badHashRes is BlocklistSyncResult.Rejected)
        assertNotNull("blocklist aktif wajib utuh", repo.current.value.match("bundled-bad.example"))
        assertNull(repo.current.value.match("new-bad.example"))

        fetcher.result = RemoteFetchResult.SizeLimitExceeded
        assertTrue(repo.sync() is BlocklistSyncResult.Rejected)
        assertNotNull(repo.current.value.match("bundled-bad.example"))

        fetcher.result = RemoteFetchResult.NetworkError("timeout")
        assertEquals(BlocklistSyncResult.NetworkError, repo.sync())
        assertNotNull(repo.current.value.match("bundled-bad.example"))
    }

    @Test
    fun `sync mengembalikan SourceNotConfigured bila URL belum diatur atau placeholder`() = runTest {
        val fetcher = FakeRemoteFetcher(RemoteFetchResult.NotModified)
        val repo = newRepo(fetcher = fetcher, config = FakeConfig(url = null))
        repo.loadInitial()

        assertEquals(BlocklistSyncResult.SourceNotConfigured, repo.sync())
        assertEquals(BlocklistSyncResult.SourceNotConfigured, repo.sync(remoteUrl = "https://example.invalid/list.txt"))
        assertEquals(0, fetcher.calls)
    }
}
