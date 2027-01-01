package id.penjagaanak.child.filter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uji parser dan builder paket DNS RFC 1035.
 *
 * **Risiko bila salah:** pembacaan byte bertanda membuat ID transaksi atau
 * panjang label negatif; loop pointer kompresi membuat proses VPN macet (DoS);
 * kegagalan membalas NXDOMAIN atau HTTPS RR membuka celah bypass filter web.
 */
class DnsPacketTest {

    @Test
    fun `round trip buildQuery dan parseQuery menjaga ID tinggi huruf kecil dan qtype`() {
        val packet = DnsPacket.buildQuery(
            transactionId = 0xF1AB,
            domain = "WWW.Example.CO.ID.",
            qtype = DnsPacket.TYPE_AAAA,
            qclass = DnsPacket.CLASS_IN,
            recursionDesired = true,
        )
        assertNotNull(packet)

        val query = DnsPacket.parseQuery(packet!!)
        assertNotNull(query)
        assertEquals(0xF1AB, query!!.transactionId)
        assertEquals("www.example.co.id", query.question.domain)
        assertEquals(DnsPacket.TYPE_AAAA, query.question.qtype)
        assertEquals(DnsPacket.CLASS_IN, query.question.qclass)
        assertEquals(packet.size, query.question.questionEndOffset)
    }

    @Test
    fun `parseQuery mendukung buffer lebih panjang dari parameter length`() {
        val raw = DnsPacket.buildQuery(0x1234, "sekolah.go.id", DnsPacket.TYPE_A)!!
        val oversized = raw + ByteArray(64) { 0x7F }

        val query = DnsPacket.parseQuery(oversized, raw.size)
        assertNotNull(query)
        assertEquals("sekolah.go.id", query!!.question.domain)
        assertEquals(raw.size, query.question.questionEndOffset)
    }

    @Test
    fun `parseQuery menolak paket terpotong dan paket respons QR satu`() {
        assertNull(DnsPacket.parseQuery(ByteArray(0)))
        assertNull(DnsPacket.parseQuery(ByteArray(DnsPacket.DNS_HEADER_SIZE - 1)))

        val valid = DnsPacket.buildQuery(0x0042, "example.com", DnsPacket.TYPE_A)!!
        // Potong 2 byte terakhir (QCLASS).
        assertNull(DnsPacket.parseQuery(valid, valid.size - 2))

        // Tandai bit QR = 1 (response, bukan query).
        val response = valid.copyOf()
        response[2] = (response[2].toInt() or 0x80).toByte()
        assertNull(DnsPacket.parseQuery(response))

        // QDCOUNT = 0.
        val noQuestion = valid.copyOf()
        noQuestion[4] = 0
        noQuestion[5] = 0
        assertNull(DnsPacket.parseQuery(noQuestion))
    }

    @Test
    fun `parseQuery mengikuti pointer kompresi valid dan menolak loop pointer`() {
        // Bangun paket dengan QNAME memakai pointer ke suffix "example.com" di offset 24.
        val pkt = byteArrayOf(
            0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00, // ID, RD=1
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // QDCOUNT=1
            0x03, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
            0xC0.toByte(), 0x16, // pointer ke offset 22 (0x16)
            0x00, 0x01, 0x00, 0x01, // QTYPE=A, QCLASS=IN (end offset = 22)
            0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
        )
        val parsed = DnsPacket.parseQuery(pkt)
        assertNotNull(parsed)
        assertEquals("www.example.com", parsed!!.question.domain)
        assertEquals(22, parsed.question.questionEndOffset)

        // Loop ke diri sendiri di offset 12 (0xC0 0x0C).
        val selfLoop = byteArrayOf(
            0x00, 0x01, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x0C,
            0x00, 0x01, 0x00, 0x01,
        )
        assertNull(DnsPacket.parseQuery(selfLoop))

        // Loop dua simpul: offset 12 -> 14 -> 12.
        val twoNodeLoop = byteArrayOf(
            0x00, 0x01, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x0E,
            0xC0.toByte(), 0x0C,
            0x00, 0x01, 0x00, 0x01,
        )
        assertNull(DnsPacket.parseQuery(twoNodeLoop))
    }

