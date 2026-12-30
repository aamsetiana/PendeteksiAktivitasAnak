package id.penjagaanak.child.filter

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/** Pertanyaan tunggal dalam paket query DNS RFC 1035. */
data class DnsQuestion(
    val domain: String,
    val qtype: Int,
    val qclass: Int,
    val questionEndOffset: Int,
)

/** Query DNS yang sudah tervalidasi batas dan struktur dasarnya. */
data class DnsQuery(
    val transactionId: Int,
    val flags: Int,
    val question: DnsQuestion,
    val rawPacket: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DnsQuery) return false
        return transactionId == other.transactionId &&
            flags == other.flags &&
            question == other.question &&
            rawPacket.contentEquals(other.rawPacket)
    }

    override fun hashCode(): Int {
        var result = transactionId
        result = 31 * result + flags
        result = 31 * result + question.hashCode()
        result = 31 * result + rawPacket.contentHashCode()
        return result
    }
}

/**
 * Parser dan builder paket DNS RFC 1035 murni tanpa dependensi Android.
 *
 * Seluruh pembacaan byte unsigned memakai `and 0xFF` dan lompatan compression
 * pointer dibatasi dengan himpunan offset yang sudah dikunjungi agar paket
 * jahat tidak dapat memicu loop tak terbatas atau pembacaan di luar batas.
 */
object DnsPacket {

    const val DNS_HEADER_SIZE = 12
    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28
    const val TYPE_SVCB = 64
    const val TYPE_HTTPS = 65
    const val CLASS_IN = 1

    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3
    const val RCODE_REFUSED = 5

    private const val FLAG_QR_MASK = 0x8000
    private const val FLAG_RD_MASK = 0x0100
    private const val FLAG_RESPONSE_BASE = 0x8080 // QR=1, RA=1
    private const val POINTER_MASK = 0xC0
    private const val POINTER_OFFSET_MASK = 0x3F
    private const val MAX_COMPRESSION_JUMPS = 16
    private const val MAX_LABEL_LENGTH = 63
    private const val MAX_DOMAIN_LENGTH = 253
    private const val QUESTION_TAIL_SIZE = 4 // QTYPE (2) + QCLASS (2)

    /**
     * Parse query DNS pertama dari [packet] sepanjang [length] byte.
     *
     * Mengembalikan `null` bila paket terpotong, merupakan response (`QR=1`),
     * tidak memiliki question, memuat loop pointer kompresi, atau domain tidak valid.
     */
    fun parseQuery(packet: ByteArray, length: Int = packet.size): DnsQuery? {
        if (length < DNS_HEADER_SIZE || length > packet.size) return null

        val transactionId = readU16(packet, 0)
        val flags = readU16(packet, 2)
        if ((flags and FLAG_QR_MASK) != 0) return null

        val qdCount = readU16(packet, 4)
        if (qdCount < 1) return null

        val labels = mutableListOf<String>()
        val visited = HashSet<Int>()
        var offset = DNS_HEADER_SIZE
        var questionEndAfterName = -1
        var jumped = false
        var jumps = 0
        var totalLength = 0

        while (true) {
            if (offset < 0 || offset >= length) return null
            if (!visited.add(offset)) return null

            val len = packet[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) {
                    questionEndAfterName = offset + 1
                }
                break
            }

            val prefix = len and POINTER_MASK
            if (prefix == POINTER_MASK) {
                // Pointer kompresi memakai 2 byte. Catat akhir QNAME hanya pada
                // lompatan pertama karena QTYPE/QCLASS selalu mengikuti token asli.
                if (offset + 1 >= length) return null
                jumps++
                if (jumps > MAX_COMPRESSION_JUMPS) return null

                val pointerLow = packet[offset + 1].toInt() and 0xFF
                val target = ((len and POINTER_OFFSET_MASK) shl 8) or pointerLow
                if (target < 0 || target >= length) return null

                if (!jumped) {
                    questionEndAfterName = offset + 2
                    jumped = true
                }
                offset = target
                continue
            }

            // Bit 01 dan 10 dicadangkan RFC; menolaknya mencegah salah tafsir label.
            if (prefix != 0 || len > MAX_LABEL_LENGTH) return null
            val labelStart = offset + 1
            val labelEnd = labelStart + len
            if (labelEnd > length) return null

            totalLength += if (labels.isEmpty()) len else len + 1
            if (totalLength > MAX_DOMAIN_LENGTH) return null

            labels += String(packet, labelStart, len, StandardCharsets.US_ASCII)
            offset = labelEnd
        }

