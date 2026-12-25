package com.winlator.cmod.core

import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.box64.Box64PresetManager
import com.winlator.cmod.container.Container
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.config.DxvkConfigParser
import com.winlator.cmod.core.config.WineD3DConfigParser
import com.winlator.cmod.inputcontrols.ControlsProfile
import com.winlator.cmod.session.GameSessionController
import com.winlator.cmod.session.RuntimeAssetExtractor
import com.winlator.cmod.session.SessionInputControlsBinder
import com.winlator.cmod.widget.EnvVarsView
import com.winlator.cmod.xenvironment.ImageFs
import com.winlator.cmod.xenvironment.components.GuestProgramLauncherComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
    shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class]
)
class PrismRuntimePlumbingTest {

    @Test
    fun dxvkConfigKeyMergePreservesUiFramerateAndLatency() {
        val env = EnvVars()
        val dxConfig = KeyValueSet("version=2.3.1,framerate=60,maxFrameLatency=1,vkd3dVersion=None,vkd3dLevel=12_1")
        DxvkConfigParser.applyWrapperEnvVars(dxConfig, env)

        assertEquals("60", env.get("DXVK_FRAME_RATE"))
        assertEquals("", env.get("VKD3D_FRAME_RATE"))
        assertEquals(
            "dxgi.maxFrameRate=60;d3d9.maxFrameRate=60;dxgi.maxFrameLatency=1",
            env.get("DXVK_CONFIG")
        )

        // Merging shortcut DXVK_CONFIG must NOT wipe UI maxFrameRate/maxFrameLatency.
        val shortcutEnv = EnvVars("DXVK_CONFIG=dxvk.numCompilerThreads=4;d3d11.cachedDynamicResources=a")
        env.putAllMergingCompositeKeys(shortcutEnv)

        assertEquals(
            "dxgi.maxFrameRate=60;d3d9.maxFrameRate=60;dxgi.maxFrameLatency=1;dxvk.numCompilerThreads=4;d3d11.cachedDynamicResources=a",
            env.get("DXVK_CONFIG")
        )

        // Explicit key override via String overload updates only that key while preserving other keys.
        env.putAllMergingCompositeKeys("DXVK_CONFIG=dxgi.maxFrameLatency=2")
        assertEquals(
            "dxgi.maxFrameRate=60;d3d9.maxFrameRate=60;dxgi.maxFrameLatency=2;dxvk.numCompilerThreads=4;d3d11.cachedDynamicResources=a",
            env.get("DXVK_CONFIG")
        )

        // Formatted DXVK_CONFIG has no spaces and round-trips safely through EnvVars(String).
        val reparsed = EnvVars(env.toString())
        assertEquals(env.get("DXVK_CONFIG"), reparsed.get("DXVK_CONFIG"))
        assertEquals("60", reparsed.get("DXVK_FRAME_RATE"))
    }

