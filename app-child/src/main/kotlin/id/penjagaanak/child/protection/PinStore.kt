package id.penjagaanak.child.protection

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Rekaman OTP sekali pakai beserta waktu kedaluwarsanya. */
data class OtpRecord(
    val hash: PinHashRecord,
    val expiresAtEpochMs: Long,
)

/** Keadaan lockout persisten lintas restart proses. */
data class LockoutState(
    val failedAttempts: Int = 0,
    val lockoutLevel: Int = 0,
    val lockedUntilEpochMs: Long = 0L,
    val lockedUntilElapsedMs: Long = 0L,
)

/** Sumber jam dinding + jam monotonik untuk verifikasi lockout. */
interface PinClock {
    fun nowMs(): Long
    fun elapsedRealtimeMs(): Long
}

@Singleton
class SystemPinClock @Inject constructor() : PinClock {
    override fun nowMs(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}

/** Kontrak penyimpanan PIN, OTP, dan status lockout. */
interface PinStore {
    fun loadPinHash(): PinHashRecord?
    fun savePinHash(record: PinHashRecord)
    fun clearPinHash()

    fun loadOtp(): OtpRecord?
    fun saveOtp(record: OtpRecord)
    fun clearOtp()

    fun loadLockout(): LockoutState
    fun saveLockout(state: LockoutState)
}

/**
 * Penyimpanan terenkripsi memakai kunci AES-256-GCM di AndroidKeyStore
 * (`SECURITY-PRIVACY.md` §4.2).
 *
 * Tidak pernah mencatat PIN, salt, hash, atau OTP ke log (Larangan L4).
 * Bila enkripsi atau pembacaan gagal, mengembalikan `null` (fail-closed, L6).
 */
@Singleton
class EncryptedPinStore @Inject constructor(
    @ApplicationContext context: Context,
) : PinStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun loadPinHash(): PinHashRecord? {
        val raw = decryptString(KEY_PIN) ?: return null
        val parts = raw.split(':')
        if (parts.size != 3) return null
        val iterations = parts[2].toIntOrNull() ?: return null
        return PinHashRecord(saltBase64 = parts[0], hashBase64 = parts[1], iterations = iterations)
    }

    override fun savePinHash(record: PinHashRecord) {
        encryptAndPut(KEY_PIN, "${record.saltBase64}:${record.hashBase64}:${record.iterations}")
    }

    override fun clearPinHash() {
        prefs.edit().remove(KEY_PIN).commit()
    }

    override fun loadOtp(): OtpRecord? {
        val raw = decryptString(KEY_OTP) ?: return null
        val parts = raw.split(':')
        if (parts.size != 4) return null
        val iterations = parts[2].toIntOrNull() ?: return null
        val expiresAt = parts[3].toLongOrNull() ?: return null
        return OtpRecord(
            hash = PinHashRecord(saltBase64 = parts[0], hashBase64 = parts[1], iterations = iterations),
            expiresAtEpochMs = expiresAt,
        )
    }

    override fun saveOtp(record: OtpRecord) {
        encryptAndPut(
            KEY_OTP,
            "${record.hash.saltBase64}:${record.hash.hashBase64}:${record.hash.iterations}:${record.expiresAtEpochMs}",
        )
    }

    override fun clearOtp() {
        prefs.edit().remove(KEY_OTP).commit()
    }

    override fun loadLockout(): LockoutState {
        val raw = decryptString(KEY_LOCKOUT) ?: return LockoutState()
        val parts = raw.split(':')
        if (parts.size != 4) return LockoutState()
        val attempts = parts[0].toIntOrNull() ?: return LockoutState()
        val level = parts[1].toIntOrNull() ?: return LockoutState()
        val untilWall = parts[2].toLongOrNull() ?: return LockoutState()
        val untilElapsed = parts[3].toLongOrNull() ?: return LockoutState()
        return LockoutState(
            failedAttempts = attempts.coerceAtLeast(0),
            lockoutLevel = level.coerceAtLeast(0),
            lockedUntilEpochMs = untilWall.coerceAtLeast(0L),
            lockedUntilElapsedMs = untilElapsed.coerceAtLeast(0L),
        )
    }

    override fun saveLockout(state: LockoutState) {
        encryptAndPut(
            KEY_LOCKOUT,
            "${state.failedAttempts}:${state.lockoutLevel}:${state.lockedUntilEpochMs}:${state.lockedUntilElapsedMs}",
        )
    }

    private fun encryptAndPut(key: String, plaintext: String) {
        val encrypted = runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            Base64.getEncoder().encodeToString(combined)
        }.getOrNull() ?: return

        prefs.edit().putString(key, encrypted).commit()
    }

    private fun decryptString(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val combined = Base64.getDecoder().decode(encoded)
            if (combined.size <= 1) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "penjaga_pin_gate_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val FILE_NAME = "penjaga_pin_gate_encrypted"
        const val KEY_PIN = "pin_record"
        const val KEY_OTP = "otp_record"
        const val KEY_LOCKOUT = "lockout_state"
    }
}
