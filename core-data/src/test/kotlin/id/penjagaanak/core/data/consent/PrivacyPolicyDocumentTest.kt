package id.penjagaanak.core.data.consent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifikasi integritas dan sinkronisasi teks Kebijakan Privasi (celah 5).
 *
 * **Risiko bila salah:** nomor versi di aplikasi, server, dan dokumen publik
 * melenceng diam-diam, sehingga server mencatat persetujuan untuk teks yang
 * berbeda dari yang dibaca orang tua — melanggar kewajiban transparansi UU PDP
 * dan Larangan L8.
 */
class PrivacyPolicyDocumentTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile
        }
        error("Akar repositori (settings.gradle.kts) tidak ditemukan dari ${System.getProperty("user.dir")}")
    }

    private fun allText(): String = buildString {
        appendLine(PrivacyPolicyDocument.TITLE)
        appendLine(PrivacyPolicyDocument.SUBTITLE)
        PrivacyPolicyDocument.sections.forEach { section ->
            appendLine(section.title)
            section.paragraphs.forEach(::appendLine)
            section.bullets.forEach(::appendLine)
        }
    }

    private fun decodeBasicHtmlEntities(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")

    @Test
    fun `versi dokumen mengikuti PrivacyPolicy VERSION`() {
        assertEquals(PrivacyPolicy.VERSION, PrivacyPolicyDocument.version)
    }

    @Test
    fun `seluruh bagian terisi unik dan bebas placeholder`() {
        val sections = PrivacyPolicyDocument.sections
        assertTrue("kebijakan harus punya beberapa bagian", sections.size >= 8)

        val ids = sections.map { it.id }
        assertEquals("id bagian harus unik", ids.size, ids.toSet().size)

        sections.forEach { section ->
            assertTrue("id tidak boleh kosong", section.id.isNotBlank())
            assertTrue("judul tidak boleh kosong untuk ${section.id}", section.title.isNotBlank())
            val hasBody = section.paragraphs.any { it.isNotBlank() } ||
                section.bullets.any { it.isNotBlank() }
            assertTrue("bagian ${section.id} harus punya isi", hasBody)
        }

        val teks = allText()
        val forbidden = listOf("TODO", "TBD", "example.com", "example.invalid", "@contoh")
        forbidden.forEach { token ->
            assertFalse("teks kebijakan tidak boleh memuat placeholder '$token'", teks.contains(token))
        }
    }

    @Test
    fun `teks memuat poin wajib UU PDP dan batasan jujur aplikasi`() {
        val teks = allText()
        val wajib = listOf(
            "UU PDP No. 27",
            "tidak pernah mengakses",
            "7 hingga 30 hari",
            "90 hari",
            "2.000 baris",
            "fcm_token",
            "30 hari",
            "belum tersedia",
            PrivacyPolicyDocument.CONTROLLER_NAME,
            PrivacyPolicyDocument.CONTACT_ISSUES_URL,
            "GitHub Issues bersifat publik",
            "Jangan menuliskan kata sandi",
        )
        wajib.forEach { frasa ->
            assertTrue("teks kebijakan wajib memuat '$frasa'", teks.contains(frasa))
        }
    }

    @Test
    fun `versi di Edge Function sama dengan aplikasi`() {
        val file = File(repoRoot(), "supabase/functions/privacy-consent/index.ts")
        assertTrue("berkas Edge Function harus ada: ${file.path}", file.exists())
        val content = file.readText()
        val expected = """const CURRENT_POLICY_VERSION = "${PrivacyPolicy.VERSION}";"""
        assertTrue(
            "CURRENT_POLICY_VERSION di privacy-consent/index.ts harus sama dengan PrivacyPolicy.VERSION (${PrivacyPolicy.VERSION})",
            content.contains(expected),
        )
    }

    @Test
    fun `dokumen publik markdown sinkron dengan aplikasi`() {
        val file = File(repoRoot(), "docs/kebijakan-privasi.md")
        assertTrue("berkas docs/kebijakan-privasi.md harus ada", file.exists())
        val content = file.readText()

        assertTrue(content.contains("Versi ${PrivacyPolicy.VERSION}"))
        assertTrue(content.contains(PrivacyPolicyDocument.EFFECTIVE_DATE))
        assertTrue(content.contains(PrivacyPolicyDocument.CONTACT_ISSUES_URL))
        PrivacyPolicyDocument.sections.forEach { section ->
            assertTrue(
                "docs/kebijakan-privasi.md harus memuat judul '${section.title}'",
                content.contains(section.title),
            )
        }
    }

    @Test
    fun `halaman publik html sinkron dengan aplikasi`() {
        val file = File(repoRoot(), "docs/kebijakan-privasi.html")
        assertTrue("berkas docs/kebijakan-privasi.html harus ada", file.exists())
        val content = decodeBasicHtmlEntities(file.readText())

        assertTrue(content.contains("Versi ${PrivacyPolicy.VERSION}"))
        assertTrue(content.contains(PrivacyPolicyDocument.EFFECTIVE_DATE))
        assertTrue(content.contains(PrivacyPolicyDocument.CONTACT_ISSUES_URL))
        PrivacyPolicyDocument.sections.forEach { section ->
            assertTrue(
                "docs/kebijakan-privasi.html harus memuat judul '${section.title}'",
                content.contains(section.title),
            )
        }
    }
}
