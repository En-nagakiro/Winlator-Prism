package com.winlator.cmod.core

import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.xenvironment.components.GuestProgramLauncherComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
    shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class]
)
class PrismHardwareTuningTest {

    @Test
    fun classifiesEveryGpuFamilyAndOemAccurately() {
        val freqs8 = intArrayOf(1800000, 1800000, 1800000, 1800000, 2500000, 2500000, 2500000, 3000000)

        val a850 = PrismHardwareTuning.classifyHardware("Adreno (TM) 850", "Xiaomi", 16384L, freqs8)
        assertEquals(GpuFamily.ADRENO_85X, a850.gpuFamily)
        assertFalse(a850.needsTurnipSysmem)

        val a845 = PrismHardwareTuning.classifyHardware("Adreno (TM) 845", "Xiaomi", 16384L, freqs8)
        assertEquals(GpuFamily.ADRENO_845, a845.gpuFamily)
        assertFalse(a845.needsTurnipSysmem)

        val a840 = PrismHardwareTuning.classifyHardware("Adreno (TM) 840", "OnePlus", 16384L, freqs8)
        assertEquals(GpuFamily.ADRENO_84X, a840.gpuFamily)
        assertFalse(a840.needsTurnipSysmem)

        val a830 = PrismHardwareTuning.classifyHardware("Adreno (TM) 830", "OnePlus", 16384L, freqs8)
        assertEquals(GpuFamily.ADRENO_83X, a830.gpuFamily)
        assertTrue(a830.needsTurnipSysmem)

        val a825 = PrismHardwareTuning.classifyHardware("Adreno (TM) 825", "Redmi", 12288L, freqs8)
        assertEquals(GpuFamily.ADRENO_825, a825.gpuFamily)
        assertFalse(a825.needsTurnipSysmem)

        val a825BySoc = PrismHardwareTuning.classifyHardware("Adreno", "Xiaomi", 12288L, freqs8, "SM8735")
        assertEquals(GpuFamily.ADRENO_825, a825BySoc.gpuFamily)

        val a810 = PrismHardwareTuning.classifyHardware("Adreno (TM) 810", "Motorola", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_810_812, a810.gpuFamily)
        assertTrue(a810.needsTurnipSysmem)

        val a812 = PrismHardwareTuning.classifyHardware("Adreno (TM) 812", "Vivo", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_810_812, a812.gpuFamily)
        assertTrue(a812.needsTurnipSysmem)

        val samsungA740 = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "samsung", 12288L, freqs8)
        assertEquals(GpuFamily.ADRENO_740_SAMSUNG_ONEUI, samsungA740.gpuFamily)
        assertFalse(samsungA740.needsTurnipSysmem)

