package id.penjagaanak.child.protection

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Rekaman hash PIN/OTP yang aman disimpan (tanpa teks asli). */
data class PinHashRecord(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int,
)

/** Hasher dan pemverifikasi PIN 6 angka (`SECURITY-PRIVACY.md` §4.1). */
interface PinHasher {
    fun hash(pin: String): PinHashRecord?
    fun verify(pin: String, record: PinHashRecord): Boolean
}

/**
 * Implementasi `PBKDF2WithHmacSHA256` dengan salt acak 16-byte, perbandingan
 * waktu-konstan (`MessageDigest.isEqual`), serta pembersihan array karakter dan
 * `PBEKeySpec` di blok `finally`.
 */
class Pbkdf2PinHasher(
    private val iterations: Int = DEFAULT_ITERATIONS,
) : PinHasher {

    private val random = SecureRandom()

    init {
        require(iterations >= MIN_ITERATIONS) {
            "Iterasi PBKDF2 minimal $MIN_ITERATIONS"
        }
    }

    override fun hash(pin: String): PinHashRecord? {
        if (!isValidSixDigitCode(pin)) return null
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val chars = pin.toCharArray()
        val derived = derive(chars, salt, iterations) ?: return null
        val encoder = Base64.getEncoder()
        return PinHashRecord(
            saltBase64 = encoder.encodeToString(salt),
            hashBase64 = encoder.encodeToString(derived),
            iterations = iterations,
        )
    }

    override fun verify(pin: String, record: PinHashRecord): Boolean {
        if (!isValidSixDigitCode(pin)) return false
        if (record.iterations < MIN_ITERATIONS) return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(record.saltBase64) }.getOrNull() ?: return false
        val expected = runCatching { decoder.decode(record.hashBase64) }.getOrNull() ?: return false
        if (salt.size < SALT_BYTES || expected.isEmpty()) return false

        val chars = pin.toCharArray()
        val actual = derive(chars, salt, record.iterations) ?: return false
        return MessageDigest.isEqual(actual, expected)
    }

    private fun derive(chars: CharArray, salt: ByteArray, iterCount: Int): ByteArray? {
        val spec = PBEKeySpec(chars, salt, iterCount, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } catch (_: Exception) {
            null
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    companion object {
        const val ALGORITHM = "PBKDF2WithHmacSHA256"
        const val DEFAULT_ITERATIONS = 120_000
        const val MIN_ITERATIONS = 10_000
        const val SALT_BYTES = 16
        const val KEY_BITS = 256
        const val PIN_LENGTH = 6

        fun isValidSixDigitCode(code: String): Boolean =
            code.length == PIN_LENGTH && code.all { it in '0'..'9' }
    }
}
