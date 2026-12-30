package id.penjagaanak.child.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deteksi merek dan isi panduan Autostart/Baterai per merek HP (PRD FR-03 AC2).
 *
 * **Risiko bila salah:** HP Xiaomi/Oppo/Vivo/Samsung/Huawei membunuh layanan
 * pemantau di latar belakang tanpa pemberitahuan, sehingga batas waktu dan
 * catatan pemakaian berhenti diam-diam.
 */
class VendorBatteryGuideTest {

    @Test
    fun `detect mengenali lima merek utama dan sub-mereknya tanpa peka huruf besar`() {
        assertEquals(DeviceVendor.XIAOMI, VendorBatteryGuides.detect("Xiaomi", "Xiaomi"))
        assertEquals(DeviceVendor.XIAOMI, VendorBatteryGuides.detect("Redmi", "23021RAA2Y"))
        assertEquals(DeviceVendor.XIAOMI, VendorBatteryGuides.detect("  xiaomi ", "POCO"))
        assertEquals(DeviceVendor.XIAOMI, VendorBatteryGuides.detect("POCO", "POCO X6"))

        assertEquals(DeviceVendor.OPPO, VendorBatteryGuides.detect("OPPO", "OPPO"))
        assertEquals(DeviceVendor.OPPO, VendorBatteryGuides.detect("realme", "realme"))
        assertEquals(DeviceVendor.OPPO, VendorBatteryGuides.detect("OnePlus", "OnePlus"))

        assertEquals(DeviceVendor.VIVO, VendorBatteryGuides.detect("vivo", "vivo"))
        assertEquals(DeviceVendor.VIVO, VendorBatteryGuides.detect("vivo", "iQOO"))

        assertEquals(DeviceVendor.SAMSUNG, VendorBatteryGuides.detect("samsung", "samsung"))
        assertEquals(DeviceVendor.SAMSUNG, VendorBatteryGuides.detect("Samsung", "SM-A546E"))

        assertEquals(DeviceVendor.HUAWEI, VendorBatteryGuides.detect("HUAWEI", "HUAWEI"))
        assertEquals(DeviceVendor.HUAWEI, VendorBatteryGuides.detect("HONOR", "HONOR"))

        assertEquals(DeviceVendor.OTHER, VendorBatteryGuides.detect("Google", "google"))
        assertEquals(DeviceVendor.OTHER, VendorBatteryGuides.detect("Sony", "Xperia"))
        assertEquals(DeviceVendor.OTHER, VendorBatteryGuides.detect("", ""))
        assertEquals(DeviceVendor.OTHER, VendorBatteryGuides.detect("   ", null))
        assertEquals(DeviceVendor.OTHER, VendorBatteryGuides.detect(null, null))
    }

    @Test
    fun `setiap merek memiliki panduan lengkap tanpa em dash atau emoji`() {
        DeviceVendor.entries.forEach { vendor ->
            val guide = VendorBatteryGuides.guideFor(vendor)
            assertEquals(vendor, guide.vendor)
            assertTrue("$vendor brandDisplayName kosong", guide.brandDisplayName.isNotBlank())
            assertTrue("$vendor shortChipLabel kosong", guide.shortChipLabel.isNotBlank())
            assertTrue("$vendor systemUiName kosong", guide.systemUiName.isNotBlank())
            assertTrue("$vendor summary kosong", guide.summary.isNotBlank())
            assertTrue("$vendor actionLabel kosong", guide.actionLabel.isNotBlank())
            assertTrue("$vendor fallbackNote kosong", guide.fallbackNote.isNotBlank())
            assertTrue("$vendor minimal 2 langkah", guide.steps.size >= 2)

            guide.steps.forEachIndexed { idx, step ->
                assertTrue("$vendor step $idx title kosong", step.title.isNotBlank())
                assertTrue("$vendor step $idx detail kosong", step.detail.isNotBlank())
            }

            if (vendor == DeviceVendor.OTHER) {
                assertTrue("OTHER tidak boleh punya target intent OEM", guide.intentTargets.isEmpty())
            } else {
                assertTrue("$vendor harus punya minimal 1 intent OEM", guide.intentTargets.isNotEmpty())
                guide.intentTargets.forEach { target ->
                    assertTrue("$vendor packageName kosong", target.packageName.isNotBlank())
                    assertTrue("$vendor className kosong", target.className.isNotBlank())
                }
            }

            val allText = buildString {
                append(guide.brandDisplayName).append(' ')
                append(guide.shortChipLabel).append(' ')
                append(guide.systemUiName).append(' ')
                append(guide.summary).append(' ')
                append(guide.actionLabel).append(' ')
                append(guide.fallbackNote).append(' ')
                guide.steps.forEach {
                    append(it.title).append(' ').append(it.detail).append(' ')
                }
            }
            assertFalse("$vendor memuat em dash: $allText", allText.contains('\u2014'))
            assertFalse(
                "$vendor memuat emoji: $allText",
                allText.codePoints().anyMatch { Character.getType(it) == Character.OTHER_SYMBOL.toInt() },
            )
        }
    }
}