        val odin2A740 = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "AYN", 12288L, freqs8)
        assertEquals(GpuFamily.ADRENO_7XX_FLAGSHIP, odin2A740.gpuFamily)
        assertFalse(odin2A740.needsTurnipSysmem)

        val a750 = PrismHardwareTuning.classifyHardware("Adreno (TM) 750", "Xiaomi", 16384L, freqs8)
        assertEquals(GpuFamily.ADRENO_7XX_FLAGSHIP, a750.gpuFamily)
        assertFalse(a750.needsTurnipSysmem)

        val a710 = PrismHardwareTuning.classifyHardware("Adreno (TM) 710", "Nothing", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_710_720_732, a710.gpuFamily)
        assertTrue(a710.needsTurnipSysmem)

        val a720 = PrismHardwareTuning.classifyHardware("Adreno (TM) 720", "Realme", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_710_720_732, a720.gpuFamily)
        assertTrue(a720.needsTurnipSysmem)

        val a732 = PrismHardwareTuning.classifyHardware("Adreno (TM) 732", "Motorola", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_710_720_732, a732.gpuFamily)
        assertTrue(a732.needsTurnipSysmem)

        // Early boot SoC-only fallback for Gen 6 flagships and cross-vendor flagships
        assertEquals(GpuFamily.ADRENO_845, PrismHardwareTuning.classifyHardware("", "Qualcomm", 16384L, freqs8, "SM8950").gpuFamily)
        assertEquals(GpuFamily.ADRENO_85X, PrismHardwareTuning.classifyHardware("", "Qualcomm", 16384L, freqs8, "SM8975").gpuFamily)
        assertEquals(GpuFamily.ADRENO_83X, PrismHardwareTuning.classifyHardware("", "Qualcomm", 12288L, freqs8, "SM8850").gpuFamily)
        assertEquals(GpuFamily.XCLIPSE_RDNA, PrismHardwareTuning.classifyHardware("", "samsung", 12288L, freqs8, "s5e9965").gpuFamily)
        assertEquals(GpuFamily.MALI_IMMORTALIS, PrismHardwareTuning.classifyHardware("", "MediaTek", 12288L, freqs8, "MT6995").gpuFamily)

        val a650 = PrismHardwareTuning.classifyHardware("Adreno (TM) 650", "Sony", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_6XX, a650.gpuFamily)
        assertFalse(a650.needsTurnipSysmem)

        val a660 = PrismHardwareTuning.classifyHardware("Adreno (TM) 660", "OnePlus", 8192L, freqs8)
        assertEquals(GpuFamily.ADRENO_6XX, a660.gpuFamily)

        val xclipse = PrismHardwareTuning.classifyHardware("Samsung Xclipse 940", "samsung", 12288L, freqs8)
        assertEquals(GpuFamily.XCLIPSE_RDNA, xclipse.gpuFamily)
        assertFalse(xclipse.needsTurnipSysmem)

        val immortalis = PrismHardwareTuning.classifyHardware("Immortalis-G925 MC12", "Vivo", 16384L, freqs8)
        assertEquals(GpuFamily.MALI_IMMORTALIS, immortalis.gpuFamily)
        assertFalse(immortalis.needsTurnipSysmem)

        val mali = PrismHardwareTuning.classifyHardware("Mali-G720", "MediaTek", 8192L, freqs8)
        assertEquals(GpuFamily.MALI_IMMORTALIS, mali.gpuFamily)

        val generic = PrismHardwareTuning.classifyHardware("PowerVR BXM-8-256", "Unknown", 6144L, freqs8)
        assertEquals(GpuFamily.GENERIC_LOW_END, generic.gpuFamily)
        assertFalse(generic.needsTurnipSysmem)
    }

    @Test
    fun chipFamilyDriverPrioritiesAreDifferentiatedInsteadOfOneSizeFitsAll() {
        // 8 Elite Gen 6 (850 / 845): Rutabaga first, then R4 Unified; no 7xx-only plain R4 or unverified Gen8 build.
        for (family in listOf(GpuFamily.ADRENO_85X, GpuFamily.ADRENO_845)) {
            val ids = PrismHardwareTuning.preferredDriversFor(family).map { it.idOrToken }
            assertEquals("Turnip-Rutabaga-v3", ids.first())
            assertTrue("Turnip_v27.0.0-R4-Unified" in ids)
            assertFalse("Turnip_v27.0.0-R4" in ids)
        }
        // Adreno 840 / 830 / 829 / 825: Gen8 V41 builds first.
        for (family in listOf(GpuFamily.ADRENO_84X, GpuFamily.ADRENO_83X, GpuFamily.ADRENO_825)) {
            val ids = PrismHardwareTuning.preferredDriversFor(family).map { it.idOrToken }
            assertEquals("Turnip_Gen8_V41_patched", ids.first())
            assertTrue("Turnip_Gen8_V41" in ids)
            assertTrue(ids.indexOf("Turnip_Gen8_V41") < ids.indexOf("Turnip_v27.0.0-R4"))
        }
        // Adreno 7xx uses plain R4 first; A7xx gen1 patch is secondary; OneUI variant stays separated.
        assertEquals("Turnip_v27.0.0-R4", PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_7XX_FLAGSHIP).first().idOrToken)
        assertEquals("Turnip_v27.0.0-R4-Oneui", PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_740_SAMSUNG_ONEUI).first().idOrToken)
        // Adreno 6xx starts from R4 Unified; low/unstable families default to System first.
        assertEquals("Turnip_v27.0.0-R4-Unified", PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_6XX).first().idOrToken)
        assertEquals("System", PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_710_720_732).first().idOrToken)
        assertEquals("System", PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_810_812).first().idOrToken)
    }

    @Test
    fun driverReplacementRequiresVerifiedExactGpuModel() {
        assertTrue(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 830", GpuFamily.ADRENO_83X))
        assertTrue(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 825", GpuFamily.ADRENO_825))
        assertTrue(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 750", GpuFamily.ADRENO_7XX_FLAGSHIP))
        assertTrue(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 650", GpuFamily.ADRENO_6XX))

        // Snapdragon 8 Elite Gen 5 / Gen 6 families and derivatives (840/845/850/829/835)
        // are intentionally not auto-verified yet; AUTO must fall back to System Vulkan.
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 850", GpuFamily.ADRENO_85X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 845", GpuFamily.ADRENO_845))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 840", GpuFamily.ADRENO_84X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno 829", GpuFamily.ADRENO_83X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 835", GpuFamily.ADRENO_83X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 851", GpuFamily.ADRENO_85X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 846", GpuFamily.ADRENO_84X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 839", GpuFamily.ADRENO_83X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 799", GpuFamily.ADRENO_7XX_FLAGSHIP))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Adreno (TM) 699", GpuFamily.ADRENO_6XX))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("", GpuFamily.ADRENO_83X))
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver(null, GpuFamily.ADRENO_83X))

        // Non-Turnip families are never driver-replacement candidates.
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver("Samsung Xclipse 940", GpuFamily.XCLIPSE_RDNA))

        val rules = PrismHardwareTuning.loadRules(null)
        assertTrue(rules.verifiedRendererPatterns[GpuFamily.ADRENO_83X].orEmpty().isNotEmpty())
        assertFalse(rules.verifiedRendererPatterns.containsKey(GpuFamily.ADRENO_85X))
        assertFalse(rules.verifiedRendererPatterns.containsKey(GpuFamily.ADRENO_845))
        assertFalse(rules.verifiedRendererPatterns.containsKey(GpuFamily.ADRENO_84X))
    }

    @Test
    fun needsTurnipSysmemOnlyMatchesBrokenGmemAdrenos() {
        // Broken/unstable GMEM Adreno chips -> TRUE
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 830"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 835"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 829"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 810"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 812"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 710"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 720"))
        assertTrue(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 722"))

        // Working GMEM Adreno chips & non-Adreno GPUs -> FALSE
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 840"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 850"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 825"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 730"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 735"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 740"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 750"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Adreno (TM) 650"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Immortalis-G925"))
        assertFalse(PrismHardwareTuning.needsTurnipSysmemForRenderer("Samsung Xclipse 940"))
    }

    @Test
    fun resolvesPreferredAndFallbackDriversWithFlexibleNameMatching() {
        // Adreno 850 prefers Turnip-Rutabaga-v3 -> falls back to bundled turnip27.0.0 when missing.
        val a850Missing = PrismHardwareTuning.resolveInstalledDriver(null, GpuFamily.ADRENO_85X, emptyList())
        assertEquals(PrismHardwareTuning.BUNDLED_TURNIP_DRIVER, a850Missing.selectedVersion)
        assertEquals("Turnip-Rutabaga-v3", a850Missing.preferredVersion)
        assertFalse(a850Missing.isOptimalInstalled)
        assertEquals("Turnip-Rutabaga-v3.zip", a850Missing.missingDownloadHint)

        val a850Installed = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_85X, listOf("turnip27.0.0", "Turnip Rutabaga v3")
        )
        assertEquals("Turnip Rutabaga v3", a850Installed.selectedVersion)
        assertTrue(a850Installed.isOptimalInstalled)
        assertEquals("", a850Installed.missingDownloadHint)

        // Adreno 830 / 840 still match flexible fallback formatting ("Turnip v27.0.0-R4", "v27.0.0-R4"),
        // select the installed fallback for display/apply, and keep offering the top Gen8 V41 preference.
        val a830Flexible = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("turnip27.0.0", "Turnip v27.0.0-R4")
        )
        assertEquals("Turnip v27.0.0-R4", a830Flexible.selectedVersion)
        assertFalse(a830Flexible.isOptimalInstalled)
        assertEquals("Turnip_Gen8_V41_patched.zip", a830Flexible.missingDownloadHint)

        val a840Short = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_84X, listOf("v27.0.0-R4")
        )
        assertEquals("v27.0.0-R4", a840Short.selectedVersion)
        assertFalse(a840Short.isOptimalInstalled)
        assertEquals("Turnip_Gen8_V41_patched.zip", a840Short.missingDownloadHint)

        // Bundled generic "turnip27.0.0" MUST NOT falsely satisfy Turnip_v27.0.0-R4 optimal check.
        val a830OnlyBundled = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("turnip27.0.0")
        )
        assertEquals(PrismHardwareTuning.BUNDLED_TURNIP_DRIVER, a830OnlyBundled.selectedVersion)
        assertFalse(a830OnlyBundled.isOptimalInstalled)

        // Samsung OneUI A740 MUST NOT match a non-OneUI package, and DOES match the OneUI variant!
        val samsungWrongVariant = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_740_SAMSUNG_ONEUI, listOf("Turnip_v26.3.0-R6")
        )
        assertFalse(samsungWrongVariant.isOptimalInstalled)
        assertEquals("Turnip_v27.0.0-R4-Oneui.zip", samsungWrongVariant.missingDownloadHint)

        val samsungOneUiInstalled = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_740_SAMSUNG_ONEUI, listOf("Turnip_v26.3.0-R6", "Turnip v27.0.0-R4 OneUI")
        )
        assertEquals("Turnip v27.0.0-R4 OneUI", samsungOneUiInstalled.selectedVersion)
        assertTrue(samsungOneUiInstalled.isOptimalInstalled)

        // Non-Samsung A740 / A750 MUST NOT match OneUI variant for non-OneUI spec.
        val a750OneUiOnly = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_7XX_FLAGSHIP, listOf("Turnip_v26.3.0-R6-Oneui")
        )
        assertFalse(a750OneUiOnly.isOptimalInstalled)

        // System-default chips (810/812, 710/720/732, Xclipse, Mali) resolve directly to System.
        for (sysFamily in listOf(
            GpuFamily.ADRENO_810_812,
            GpuFamily.ADRENO_710_720_732,
            GpuFamily.XCLIPSE_RDNA,
            GpuFamily.MALI_IMMORTALIS,
            GpuFamily.GENERIC_LOW_END
        )) {
            val res = PrismHardwareTuning.resolveInstalledDriver(null, sysFamily, emptyList())
            assertEquals("System", res.selectedVersion)
            assertTrue(res.isOptimalInstalled)
        }

        // Proprietary Qualcomm alternatives exist for Adreno 830/840/750/650,
        // and prefixed folder names (e.g. Adreno_v891.17) are recognized as proprietary.
        assertTrue(PrismHardwareTuning.alternativeDriversFor(GpuFamily.ADRENO_83X).any { it.idOrToken == "v891.17" && it.isProprietary })
        assertTrue(PrismHardwareTuning.alternativeDriversFor(GpuFamily.ADRENO_7XX_FLAGSHIP).any { it.idOrToken == "v886.6" && it.isProprietary })
        assertTrue(PrismHardwareTuning.isProprietaryDriverVersion("v891.17"))
        assertTrue(PrismHardwareTuning.isProprietaryDriverVersion("Adreno_v891.17"))
        assertTrue(PrismHardwareTuning.isProprietaryDriverVersion("Qualcomm_886.6"))
        assertTrue(PrismHardwareTuning.isProprietaryDriverVersion("System"))
        assertFalse(PrismHardwareTuning.isProprietaryDriverVersion("Turnip_v27.0.0-R3"))
        assertFalse(PrismHardwareTuning.isProprietaryDriverVersion("Turnip_Gen8_V39_Patched"))
        assertFalse(PrismHardwareTuning.isProprietaryDriverVersion("Turnip-Rutabaga-v3"))
    }

    @Test
    fun enforcesAdreno6xxSarekAndBlocksDxvk31OnTurnipUnity() {
        val modernChain = listOf("3.1-arm64ec-gplasync", "2.7.1-arm64ec-gplasync-fix-leegao", "2.4.1-arm64ec-gplasync")

        // Adreno 6xx overrides modern DXVK 2.x/3.x chain to Sarek / 3.1-a6xx -> fallback 1.10.3.
        val a6xxMissing = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_6XX, isUnity = false, bundledFallback = "3.2.1", installedDxvk = emptyList()
        )
        assertEquals("1.10.3", a6xxMissing.selectedVersion)
        assertEquals("1.12.0-sarek", a6xxMissing.preferredVersion)
        assertFalse(a6xxMissing.isOptimalInstalled)
        assertFalse(a6xxMissing.supportsAsync)

        val a6xxSarekInstalled = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_6XX, isUnity = false, bundledFallback = "3.2.1",
            installedDxvk = listOf("2.7.1-arm64ec-gplasync-fix-leegao", "1.12.0-sarek")
        )
        assertEquals("1.12.0-sarek", a6xxSarekInstalled.selectedVersion)
        assertTrue(a6xxSarekInstalled.isOptimalInstalled)
        assertFalse(a6xxSarekInstalled.supportsAsync)

        val a6xx31InstalledNonUnity = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_6XX, isUnity = false, bundledFallback = "3.2.1",
            installedDxvk = listOf("3.1-a6xx")
        )
        assertEquals("3.1-a6xx", a6xx31InstalledNonUnity.selectedVersion)
        assertTrue(a6xx31InstalledNonUnity.isOptimalInstalled)

        // Turnip + Unity MUST BLOCK DXVK 3.1.* (doitsujin/dxvk v3.2.1 Unity Turnip crash bug)!
        val unityTurnip = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_83X, isUnity = true, bundledFallback = "3.2.1",
            installedDxvk = listOf("3.1-arm64ec-gplasync", "2.7.1-arm64ec-gplasync-fix-leegao")
        )
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", unityTurnip.selectedVersion)
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", unityTurnip.preferredVersion)
        assertTrue(unityTurnip.isOptimalInstalled)
        assertTrue(unityTurnip.supportsAsync)

        // Even if ONLY 3.1-arm64ec-gplasync is installed, Unity+Turnip refuses 3.1.* and falls back to 3.2.1!
        val unityTurnipOnly31 = PrismHardwareTuning.resolveInstalledDxvk(
            null, listOf("3.1-arm64ec-gplasync"), GpuFamily.ADRENO_7XX_FLAGSHIP, isUnity = true, bundledFallback = "3.2.1",
            installedDxvk = listOf("3.1-arm64ec-gplasync")
        )
        assertEquals("3.2.1", unityTurnipOnly31.selectedVersion)
        assertFalse(unityTurnipOnly31.supportsAsync)

        // Non-Unity + Turnip CAN select 3.1-arm64ec-gplasync when installed.
        val nonUnityTurnip = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_83X, isUnity = false, bundledFallback = "3.2.1",
            installedDxvk = listOf("3.1-arm64ec-gplasync")
        )
        assertEquals("3.1-arm64ec-gplasync", nonUnityTurnip.selectedVersion)
        assertTrue(nonUnityTurnip.supportsAsync)

        // Verify 3.1.* detector never falsely flags 2.3.1 or 2.3.1-gplasync!
        assertFalse(PrismHardwareTuning.isDxvk31Series("2.3.1"))
        assertFalse(PrismHardwareTuning.isDxvk31Series("2.3.1-gplasync"))
        assertTrue(PrismHardwareTuning.isDxvk31Series("3.1-arm64ec-gplasync"))
        assertTrue(PrismHardwareTuning.isDxvk31Series("3.1-a6xx"))
        assertTrue(PrismHardwareTuning.isDxvk31Series("3.1.1"))

        // Turnip + Unity MUST allow 2.3.1-gplasync while still blocking 3.1-arm64ec-gplasync!
        val unityTurnip231GplAsync = PrismHardwareTuning.resolveInstalledDxvk(
            null, listOf("3.1-arm64ec-gplasync", "2.3.1-gplasync"), GpuFamily.ADRENO_83X, isUnity = true,
            bundledFallback = "3.2.1", installedDxvk = listOf("3.1-arm64ec-gplasync", "2.3.1-gplasync")
        )
        assertEquals("2.3.1-gplasync", unityTurnip231GplAsync.selectedVersion)
        assertEquals("2.3.1-gplasync", unityTurnip231GplAsync.preferredVersion)
        assertTrue(unityTurnip231GplAsync.isOptimalInstalled)
        assertTrue(unityTurnip231GplAsync.supportsAsync)

        // Adreno 6xx + Unity also blocks 3.1-a6xx!
        val a6xxUnityOnly31 = PrismHardwareTuning.resolveInstalledDxvk(
            null, modernChain, GpuFamily.ADRENO_6XX, isUnity = true, bundledFallback = "3.2.1",
            installedDxvk = listOf("3.1-a6xx")
        )
        assertEquals("1.10.3", a6xxUnityOnly31.selectedVersion)
        assertFalse(a6xxUnityOnly31.isOptimalInstalled)
    }

    @Test
    fun supportsAsyncAndVkd3dResolutionWorkAccurately() {
        assertTrue(PrismHardwareTuning.supportsAsyncDxvkVersion("2.7.1-arm64ec-gplasync-fix-leegao"))
        assertTrue(PrismHardwareTuning.supportsAsyncDxvkVersion("2.4.1-arm64ec-gplasync"))
        assertTrue(PrismHardwareTuning.supportsAsyncDxvkVersion("1.10.3-async"))
        assertTrue(PrismHardwareTuning.supportsAsyncDxvkVersion("11.1-sarek-async"))
        assertFalse(PrismHardwareTuning.supportsAsyncDxvkVersion("2.3.1"))
        assertFalse(PrismHardwareTuning.supportsAsyncDxvkVersion("1.10.3"))
        assertFalse(PrismHardwareTuning.supportsAsyncDxvkVersion("1.12.0-sarek"))
        assertFalse(PrismHardwareTuning.supportsAsyncDxvkVersion("3.1-a6xx"))

        val vkd3dMissing = PrismHardwareTuning.resolveInstalledVkd3d(
            null, listOf("3.2", "3.0.1-gamesir"), bundledFallback = "3.2", installedVkd3d = emptyList()
        )
        assertEquals("3.2", vkd3dMissing.selectedVersion)
        assertEquals("3.2", vkd3dMissing.preferredVersion)
        assertTrue(vkd3dMissing.isOptimalInstalled)
        assertEquals("", vkd3dMissing.missingDownloadHint)

        val vkd3dInstalled = PrismHardwareTuning.resolveInstalledVkd3d(
            null, listOf("3.2", "3.0.1-gamesir"), bundledFallback = "3.2",
            installedVkd3d = listOf("3.0.1-gamesir")
        )
        assertEquals("3.2", vkd3dInstalled.selectedVersion)
        assertTrue(vkd3dInstalled.isOptimalInstalled)
        assertEquals("", vkd3dInstalled.missingDownloadHint)

        val vkd3dNone = PrismHardwareTuning.resolveInstalledVkd3d(null, emptyList(), "None", emptyList())
        assertEquals("None", vkd3dNone.selectedVersion)
        assertTrue(vkd3dNone.isOptimalInstalled)
    }

    @Test
    fun ramToVramMatrixScalesSafelyAcross6Gb8Gb12Gb16GbDevices() {
        // 6 GB phone
        assertEquals(2048, PrismHardwareTuning.resolveMaxDeviceMemoryMb(6144L, VramTier.LIGHT))
        assertEquals(2048, PrismHardwareTuning.resolveMaxDeviceMemoryMb(6144L, VramTier.STANDARD))
        assertEquals(3072, PrismHardwareTuning.resolveMaxDeviceMemoryMb(6144L, VramTier.HEAVY_3D))
        assertEquals(3072, PrismHardwareTuning.resolveMaxDeviceMemoryMb(6144L, VramTier.ULTRA_3A))

        // 8 GB phone
        assertEquals(2048, PrismHardwareTuning.resolveMaxDeviceMemoryMb(8192L, VramTier.LIGHT))
        assertEquals(3072, PrismHardwareTuning.resolveMaxDeviceMemoryMb(8192L, VramTier.STANDARD))
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(8192L, VramTier.HEAVY_3D))
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(8192L, VramTier.ULTRA_3A))

        // 12 GB phone
        assertEquals(2048, PrismHardwareTuning.resolveMaxDeviceMemoryMb(12288L, VramTier.LIGHT))
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(12288L, VramTier.STANDARD))
        assertEquals(6144, PrismHardwareTuning.resolveMaxDeviceMemoryMb(12288L, VramTier.HEAVY_3D))
        assertEquals(6144, PrismHardwareTuning.resolveMaxDeviceMemoryMb(12288L, VramTier.ULTRA_3A))

        // 16 GB+ flagship
        assertEquals(2048, PrismHardwareTuning.resolveMaxDeviceMemoryMb(16384L, VramTier.LIGHT))
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(16384L, VramTier.STANDARD))
        assertEquals(6144, PrismHardwareTuning.resolveMaxDeviceMemoryMb(16384L, VramTier.HEAVY_3D))
        assertEquals(8192, PrismHardwareTuning.resolveMaxDeviceMemoryMb(16384L, VramTier.ULTRA_3A))
    }

    @Test
    fun cpuTopologyAffinityAndCompilerThreadsHandleDiverseArm64Topologies() {
        // 1+3+4 (e.g., Snapdragon 8+ Gen 1 / 888)
        val topo134 = intArrayOf(1800000, 1800000, 1800000, 1800000, 2500000, 2500000, 2500000, 3000000)
        assertEquals("" to "", PrismHardwareTuning.resolveCpuAffinity(topo134, CpuAffinityProfile.ALL_CORES))
        assertEquals("4,5,6,7" to "4,5,6,7", PrismHardwareTuning.resolveCpuAffinity(topo134, CpuAffinityProfile.BIG_MID_CORES))
        assertEquals("4,5,6,7" to "4,5,6,7", PrismHardwareTuning.resolveCpuAffinity(topo134, CpuAffinityProfile.PERF_4_CORES))
        assertEquals(4, PrismHardwareTuning.countPerfCores(topo134))
        assertEquals(2, PrismHardwareTuning.resolveCompilerThreads(4))

        // 1+5+2 (Snapdragon 8 Gen 3)
        val topo152 = intArrayOf(2270000, 2270000, 2960000, 2960000, 3150000, 3150000, 3150000, 3300000)
        assertEquals("2,3,4,5,6,7" to "2,3,4,5,6,7", PrismHardwareTuning.resolveCpuAffinity(topo152, CpuAffinityProfile.BIG_MID_CORES))
        assertEquals("4,5,6,7" to "4,5,6,7", PrismHardwareTuning.resolveCpuAffinity(topo152, CpuAffinityProfile.PERF_4_CORES))
        assertEquals(6, PrismHardwareTuning.countPerfCores(topo152))
        assertEquals(4, PrismHardwareTuning.resolveCompilerThreads(6))
        assertEquals(2, PrismHardwareTuning.resolveCompilerThreads(6, capOverride = 2))

        // 2+6 Oryon (Snapdragon 8 Elite — all high-perf cores)
        val topo26 = intArrayOf(3530000, 3530000, 3530000, 3530000, 3530000, 3530000, 4320000, 4320000)
        val (eliteCpu, eliteWow) = PrismHardwareTuning.resolveCpuAffinity(topo26, CpuAffinityProfile.BIG_MID_CORES)
        assertEquals("0,1,2,3,4,5,6,7", eliteCpu)
        assertFalse("WoW64 should exclude CPU0 on 8-core Oryon", eliteWow.split(",").contains("0"))
        assertTrue(eliteWow.split(",").containsAll(listOf("6", "7")))
        assertEquals("4,5,6,7" to "4,5,6,7", PrismHardwareTuning.resolveCpuAffinity(topo26, CpuAffinityProfile.PERF_4_CORES))
        assertEquals(8, PrismHardwareTuning.countPerfCores(topo26))
        assertEquals(4, PrismHardwareTuning.resolveCompilerThreads(8))

        // 12-core and 16-core topologies
        val topo12 = intArrayOf(
            1800000, 1800000, 1800000, 1800000,
            2600000, 2600000, 2600000, 2600000,
            3200000, 3200000, 3200000, 3400000
        )
        assertEquals("4,5,6,7,8,9,10,11" to "4,5,6,7,8,9,10,11", PrismHardwareTuning.resolveCpuAffinity(topo12, CpuAffinityProfile.BIG_MID_CORES))
        assertEquals("8,9,10,11" to "8,9,10,11", PrismHardwareTuning.resolveCpuAffinity(topo12, CpuAffinityProfile.PERF_4_CORES))

        val topo16 = IntArray(16) { idx ->
            when {
                idx < 8 -> 1800000
                idx < 12 -> 2800000
                else -> 3600000
            }
        }
        assertEquals("8,9,10,11,12,13,14,15" to "8,9,10,11,12,13,14,15", PrismHardwareTuning.resolveCpuAffinity(topo16, CpuAffinityProfile.BIG_MID_CORES))
        assertEquals("12,13,14,15" to "12,13,14,15", PrismHardwareTuning.resolveCpuAffinity(topo16, CpuAffinityProfile.PERF_4_CORES))
    }

    @Test
    fun stripsUnsafeSamsungUbwcHintOnNonSamsungHardware() {
        // Non-Samsung Adreno 740 (e.g. Odin 2 / OnePlus): strip enable_tp_ubwc_flag_hint=1!
        val odinEnv = EnvVars("FD_DEV_FEATURES=enable_tp_ubwc_flag_hint=1 WINEESYNC=1")
        GuestProgramLauncherComponent.stripUnsafeFdDevFeatures(odinEnv, "AYN")
        assertFalse(odinEnv.has("FD_DEV_FEATURES"))
        assertEquals("1", odinEnv.get("WINEESYNC"))

        // Non-Samsung with multiple colon-separated FD_DEV_FEATURES preserves unrelated entries.
        val multiEnv = EnvVars("FD_DEV_FEATURES=other_flag=1:enable_tp_ubwc_flag_hint=1:foo=0")
        GuestProgramLauncherComponent.stripUnsafeFdDevFeatures(multiEnv, "OnePlus")
        assertEquals("other_flag=1:foo=0", multiEnv.get("FD_DEV_FEATURES"))

        // Samsung device keeps enable_tp_ubwc_flag_hint=1 intact.
        val samsungEnv = EnvVars("FD_DEV_FEATURES=enable_tp_ubwc_flag_hint=1")
        GuestProgramLauncherComponent.stripUnsafeFdDevFeatures(samsungEnv, "samsung")
        assertEquals("enable_tp_ubwc_flag_hint=1", samsungEnv.get("FD_DEV_FEATURES"))
    }

    @Test
    fun estimatesPhysicalRamGbAcrossRealKernelMemTotalValues() {
        assertEquals(0, PrismHardwareTuning.estimatePhysicalRamGb(0L))
        assertEquals(0, PrismHardwareTuning.estimatePhysicalRamGb(-512L))
        assertEquals(4, PrismHardwareTuning.estimatePhysicalRamGb(3800L))
        assertEquals(6, PrismHardwareTuning.estimatePhysicalRamGb(5700L))
        assertEquals(8, PrismHardwareTuning.estimatePhysicalRamGb(7400L))
        assertEquals(8, PrismHardwareTuning.estimatePhysicalRamGb(8192L))
        assertEquals(12, PrismHardwareTuning.estimatePhysicalRamGb(11200L))
        assertEquals(12, PrismHardwareTuning.estimatePhysicalRamGb(12288L))
        assertEquals(16, PrismHardwareTuning.estimatePhysicalRamGb(15100L))
        assertEquals(16, PrismHardwareTuning.estimatePhysicalRamGb(16384L))
        assertEquals(18, PrismHardwareTuning.estimatePhysicalRamGb(17600L))
        assertEquals(24, PrismHardwareTuning.estimatePhysicalRamGb(22800L))
        assertEquals(32, PrismHardwareTuning.estimatePhysicalRamGb(30800L))

        // Real-world 16 GB flagship reporting ~15,100 MB MemTotal still unlocks full 8192 MB ULTRA_3A VRAM.
        assertEquals(8192, PrismHardwareTuning.resolveMaxDeviceMemoryMb(15100L, VramTier.ULTRA_3A))
        assertEquals(6144, PrismHardwareTuning.resolveMaxDeviceMemoryMb(11200L, VramTier.ULTRA_3A))
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(7400L, VramTier.HEAVY_3D))
        assertEquals(3072, PrismHardwareTuning.resolveMaxDeviceMemoryMb(5700L, VramTier.HEAVY_3D))
        // Unknown RAM falls back conservatively to 8 GB tier.
        assertEquals(4096, PrismHardwareTuning.resolveMaxDeviceMemoryMb(0L, VramTier.ULTRA_3A))
    }

    @Test
    fun loadsHardwareRulesFromJsonAssetSupportsRemoteOverrideAndMatchesRepoMirror() {
        PrismHardwareTuning.resetRulesCacheForTest()
        assertTrue(
            "Expected prism_hardware_rules.json to load from catalog asset/resources",
            PrismHardwareTuning.isBundledRulesLoadedFromJson()
        )
        val rules = PrismHardwareTuning.loadRules(null)
        assertEquals(2, rules.schemaVersion)
        assertEquals(GpuFamily.entries.toSet(), rules.preferredDrivers.keys)
        assertEquals(GpuFamily.entries.toSet(), rules.alternativeDrivers.keys)
        assertTrue(rules.verifiedRendererPatterns.isNotEmpty())
        assertTrue(rules.verifiedRendererPatterns.containsKey(GpuFamily.ADRENO_83X))
        assertTrue(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_MODERN_DX11).isNotEmpty())
        assertTrue(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_UNITY_DX11).isNotEmpty())
        assertTrue(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_CLASSIC_DX9).isNotEmpty())
        assertTrue(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_ADRENO_6XX).contains("1.12.0-sarek"))
        assertTrue(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_LEGACY_VULKAN).contains("1.10.3-async"))
        assertEquals("3.2", PrismHardwareTuning.getVkd3dChain(PrismHardwareTuning.VKD3D_CHAIN_MODERN).first())
        assertTrue(PrismHardwareTuning.getVkd3dChain(PrismHardwareTuning.VKD3D_CHAIN_MODERN).contains("3.0.1-gamesir"))
        assertEquals(2, PrismHardwareTuning.getDefaultDriverRepos().size)
        assertTrue(PrismHardwareTuning.getDefaultContentsUrl().contains("Winlator-Contents"))

        // Malformed / invalid schemaVersion payloads are rejected cleanly.
        assertNull(PrismHardwareTuning.parseHardwareRulesJson("{not valid json"))
        assertNull(PrismHardwareTuning.parseHardwareRulesJson("""{"schemaVersion": 0, "dxvkChains": {"MODERN_DX11": ["2.7.1"]}}"""))
        assertNull(PrismHardwareTuning.parseHardwareRulesJson("""{"schemaVersion": 1}"""))

        // Partial remote override in cache merges cleanly over bundled rules, and corrupt cache falls back safely.
        val app = RuntimeEnvironment.getApplication()
        val cacheFile = File(app.filesDir, PrismHardwareTuning.CACHE_HARDWARE_RULES_FILENAME)
        try {
            cacheFile.writeText(
                """
                {
                  "schemaVersion": 2,
                  "dxvkChains": {
                    "MODERN_DX11": ["2.8.0-remote-test", "2.7.1-arm64ec-gplasync-fix-leegao"]
                  }
                }
                """.trimIndent()
            )
            PrismHardwareTuning.resetRulesCacheForTest()
            val merged = PrismHardwareTuning.loadRules(app)
            assertEquals(2, merged.schemaVersion)
            assertEquals("2.8.0-remote-test", merged.dxvkChains[PrismHardwareTuning.DXVK_CHAIN_MODERN_DX11]?.first())
            // Unmodified chains & drivers remain intact from bundled JSON
            assertEquals("Turnip-Rutabaga-v3", merged.preferredDrivers[GpuFamily.ADRENO_85X]?.first()?.idOrToken)

            cacheFile.writeText("{corrupt_json")
            PrismHardwareTuning.resetRulesCacheForTest()
            val fallback = PrismHardwareTuning.loadRules(app)
            assertEquals(2, fallback.schemaVersion)
            assertEquals("3.2.1-arm64ec", fallback.dxvkChains[PrismHardwareTuning.DXVK_CHAIN_MODERN_DX11]?.first())
        } finally {
            cacheFile.delete()
            PrismHardwareTuning.resetRulesCacheForTest()
        }

        // Verify assets/prism_catalog/prism_hardware_rules.json matches repo-level presets/ mirror byte-for-byte.
        val assetFile = listOf(
            File("src/main/assets/prism_catalog/prism_hardware_rules.json"),
            File("app/src/main/assets/prism_catalog/prism_hardware_rules.json")
        ).firstOrNull { it.isFile }
        val mirrorFile = listOf(
            File("../presets/prism_hardware_rules.json"),
            File("presets/prism_hardware_rules.json")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected bundled prism_hardware_rules.json asset on disk", assetFile)
        assertNotNull("Expected repo presets/prism_hardware_rules.json mirror on disk", mirrorFile)
        assertEquals(assetFile!!.readText(), mirrorFile!!.readText())
    }

    @Test
    fun staleOrOlderSchemaRemoteRulesCannotOverrideBundledPerChipDriverOrder() {
        val app = RuntimeEnvironment.getApplication()
        val cacheFile = File(app.filesDir, PrismHardwareTuning.CACHE_HARDWARE_RULES_FILENAME)
        try {
            // Old OTA rules (schemaVersion 1) ranked Turnip_v26.3.0-R6 first for Adreno 7xx; they must be ignored.
            cacheFile.writeText(
                """
                {
                  "schemaVersion": 1,
                  "updatedAt": "2026-12-17",
                  "preferredDrivers": {
                    "ADRENO_7XX_FLAGSHIP": [
                      {"idOrToken":"Turnip_v26.3.0-R6","displayName":"Turnip v26.3.0-R6","assetFileHint":"Turnip_v26.3.0-R6.zip","repoHint":"StevenMXZ/freedreno_turnip-CI"}
                    ]
                  }
                }
                """.trimIndent()
            )
            PrismHardwareTuning.resetRulesCacheForTest()
            val bundled = PrismHardwareTuning.loadRules(app)
            assertEquals(2, bundled.schemaVersion)
            assertEquals("Turnip_v27.0.0-R4", bundled.preferredDrivers[GpuFamily.ADRENO_7XX_FLAGSHIP]?.first()?.idOrToken)
            assertEquals("Turnip-Rutabaga-v3", bundled.preferredDrivers[GpuFamily.ADRENO_845]?.first()?.idOrToken)

            // Snapdragon 8 Gen 2 (Adreno 740, non-Samsung) resolves to the 7xx flagship list -> R4 first, not R6.
            val eightGen2 = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "Xiaomi", 12288L, intArrayOf(), "SM8550")
            assertEquals(GpuFamily.ADRENO_7XX_FLAGSHIP, eightGen2.gpuFamily)
            assertEquals("Turnip_v27.0.0-R4", PrismHardwareTuning.preferredDriversFor(eightGen2.gpuFamily).first().idOrToken)

            // Same schema version but older updatedAt is also rejected.
            cacheFile.writeText(
                """{"schemaVersion":2,"updatedAt":"2026-12-17","preferredDrivers":{"ADRENO_7XX_FLAGSHIP":[{"idOrToken":"Turnip_v26.3.0-R6","displayName":"Turnip v26.3.0-R6","assetFileHint":"Turnip_v26.3.0-R6.zip","repoHint":"StevenMXZ/freedreno_turnip-CI"}]}}"""
            )
            PrismHardwareTuning.resetRulesCacheForTest()
            val ignoredOlder = PrismHardwareTuning.loadRules(app)
            assertEquals("Turnip_v27.0.0-R4", ignoredOlder.preferredDrivers[GpuFamily.ADRENO_7XX_FLAGSHIP]?.first()?.idOrToken)

            // Same schema version with a newer updatedAt is accepted as an OTA override.
            cacheFile.writeText(
                """{"schemaVersion":2,"updatedAt":"2026-12-23","preferredDrivers":{"ADRENO_7XX_FLAGSHIP":[{"idOrToken":"Turnip_v26.3.0-R6","displayName":"Turnip v26.3.0-R6","assetFileHint":"Turnip_v26.3.0-R6.zip","repoHint":"StevenMXZ/freedreno_turnip-CI"}]}}"""
            )
            PrismHardwareTuning.resetRulesCacheForTest()
            val acceptedNewer = PrismHardwareTuning.loadRules(app)
            assertEquals("Turnip_v26.3.0-R6", acceptedNewer.preferredDrivers[GpuFamily.ADRENO_7XX_FLAGSHIP]?.first()?.idOrToken)
        } finally {
            cacheFile.delete()
            PrismHardwareTuning.resetRulesCacheForTest()
        }
    }

    @Test
    fun matchesRevisionDriverNamesUrlMappedDriversAndPrefixedWcpComponents() {
        // 1. Offline/manual Revision/Rev formatted driver names match R-suffixed Turnip specs.
        val rev4A830 = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("turnip27.0.0", "Mesa Turnip Driver v27.0.0 - Revision 4")
        )
        assertEquals("Mesa Turnip Driver v27.0.0 - Revision 4", rev4A830.selectedVersion)
        assertFalse(rev4A830.isOptimalInstalled)
        assertEquals("Turnip_Gen8_V41_patched.zip", rev4A830.missingDownloadHint)

        val rev4OneUi = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_740_SAMSUNG_ONEUI, listOf("Mesa Turnip Driver v27.0.0 - Revision 4 OneUI")
        )
        assertEquals("Mesa Turnip Driver v27.0.0 - Revision 4 OneUI", rev4OneUi.selectedVersion)
        assertTrue(rev4OneUi.isOptimalInstalled)
        assertEquals("", rev4OneUi.missingDownloadHint)

        val rev4OneUiReordered = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_740_SAMSUNG_ONEUI, listOf("Mesa Turnip Driver v27.0.0 OneUI - Revision 4")
        )
        assertEquals("Mesa Turnip Driver v27.0.0 OneUI - Revision 4", rev4OneUiReordered.selectedVersion)
        assertTrue(rev4OneUiReordered.isOptimalInstalled)
        assertEquals("", rev4OneUiReordered.missingDownloadHint)

        // 1b. AdrenoTools meta.json reordered name for Turnip_Gen8_V41_patched.zip must match the patched spec.
        val a830PatchedReordered = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("Turnip Gen8 patched V41")
        )
        assertEquals("Turnip Gen8 patched V41", a830PatchedReordered.selectedVersion)
        assertTrue(a830PatchedReordered.isOptimalInstalled)
        assertEquals("", a830PatchedReordered.missingDownloadHint)

        val a830PlainOnly = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("Turnip Gen8 V41")
        )
        assertEquals("Turnip Gen8 V41", a830PlainOnly.selectedVersion)
        assertFalse(a830PlainOnly.isOptimalInstalled)
        assertEquals("Turnip_Gen8_V41_patched.zip", a830PlainOnly.missingDownloadHint)

        // 2. Strict variant isolation: OneUI, Patched, Sync, and bounded Revision digits (R4 != R40).
        val syncMismatch = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("Mesa Turnip Driver v27.0.0 - Revision 4 Sync")
        )
        assertFalse(syncMismatch.isOptimalInstalled)

        val rev40Mismatch = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_83X, listOf("Mesa Turnip Driver v27.0.0 - Revision 40")
        )
        assertFalse(rev40Mismatch.isOptimalInstalled)

        val oneUiRejectedOnNonSamsung = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_7XX_FLAGSHIP, listOf("Mesa Turnip Driver v26.3.0 - Revision 6 OneUI")
        )
        assertFalse(oneUiRejectedOnNonSamsung.isOptimalInstalled)

        // 3. Recorded remote URL mapping in ContentsManager matches opaque local driver folder IDs.
        val app = RuntimeEnvironment.getApplication()
        val opaqueId = "custom_turnip_local_test_${System.nanoTime()}"
        val driverDir = File(app.filesDir, "contents/adrenotools/$opaqueId")
        val remoteUrl = "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/2026/Turnip_Gen8_V41_patched.zip"
        val contentsManager = ContentsManager(app)
        try {
            assertTrue(driverDir.mkdirs())
            File(driverDir, "meta.json").writeText(
                """{"name":"Custom Opaque Driver","driverVersion":"27.0","libraryName":"libvulkan_freedreno.so"}"""
            )
            contentsManager.recordRemoteDriverInstall(remoteUrl, opaqueId)
            val urlsById = contentsManager.getRecordedRemoteDriverUrlsByDriverId()
            assertTrue(urlsById[opaqueId]?.contains(remoteUrl) == true)

            val resolvedByUrl = PrismHardwareTuning.resolveInstalledDriver(app, GpuFamily.ADRENO_83X)
            assertEquals(opaqueId, resolvedByUrl.selectedVersion)
            assertTrue(resolvedByUrl.isOptimalInstalled)
        } finally {
            contentsManager.clearRecordedDriverInstall(opaqueId)
            driverDir.deleteRecursively()
        }

        // 4. DXVK/VKD3D matching tolerates dxvk-/vkd3d- prefixes, .wcp suffixes, casing drift, and reordered tokens.
        val dxvkPrefixed = PrismHardwareTuning.resolveInstalledDxvk(
            null,
            listOf("2.7.1-arm64ec-gplasync-fix-leegao"),
            GpuFamily.ADRENO_83X,
            isUnity = false,
            bundledFallback = "3.2.1",
            installedDxvk = listOf("dxvk-2.7.1-arm64ec-gplasync-fix-leegao")
        )
        assertEquals("dxvk-2.7.1-arm64ec-gplasync-fix-leegao", dxvkPrefixed.selectedVersion)
        assertTrue(dxvkPrefixed.isOptimalInstalled)
        assertTrue(dxvkPrefixed.supportsAsync)

        val dxvkWcpReordered = PrismHardwareTuning.resolveInstalledDxvk(
            null,
            listOf("1.12.0-sarek"),
            GpuFamily.ADRENO_6XX,
            isUnity = false,
            bundledFallback = "1.10.3",
            installedDxvk = listOf("dxvk-sarek-1.12.0.wcp")
        )
        assertEquals("dxvk-sarek-1.12.0.wcp", dxvkWcpReordered.selectedVersion)
        assertTrue(dxvkWcpReordered.isOptimalInstalled)

        val vkd3dMixedCase = PrismHardwareTuning.resolveInstalledVkd3d(
            null,
            listOf("3.0.1-gamesir"),
            bundledFallback = "3.2",
            installedVkd3d = listOf("3.0.1-Gamesir")
        )
        assertEquals("3.0.1-Gamesir", vkd3dMixedCase.selectedVersion)
        assertTrue(vkd3dMixedCase.isOptimalInstalled)

        val vkd3dWcpPrefixed = PrismHardwareTuning.resolveInstalledVkd3d(
            null,
            listOf("3.0.1-gamesir"),
            bundledFallback = "3.2",
            installedVkd3d = listOf("vkd3d-3.0.1-Gamesir.wcp")
        )
        assertEquals("vkd3d-3.0.1-Gamesir.wcp", vkd3dWcpPrefixed.selectedVersion)
        assertTrue(vkd3dWcpPrefixed.isOptimalInstalled)
    }
}
