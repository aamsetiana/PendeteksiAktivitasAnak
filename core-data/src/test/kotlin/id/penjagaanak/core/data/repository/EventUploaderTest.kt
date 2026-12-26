package id.penjagaanak.core.data.repository

import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.EventQueueDao
import id.penjagaanak.core.data.local.EventQueueEntity
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.local.PolicySnapshotEntity
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.EventsBatchRequest
import id.penjagaanak.core.data.remote.EventsBatchResponse
import id.penjagaanak.core.data.remote.HeartbeatRequest
import id.penjagaanak.core.data.remote.HeartbeatResponse
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.PairRedeemResponse
import id.penjagaanak.core.data.remote.PolicyResponse
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pengiriman antrian event ke `POST /events/batch` (API.md §3, FR-04).
 *
 * **Risiko bila salah:** event ditandai terkirim padahal server menolak → data
 * pemakaian anak hilang dari laporan orang tua. Atau sebaliknya, event tidak
 * pernah ditandai terkirim → antrian tumbuh selamanya dan event yang sama dikirim
 * berulang. Keduanya diuji di sini.
 */
class EventUploaderTest {

    private class FakeStore : DeviceSessionStore {
        private val flow = MutableStateFlow<String?>(null)
        var stored: DeviceSession? = null
            private set

        override val token: Flow<String?> = flow
        override val isPaired: Flow<Boolean> = flow.map { !it.isNullOrBlank() }
        override fun current(): String? = flow.value
        override fun childId(): String? = stored?.childId
        override fun session(): DeviceSession? = stored

        override suspend fun setToken(token: String?, childId: String?) {
            setSession(token?.let { DeviceSession(accessToken = it, childId = childId) })
        }

        override suspend fun setSession(session: DeviceSession?) {
            stored = session
            flow.value = session?.accessToken
        }

        override suspend fun clear() = setSession(null)
    }

    /** Antrian di memori yang meniru DAO Room. */
    private class FakeQueue(initial: List<EventQueueEntity> = emptyList()) : EventRepository {
        val rows = initial.toMutableList()
        var markedSent: List<String> = emptyList()

        override fun pendingCount(): Flow<Int> = MutableStateFlow(rows.count { !it.sent })

        override suspend fun enqueueApp(
            packageName: String,
            action: String,
            durationMs: Long,
            tsEpochMs: Long,
            localDay: String?,
        ) = Unit

        override suspend fun enqueueWeb(domain: String, action: String, tsEpochMs: Long) = Unit

        override suspend fun pendingBatch(limit: Int): List<EventQueueEntity> =
            rows.filter { !it.sent }.take(limit)

        override suspend fun markSent(ids: List<String>) {
            markedSent = ids
            rows.replaceAll { if (it.eventId in ids) it.copy(sent = true) else it }
        }
    }

    private class FakeDao(private val snapshot: PolicySnapshotEntity? = null) : PolicySnapshotDao {
        override suspend fun save(snapshot: PolicySnapshotEntity) = Unit
        override suspend fun get(childId: String): PolicySnapshotEntity? =
            snapshot?.takeIf { it.childId == childId }

        override fun observe(childId: String): Flow<PolicySnapshotEntity?> =
            MutableStateFlow(snapshot?.takeIf { it.childId == childId })
    }

    private class FakeRefresher(private val ok: Boolean = true) : DeviceTokenRefresher {
        var calls = 0
        override suspend fun refreshIfNeeded(): Boolean {
            calls++
            return ok
        }
    }

    private class FakeApi(
        private val onSend: (EventsBatchRequest) -> EventsBatchResponse = {
            EventsBatchResponse(accepted = it.events.size, duplicates = 0, policyVersion = 7)
        },
        private val failWith: Throwable? = null,
    ) : ChildApi {
        var sent: EventsBatchRequest? = null
        var calls = 0

        override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse =
            throw UnsupportedOperationException()

        override suspend fun policy(since: Int): PolicyResponse =
            throw UnsupportedOperationException()

        override suspend fun sendEvents(body: EventsBatchRequest): EventsBatchResponse {
            calls++
            sent = body
            failWith?.let { throw it }
            return onSend(body)
        }

        override suspend fun heartbeat(body: HeartbeatRequest): HeartbeatResponse =
            throw UnsupportedOperationException()

        override suspend fun requestAccess(body: AccessRequestCreate) =
            throw UnsupportedOperationException()
    }

