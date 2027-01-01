package id.penjagaanak.child.filter

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import javax.inject.Inject
import javax.inject.Singleton

/** Sumber daftar domain yang sedang aktif di memori. */
enum class BlocklistSource {
    EMPTY,
    BUNDLED_ASSET,
    LOCAL_CACHE,
}

/** Metadata cache blocklist lokal untuk validasi integritas dan header ETag. */
data class BlocklistMetadata(
    val source: BlocklistSource,
    val etag: String? = null,
    val sha256: String? = null,
    val domainCount: Int = 0,
    val updatedAtEpochMs: Long = 0L,
)

/** Isi mentah blocklist yang dibaca dari cache beserta metadata terverifikasi. */
data class CachedBlocklistPayload(
    val rawText: String,
    val metadata: BlocklistMetadata,
)

/** Util hash SHA-256 dengan perbandingan waktu-konstan. */
object BlocklistIntegrity {
    private val HEX_64 = Regex("^[0-9a-f]{64}$")

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        val hexChars = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    fun matchesSha256(actualHex: String, expectedHex: String): Boolean {
        val actual = actualHex.trim().lowercase(Locale.ROOT)
        val expected = expectedHex.trim().lowercase(Locale.ROOT)
        if (!HEX_64.matches(actual) || !HEX_64.matches(expected)) return false
        return MessageDigest.isEqual(
            actual.toByteArray(StandardCharsets.US_ASCII),
            expected.toByteArray(StandardCharsets.US_ASCII),
        )
    }
}

/**
 * Parser daftar domain berkategori yang mendukung direktif `# category: <slug>`
 * serta tiga format umum (`DomainBlocklist`: polos, hosts, dan AdBlock `||domain^`).
 */
object CategorizedBlocklistParser {
    const val MAX_BLOCKLIST_BYTES: Int = 5 * 1024 * 1024
    const val MAX_LINES: Int = 250_000