    @Test
    fun `parseQuery menolak rantai pointer kompresi melebihi batas lompatan`() {
        // Rantai 20 lompatan pointer: 12 -> 14 -> 16 -> ... -> 50 -> label akhir.
        val bytes = mutableListOf<Byte>(
            0x00, 0x09, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        )
        val hops = 20
        for (i in 0 until hops) {
            val target = 12 + (i + 1) * 2
            bytes += 0xC0.toByte()
            bytes += target.toByte()
        }
        // Tambahkan terminator label agar hanya batas lompatan yang memicu penolakan.
        bytes.addAll(listOf(0x01, 'a'.code.toByte(), 0x00, 0x00, 0x01, 0x00, 0x01))
        assertNull(DnsPacket.parseQuery(bytes.toByteArray()))
    }

    @Test
    fun `encodeDomainName menolak domain tidak valid`() {
        assertNull(DnsPacket.encodeDomainName(""))
        assertNull(DnsPacket.encodeDomainName("bad..example.com"))
        val encoded = DnsPacket.encodeDomainName("a.id.")!!
        assertArrayEquals(
            byteArrayOf(0x01, 'a'.code.toByte(), 0x02, 'i'.code.toByte(), 'd'.code.toByte(), 0x00),
            encoded,
        )
    }

    @Test
    fun `buildNxDomainResponse menyalin ID RD question dan menetapkan QR satu RCODE tiga`() {
        val raw = DnsPacket.buildQuery(0x9E02, "blocked.example", DnsPacket.TYPE_A, recursionDesired = true)!!
        val query = DnsPacket.parseQuery(raw)!!
        val resp = DnsPacket.buildNxDomainResponse(query)

        assertEquals(0x9E02, readU16(resp, 0))
        val flags = readU16(resp, 2)
        assertEquals(1, (flags shr 15) and 1) // QR = 1
        assertEquals(1, (flags shr 8) and 1)  // RD dipertahankan
        assertEquals(DnsPacket.RCODE_NXDOMAIN, flags and 0x0F)
        assertEquals(1, readU16(resp, 4)) // QDCOUNT = 1
        assertEquals(0, readU16(resp, 6)) // ANCOUNT = 0
        assertArrayEquals(
            raw.copyOfRange(DnsPacket.DNS_HEADER_SIZE, query.question.questionEndOffset),
            resp.copyOfRange(DnsPacket.DNS_HEADER_SIZE, resp.size),
        )
    }