        val questionEndOffset = questionEndAfterName + QUESTION_TAIL_SIZE
        if (questionEndAfterName < DNS_HEADER_SIZE || questionEndOffset > length) return null

        val domain = DomainName.normalize(labels.joinToString(".")) ?: return null
        val qtype = readU16(packet, questionEndAfterName)
        val qclass = readU16(packet, questionEndAfterName + 2)

        return DnsQuery(
            transactionId = transactionId,
            flags = flags,
            question = DnsQuestion(
                domain = domain,
                qtype = qtype,
                qclass = qclass,
                questionEndOffset = questionEndOffset,
            ),
            rawPacket = packet.copyOfRange(0, length),
        )
    }

    /** Encode nama domain menjadi format wire QNAME RFC 1035. */
    fun encodeDomainName(domain: String): ByteArray? {
        val normalized = DomainName.normalize(domain) ?: return null
        val out = ByteArrayOutputStream(normalized.length + 2)
        for (label in normalized.split('.')) {
            val bytes = label.toByteArray(StandardCharsets.US_ASCII)
            if (bytes.isEmpty() || bytes.size > MAX_LABEL_LENGTH) return null
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        return out.toByteArray()
    }

    /** Bangun paket DNS query standar (dipakai rewrite SafeSearch dan pengujian). */
    fun buildQuery(
        transactionId: Int,
        domain: String,
        qtype: Int = TYPE_A,
        qclass: Int = CLASS_IN,
        recursionDesired: Boolean = true,
    ): ByteArray? {
        val encodedName = encodeDomainName(domain) ?: return null
        val out = ByteArrayOutputStream(DNS_HEADER_SIZE + encodedName.size + QUESTION_TAIL_SIZE)
        writeU16(out, transactionId)
        writeU16(out, if (recursionDesired) FLAG_RD_MASK else 0)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, 0) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        out.write(encodedName)
        writeU16(out, qtype)
        writeU16(out, qclass)
        return out.toByteArray()
    }

    /** Bangun respons `NXDOMAIN` yang mempertahankan ID, bit RD, dan question asli. */
    fun buildNxDomainResponse(query: DnsQuery): ByteArray {
        val questionBytes = query.rawPacket.copyOfRange(DNS_HEADER_SIZE, query.question.questionEndOffset)
        val out = ByteArrayOutputStream(DNS_HEADER_SIZE + questionBytes.size)
        writeU16(out, query.transactionId)
        writeU16(out, FLAG_RESPONSE_BASE or (query.flags and FLAG_RD_MASK) or RCODE_NXDOMAIN)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, 0) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        out.write(questionBytes)
        return out.toByteArray()
    }

    /**
     * Bangun respons `NOERROR` dengan record A/AAAA sesuai [DnsQuery.question].
     *
     * Untuk tipe lain termasuk `HTTPS` (65) dan `SVCB` (64), jawaban dikosongkan
     * agar browser tidak melewati filter/SafeSearch melalui record HTTPS.
     */
    fun buildAddressResponse(
        query: DnsQuery,
        ipv4Addresses: List<ByteArray> = emptyList(),
        ipv6Addresses: List<ByteArray> = emptyList(),
        ttlSeconds: Int = 60,
    ): ByteArray {
        val questionBytes = query.rawPacket.copyOfRange(DNS_HEADER_SIZE, query.question.questionEndOffset)
        val answers = when (query.question.qtype) {
            TYPE_A -> ipv4Addresses.filter { it.size == 4 }
            TYPE_AAAA -> ipv6Addresses.filter { it.size == 16 }
            else -> emptyList()
        }
        val safeTtl = ttlSeconds.coerceAtLeast(0)
        val out = ByteArrayOutputStream(DNS_HEADER_SIZE + questionBytes.size + answers.size * 28)

        writeU16(out, query.transactionId)
        writeU16(out, FLAG_RESPONSE_BASE or (query.flags and FLAG_RD_MASK) or RCODE_NOERROR)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, answers.size) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        out.write(questionBytes)

        for (addr in answers) {
            // Pointer kompresi menunjuk langsung ke awal QNAME pada offset 12.
            writeU16(out, 0xC00C)
            writeU16(out, query.question.qtype)
            writeU16(out, CLASS_IN)
            writeI32(out, safeTtl)
            writeU16(out, addr.size)
            out.write(addr)
        }
        return out.toByteArray()
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeI32(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }
}
