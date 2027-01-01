package id.penjagaanak.child.protection

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Antrean sinyal tamper persisten dengan deduplikasi cooldown dan pemulihan status. */
interface TamperSignalQueue {
    fun enqueueIfAllowed(
        type: TamperSignalType,
        severity: TamperSeverity,
        detail: String,
        nowMs: Long,
        cooldownMs: Long,
    ): TamperSignal?

    fun recordRecovered(type: TamperSignalType)
    fun pending(): List<TamperSignal>
    fun markSent(ids: Collection<String>)
}

/**
 * Antrean berbasis berkas TSV ter-escape (tanpa `org.json` agar dapat diuji di JVM)
 * dengan penulisan atomik lewat berkas sementara.
 */
class FileTamperSignalQueue(
    private val file: File,
    private val maxSize: Int = MAX_QUEUE_SIZE,
) : TamperSignalQueue {

    private val lock = Any()
    private val lastEnqueuedAtByType = HashMap<TamperSignalType, Long>()
    private val signals = ArrayList<TamperSignal>()

    init {
        synchronized(lock) {
            loadFromDisk()
        }
    }

    override fun enqueueIfAllowed(
        type: TamperSignalType,
        severity: TamperSeverity,
        detail: String,
        nowMs: Long,
        cooldownMs: Long,
    ): TamperSignal? = synchronized(lock) {
        val lastAt = lastEnqueuedAtByType[type]
        if (lastAt != null && cooldownMs > 0L && nowMs >= lastAt && nowMs - lastAt < cooldownMs) {
            return@synchronized null
        }

        val signal = TamperSignal(
            id = UUID.randomUUID().toString(),
            type = type,
            severity = severity,
            detail = sanitizeDetail(detail),
            occurredAtEpochMs = nowMs,
        )
        signals.add(signal)
        lastEnqueuedAtByType[type] = nowMs
        enforceCapacity()
        persistToDisk()
        signal
    }

    override fun recordRecovered(type: TamperSignalType) {
        synchronized(lock) {
            lastEnqueuedAtByType.remove(type)
        }
    }

    override fun pending(): List<TamperSignal> = synchronized(lock) {
        signals.toList()
    }

    override fun markSent(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val idSet = ids.toHashSet()
        synchronized(lock) {
            val changed = signals.removeAll { it.id in idSet }
            if (changed) {
                persistToDisk()
            }
        }
    }

    private fun enforceCapacity() {
        while (signals.size > maxSize) {
            // Buang sinyal WARNING tertua terlebih dahulu agar sinyal CRITICAL tetap tersimpan.
            val oldestWarningIdx = signals.indexOfFirst { it.severity == TamperSeverity.WARNING }
            if (oldestWarningIdx >= 0) {
                signals.removeAt(oldestWarningIdx)
            } else {
                signals.removeAt(0)
            }
        }
    }

    private fun loadFromDisk() {
        signals.clear()
        lastEnqueuedAtByType.clear()
        if (!file.isFile) return

        val lines = runCatching { file.readLines(StandardCharsets.UTF_8) }.getOrNull() ?: return
        for (line in lines) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size != 5) continue
            val id = unescapeField(parts[0])
            val type = runCatching { TamperSignalType.valueOf(parts[1]) }.getOrNull() ?: continue
            val severity = runCatching { TamperSeverity.valueOf(parts[2]) }.getOrNull() ?: continue
            val occurredAt = parts[3].toLongOrNull() ?: continue
            val detail = unescapeField(parts[4])
            if (id.isBlank()) continue
            signals.add(
                TamperSignal(
                    id = id,
                    type = type,
                    severity = severity,
                    detail = detail,
                    occurredAtEpochMs = occurredAt,
                ),
            )
            val prev = lastEnqueuedAtByType[type]
            if (prev == null || occurredAt > prev) {
                lastEnqueuedAtByType[type] = occurredAt
            }
        }
        enforceCapacity()
    }

    private fun persistToDisk() {
        val parent = file.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) return

        val temp = File(parent ?: File("."), "${file.name}.tmp")
        val content = buildString {
            for (s in signals) {
                append(escapeField(s.id)).append('\t')
                append(s.type.name).append('\t')
                append(s.severity.name).append('\t')
                append(s.occurredAtEpochMs).append('\t')
                append(escapeField(s.detail)).append('\n')
            }
        }

        try {
            temp.writeText(content, StandardCharsets.UTF_8)
            moveAtomically(temp, file)
        } catch (_: Exception) {
            // Biarkan berkas lama tetap utuh bila penulisan gagal.
        } finally {
            runCatching { if (temp.exists()) temp.delete() }
        }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            try {
                Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                source.renameTo(target)
            }
        }
    }

    private fun sanitizeDetail(raw: String): String =
        raw.trim().take(MAX_DETAIL_CHARS)

    private fun escapeField(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    private fun unescapeField(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> out.append('\\')
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    else -> {
                        out.append(ch)
                        out.append(raw[i + 1])
                    }
                }
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    companion object {
        const val MAX_QUEUE_SIZE = 100
        private const val MAX_DETAIL_CHARS = 240
    }
}
