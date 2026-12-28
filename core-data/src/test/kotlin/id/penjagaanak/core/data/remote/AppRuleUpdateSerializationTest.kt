package id.penjagaanak.core.data.remote

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bentuk JSON `PUT /policy/app-rules` (API.md §2).
 *
 * **Mengapa diuji lewat JSON, bukan lewat field Kotlin:** server memvalidasi
 * pasangan `status` + `daily_limit_min` di kabel. Bila `@SerialName` salah atau
 * angka ikut terkirim saat status bukan `limited`, server menolak seluruh
 * permintaan dengan 400 dan orang tua melihat "data belum dapat dimuat" tanpa
 * tahu aturannya tidak tersimpan.
 */
class AppRuleUpdateSerializationTest {

    // Sama dengan `provideJson()` di NetworkModule: null tidak dikirim.
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun `batas harian dikirim sebagai daily_limit_min`() {
        val body = listOf(
            AppRuleUpdate(
                packageName = "com.google.android.youtube",
                status = "limited",
                dailyLimitMin = 60,
            ),
        )

        val raw = json.encodeToString(body)

        assertTrue("kabel harus memuat daily_limit_min, dapat: $raw", raw.contains("\"daily_limit_min\":60"))
        assertFalse("dailyLimitMin camelCase diabaikan server: $raw", raw.contains("\"dailyLimitMin\""))
    }

    @Test
    fun `tanpa batas field daily_limit_min tidak dikirim sama sekali`() {
        val body = listOf(
            AppRuleUpdate(
                packageName = "com.google.android.youtube",
                status = "allowed",
                dailyLimitMin = null,
            ),
        )

        val raw = json.encodeToString(body)

        // `explicitNulls = false`: server menerima ketiadaan field sebagai
        // "hapus batas", bukan sebagai angka kosong yang ditolak validasi.
        assertFalse("daily_limit_min null tidak boleh dikirim: $raw", raw.contains("daily_limit_min"))
        assertEquals(
            """[{"package_name":"com.google.android.youtube","status":"allowed"}]""",
            raw,
        )
    }
}
