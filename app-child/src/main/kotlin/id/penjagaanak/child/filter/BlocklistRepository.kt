package id.penjagaanak.child.filter

import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Hasil sinkronisasi mingguan daftar blocklist. */
sealed interface BlocklistSyncResult {
    data class Updated(
        val domainCount: Int,
        val sha256: String,
    ) : BlocklistSyncResult

    data object NotModified : BlocklistSyncResult
    data object SourceNotConfigured : BlocklistSyncResult
    data object NetworkError : BlocklistSyncResult
    data class Rejected(val reason: String) : BlocklistSyncResult
}

/**
 * Mengelola pemuatan awal, cache lokal atomik, dan pembaruan mingguan blocklist.
 *
 * TODO(fase-4): belum dipanggil dari layar/layanan mana pun. Pemanggil yang
 * dituju: `VpnDnsService` (sumber [current] untuk keputusan filter) dan
 * penjadwalan [BlocklistSyncWorker.schedule] saat aplikasi pertama kali jalan
 * (ROADMAP Fase 4). `DefaultBlocklistSyncConfig` juga masih mengembalikan `null`
 * karena URL CDN resmi belum ditetapkan — sinkronisasi belum pernah mengunduh.
 */
interface BlocklistRepository {
    val current: StateFlow<DomainBlocklist>
    val metadata: StateFlow<BlocklistMetadata>

    suspend fun loadInitial(): DomainBlocklist

    suspend fun sync(
        remoteUrl: String? = null,
        expectedSha256: String? = null,
    ): BlocklistSyncResult
}

@Singleton
class DefaultBlocklistRepository @Inject constructor(
    private val bundledSource: BundledBlocklistSource,
    private val cacheStore: BlocklistCacheStore,
    private val remoteFetcher: BlocklistRemoteFetcher,
    private val syncConfig: BlocklistSyncConfig,
) : BlocklistRepository {

    private var clockMs: () -> Long = System::currentTimeMillis

    constructor(
        bundledSource: BundledBlocklistSource,
        cacheStore: BlocklistCacheStore,
        remoteFetcher: BlocklistRemoteFetcher,
        syncConfig: BlocklistSyncConfig,
        clockMs: () -> Long,
    ) : this(
        bundledSource = bundledSource,
        cacheStore = cacheStore,
        remoteFetcher = remoteFetcher,
        syncConfig = syncConfig,
    ) {
        this.clockMs = clockMs
    }

    private val mutex = Mutex()

    private val _current = MutableStateFlow(DomainBlocklist.EMPTY)
    override val current: StateFlow<DomainBlocklist> = _current.asStateFlow()

    private val _metadata = MutableStateFlow(BlocklistMetadata(source = BlocklistSource.EMPTY))
    override val metadata: StateFlow<BlocklistMetadata> = _metadata.asStateFlow()

    override suspend fun loadInitial(): DomainBlocklist = mutex.withLock {
        val cached = cacheStore.read()
        if (cached != null) {
            val parsed = CategorizedBlocklistParser.parse(cached.rawText.lineSequence())
            if (parsed.size > 0) {
                _current.value = parsed
                _metadata.value = cached.metadata.copy(
                    source = BlocklistSource.LOCAL_CACHE,
                    domainCount = parsed.size,
                )
                return parsed
            }
        }

        val bundledLines = bundledSource.readLines()
        if (bundledLines != null) {
            val parsed = CategorizedBlocklistParser.parse(bundledLines.asSequence())
            if (parsed.size > 0) {
                _current.value = parsed
                _metadata.value = BlocklistMetadata(
                    source = BlocklistSource.BUNDLED_ASSET,
                    domainCount = parsed.size,
                )
                return parsed
            }
        }

        _current.value = DomainBlocklist.EMPTY
        _metadata.value = BlocklistMetadata(source = BlocklistSource.EMPTY)
        return DomainBlocklist.EMPTY
    }

    override suspend fun sync(
        remoteUrl: String?,
        expectedSha256: String?,
    ): BlocklistSyncResult = mutex.withLock {
        val targetUrl = (remoteUrl ?: syncConfig.remoteUrl())?.trim()
        if (!BlocklistUrlValidator.isAllowedRemoteUrl(targetUrl)) {
            return BlocklistSyncResult.SourceNotConfigured
        }

        val priorEtag = _metadata.value.etag
        when (val fetchResult = remoteFetcher.fetch(targetUrl!!, priorEtag)) {
            RemoteFetchResult.NotModified -> BlocklistSyncResult.NotModified
            RemoteFetchResult.InvalidUrl -> BlocklistSyncResult.SourceNotConfigured
            RemoteFetchResult.SizeLimitExceeded -> BlocklistSyncResult.Rejected("ukuran_melebihi_batas")
            is RemoteFetchResult.HttpError -> BlocklistSyncResult.Rejected("http_${fetchResult.code}")
            is RemoteFetchResult.NetworkError -> BlocklistSyncResult.NetworkError

            is RemoteFetchResult.Updated -> applyRemotePayload(
                bytes = fetchResult.bytes,
                etag = fetchResult.etag,
                expectedSha256 = expectedSha256 ?: syncConfig.expectedSha256(),
            )
        }
    }

    private fun applyRemotePayload(
        bytes: ByteArray,
        etag: String?,
        expectedSha256: String?,
    ): BlocklistSyncResult {
        if (bytes.isEmpty() || bytes.size > CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES) {
            return BlocklistSyncResult.Rejected("ukuran_tidak_valid")
        }

        val actualSha = BlocklistIntegrity.sha256Hex(bytes)
        if (expectedSha256 != null && !BlocklistIntegrity.matchesSha256(actualSha, expectedSha256)) {
            return BlocklistSyncResult.Rejected("sha256_tidak_cocok")
        }

        val text = bytes.toString(StandardCharsets.UTF_8)
        val parsed = CategorizedBlocklistParser.parse(text.lineSequence())
        // Fail-safe: jangan pernah mengganti blocklist aktif dengan daftar kosong.
        if (parsed.size <= 0) {
            return BlocklistSyncResult.Rejected("daftar_kosong")
        }

        val newMeta = BlocklistMetadata(
            source = BlocklistSource.LOCAL_CACHE,
            etag = etag,
            sha256 = actualSha,
            domainCount = parsed.size,
            updatedAtEpochMs = clockMs(),
        )

        if (!cacheStore.write(bytes, newMeta)) {
            return BlocklistSyncResult.Rejected("gagal_simpan_cache")
        }

        _current.value = parsed
        _metadata.value = newMeta
        return BlocklistSyncResult.Updated(domainCount = parsed.size, sha256 = actualSha)
    }
}
