package id.penjagaanak.child

import id.penjagaanak.core.data.usage.UsageClock
import java.time.ZoneId

/**
 * Jam yang bisa diatur test.
 *
 * **Mengapa perlu:** aturan kedaluwarsa grant bergantung pada waktu. Memakai jam
 * sungguhan berarti test harus menunggu 15 menit untuk membuktikan sebuah grant
 * berakhir — tidak ada yang akan menjalankannya, dan cepat atau lambat batas
 * waktunya dilonggarkan sampai test berhenti menguji apa pun.
 *
 * [timeSource] opsional untuk jam yang mengikuti waktu virtual coroutine test
 * (`TestCoroutineScheduler.currentTime`). Tanpa itu, `delay()` di kode produksi
 * bisa selesai di waktu virtual sementara jam masih menunjukkan waktu lama —
 * dan test akan menguji keadaan yang tidak pernah terjadi di perangkat nyata.
 */
class FakeUsageClock(
    var nowMs: Long = System.currentTimeMillis(),
    var zoneId: ZoneId = ZoneId.of("Asia/Jakarta"),
    private val timeSource: (() -> Long)? = null,
) : UsageClock {

    override fun nowMs(): Long = timeSource?.invoke() ?: nowMs
    override fun zone(): ZoneId = zoneId

    /** Majukan jam sebesar [ms]; hanya berlaku bila tidak memakai [timeSource]. */
    fun advanceBy(ms: Long) {
        nowMs += ms
    }
}
