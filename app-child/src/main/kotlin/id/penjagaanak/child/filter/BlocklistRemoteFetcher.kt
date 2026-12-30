package id.penjagaanak.child.filter

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Validasi URL remote CDN statis blocklist (wajib HTTPS, tanpa kredensial). */
object BlocklistUrlValidator {
    fun isAllowedRemoteUrl(rawUrl: String?): Boolean {
        val candidate = rawUrl?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (host.isEmpty() || host == "example.invalid" || host.endsWith(".invalid")) return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        return true
    }
}

/** Pembaca stream berbatas byte untuk mencegah respons remote menghabiskan memori. */
object BoundedStreamReader {
    private const val BUFFER_SIZE = 8 * 1024

    fun readUpTo(input: InputStream, maxBytes: Int): ByteArray? {
        if (maxBytes <= 0) return null
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0

        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

/** Hasil pengambilan berkas blocklist dari CDN statis. */
sealed interface RemoteFetchResult {
    data class Updated(
        val bytes: ByteArray,
        val etag: String?,
    ) : RemoteFetchResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Updated) return false
            return bytes.contentEquals(other.bytes) && etag == other.etag
        }

        override fun hashCode(): Int = 31 * bytes.contentHashCode() + (etag?.hashCode() ?: 0)
    }

    data object NotModified : RemoteFetchResult
    data object InvalidUrl : RemoteFetchResult
    data object SizeLimitExceeded : RemoteFetchResult
    data class HttpError(val code: Int) : RemoteFetchResult
    data class NetworkError(val reason: String) : RemoteFetchResult
}

interface BlocklistRemoteFetcher {
    suspend fun fetch(url: String, etag: String?): RemoteFetchResult
}

/**
 * Pengunduh HTTPS murni memakai `HttpsURLConnection` (tanpa menambah dependensi Gradle).
 *
 * `instanceFollowRedirects = false` mencegah downgrade diam-diam dari HTTPS ke HTTP
 * atau redirect ke host yang tidak divalidasi.
 */
@Singleton
class HttpBlocklistRemoteFetcher @Inject constructor() : BlocklistRemoteFetcher {

    override suspend fun fetch(url: String, etag: String?): RemoteFetchResult {
        if (!BlocklistUrlValidator.isAllowedRemoteUrl(url)) {
            return RemoteFetchResult.InvalidUrl
        }
        return withContext(Dispatchers.IO) {
            var connection: HttpsURLConnection? = null
            try {
                val parsed = URL(url.trim())
                val opened = parsed.openConnection() as? HttpsURLConnection
                    ?: return@withContext RemoteFetchResult.InvalidUrl
                connection = opened
                opened.requestMethod = "GET"
                opened.instanceFollowRedirects = false
                opened.connectTimeout = CONNECT_TIMEOUT_MS
                opened.readTimeout = READ_TIMEOUT_MS
                opened.useCaches = false
                opened.setRequestProperty("Accept", "text/plain")
                if (!etag.isNullOrBlank()) {
                    opened.setRequestProperty("If-None-Match", etag)
                }

                val code = opened.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return@withContext RemoteFetchResult.NotModified
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    return@withContext RemoteFetchResult.HttpError(code)
                }

                val contentLength = opened.contentLengthLong
                if (contentLength > CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES.toLong()) {
                    return@withContext RemoteFetchResult.SizeLimitExceeded
                }

                val bytes = opened.inputStream.use { input ->
                    BoundedStreamReader.readUpTo(input, CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES)
                } ?: return@withContext RemoteFetchResult.SizeLimitExceeded

                val newEtag = opened.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                RemoteFetchResult.Updated(bytes = bytes, etag = newEtag)
            } catch (e: Exception) {
                RemoteFetchResult.NetworkError(e.javaClass.simpleName)
            } finally {
                connection?.disconnect()
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
    }
}

/** Konfigurasi sumber CDN statis blocklist (mis. GitHub Pages). */
interface BlocklistSyncConfig {
    fun remoteUrl(): String?
    fun expectedSha256(): String?
}

/**
 * Konfigurasi bawaan yang jujur: mengembalikan `null` sampai pemilik menetapkan
 * URL CDN statis resmi beserta hash integritasnya.
 */
@Singleton
class DefaultBlocklistSyncConfig @Inject constructor() : BlocklistSyncConfig {
    override fun remoteUrl(): String? = null
    override fun expectedSha256(): String? = null
}
