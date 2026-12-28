package id.penjagaanak.core.data.heartbeat

import id.penjagaanak.core.data.auth.DeviceTokenRefresher
import id.penjagaanak.core.data.local.DeviceSession
import id.penjagaanak.core.data.local.DeviceSessionStore
import id.penjagaanak.core.data.local.PolicySnapshotDao
import id.penjagaanak.core.data.local.PolicySnapshotEntity
import id.penjagaanak.core.data.remote.AccessRequestCreate
import id.penjagaanak.core.data.remote.ChildApi
import id.penjagaanak.core.data.remote.EventsBatchRequest
import id.penjagaanak.core.data.remote.HeartbeatRequest
import id.penjagaanak.core.data.remote.HeartbeatResponse
import id.penjagaanak.core.data.remote.PairRedeemRequest
import id.penjagaanak.core.data.remote.PairRedeemResponse
import id.penjagaanak.core.data.remote.PolicyResponse
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lapor diri HP anak ke server.
 *
 * **Risiko bila salah:** cron server (`0004_cron_jobs.sql`) menandai perangkat
 * offline bila `last_seen` lebih dari 45 menit. Laporan yang tidak pernah terkirim
 * membuat HP anak yang hidup dianggap mati — orang tua menerima peringatan palsu.
 * Laporan yang mengarang angka (baterai `0`, `protection_ok=true` tanpa aturan)
 * lebih buruk lagi: orang tua mengira perlindungan berjalan padahal tidak.
 */
class DeviceHeartbeatTest {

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

    private class FakeDao(private val snapshot: PolicySnapshotEntity? = null) : PolicySnapshotDao {
        override suspend fun save(snapshot: PolicySnapshotEntity) = Unit
        override suspend fun get(childId: String): PolicySnapshotEntity? =
            snapshot?.takeIf { it.childId == childId }

        override fun observe(childId: String): Flow<PolicySnapshotEntity?> =
            MutableStateFlow(snapshot?.takeIf { it.childId == childId })
    }

    private class FakeStatus(
        private val battery: Int? = 82,
        private val version: String = "0.1.0",
        private val usageAccess: Boolean = true,
        private val notifications: Boolean = true,
    ) : DeviceStatusSource {
        override fun batteryPercent(): Int? = battery
        override fun agentVersion(): String = version
        override fun usageAccessGranted(): Boolean = usageAccess
        override fun notificationsEnabled(): Boolean = notifications
    }

    private class FakeRefresher(private val ok: Boolean = true) : DeviceTokenRefresher {
        var calls = 0
        override suspend fun refreshIfNeeded(): Boolean {
            calls++
            return ok
        }
    }

    /** Merekam permintaan terakhir; balasan bisa diatur test. */
    private class FakeApi(
        /** Jeda tiruan jaringan; `0` = langsung. */
        private val delayMs: Long = 0,
        private val onHeartbeat: (HeartbeatRequest) -> HeartbeatResponse = {
            HeartbeatResponse(policyVersion = 7)
        },
    ) : ChildApi {
        var sent: HeartbeatRequest? = null
        var calls = 0

        override suspend fun redeem(body: PairRedeemRequest): PairRedeemResponse =
            throw UnsupportedOperationException()

        override suspend fun policy(since: Int): PolicyResponse =
            throw UnsupportedOperationException()

        override suspend fun sendEvents(body: EventsBatchRequest) =
            throw UnsupportedOperationException()

        override suspend fun heartbeat(body: HeartbeatRequest): HeartbeatResponse {
            calls++
            sent = body
            if (delayMs > 0) delay(delayMs)
            return onHeartbeat(body)
        }

        override suspend fun requestAccess(body: AccessRequestCreate) =
            throw UnsupportedOperationException()
    }