    @Test
    fun `buildAddressResponse menghasilkan record A AAAA dan jawaban kosong untuk HTTPS SVCB`() {
        val ipv4 = byteArrayOf(127.toByte(), 0, 0, 1)
        val ipv6 = ByteArray(16).apply { this[15] = 1 }
        val invalidIpv4 = byteArrayOf(1, 2, 3)

        val qA = DnsPacket.parseQuery(DnsPacket.buildQuery(0x1010, "example.com", DnsPacket.TYPE_A)!!)!!
        val respA = DnsPacket.buildAddressResponse(
            query = qA,
            ipv4Addresses = listOf(ipv4, invalidIpv4),
            ipv6Addresses = listOf(ipv6),
            ttlSeconds = 120,
        )
        assertEquals(DnsPacket.RCODE_NOERROR, readU16(respA, 2) and 0x0F)
        assertEquals(1, readU16(respA, 6)) // hanya alamat 4-byte valid
        val ansStartA = qA.question.questionEndOffset
        assertEquals(0xC00C, readU16(respA, ansStartA))
        assertEquals(DnsPacket.TYPE_A, readU16(respA, ansStartA + 2))
        assertEquals(DnsPacket.CLASS_IN, readU16(respA, ansStartA + 4))
        assertEquals(120, readI32(respA, ansStartA + 6))
        assertEquals(4, readU16(respA, ansStartA + 10))
        assertArrayEquals(ipv4, respA.copyOfRange(ansStartA + 12, ansStartA + 16))

        val qAAAA = DnsPacket.parseQuery(DnsPacket.buildQuery(0x1011, "example.com", DnsPacket.TYPE_AAAA)!!)!!
        val respAAAA = DnsPacket.buildAddressResponse(
            query = qAAAA,
            ipv4Addresses = listOf(ipv4),
            ipv6Addresses = listOf(ipv6),
            ttlSeconds = 60,
        )
        assertEquals(1, readU16(respAAAA, 6))
        val ansStartAAAA = qAAAA.question.questionEndOffset
        assertEquals(DnsPacket.TYPE_AAAA, readU16(respAAAA, ansStartAAAA + 2))
        assertEquals(16, readU16(respAAAA, ansStartAAAA + 10))
        assertArrayEquals(ipv6, respAAAA.copyOfRange(ansStartAAAA + 12, ansStartAAAA + 28))

        // HTTPS / SVCB harus dikembalikan NOERROR tanpa jawaban agar browser tidak bypass filter.
        for (qtype in listOf(DnsPacket.TYPE_HTTPS, DnsPacket.TYPE_SVCB)) {
            val q = DnsPacket.parseQuery(DnsPacket.buildQuery(0x1012, "example.com", qtype)!!)!!
            val resp = DnsPacket.buildAddressResponse(q, ipv4Addresses = listOf(ipv4), ipv6Addresses = listOf(ipv6))
            assertEquals(DnsPacket.RCODE_NOERROR, readU16(resp, 2) and 0x0F)
            assertEquals(0, readU16(resp, 6))
            assertTrue(resp.size == q.question.questionEndOffset)
        }
    }

    @Test
    fun `buildNxDomainResponse menulis ulang question sehingga pointer kompresi query tidak liar`() {
        // Query dengan QNAME berpointer kompresi (offset 22 menunjuk suffix "example.com").
        val pkt = byteArrayOf(
            0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x03, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(),
            0xC0.toByte(), 0x16,
            0x00, 0x01, 0x00, 0x01, // QTYPE=A, QCLASS=IN (end offset = 22)
            0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
        )
        val query = DnsPacket.parseQuery(pkt)!!
        val resp = DnsPacket.buildNxDomainResponse(query)

        // Byte mentah tidak boleh disalin apa adanya: pointer 0xC0 0x16 akan menunjuk
        // ke luar paket respons dan resolver menolaknya — pemblokiran gagal.
        assertEquals(DnsPacket.RCODE_NXDOMAIN, readU16(resp, 2) and 0x0F)
        assertEquals(1, readU16(resp, 4)) // QDCOUNT

        // Question harus berupa QNAME utuh yang bisa di-parse ulang tanpa pointer.
        val expectedName = DnsPacket.encodeDomainName("www.example.com")!!
        val expectedTail = byteArrayOf(0x00, 0x01, 0x00, 0x01) // QTYPE=A, QCLASS=IN
        assertArrayEquals(
            expectedName + expectedTail,
            resp.copyOfRange(DnsPacket.DNS_HEADER_SIZE, resp.size),
        )
    }

    @Test
    fun `parseQuery menolak pointer kompresi yang menunjuk ke dalam header`() {
        // Pointer ke offset 2 (di dalam header DNS) bukan nama yang sah.
        val pkt = byteArrayOf(
            0x00, 0x01, 0x01, 0x00,
            0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x02,
            0x00, 0x01, 0x00, 0x01,
        )
        assertNull(DnsPacket.parseQuery(pkt))
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readI32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