    private suspend fun pairedStore(deviceId: String? = "device-1") = FakeStore().apply {
        setSession(
            DeviceSession(
                accessToken = "token-anak",
                refreshToken = "refresh-anak",
                expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                childId = "child-1",
                deviceId = deviceId,
            ),
        )
    }

    private fun event(
        id: String = "ev-1",
        type: String = "app",
        target: String = "com.google.android.youtube",
        action: String = "open",
        durationMs: Long = 120_000,
        ts: Long = 1_700_000_000_000L,
        localDay: String? = null,
    ) = EventQueueEntity(
        eventId = id,
        tsEpochMs = ts,
        type = type,
        target = target,
        action = action,
        durationMs = durationMs,
        localDay = localDay,
    )

    private suspend fun uploader(
        queue: FakeQueue,
        api: FakeApi,
        store: FakeStore? = null,
        dao: FakeDao = FakeDao(),
        refresher: FakeRefresher = FakeRefresher(),
    ) = DefaultEventUploader(
        queue,
        api,
        store ?: pairedStore(),
        dao,
        refresher,
    )

    @Test
    fun `antrian kosong tidak menghubungi server`() = runTest {
        val api = FakeApi()
        val hasil = uploader(FakeQueue(), api, pairedStore()).uploadPending()

        assertEquals(EventUploadResult.Empty, hasil)
        assertEquals(0, api.calls)
    }

    @Test
    fun `belum pairing tidak mengirim dan tidak menghapus antrian`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(listOf(event()))

        val hasil = uploader(queue, api, FakeStore()).uploadPending()

