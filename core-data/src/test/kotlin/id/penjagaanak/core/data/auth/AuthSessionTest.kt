package id.penjagaanak.core.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sesi hasil login dan kedaluwarsanya.
 *
 * **Risiko bila salah:** token dianggap masih berlaku padahal sudah mati (semua
 * permintaan 401), atau dianggap mati padahal masih hidup (aplikasi memanggil
 * refresh terus-menerus dan akhirnya menghapus sesi yang sah).
 */
class AuthSessionTest {

    private val now = 1_000_000_000_000L

    @Test
    fun `sesi tanpa info kedaluwarsa tidak dianggap kedaluwarsa`() {
        val sesi = AuthSession("token", expiresAtEpochMs = 0L)

        // Menebak kedaluwarsa tanpa data akan memaksa refresh yang tidak perlu.
        assertFalse(sesi.isExpired(now))
    }

    @Test
    fun `sesi yang belum lewat masih berlaku`() {
        val sesi = AuthSession("token", expiresAtEpochMs = now + 10 * 60_000L)

        assertFalse(sesi.isExpired(now))
    }

    @Test
    fun `sesi yang sudah lewat dianggap kedaluwarsa`() {
        val sesi = AuthSession("token", expiresAtEpochMs = now - 1)

        assertTrue(sesi.isExpired(now))
    }

    @Test
    fun `sesi diperbarui sebelum benar-benar habis`() {
        // Token yang tinggal 30 detik akan mati di tengah permintaan; lebih baik
        // diperbarui sekarang daripada menghasilkan 401 yang membingungkan.
        val sesi = AuthSession("token", expiresAtEpochMs = now + 30_000L)

        assertTrue(sesi.isExpired(now))
    }

    @Test
    fun `tepat di batas skew dianggap kedaluwarsa`() {
        val sesi = AuthSession("token", expiresAtEpochMs = now + AuthSession.DEFAULT_SKEW_MS)

        assertTrue(sesi.isExpired(now))
    }

    @Test
    fun `respons tanpa access token tidak menghasilkan sesi`() {
        // Terjadi saat pendaftaran dengan konfirmasi email aktif. Menganggapnya
        // sesi akan membuat aplikasi masuk dengan token kosong.
        val tanpaToken = AuthTokenResponse(accessToken = null, refreshToken = "r")
        assertNull(tanpaToken.toSession(now))

        val tokenKosong = AuthTokenResponse(accessToken = "   ")
        assertNull(tokenKosong.toSession(now))
    }

    @Test
    fun `respons lengkap menghasilkan sesi dengan waktu kedaluwarsa`() {
        val sesi = AuthTokenResponse(
            accessToken = "access",
            refreshToken = "refresh",
            expiresInSeconds = 3600,
        ).toSession(now)

        assertNotNull(sesi)
        assertEquals("access", sesi?.accessToken)
        assertEquals("refresh", sesi?.refreshToken)
        assertEquals(now + 3_600_000L, sesi?.expiresAtEpochMs)
    }

    @Test
    fun `expires_in nol atau negatif tidak membuat sesi langsung mati`() {
        val sesi = AuthTokenResponse(accessToken = "a", expiresInSeconds = 0).toSession(now)

        // 0 berarti "tidak diketahui", bukan "sudah mati".
        assertEquals(0L, sesi?.expiresAtEpochMs)
        assertFalse(sesi!!.isExpired(now))
    }
}
