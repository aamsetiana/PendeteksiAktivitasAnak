package id.penjagaanak.parent.privasi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import id.penjagaanak.core.data.consent.PrivacyPolicyDocument
import id.penjagaanak.core.data.consent.PrivacyPolicySection
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PenjagaCard
import id.penjagaanak.core.ui.component.PenjagaOutlinedButton
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.SectionNote
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar pembaca Kebijakan Privasi lengkap (`PrivacyPolicyDocument`).
 *
 * **Mengapa layar tersendiri:** orang tua berhak membaca penuh ketentuan yang
 * menjadi dasar pemrosesan data anaknya sebelum mencentang persetujuan di layar
 * masuk, dan dapat membukanya kembali kapan saja di tab Lainnya meski sedang
 * offline. Menekan tombol kembali tidak mencentang persetujuan; persetujuan
 * hanya dicentang bila pengguna menekan [onAccept].
 */
@Composable
fun PrivacyPolicyScreen(
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAccept: (() -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    BackHandler(onBack = onBack)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screenH, vertical = Space.xxl),
            verticalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = Space.touchTarget),
            ) {
                Text(backLabel)
            }

            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(
                    text = PrivacyPolicyDocument.TITLE,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Versi ${PrivacyPolicyDocument.version}, berlaku sejak " +
                        PrivacyPolicyDocument.EFFECTIVE_DATE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StatusBanner(
                tone = BannerTone.INFO,
                title = "Ringkas & transparan",
                message = PrivacyPolicyDocument.SUBTITLE,
            )

            PrivacyPolicyDocument.sections.forEach { section ->
                PolicySectionCard(section = section)
            }

            PenjagaCard {
                Text(
                    text = "Salinan publik & kontak",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Salinan publik: ${PrivacyPolicyDocument.PUBLIC_DOC_URL}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PenjagaOutlinedButton(
                    text = "Buka salinan publik di browser",
                    onClick = { runCatching { uriHandler.openUri(PrivacyPolicyDocument.PUBLIC_DOC_URL) } },
                )
                Text(
                    text = "Kontak & hak subjek data: ${PrivacyPolicyDocument.CONTACT_ISSUES_URL}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PenjagaOutlinedButton(
                    text = "Buka halaman kontak (GitHub Issues)",
                    onClick = { runCatching { uriHandler.openUri(PrivacyPolicyDocument.CONTACT_ISSUES_URL) } },
                )
            }

            if (onAccept != null) {
                PenjagaPrimaryButton(
                    text = "Saya memahami & setuju",
                    onClick = onAccept,
                )
                SectionNote(
                    "Menekan tombol ini mencentang persetujuan di layar masuk. " +
                        "Persetujuan baru dicatat ke server setelah Anda masuk atau mendaftar.",
                )
            }
        }
    }
}

@Composable
private fun PolicySectionCard(section: PrivacyPolicySection) {
    PenjagaCard {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        section.paragraphs.forEach { paragraph ->
            Text(
                text = paragraph,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (section.bullets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                section.bullets.forEach { bullet ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
