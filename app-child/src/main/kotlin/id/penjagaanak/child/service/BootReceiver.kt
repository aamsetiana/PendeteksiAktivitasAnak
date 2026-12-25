package id.penjagaanak.child.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import id.penjagaanak.core.data.pairing.ChildPairingRepository

/**
 * Menjalankan kembali pencatatan pemakaian setelah perangkat dinyalakan ulang.
 *
 * **Mengapa perlu:** NFR-07 meminta proteksi bertahan setelah reboot. Tanpa
 * penerima ini, anak cukup mematikan lalu menyalakan HP untuk menghentikan
 * pencatatan sampai ia membuka launcher lagi — jalan pintas yang justru dipakai
 * anak yang ingin menghindari batas waktu.
 *
 * Yang dijalankan hanya layanan pemantau. Aturan tetap ditegakkan launcher
 * (Fase 2) dan `AccessibilityService` (Fase 4); penerima ini tidak mengubah
 * aturan apa pun.
 */
class BootReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BootEntryPoint {
        fun pairingRepository(): ChildPairingRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val relevant = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == ACTION_MY_PACKAGE_REPLACED
        if (!relevant) return

        val pairing = EntryPointAccessors
            .fromApplication(context.applicationContext, BootEntryPoint::class.java)
            .pairingRepository()

        // Hanya perangkat yang sudah terhubung ke akun orang tua yang dipantau.
        // Menjalankan layanan pada perangkat yang belum pairing hanya menghasilkan
        // notifikasi tanpa guna dan tidak ada yang bisa dilaporkan.
        if (!pairing.isPaired()) return

        MonitorService.start(context.applicationContext)
    }

    private companion object {
        /**
         * Setelah aplikasi diperbarui, layanan lama ikut dihentikan sistem.
         * Menjalankannya lagi membuat pembaruan aplikasi tidak menjadi celah
         * untuk berhenti mencatat.
         */
        const val ACTION_MY_PACKAGE_REPLACED = "android.intent.action.MY_PACKAGE_REPLACED"
    }
}
