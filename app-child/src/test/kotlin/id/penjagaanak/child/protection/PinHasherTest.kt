package id.penjagaanak.child.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pengujian hash PIN PBKDF2-HMAC-SHA256 dengan salt acak dan verifikasi waktu-konstan
 * (`SECURITY-PRIVACY.md` §4.1, `RANCANGAN.md` §3.4).
 */
class PinHasherTest {

    private val hasher = Pbkdf2PinHasher(iterations = Pbkdf2PinHasher.MIN_ITERATIONS)

    @Test
    fun `hash valid 6 digit memakai salt acak unik per pemanggilan`() {
        val first = hasher.hash("482913")
        val second = hasher.hash("482913")

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(Pbkdf2PinHasher.MIN_ITERATIONS, first!!.iterations)
        assertNotEquals("salt harus acak dan unik", first.saltBase64, second!!.saltBase64)
        assertNotEquals("hash harus berbeda karena salt berbeda", first.hashBase64, second.hashBase64)
        assertTrue(hasher.verify("482913", first))
        assertTrue(hasher.verify("482913", second))
    }

    @Test
    fun `verify menolak PIN salah, format tidak valid, base64 rusak, dan iterasi lemah`() {
        val record = hasher.hash("135790")!!

        assertFalse(hasher.verify("135791", record))
        assertFalse(hasher.verify("13579", record))
        assertFalse(hasher.verify("1357900", record))
        assertFalse(hasher.verify("13579a", record))
        assertFalse(hasher.verify("", record))
        assertFalse(hasher.verify("135790", record.copy(saltBase64 = "!!!not-base64!!!")))
        assertFalse(hasher.verify("135790", record.copy(hashBase64 = "!!!not-base64!!!")))
        assertFalse(hasher.verify("135790", record.copy(iterations = Pbkdf2PinHasher.MIN_ITERATIONS - 1)))
    }

    @Test
    fun `hash menolak masukan selain tepat 6 angka`() {
        assertNull(hasher.hash(""))
        assertNull(hasher.hash("12345"))
        assertNull(hasher.hash("1234567"))
        assertNull(hasher.hash("12a456"))
        assertNull(hasher.hash("123 45"))
    }
}
