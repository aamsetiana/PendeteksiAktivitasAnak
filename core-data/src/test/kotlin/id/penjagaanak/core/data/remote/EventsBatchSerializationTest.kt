package id.penjagaanak.core.data.remote

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bentuk JSON yang benar-benar dikirim ke `POST /events/batch` (API.md §3).
 *
 * **Mengapa diuji lewat JSON, bukan lewat field Kotlin:** bug yang pernah lolos
 * adalah `EventItem.packageName` tanpa `@SerialName`, sehingga di kabel menjadi
 * `"packageName"` sementara Edge Function `events-batch` membaca `package_name`
 * dan kolom `app_events.package_name` bersifat NOT NULL. Server menerima
 * `undefined`, insert gagal, dan **semua** event pemakaian hilang tanpa keluhan
 * di sisi perangkat. Test yang memeriksa `item.packageName` di memori tetap
 * hijau meski kabelnya salah; hanya serialisasi sungguhan yang menangkapnya.
 */
class EventsBatchSerializationTest {

    // Sama dengan `provideJson()` di NetworkModule: null tidak dikirim.
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun `event aplikasi memakai package_name sesuai kolom server`() {
        val body = EventsBatchRequest(
            deviceId = "device-1",
            policyVersion = 7,
            events = listOf(
                EventItem(
                    eventId = "ev-1",
                    ts = "2026-12-01T09:00:00Z",
                    type = "app",
                    packageName = "com.google.android.youtube",
                    action = "session",
                    durationMs = 120_000,
                ),
            ),
        )

        val raw = json.encodeToString(body)

        assertTrue("kabel harus memuat package_name, dapat: $raw", raw.contains("\"package_name\":\"com.google.android.youtube\""))
        assertFalse("packageName camelCase ditolak server: $raw", raw.contains("\"packageName\""))
        assertTrue("durasi harus duration_ms: $raw", raw.contains("\"duration_ms\":120000"))
        assertTrue("action harus terkirim: $raw", raw.contains("\"action\":\"session\""))
    }

    @Test
    fun `event web tidak mengirim package_name maupun duration_ms`() {
        val body = EventsBatchRequest(
            deviceId = "device-1",
            policyVersion = 7,
            events = listOf(
                EventItem(
                    eventId = "ev-2",
                    ts = "2026-12-01T09:05:00Z",
                    type = "web",
                    domain = "contoh.com",
                    action = "block",
                ),
            ),
        )

        val raw = json.encodeToString(body)

        assertTrue(raw.contains("\"domain\":\"contoh.com\""))
        // `explicitNulls = false`: field null tidak dikirim sama sekali.
        assertFalse("package_name tidak boleh muncul untuk event web: $raw", raw.contains("package_name"))
        assertFalse("duration_ms tidak boleh muncul untuk event web: $raw", raw.contains("duration_ms"))
    }

    @Test
    fun `policy_version dan device_id memakai nama snake_case`() {
        val body = EventsBatchRequest(
            deviceId = "device-1",
            policyVersion = 42,
            events = emptyList(),
        )

        val raw = json.encodeToString(body)

        assertTrue(raw.contains("\"device_id\":\"device-1\""))
        assertTrue(raw.contains("\"policy_version\":42"))
    }
}