    private suspend fun storePaired(deviceId: String? = "device-1") = FakeStore().apply {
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

    private fun heartbeat(
        api: FakeApi,
        store: FakeStore,
        dao: FakeDao = FakeDao(),
        refresher: FakeRefresher = FakeRefresher(),
        status: DeviceStatusSource = FakeStatus(),
    ) = DefaultDeviceHeartbeat(api, store, dao, refresher, status)

    @Test
    fun `laporan berisi identitas perangkat dan versi aturan yang tersimpan`() = runTest {
        val api = FakeApi()
        val dao = FakeDao(
            PolicySnapshotEntity(
                childId = "child-1",
                version = 42,
                rulesJson = "{}",
                updatedAtEpochMs = 1L,
            ),
        )

        val hasil = heartbeat(api, storePaired(), dao).send()

        assertEquals(HeartbeatResult.Sent(7), hasil)
        assertEquals("device-1", api.sent?.deviceId)
        // Versi aturan dibaca dari snapshot yang benar-benar tersimpan, bukan
        // dikarang pemanggil: server memakainya untuk tahu aturan mana yang
        // berjalan di perangkat ini.
        assertEquals(42, api.sent?.appliedPolicyVersion)
        assertTrue(api.sent?.protectionOk == true)
    }

    @Test
    fun `baterai tidak terbaca dikirim null bukan angka karangan`() = runTest {
        val api = FakeApi()

        heartbeat(api, storePaired(), status = FakeStatus(battery = null)).send()

        // `0` akan tampil di HP orang tua sebagai "baterai 0%" — data palsu (L8).
        assertNull(api.sent?.batteryPct)
    }

    @Test
    fun `belum ada aturan dari server tidak mengklaim perlindungan aktif`() = runTest {
        val api = FakeApi()

        heartbeat(api, storePaired(), dao = FakeDao(snapshot = null)).send()

        // Tanpa aturan dari orang tua, `protection_ok = true` adalah klaim kosong.
        assertEquals(false, api.sent?.protectionOk)
        assertEquals(0, api.sent?.appliedPolicyVersion)
    }

    @Test
    fun `izin akses penggunaan dicabut membuat perlindungan tidak ok`() = runTest {
        // Bug nyata: perangkat tetap melapor `protection_ok = true` walau izin
        // Akses penggunaan dicabut. Aturannya tersimpan, tetapi durasi pemakaian
        // tidak bisa diukur — batas waktu tidak akan pernah tercapai dan anak
        // bebas memakai HP. Orang tua mengira anaknya terlindungi (Larangan L8).
        val api = FakeApi()

        heartbeat(
            api,
            storePaired(),
            dao = FakeDao(snapshotAda()),
            status = FakeStatus(usageAccess = false),
        ).send()

        assertEquals(false, api.sent?.protectionOk)
        // Aturan tetap dilaporkan apa adanya: versi 42 memang tersimpan.
        assertEquals(42, api.sent?.appliedPolicyVersion)
    }

    @Test
    fun `notifikasi dimatikan membuat perlindungan tidak ok`() = runTest {
        // Notifikasi layanan latar depan adalah janji transparansi (RANCANGAN
        // §1.4 no. 3): tanpa itu anak tidak bisa tahu HP-nya sedang dijaga.
        val api = FakeApi()

        heartbeat(
            api,
            storePaired(),
            dao = FakeDao(snapshotAda()),
            status = FakeStatus(notifications = false),
        ).send()

        assertEquals(false, api.sent?.protectionOk)
    }

    @Test
    fun `aturan tersimpan dan semua izin utuh berarti perlindungan ok`() = runTest {
        val api = FakeApi()

        heartbeat(
            api,
            storePaired(),
            dao = FakeDao(snapshotAda()),
            status = FakeStatus(usageAccess = true, notifications = true),
        ).send()

        assertEquals(true, api.sent?.protectionOk)
    }

    private fun snapshotAda() = PolicySnapshotEntity(
        childId = "child-1",
        version = 42,
        rulesJson = "{}",
        updatedAtEpochMs = 1L,
    )

    @Test
    fun `belum pairing tidak menghubungi server`() = runTest {
        val api = FakeApi()

        val hasil = heartbeat(api, FakeStore()).send()

        assertEquals(HeartbeatResult.NotPaired, hasil)
        assertEquals(0, api.calls)
    }

    @Test
    fun `sesi tanpa id perangkat tidak mengarang laporan`() = runTest {
        val api = FakeApi()

        // Sesi lama (sebelum `device_id` disimpan) tidak punya ID perangkat.
        val hasil = heartbeat(api, storePaired(deviceId = null)).send()

        assertEquals(HeartbeatResult.NotPaired, hasil)
        assertEquals(0, api.calls)
    }

    @Test
    fun `laporan kedua dalam jeda singkat tidak dikirim ulang`() = runTest {
        val api = FakeApi()
        val hb = heartbeat(api, storePaired())

        hb.send()
        val kedua = hb.send()

        // Launcher memanggil tiap 5 detik; tanpa batas ini server dibanjiri
        // laporan yang isinya sama.
        assertEquals(HeartbeatResult.Throttled, kedua)
        assertEquals(1, api.calls)
    }

    @Test
    fun `dua panggilan bersamaan hanya mengirim satu laporan`() = runTest {
        // Jeda jaringan membuat kedua panggilan benar-benar tumpang-tindih: tanpa
        // pengunci, yang kedua lolos pemeriksaan jeda sebelum yang pertama selesai.
        val api = FakeApi(delayMs = 50)
        val hb = heartbeat(api, storePaired())

        // Launcher memicu laporan dari muat awal, resume, dan polling sekaligus.
        // Tanpa pengunci, keduanya lolos pemeriksaan jeda sebelum yang pertama
        // selesai — dan server menerima laporan ganda (terlihat di emulator).
        coroutineScope {
            launch { hb.send() }
            launch { hb.send() }
        }

        assertEquals(1, api.calls)
    }

    @Test
    fun `offline tidak dianggap terkirim sehingga laporan berikutnya dicoba`() = runTest {
        val api = FakeApi { throw java.io.IOException("no network") }
        val hb = heartbeat(api, storePaired())

        assertEquals(HeartbeatResult.Offline, hb.send())
        // Karena laporan pertama tidak sampai, percobaan berikutnya harus jalan —
        // kalau tidak, perangkat tampak mati sampai 10 menit ke depan.
        hb.send()
        assertEquals(2, api.calls)
    }

    @Test
    fun `token disegarkan sebelum melapor`() = runTest {
        val api = FakeApi()
        val refresher = FakeRefresher(ok = true)

        heartbeat(api, storePaired(), refresher = refresher).send()

        // Worker bisa berjalan saat launcher tidak terbuka, jadi tidak ada yang
        // menyegarkan token lebih dulu. Tanpa ini laporan setelah satu jam dijawab
        // 401 dan server mengira perangkat mati.
        assertEquals(1, refresher.calls)
    }

    @Test
    fun `token ditolak dilaporkan sebagai ditolak tanpa menghubungi server`() = runTest {
        val api = FakeApi()

        val hasil = heartbeat(api, storePaired(), refresher = FakeRefresher(ok = false)).send()

        assertEquals(HeartbeatResult.Rejected, hasil)
        assertEquals(0, api.calls)
    }
}