        assertEquals(EventUploadResult.NotPaired, hasil)
        assertEquals(0, api.calls)
        assertTrue("antrian tidak boleh ditandai terkirim", queue.markedSent.isEmpty())
    }

    @Test
    fun `event dikirim dengan bentuk yang dibaca server`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(listOf(event()))

        val hasil = uploader(queue, api, pairedStore()).uploadPending()

        assertEquals(EventUploadResult.Sent(accepted = 1, duplicates = 0, policyVersion = 7), hasil)
        val body = requireNotNull(api.sent)
        assertEquals("device-1", body.deviceId)
        val item = body.events.single()
        assertEquals("ev-1", item.eventId)
        assertEquals("app", item.type)
        // Edge Function membaca `package_name`; `packageName` akan jadi undefined
        // dan insert gagal karena kolom app_events.package_name NOT NULL.
        assertEquals("com.google.android.youtube", item.packageName)
        assertEquals("open", item.action)
        assertEquals(120_000L, item.durationMs)
        assertNull(item.domain)
        // timestamptz: harus ISO-8601, bukan angka epoch.
        assertTrue("ts harus ISO-8601, dapat: ${item.ts}", item.ts.startsWith("2023-11-14T"))
    }

    @Test
    fun `tanggal lokal dari antrian diteruskan ke permintaan`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(listOf(event(id = "ev-1", localDay = "2026-12-26")))

        uploader(queue, api, pairedStore()).uploadPending()

        val item = requireNotNull(api.sent).events.single()
        // Tanpa penerusan ini tanggal lokal hilang di lapisan uploader dan
        // server kembali menebak hari memakai tanggal UTC.
        assertEquals("2026-12-26", item.localDay)
    }

    @Test
    fun `baris antrian lama tanpa tanggal lokal tetap terkirim`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(listOf(event(id = "ev-lama", localDay = null)))

        val hasil = uploader(queue, api, pairedStore()).uploadPending()

        // Baris dari versi sebelum kolom ini ada tidak boleh menghambat antrian:
        // server memakai tanggal UTC sebagai perkiraan.
        assertEquals(EventUploadResult.Sent(accepted = 1, duplicates = 0, policyVersion = 7), hasil)
        assertNull(requireNotNull(api.sent).events.single().localDay)
    }

    @Test
    fun `event web tidak mengisi package_name`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(
            listOf(event(id = "ev-web", type = "web", target = "contoh.com", action = "block", durationMs = 0)),
        )

        uploader(queue, api, pairedStore()).uploadPending()

        val item = requireNotNull(api.sent).events.single()
        assertEquals("web", item.type)
        assertNull(item.packageName)
        assertEquals("contoh.com", item.domain)
    }

    @Test
    fun `versi aturan yang dikirim dibaca dari snapshot tersimpan`() = runTest {
        val api = FakeApi()
        val dao = FakeDao(
            PolicySnapshotEntity(
                childId = "child-1",
                version = 42,
                rulesJson = "{}",
                updatedAtEpochMs = 1L,
            ),
        )

        uploader(FakeQueue(listOf(event())), api, pairedStore(), dao).uploadPending()

        // `0` akan membuat server mengira perangkat belum menerima aturan.
        assertEquals(42, api.sent?.policyVersion)
    }

    @Test
    fun `event ditandai terkirim setelah server menjawab`() = runTest {
        val queue = FakeQueue(listOf(event(id = "ev-1"), event(id = "ev-2")))

        uploader(queue, FakeApi(), pairedStore()).uploadPending()

        assertEquals(listOf("ev-1", "ev-2"), queue.markedSent)
        assertTrue(queue.rows.all { it.sent })
    }

    @Test
    fun `jaringan gagal tidak menandai event terkirim`() = runTest {
        val queue = FakeQueue(listOf(event()))
        val api = FakeApi(failWith = IOException("tidak ada internet"))

        val hasil = uploader(queue, api, pairedStore()).uploadPending()

        assertEquals(EventUploadResult.Offline, hasil)
        // Event yang hilang tidak akan pernah bisa dikirim ulang.
        assertTrue("antrian harus utuh saat offline", queue.markedSent.isEmpty())
        assertTrue(queue.rows.none { it.sent })
    }

    @Test
    fun `token ditolak tidak menghapus antrian`() = runTest {
        val queue = FakeQueue(listOf(event()))
        val api = FakeApi()
        val refresher = FakeRefresher(ok = false)

        val hasil = uploader(queue, api, pairedStore(), refresher = refresher).uploadPending()

        assertEquals(EventUploadResult.Rejected, hasil)
        assertEquals(0, api.calls)
        assertTrue(queue.rows.none { it.sent })
    }

    @Test
    fun `batch dibatasi agar tidak melebihi batas server`() = runTest {
        val banyak = (1..250).map { event(id = "ev-$it") }
        val queue = FakeQueue(banyak)
        val api = FakeApi()

        uploader(queue, api, pairedStore()).uploadPending()

        assertEquals(EventUploader.BATCH_LIMIT, api.sent?.events?.size)
        assertEquals(200, api.sent?.events?.size)
        // Sisa 50 tetap di antrian untuk putaran berikutnya.
        assertEquals(50, queue.rows.count { !it.sent })
    }

    @Test
    fun `sesi tanpa id perangkat tidak mengarang pengiriman`() = runTest {
        val api = FakeApi()
        val queue = FakeQueue(listOf(event()))

        val hasil = uploader(queue, api, pairedStore(deviceId = null)).uploadPending()

        assertEquals(EventUploadResult.NotPaired, hasil)
        assertEquals(0, api.calls)
    }

    @Test
    fun `pengiriman berulang tidak menggandakan event yang sudah terkirim`() = runTest {
        val queue = FakeQueue(listOf(event(id = "ev-1")))
        val api = FakeApi()
        val u = uploader(queue, api, pairedStore())

        u.uploadPending()
        val kedua = u.uploadPending()

        assertEquals(EventUploadResult.Empty, kedua)
        assertEquals(1, api.calls)
    }
}
