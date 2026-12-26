package id.penjagaanak.core.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga migrasi Room terhadap skema yang diekspor (`core-data/schemas/`).
 *
 * **Mengapa ini perlu ada:** `DatabaseModule` dulu memakai
 * `fallbackToDestructiveMigration()`, sehingga kenaikan versi tidak pernah
 * terasa — database dihapus lalu dibuat ulang. Itu tidak boleh lagi: tabel
 * `event_queue` memuat pemakaian yang **belum terkirim**, dan menghapusnya
 * melanggar prinsip at-least-once. Begitu migrasi destruktif dicabut, kesalahan
 * sekecil salah nama kolom di `ALTER TABLE` membuat aplikasi **crash saat
 * dibuka** setelah update — di HP anak, bukan di mesin pengembang.
 *
 * Room baru mengeluh saat migrasi dijalankan di perangkat. Test ini memeriksa
 * hal yang sama di JVM: SQL migrasi dijalankan (ditangkap lewat proxy, karena
 * SQLite Android tidak tersedia di unit test) lalu dibandingkan dengan kolom
 * yang menurut skema ekspor **harus** ada.
 */
class PenjagaMigrationsTest {

    /** Menangkap `execSQL` tanpa database sungguhan. */
    private class SqlRecorder {
        val statements = mutableListOf<String>()

        val database: SupportSQLiteDatabase = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when {
                method.name == "execSQL" && args?.size == 1 -> {
                    statements += args[0] as String
                    null
                }
                method.name == "execSQL" && args?.size == 2 -> {
                    statements += args[0] as String
                    null
                }
                method.returnType == Boolean::class.javaPrimitiveType -> false
                method.returnType == Int::class.javaPrimitiveType -> 0
                method.returnType == Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase
    }

    /** Isi `schemas/<db>/<versi>.json`; `null` bila berkas belum diekspor. */
    private fun schema(version: Int): JsonObject? {
        val relatif = "schemas/id.penjagaanak.core.data.local.PenjagaDatabase/$version.json"
        // Working directory unit test Android bisa direktori modul (`core-data/`)
        // atau akar proyek, tergantung cara Gradle dijalankan. Cari keduanya agar
        // test tidak lulus secara palsu hanya karena berkas tidak ditemukan.
        val kandidat = listOf(
            File(relatif),
            File("core-data/$relatif"),
            File("../core-data/$relatif"),
        )
        val file = kandidat.firstOrNull { it.isFile } ?: return null
        return Json.parseToJsonElement(file.readText()).jsonObject["database"]?.jsonObject
    }

    private fun columnsOf(version: Int, table: String): Map<String, JsonObject> {
        val entities = schema(version)!!.getValue("entities").jsonArray
        for (entity in entities) {
            val obj = entity.jsonObject
            if (obj.getValue("tableName").jsonPrimitive.content != table) continue
            return obj.getValue("fields").jsonArray
                .map { it.jsonObject }
                .associateBy { it.getValue("columnName").jsonPrimitive.content }
        }
        error("tabel $table tidak ada di skema versi $version")
    }

    @Test
    fun `migrasi 2 ke 3 menambah kolom localDay yang ada di skema`() {
        val recorder = SqlRecorder()
        PenjagaMigrations.MIGRATION_2_3.migrate(recorder.database)

        val sql = recorder.statements.single()
        val kolomBaru = columnsOf(3, "event_queue")["localDay"]
        assertNotNull("skema v3 harus punya kolom localDay", kolomBaru)

        // Nama kolom dan tipe harus persis sama dengan skema; Room mencocokkan
        // keduanya saat membuka database dan melempar IllegalStateException bila
        // beda — aplikasi crash setelah update.
        val affinity = kolomBaru!!.getValue("affinity").jsonPrimitive.content
        assertTrue(
            "SQL migrasi harus menambah kolom localDay bertipe $affinity, dapat: $sql",
            sql.contains("ALTER TABLE event_queue ADD COLUMN localDay $affinity"),
        )
    }

    @Test
    fun `kolom baru dibiarkan nullable seperti di skema`() {
        val recorder = SqlRecorder()
        PenjagaMigrations.MIGRATION_2_3.migrate(recorder.database)

        val kolomBaru = columnsOf(3, "event_queue").getValue("localDay")
        val notNull = kolomBaru.getValue("notNull").jsonPrimitive.boolean

        // Baris lama tidak punya tanggal lokal. Kolom NOT NULL tanpa DEFAULT akan
        // membuat migrasi gagal di perangkat yang sudah punya antrian.
        assertFalse("localDay harus nullable", notNull)
        assertFalse(
            "migrasi tidak boleh memaksa NOT NULL: ${recorder.statements.single()}",
            recorder.statements.single().contains("NOT NULL"),
        )
    }

    @Test
    fun `selisih skema v2 ke v3 hanya kolom localDay`() {
        val lama = columnsOf(2, "event_queue")
        val baru = columnsOf(3, "event_queue")

        // Migrasi manual hanya aman bila kolom yang berubah memang cuma satu.
        // Bila kelak ada kolom lain ditambahkan tanpa migrasi, test ini menunjuk
        // kolom yang terlewat.
        assertEquals(setOf("localDay"), baru.keys - lama.keys)
        assertEquals(emptySet<String>(), lama.keys - baru.keys)
    }

    @Test
    fun `setiap kenaikan versi Room punya migrasi eksplisit`() {
        // Versi 1 → 2 dulu ditangani migrasi destruktif (database dihapus), jadi
        // tidak punya migrasi. Setelah itu tidak boleh ada lagi versi tanpa
        // migrasi: pengguna dengan antrian belum terkirim akan kehilangannya.
        val dir = listOf(
            File("schemas/id.penjagaanak.core.data.local.PenjagaDatabase"),
            File("core-data/schemas/id.penjagaanak.core.data.local.PenjagaDatabase"),
            File("../core-data/schemas/id.penjagaanak.core.data.local.PenjagaDatabase"),
        ).firstOrNull { it.isDirectory }
        assertNotNull("direktori skema Room harus ada agar migrasi bisa diverifikasi", dir)

        val versions = dir!!.listFiles { f -> f.name.endsWith(".json") }
            ?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
            ?.sorted()
            .orEmpty()
        assertTrue("skema Room harus diekspor (minimal v3)", versions.contains(3))

        val pairs = PenjagaMigrations.ALL.map { it.startVersion to it.endVersion }
        for (v in versions.filter { it >= 3 }) {
            val pasangan = (v - 1) to v
            assertTrue(
                "versi Room $v butuh migrasi eksplisit di PenjagaMigrations.ALL; ada: $pairs",
                pairs.contains(pasangan),
            )
        }
    }
}