    private val CATEGORY_DIRECTIVE = Regex("""^#\s*category\s*:\s*([a-z0-9_-]{1,32})\s*$""", RegexOption.IGNORE_CASE)
    private val IGNORED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "broadcasthost",
    )
    private val IPV4_PATTERN = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun parse(
        lines: Sequence<String>,
        maxLines: Int = MAX_LINES,
        defaultCategory: String = DomainBlocklist.DEFAULT_CATEGORY,
    ): DomainBlocklist {
        val builder = DomainBlocklist.Builder()
        var currentCategory = defaultCategory
        var lineCount = 0

        for (rawLine in lines) {
            if (lineCount >= maxLines) break
            lineCount++

            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val categoryMatch = CATEGORY_DIRECTIVE.matchEntire(trimmed)
            if (categoryMatch != null) {
                currentCategory = categoryMatch.groupValues[1].lowercase(Locale.ROOT)
                continue
            }

            val withoutComment = trimmed.substringBefore('#').trim()
            if (withoutComment.isEmpty() || withoutComment.startsWith('!')) continue

            if (withoutComment.startsWith("||")) {
                val candidate = withoutComment
                    .removePrefix("||")
                    .substringBefore('^')
                    .trim()
                if (isBlockableDomain(candidate)) {
                    builder.add(candidate, currentCategory)
                }
                continue
            }

            val tokens = withoutComment.split(Regex("""\s+"""))
            val domains = if (tokens.isNotEmpty() && isIpLiteral(tokens.first())) tokens.drop(1) else tokens
            for (token in domains) {
                if (isBlockableDomain(token)) {
                    builder.add(token, currentCategory)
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

/** Pembaca blocklist bawaan yang dibundel di `assets/`. */
interface BundledBlocklistSource {
    fun readLines(): List<String>?
}

@Singleton
class AssetBlocklistSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : BundledBlocklistSource {

    override fun readLines(): List<String>? = runCatching {
        context.assets.open(ASSET_PATH).use { input ->
            val bytes = BoundedStreamReader.readUpTo(input, CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES)
                ?: return null
            bytes.toString(StandardCharsets.UTF_8).lineSequence().take(CategorizedBlocklistParser.MAX_LINES).toList()
        }
    }.getOrNull()

    companion object {
        const val ASSET_PATH = "blocklist/default-blocklist.txt"
    }
}

/** Penyimpanan cache blocklist lokal dengan penulisan atomik. */
interface BlocklistCacheStore {
    fun read(): CachedBlocklistPayload?
    fun write(rawBytes: ByteArray, metadata: BlocklistMetadata): Boolean
}

class FileBlocklistCacheStore(
    private val baseDir: File,
) : BlocklistCacheStore {

    private val lock = Any()

    override fun read(): CachedBlocklistPayload? = synchronized(lock) {
        val listFile = File(baseDir, LIST_FILE_NAME)
        val metaFile = File(baseDir, META_FILE_NAME)
        if (!listFile.isFile || !metaFile.isFile) return null
        if (listFile.length() > CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES.toLong()) return null
        if (metaFile.length() > MAX_META_BYTES.toLong()) return null

        val metaBytes = runCatching { metaFile.readBytes() }.getOrNull() ?: return null
        val props = Properties()
        val parsedMeta = runCatching {
            ByteArrayInputStream(metaBytes).use { props.load(it) }
            val domainCount = props.getProperty(KEY_DOMAIN_COUNT)?.toIntOrNull() ?: return null
            val updatedAt = props.getProperty(KEY_UPDATED_AT)?.toLongOrNull() ?: return null
            val sha = props.getProperty(KEY_SHA256)?.takeIf { it.isNotBlank() } ?: return null
            val etag = props.getProperty(KEY_ETAG)?.takeIf { it.isNotBlank() }
            if (domainCount <= 0) return null
            BlocklistMetadata(
                source = BlocklistSource.LOCAL_CACHE,
                etag = etag,
                sha256 = sha,
                domainCount = domainCount,
                updatedAtEpochMs = updatedAt,
            )
        }.getOrNull() ?: return null

        val rawBytes = runCatching {
            listFile.inputStream().use { input ->
                BoundedStreamReader.readUpTo(input, CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES)
            }
        }.getOrNull() ?: return null

        // Tolak cache yang korup atau diubah sebagian sebelum dipakai mesin filter.
        val actualSha = BlocklistIntegrity.sha256Hex(rawBytes)
        val expectedSha = parsedMeta.sha256 ?: return null
        if (!BlocklistIntegrity.matchesSha256(actualSha, expectedSha)) return null

        return CachedBlocklistPayload(
            rawText = rawBytes.toString(StandardCharsets.UTF_8),
            metadata = parsedMeta,
        )
    }

    override fun write(rawBytes: ByteArray, metadata: BlocklistMetadata): Boolean = synchronized(lock) {
        if (rawBytes.isEmpty() || rawBytes.size > CategorizedBlocklistParser.MAX_BLOCKLIST_BYTES) {
            return false
        }
        val computedSha = BlocklistIntegrity.sha256Hex(rawBytes)
        val expectedSha = metadata.sha256
        if (expectedSha != null && !BlocklistIntegrity.matchesSha256(computedSha, expectedSha)) {
            return false
        }
        if (metadata.domainCount <= 0) return false
        if (!baseDir.exists() && !baseDir.mkdirs()) return false

        val listTmp = File(baseDir, "$LIST_FILE_NAME.tmp")
        val metaTmp = File(baseDir, "$META_FILE_NAME.tmp")
        val listTarget = File(baseDir, LIST_FILE_NAME)
        val metaTarget = File(baseDir, META_FILE_NAME)

        return try {
            listTmp.writeBytes(rawBytes)

            val props = Properties()
            props.setProperty(KEY_DOMAIN_COUNT, metadata.domainCount.toString())
            props.setProperty(KEY_UPDATED_AT, metadata.updatedAtEpochMs.toString())
            props.setProperty(KEY_SHA256, computedSha)
            if (!metadata.etag.isNullOrBlank()) {
                props.setProperty(KEY_ETAG, metadata.etag)
            }
            val metaBuffer = ByteArrayOutputStream()
            props.store(metaBuffer, "penjaga-blocklist-meta")
            metaTmp.writeBytes(metaBuffer.toByteArray())

            // Pindahkan berkas daftar dulu baru metadata agar metadata tidak pernah
            // menunjuk isi lama atau setengah tertulis.
            moveAtomically(listTmp, listTarget) && moveAtomically(metaTmp, metaTarget)
        } catch (_: Exception) {
            false
        } finally {
            runCatching { if (listTmp.exists()) listTmp.delete() }
            runCatching { if (metaTmp.exists()) metaTmp.delete() }
        }
    }

    private fun moveAtomically(source: File, target: File): Boolean = try {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
        true
    } catch (_: AtomicMoveNotSupportedException) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: Exception) {
            source.renameTo(target)
        }
    } catch (_: Exception) {
        false
    }

    companion object {
        const val LIST_FILE_NAME = "active_blocklist.txt"
        const val META_FILE_NAME = "active_blocklist.properties"
        private const val MAX_META_BYTES = 16 * 1024
        private const val KEY_ETAG = "etag"
        private const val KEY_SHA256 = "sha256"
        private const val KEY_DOMAIN_COUNT = "domainCount"
        private const val KEY_UPDATED_AT = "updatedAtEpochMs"
    }
}