    @Test
    fun vkd3dFrameRateOnlyExportedFor213OrNewer() {
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("2.14.1"))
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("2.14.1-arm64ec"))
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("2.13"))
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("3.0a"))
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("3.0.1-gamesir"))

        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate("2.8"))
        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate("2.12.0"))
        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate("None"))
        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate(""))
        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate(null))

        val envModern = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(
            KeyValueSet("version=2.3.1,framerate=45,vkd3dVersion=2.14.1,vkd3dLevel=12_1"),
            envModern
        )
        assertEquals("45", envModern.get("VKD3D_FRAME_RATE"))
        assertEquals("45", envModern.get("DXVK_FRAME_RATE"))

        val envLegacy = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(
            KeyValueSet("version=2.3.1,framerate=45,vkd3dVersion=2.8,vkd3dLevel=12_1"),
            envLegacy
        )
        assertEquals("", envLegacy.get("VKD3D_FRAME_RATE"))
        assertEquals("45", envLegacy.get("DXVK_FRAME_RATE"))

        val envUncapped = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(
            KeyValueSet("version=2.3.1,framerate=0,vkd3dVersion=2.14.1,vkd3dLevel=12_1"),
            envUncapped
        )
        assertEquals("", envUncapped.get("VKD3D_FRAME_RATE"))
        assertEquals("", envUncapped.get("DXVK_FRAME_RATE"))
        assertFalse(envUncapped.get("DXVK_CONFIG").contains("maxFrameRate"))
    }

    @Test
    fun unifiedFramerateSyncsToDxvkAndVkd3dEnvAndOmitsInvalidOrZero() {
        // Whitespace and upper-bound clamping normalized safely
        val envNormalized = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(
            KeyValueSet("version=2.3.1,framerate= 60 ,vkd3dVersion=2.14.1,vkd3dLevel=12_1"),
            envNormalized
        )
        assertEquals("60", envNormalized.get("DXVK_FRAME_RATE"))
        assertEquals("60", envNormalized.get("VKD3D_FRAME_RATE"))
        assertTrue(envNormalized.get("DXVK_CONFIG").contains("dxgi.maxFrameRate=60;d3d9.maxFrameRate=60"))

        val envInvalid = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(
            KeyValueSet("version=2.3.1,framerate=-5,vkd3dVersion=2.14.1,vkd3dLevel=12_1"),
            envInvalid
        )
        assertEquals("", envInvalid.get("DXVK_FRAME_RATE"))
        assertEquals("", envInvalid.get("VKD3D_FRAME_RATE"))
        assertEquals("", envInvalid.get("DXVK_CONFIG"))

        // Launch-path reconciliation: sidebar nativeFpsLimit=0 overrides stale dxwrapperConfig framerate=60
        val staleContainer = PrismFrameRatePolicy.TargetFpsInputs(
            nativeFpsLimit = "0",
            dxwrapperConfig = "version=2.3.1,framerate=60,vkd3dVersion=2.14.1,vkd3dLevel=12_1"
        )
        val effectiveOff = PrismFrameRatePolicy.resolveEffectiveFpsLimit(staleContainer, null)
        assertEquals(0, effectiveOff)
        val launchCfgOff = DxvkConfigParser.parseConfig(staleContainer.dxwrapperConfig)
        launchCfgOff.put(PrismFrameRatePolicy.KEY_FRAMERATE, effectiveOff.toString())
        val envLaunchOff = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(launchCfgOff, envLaunchOff)
        assertEquals("", envLaunchOff.get("DXVK_FRAME_RATE"))
        assertEquals("", envLaunchOff.get("VKD3D_FRAME_RATE"))

        // Launch-path reconciliation: sidebar nativeFpsLimit=45 overrides stale dxwrapperConfig framerate=60
        val sidebarOverride = PrismFrameRatePolicy.TargetFpsInputs(
            nativeFpsLimit = "45",
            dxwrapperConfig = "version=2.3.1,framerate=60,vkd3dVersion=2.14.1,vkd3dLevel=12_1"
        )
        val effective45 = PrismFrameRatePolicy.resolveEffectiveFpsLimit(sidebarOverride, null)
        assertEquals(45, effective45)
        val launchCfg45 = DxvkConfigParser.parseConfig(sidebarOverride.dxwrapperConfig)
        launchCfg45.put(PrismFrameRatePolicy.KEY_FRAMERATE, effective45.toString())
        val envLaunch45 = EnvVars()
        DxvkConfigParser.applyWrapperEnvVars(launchCfg45, envLaunch45)
        assertEquals("45", envLaunch45.get("DXVK_FRAME_RATE"))
        assertEquals("45", envLaunch45.get("VKD3D_FRAME_RATE"))
        assertTrue(envLaunch45.get("DXVK_CONFIG").contains("dxgi.maxFrameRate=45;d3d9.maxFrameRate=45"))
    }

    @Test
    fun mesaVkWsiDebugAndCompositeTokensMergeWithoutOverwriting() {
        val env = EnvVars()
        env.mergeTokens("MESA_VK_WSI_DEBUG", "sw", ",")
        env.mergeTokens("MESA_VK_WSI_DEBUG", "forcesync", ",")
        env.putAllMergingCompositeKeys(EnvVars("MESA_VK_WSI_DEBUG=sw,extra VKD3D_CONFIG=nodxr WINEDLLOVERRIDES=d3dx9_43=n,b"))
        env.putAllMergingCompositeKeys(EnvVars("VKD3D_CONFIG=single_queue,nodxr WINEDLLOVERRIDES=icu=n;d3dx9_43=native,builtin"))

        assertEquals("sw,forcesync,extra", env.get("MESA_VK_WSI_DEBUG"))
        assertEquals("nodxr,single_queue", env.get("VKD3D_CONFIG"))
        assertEquals("d3dx9_43=native,builtin;icu=n", env.get("WINEDLLOVERRIDES"))
    }

    @Test
    fun wrapperMaxImageCountSurvivesLegacyDefaultZeroForImmediatePresentMode() {
        assertFalse(Container.DEFAULT_ENV_VARS.contains("WRAPPER_MAX_IMAGE_COUNT=0"))
        assertFalse(Container.DEFAULT_ENV_VARS.contains("noconform"))
        assertFalse(Container.DEFAULT_ENV_VARS.contains("TU_DEBUG="))

        // Legacy container still storing WRAPPER_MAX_IMAGE_COUNT=0 must yield to immediate=1.
        val envImmediateLegacy = EnvVars("WRAPPER_MAX_IMAGE_COUNT=0 WINEESYNC=1")
        RuntimeAssetExtractor.applyImmediatePresentImageCount(
            envImmediateLegacy,
            KeyValueSet("presentMode=immediate")
        )
        assertEquals("1", envImmediateLegacy.get("WRAPPER_MAX_IMAGE_COUNT"))

        // Explicit non-zero user override is preserved.
        val envExplicit = EnvVars("WRAPPER_MAX_IMAGE_COUNT=2")
        RuntimeAssetExtractor.applyImmediatePresentImageCount(
            envExplicit,
            KeyValueSet("presentMode=immediate")
        )
        assertEquals("2", envExplicit.get("WRAPPER_MAX_IMAGE_COUNT"))

        // Non-immediate present modes do not force WRAPPER_MAX_IMAGE_COUNT=1.
        val envMailbox = EnvVars("WINEESYNC=1")
        RuntimeAssetExtractor.applyImmediatePresentImageCount(
            envMailbox,
            KeyValueSet("presentMode=mailbox")
        )
        assertEquals("", envMailbox.get("WRAPPER_MAX_IMAGE_COUNT"))
    }

    @Test
    fun adaptiveTurnipDebugAppliesSysmemOnlyOnAdreno8xxAndPreservesExplicitUserTuDebug() {
        assertTrue(GuestProgramLauncherComponent.isAdreno8xxRenderer("Adreno (TM) 830"))
        assertTrue(GuestProgramLauncherComponent.isAdreno8xxRenderer("Adreno (TM) 825"))
        assertTrue(GuestProgramLauncherComponent.isAdreno8xxRenderer("Adreno 840"))
        assertFalse(GuestProgramLauncherComponent.isAdreno8xxRenderer("Adreno (TM) 740"))
        assertFalse(GuestProgramLauncherComponent.isAdreno8xxRenderer("Adreno (TM) 750"))
        assertFalse(GuestProgramLauncherComponent.isAdreno8xxRenderer("Mali-G720"))
        assertFalse(GuestProgramLauncherComponent.isAdreno8xxRenderer("Samsung Xclipse 940"))

        // Adreno 830 (broken GMEM) without user TU_DEBUG -> sysmem enabled.
        val adreno830 = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno830, "Adreno (TM) 830", "Turnip_v27.0.0-R3")
        assertEquals("sysmem", adreno830.get("TU_DEBUG"))

        // Adreno 840 / 850 / 825 (working GMEM) without user TU_DEBUG -> keep GMEM enabled!
        val adreno840 = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno840, "Adreno (TM) 840", "Turnip_v27.0.0-R3")
        assertFalse(adreno840.has("TU_DEBUG"))

        val adreno825 = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno825, "Adreno (TM) 825", "Turnip_v27.0.0-R3")
        assertFalse(adreno825.has("TU_DEBUG"))

        // Proprietary Qualcomm / System / blank driver on Adreno 830 -> do not inject Turnip-only sysmem.
        val adreno830Proprietary = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno830Proprietary, "Adreno (TM) 830", "v891.17")
        assertFalse(adreno830Proprietary.has("TU_DEBUG"))

        val adreno830PrefixedProp = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno830PrefixedProp, "Adreno (TM) 830", "Adreno_v891.17")
        assertFalse(adreno830PrefixedProp.has("TU_DEBUG"))

        val adreno830BlankDriver = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno830BlankDriver, "Adreno (TM) 830", "")
        assertFalse(adreno830BlankDriver.has("TU_DEBUG"))

        // Adreno 7xx flagship without user TU_DEBUG -> unset (preserves GMEM/autotuner).
        val adreno7 = EnvVars("WINEESYNC=1")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(adreno7, "Adreno (TM) 740")
        assertFalse(adreno7.has("TU_DEBUG"))

        // Legacy noconform stripped cleanly on Adreno 7xx.
        val legacy7 = EnvVars("TU_DEBUG=noconform")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(legacy7, "Adreno (TM) 740")
        assertFalse(legacy7.has("TU_DEBUG"))

        // Legacy noconform stripped while keeping explicit gmem.
        val legacyGmem = EnvVars("TU_DEBUG=noconform,gmem")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(legacyGmem, "Adreno (TM) 830")
        assertEquals("gmem", legacyGmem.get("TU_DEBUG"))

        // Explicit user TU_DEBUG on Adreno 8xx is preserved untouched.
        val explicit8 = EnvVars("TU_DEBUG=gmem,nolrz")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(explicit8, "Adreno (TM) 830")
        assertEquals("gmem,nolrz", explicit8.get("TU_DEBUG"))

        // Explicit TU_AUTOTUNE_ALGO on Adreno 8xx prevents overriding with sysmem.
        val autotune8 = EnvVars("TU_AUTOTUNE_ALGO=profiled")
        GuestProgramLauncherComponent.applyAdaptiveTurnipDebug(autotune8, "Adreno (TM) 830")
        assertFalse(autotune8.has("TU_DEBUG"))
    }

    @Test
    fun wineD3dResolvesCorrectVendorIdAndBackfillsMissingKeys() {
        val sampleGpuCardsJson = """
            [
              {"name":"NVIDIA GeForce GTX 480","deviceID":1728,"vendorID":4318},
              {"name":"Radeon RX 5700 / 5700 XT","deviceID":29471,"vendorID":4098},
              {"name":"Intel(R) UHD Graphics 630","deviceID":16017,"vendorID":32902}
            ]
        """.trimIndent()

        assertEquals("4318", WineD3DConfigParser.resolveGpuFieldFromJson(sampleGpuCardsJson, "NVIDIA GeForce GTX 480", "vendorID"))
        assertEquals("1728", WineD3DConfigParser.resolveGpuFieldFromJson(sampleGpuCardsJson, "NVIDIA GeForce GTX 480", "deviceID"))
        assertEquals("4098", WineD3DConfigParser.resolveGpuFieldFromJson(sampleGpuCardsJson, "Radeon RX 5700 / 5700 XT", "vendorID"))
        assertEquals("", WineD3DConfigParser.resolveGpuFieldFromJson(sampleGpuCardsJson, "", "vendorID"))

        // Partial DXVK-only config switched to WineD3D must still produce well-formed WINE_D3D_CONFIG.
        val partialDxvkOnly = KeyValueSet("version=2.3.1,framerate=30,ddrawrapper=cnc-ddraw")
        val built = WineD3DConfigParser.buildWineD3DConfig(partialDxvkOnly, "1728", "4318")
        assertTrue(built.contains("csmt=0x3"))
        assertTrue(built.contains("strict_shader_math=0x1"))
        assertTrue(built.contains("OffscreenRenderingMode=fbo"))
        assertTrue(built.contains("VideoMemorySize=2048"))
        assertTrue(built.contains("VideoPciDeviceID=1728"))
        assertTrue(built.contains("VideoPciVendorID=4318"))
        assertTrue(built.contains("renderer=gl"))
    }

    @Test
    fun wined3dCncDdrawCacheKeyAndSecondLaunchEnvExport() {
        val cncCfg = KeyValueSet("version=2.3.1,framerate=30,ddrawrapper=cnc-ddraw")
        val noneCfg = KeyValueSet("version=2.3.1,framerate=30,ddrawrapper=none")

        assertEquals("wined3d;cnc-ddraw;cnc-gdi-v1", RuntimeAssetExtractor.resolveEffectiveDxWrapperCacheKey("wined3d", cncCfg))
        assertEquals("wined3d;none", RuntimeAssetExtractor.resolveEffectiveDxWrapperCacheKey("wined3d", noneCfg))
        assertEquals(
            "dxvk-2.3.1;vkd3d-None;cnc-ddraw;cnc-gdi-v1;dxvk-frontend-v2",
            RuntimeAssetExtractor.resolveEffectiveDxWrapperCacheKey("dxvk", cncCfg)
        )

        assertTrue(RuntimeAssetExtractor.shouldExportCncDdrawConfig("cnc-ddraw"))
        assertTrue(RuntimeAssetExtractor.shouldExportCncDdrawConfig("CNC-DDRAW"))
        assertFalse(RuntimeAssetExtractor.shouldExportCncDdrawConfig("none"))
        assertFalse(RuntimeAssetExtractor.shouldExportCncDdrawConfig("d7vk"))
    }

    @Test
    fun dxvkExtractionRestoresLegacyFrontendDllsMissingFromModernPackages() {
        val app = RuntimeEnvironment.getApplication()
        val root = Files.createTempDirectory("dxvk-frontend-test").toFile()
        try {
            val imageFs = ImageFs.find(root)
            val wineRoot = File(root, "opt/proton-11.0-7-arm64ec/lib/wine")
            val system32Originals = File(wineRoot, "aarch64-windows").apply { mkdirs() }
            val syswow64Originals = File(wineRoot, "i386-windows").apply { mkdirs() }
            val prefixWindows = File(root, "${ImageFs.WINEPREFIX}/drive_c/windows")
            val prefixSystem32 = File(prefixWindows, "system32").apply { mkdirs() }
            val prefixSyswow64 = File(prefixWindows, "syswow64").apply { mkdirs() }
            for (dll in listOf("d3d10.dll", "d3d10_1.dll")) {
                File(system32Originals, dll).writeText("wine64-$dll")
                File(syswow64Originals, dll).writeText("wine32-$dll")
                File(prefixSystem32, dll).writeText("stale-dxvk-$dll")
                File(prefixSyswow64, dll).writeText("stale-dxvk-$dll")
            }

            // Simulate a modern DXVK archive that only ships d3d10core/d3d11/dxgi and does not
            // overwrite the legacy D3D10 front-end DLLs.
            TarCompressorUtils.setAssetExtractInterceptor { _, _, _, _ -> true }
            try {
                val extractor = RuntimeAssetExtractor(app)
                extractor.extractDXWrapperFiles(
                    imageFs,
                    ContentsManager(app),
                    WineInfo("proton", "11.0", "7", "arm64ec", File(root, "opt/proton-11.0-7-arm64ec").path),
                    null,
                    EnvVars(),
                    "dxvk-3.2.1-arm64ec;vkd3d-None;none"
                )
            } finally {
                TarCompressorUtils.setAssetExtractInterceptor(null)
            }

            assertEquals("wine64-d3d10.dll", File(prefixSystem32, "d3d10.dll").readText())
            assertEquals("wine64-d3d10_1.dll", File(prefixSystem32, "d3d10_1.dll").readText())
            assertEquals("wine32-d3d10.dll", File(prefixSyswow64, "d3d10.dll").readText())
            assertEquals("wine32-d3d10_1.dll", File(prefixSyswow64, "d3d10_1.dll").readText())
        } finally {
            TarCompressorUtils.setAssetExtractInterceptor(null)
            root.deleteRecursively()
        }
    }

    @Test
    fun cncDdrawGdiConfigIsWrittenForWineCompatibility() {
        val root = java.nio.file.Files.createTempDirectory("cnc-gdi-test").toFile()
        try {
            RuntimeAssetExtractor.writeCncDdrawGdiConfig(root)
            val ini = java.io.File(root, "syswow64/prism-cnc-ddraw-gdi.ini")
            assertTrue("Expected Prism CNC-DDraw GDI config", ini.isFile)
            val text = ini.readText()
            assertTrue(text.contains("[ddraw]"))
            assertTrue(text.contains("renderer=gdi"))
            assertTrue(text.contains("maxfps=60"))
            assertTrue(text.contains("vsync=false"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun cpuAffinityMaskSupports16CoresWithoutOverflowAndPreservesShortcutWoW64() {
        val sixteenCores = (0..15).joinToString(",")
        val masks16 = GameSessionController.resolveTaskAffinityMasks(
            sixteenCores,
            "8,9,10,11,12,13,14,15",
            "",
            ""
        )
        assertEquals(0xFFFF, masks16[0])
        assertTrue("16-core mask must remain positive int", masks16[0] > 0)
        assertEquals(0xFF00, masks16[1])

        // Shortcut setting only cpuList must preserve container cpuListWoW64!
        val masksShortcutPreserve = GameSessionController.resolveTaskAffinityMasks(
            "0,1,2,3,4,5,6,7",
            "4,5,6,7",
            "2,3,4,5,6,7",
            ""
        )
        assertEquals(0xFC, masksShortcutPreserve[0])
        assertEquals(0xF0, masksShortcutPreserve[1])

        // Shortcut setting explicit cpuListWoW64 overrides container WoW64 list.
        val masksShortcutOverride = GameSessionController.resolveTaskAffinityMasks(
            "0,1,2,3,4,5,6,7",
            "4,5,6,7",
            "0,1,2,3,4,5,6,7",
            "6,7"
        )
        assertEquals(0xFF, masksShortcutOverride[0])
        assertEquals(0xC0, masksShortcutOverride[1])
    }

    @Test
    fun box64PresetsRestoreAvxAndEnvVarsViewDropsDeadOptions() {
        assertEquals("0", Box64PresetManager.getEnvVars("box64", null, Box64Preset.STABILITY).get("BOX64_AVX"))
        assertEquals("0", Box64PresetManager.getEnvVars("box64", null, Box64Preset.COMPATIBILITY).get("BOX64_AVX"))
        assertEquals("1", Box64PresetManager.getEnvVars("box64", null, Box64Preset.INTERMEDIATE).get("BOX64_AVX"))
        assertEquals("2", Box64PresetManager.getEnvVars("box64", null, Box64Preset.PERFORMANCE).get("BOX64_AVX"))

        val zinkRow = EnvVarsView.knownEnvVars.first { it[0] == "ZINK_DESCRIPTORS" }.drop(2)
        assertFalse(zinkRow.contains("cached"))
        assertFalse(zinkRow.contains("notemplates"))
        assertTrue(zinkRow.contains("db"))

        val tuRow = EnvVarsView.knownEnvVars.first { it[0] == "TU_DEBUG" }.drop(2)
        assertFalse(tuRow.contains("noconform"))
    }

    @Test
    fun savedProfileIndexResolvesByStableIdWithoutOffByOne() {
        val profiles = listOf(
            ControlsProfile(null, 1),
            ControlsProfile(null, 101),
            ControlsProfile(null, 102)
        )
        // Stable ID lookup succeeds even when old positional index shifted after deleting profiles 3 & 4.
        assertEquals(2, SessionInputControlsBinder.resolveSavedProfileIndex(profiles, 102, 4))
        // Deleted saved profile ID returns -1 cleanly rather than binding wrong profile.
        assertEquals(-1, SessionInputControlsBinder.resolveSavedProfileIndex(profiles, 3, 2))
        // Legacy index fallback (savedProfileId == 0) respects bounds cleanly.
        assertEquals(1, SessionInputControlsBinder.resolveSavedProfileIndex(profiles, 0, 1))
        assertEquals(-1, SessionInputControlsBinder.resolveSavedProfileIndex(profiles, 0, 3))
        assertEquals(-1, SessionInputControlsBinder.resolveSavedProfileIndex(profiles, 0, -1))
    }
}
