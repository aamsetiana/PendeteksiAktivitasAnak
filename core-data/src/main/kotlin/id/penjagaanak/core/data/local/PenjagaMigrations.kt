package id.penjagaanak.core.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migrasi skema Room.
 *
 * **Mengapa tidak `fallbackToDestructiveMigration` saja:** database ini memuat
 * antrian event yang **belum terkirim** ke server (`event_queue`). Menghapus
 * seluruh database saat versi naik berarti pemakaian yang sudah tercatat tetapi
 * belum terkirim hilang tanpa bisa dipulihkan — bertentangan dengan prinsip
 * at-least-once yang dipegang `EventUploader`.
 *
 * Karena itu setiap kenaikan versi mendapat migrasi eksplisit di sini.
 */
object PenjagaMigrations {

    /**
     * v2 → v3: tambah `localDay` di `event_queue`.
     *
     * Baris lama dibiarkan `NULL`: server memakai tanggal UTC sebagai perkiraan
     * untuk event yang tidak membawa tanggal lokal. Menebak tanggal lokal di sini
     * akan mengarang data (Larangan L8) — perangkat tidak menyimpan zona waktu
     * pada baris lama.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE event_queue ADD COLUMN localDay TEXT")
        }
    }

    /** Semua migrasi berurutan; dipakai `DatabaseModule`. */
    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3)
}
