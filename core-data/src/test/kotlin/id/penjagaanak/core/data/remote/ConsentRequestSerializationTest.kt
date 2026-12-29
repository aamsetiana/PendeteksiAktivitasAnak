package id.penjagaanak.core.data.remote

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bentuk JSON `POST /privacy-consent` (API.md §6a).
 *
 * **Mengapa diuji lewat JSON:** Edge Function membaca `policy_version` (snake
 * case). Bila `@SerialName` salah, server menjawab 400 "policy_version wajib"
 * dan orang tua melihat "persetujuan belum tersimpan" tanpa tahu sebabnya.
 */
class ConsentRequestSerializationTest {

    // Sama dengan `provideJson()` di NetworkModule: null tidak dikirim.
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun `versi kebijakan dikirim sebagai policy_version`() {
        val raw = json.encodeToString(ConsentRequest(policyVersion = "1"))

        assertTrue("kabel harus memuat policy_version, dapat: $raw", raw.contains("\"policy_version\":\"1\""))
        assertFalse("policyVersion camelCase diabaikan server: $raw", raw.contains("policyVersion"))
        assertEquals("""{"policy_version":"1"}""", raw)
    }

    @Test
    fun `respons persetujuan dibaca dengan nama snake case`() {
        val raw = """{"policy_version":"1","consented_at":"2026-12-29T10:00:00Z"}"""

        val dto = json.decodeFromString(ConsentRecordResponse.serializer(), raw)

        assertEquals("1", dto.policyVersion)
        assertEquals("2026-12-29T10:00:00Z", dto.consentedAt)
        // Server versi lama belum mengirim field ini; `null` berarti tidak tahu,
        // bukan "versi terbaru sama".
        assertEquals(null, dto.currentPolicyVersion)
    }
}
