package com.winlator.cmod.core

import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog
import com.winlator.cmod.ui.report.ControlStyle
import com.winlator.cmod.ui.report.PresetCategory
import com.winlator.cmod.ui.report.PrismConfigCode
import com.winlator.cmod.ui.report.PrismConfigPayload
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import com.winlator.cmod.ui.report.TuningArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [AudioDriverMigrationTest.GpuShadow::class])
class PrismGamePresetsValidationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newTestShortcut(
        name: String,
        execPath: String,
        extraLines: List<String> = emptyList()
    ): Pair<Container, Shortcut> {
        val root = tempFolder.newFolder("container_${name.hashCode()}_${System.nanoTime()}")
        val container = Container(1).apply {
            setRootDir(root)
            setName("Test Container")
            setScreenSize("1280x720")
            setGraphicsDriver("freedreno")
            setDXWrapper("dxvk")
            setEmulator("FEXCore")
            setAudioDriver("alsa-oboe")
        }
        val desktopFile = File(root, "$name.desktop")
        val content = buildString {
            appendLine("[Desktop Entry]")
            appendLine("Name=$name")
            appendLine("Exec=wine $execPath")
            if (extraLines.isNotEmpty()) {
                appendLine()
                appendLine("[Extra Data]")
                extraLines.forEach { appendLine(it) }
            }
        }
        desktopFile.writeText(content)
        return container to Shortcut(container, desktopFile)
    }

    @Test
    fun all185PresetsHaveValidBundledComponentVersionsControlsKeysAndRuntimePacks() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertEquals(185, catalog.size)

        val validDxvkVersions = setOf("", "1.10.3", "2.3.1")
        val validVkd3dVersions = setOf("None", "2.8", "2.14.1")
        val validDdrawWrappers = setOf("none", "cnc-ddraw", "d7vk", "dd7to9", "nglide")

        val seenArchetypes = HashSet<TuningArchetype>()
        for (preset in catalog) {
            seenArchetypes.add(preset.tuningArchetype)

            assertTrue(
                "Invalid bundled dxvkVersion '${preset.dxvkVersion}' on ${preset.id}",
                preset.dxvkVersion in validDxvkVersions
            )
            if (preset.dxwrapper.equals("wined3d", ignoreCase = true)) {
                assertEquals("WineD3D preset ${preset.id} should keep blank dxvkVersion", "", preset.dxvkVersion)
            } else {
                assertTrue(
                    "DXVK preset ${preset.id} must use bundled 1.10.3 or 2.3.1",
                    preset.dxvkVersion == "1.10.3" || preset.dxvkVersion == "2.3.1"
                )
            }
            assertTrue(
                "Invalid bundled vkd3dVersion '${preset.vkd3dVersion}' on ${preset.id}",
                preset.vkd3dVersion in validVkd3dVersions
            )
            assertTrue(
                "Invalid bundled ddrawWrapper '${preset.ddrawWrapper}' on ${preset.id}",
                preset.ddrawWrapper in validDdrawWrappers
            )

            // No dangling controls key
            val ctrlKey = preset.recommendedControlsKey
            if (ctrlKey != null) {
                assertTrue(
                    "Dangling recommendedControlsKey '$ctrlKey' on ${preset.id}",
                    ctrlKey in PrismGamePresets.VALID_CONTROLS_PROFILE_KEYS
                )
            }

            // Valid WindowsComponents.kt fix bundle pack IDs
            assertTrue(
                "Preset ${preset.id} must declare at least one recommendedRuntimePackId",
                preset.recommendedRuntimePackIds.isNotEmpty()
            )
            for (packId in preset.recommendedRuntimePackIds) {
                assertTrue(
                    "Invalid runtime pack '$packId' on ${preset.id}",
                    packId in PrismGamePresets.VALID_RUNTIME_PACK_IDS
                )
            }

            // Zero cringe branding prefixes
            assertFalse("Cringe prefix in titleCn of ${preset.id}", preset.titleCn.contains("棱镜"))
            assertFalse("Cringe prefix in tipCn of ${preset.id}", preset.tipCn.contains("棱镜 ·") || preset.tipCn.contains("棱镜·"))
            assertFalse(
                "Cringe prefix in remote note of ${preset.id}",
                preset.recommendedRemoteComponentNote.contains("棱镜 ·") || preset.recommendedRemoteComponentNote.contains("棱镜·")
            )
        }

        // All 11 archetypes are actively used
        assertEquals(TuningArchetype.entries.size, seenArchetypes.size)
        for ((key, label) in PrismGamePresets.VALID_CONTROLS_PROFILE_KEYS) {
            assertFalse("Cringe prefix in controls label '$label' for $key", label.contains("棱镜"))
            assertTrue("Blank label for $key", label.isNotBlank())
        }
    }

    @Test
    fun zeroPlaceboOrRedundantEnvVarsAcrossAll185PresetsAndAllSocTiers() {
        val tiers = listOf(
            SocTier.SNAPDRAGON_TURNIP,
            SocTier.SNAPDRAGON_8_ELITE,
            SocTier.XCLIPSE_RDNA,
            SocTier.MALI_DIMENSITY,
            SocTier.GENERIC_LOW_END
        )
        val forbiddenKeys = setOf(
            "WINEDEBUG",
            "DXVK_ASYNC",
            "DXVK_GPLASYNCCACHE",
            "ZINK_DESCRIPTORS",
            "MANGOHUD",
            "MANGOHUD_CONFIG",
            "WINEFSYNC"
        )
        val allowedFexKeys = setOf(
            "FEX_TSOENABLED", "FEX_HALFBARRIERTSOENABLED", "FEX_VECTORTSOENABLED",
            "FEX_MEMCPYSETTSOENABLED", "FEX_VOLATILEMETADATA", "FEX_MULTIBLOCK",
            "FEX_X87REDUCEDPRECISION", "FEX_MONOHACKS", "FEX_SMCCHECKS",
            "FEX_DYNAMICL1CACHE", "FEX_DISABLEL2CACHE", "FEX_MAXINST",
            "FEX_HOSTFEATURES", "FEX_SMALLTSCSCALE", "FEX_HIDEHYPERVISORBIT"
        )

        for (preset in PrismGamePresets.BUILTIN_PRESETS) {
            for (tier in tiers) {
                val resolved = PrismGamePresets.resolveForSoc(preset, tier)
                val env = EnvVars(resolved.extraEnvVars)
                for (key in env) {
                    val value = env.get(key)
                    assertFalse(
                        "Forbidden placebo/redundant env '$key=$value' in ${preset.id} @ $tier",
                        key in forbiddenKeys
                    )
                    if (key == "TU_DEBUG") {
                        assertFalse(
                            "Dead 'noconform' must never be emitted in ${preset.id} @ $tier",
                            value.contains("noconform", ignoreCase = true)
                        )
                        assertEquals(
                            "TU_DEBUG should only be auto-injected on Snapdragon 8 Elite (${preset.id} @ $tier)",
                            SocTier.SNAPDRAGON_8_ELITE,
                            tier
                        )
                    }
                    if (key.startsWith("FEX_")) {
                        assertFalse(
                            "FEX_* var '$key' must not be emitted on Box64 preset ${preset.id}",
                            preset.emulator.equals("Box64", ignoreCase = true)
                        )
                        assertTrue("Unwhitelisted FEX key '$key' on ${preset.id}", key in allowedFexKeys)
                        assertFalse("Never disable TSO globally on ${preset.id}", key == "FEX_TSOENABLED" && value == "0")
                        assertFalse("Never set FEX_SMCCHECKS=none on ${preset.id}", key == "FEX_SMCCHECKS" && value == "none")
                        assertFalse("Never force enablesve on ${preset.id}", key == "FEX_HOSTFEATURES" && value == "enablesve")
                    }
                    if (key.startsWith("BOX64_")) {
                        assertTrue(
                            "BOX64_* var '$key' must not be emitted on FEXCore preset ${preset.id}",
                            preset.emulator.equals("Box64", ignoreCase = true)
                        )
                    }
                    if (key == "DXVK_CONFIG") {
                        assertFalse(
                            "DXVK_CONFIG must not contain spaces (breaks EnvVars tokenization) on ${preset.id}: '$value'",
                            value.contains(' ')
                        )
                    }
                }
            }
        }
    }

    @Test
    fun all99ActionShooterPresetsCarryControlsKeyAndAll86GalgameMouseStayClean() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        val galgames = catalog.filter { it.category == PresetCategory.GALGAME_VN }
        val directTouch = catalog.filter { it.controlStyle == ControlStyle.DIRECT_TOUCH }
        val actionOrShooter = catalog.filter { it.controlStyle != ControlStyle.DIRECT_TOUCH }

        assertEquals(37, galgames.size)
        assertEquals(86, directTouch.size)
        assertEquals(99, actionOrShooter.size)

        for (vn in galgames) {
            assertNull("Galgame/VN ${vn.id} must NOT force a gamepad profile", vn.recommendedControlsKey)
        }
        for (dt in directTouch) {
            assertNull("Direct-touch preset ${dt.id} must NOT mount a gamepad profile", dt.recommendedControlsKey)
        }
        for (act in actionOrShooter) {
            assertNotNull("Action/shooter preset ${act.id} must declare recommendedControlsKey", act.recommendedControlsKey)
            assertTrue(
                "Invalid controls key '${act.recommendedControlsKey}' on ${act.id}",
                act.recommendedControlsKey in PrismGamePresets.VALID_CONTROLS_PROFILE_KEYS
            )
        }

        // Verify FPS/TPS touch-aim shooters use RELATIVE_MOUSE + fps_tps_touch
        val fpsIds = listOf("cyberpunk_2077", "fallout_4", "bioshock_remastered", "dishonored", "metro_2033_redux", "portal_2", "resident_evil_2")
        for (id in fpsIds) {
            val p = catalog.first { it.id == id }
            assertEquals("FPS $id should use RELATIVE_MOUSE", ControlStyle.RELATIVE_MOUSE, p.controlStyle)
            assertEquals("FPS $id should mount fps_tps_touch", PrismGamePresets.CONTROLS_KEY_FPS_TPS_TOUCH, p.recommendedControlsKey)
        }
    }

    @Test
    fun flagshipNineSolsSekiroAndVerifiedGamesExposeRealExpertTuning() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }

        // Nine Sols: 2D parry action
        val nineSols = PrismGamePresets.resolveForSoc(byId.getValue("nine_sols"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(TuningArchetype.PARRY_ACTION_2D, nineSols.preset.tuningArchetype)
        assertEquals(PrismGamePresets.CONTROLS_KEY_PARRY_2D_NINE_SOLS, nineSols.recommendedControlsKey)
        assertEquals("2D 弹反动作（九日）", nineSols.recommendedControlsLabel())
        assertEquals(true, nineSols.effectiveExpertTuning.dxvkMaxFrameLatency)
        assertFalse(nineSols.payload.frameGenEnabled)
        assertEquals("mailbox", nineSols.payload.presentMode)
        assertEquals("2.3.1", nineSols.dxvkVersion)
        assertTrue(nineSols.execArgs.contains("-force-gfx-direct"))
        assertTrue(nineSols.expertSummaryLabel().contains("帧队列延迟=1"))

        // Sekiro: 3D parry soulslike
        val sekiro = PrismGamePresets.resolveForSoc(byId.getValue("sekiro"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(TuningArchetype.PARRY_SOULSLIKE_3D, sekiro.preset.tuningArchetype)
        assertEquals(PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG, sekiro.recommendedControlsKey)
        assertEquals("3D 魂系弹反（只狼）", sekiro.recommendedControlsLabel())
        assertEquals(true, sekiro.effectiveExpertTuning.dxvkMaxFrameLatency)
        assertFalse(sekiro.payload.frameGenEnabled)
        val sekiroEnv = EnvVars(sekiro.extraEnvVars)
        assertEquals("0", sekiroEnv.get("FEX_DYNAMICL1CACHE"))
        assertEquals("1", sekiroEnv.get("FEX_HIDEHYPERVISORBIT"))
        assertTrue(sekiroEnv.get("DXVK_CONFIG").contains("dxvk.numCompilerThreads=2"))
        assertEquals(true, sekiro.effectiveExpertTuning.syncCpuTopology)
        assertEquals(true, sekiro.effectiveExpertTuning.exclusiveXInput)

        // DX12 titles: VKD3D 2.14.1 + 12_1 + nodxr
        for (dx12Id in listOf("elden_ring", "black_myth_wukong", "cyberpunk_2077", "resident_evil_village")) {
            val r = PrismGamePresets.resolveForSoc(byId.getValue(dx12Id), SocTier.SNAPDRAGON_TURNIP)
            assertEquals("2.14.1", r.vkd3dVersion)
            assertEquals("12_1", r.vkd3dLevel)
            assertTrue("$dx12Id should set VKD3D_CONFIG=nodxr", EnvVars(r.extraEnvVars).get("VKD3D_CONFIG").contains("nodxr"))
            assertFalse("$dx12Id action/shooter should keep WFG off", r.payload.frameGenEnabled)
        }

        // Forced DX11 on UE4 / Witcher 3 Next-Gen
        assertTrue(byId.getValue("witcher_3").execArgs.contains("-dx11"))
        assertTrue(byId.getValue("ender_lilies").execArgs.contains("-dx11"))
        assertTrue(byId.getValue("bloodstained_rotn").execArgs.contains("-dx11"))

        // 32-bit LAA verification
        for (laaId in listOf("fallout_new_vegas", "metal_gear_rising", "batman_arkham_city", "dragons_dogma_da", "oblivion_goty")) {
            val r = PrismGamePresets.resolveForSoc(byId.getValue(laaId), SocTier.SNAPDRAGON_TURNIP)
            assertEquals("1", EnvVars(r.extraEnvVars).get("WINE_LARGE_ADDRESS_AWARE"))
        }

        // Classic MIDI + CNC-DDraw strategy
        val san11 = PrismGamePresets.resolveForSoc(byId.getValue("san11_pk"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals("cnc-ddraw", san11.ddrawWrapper)
        assertEquals("wt_210k_G.sf2", san11.effectiveExpertTuning.midiSoundFont)
        assertNull(san11.recommendedControlsKey)
    }

    @Test
    fun presetSnapshotApplySwitchAndClearRestoresUserSettingsNonDestructively() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }
        val grisaia = byId.getValue("grisaia_fruit")
        val sekiro = byId.getValue("sekiro")

        val (_, shortcut) = newTestShortcut(
            name = "MyGame",
            execPath = "C:\\Games\\MyGame\\game.exe",
            extraLines = listOf(
                "graphicsDriver=freedreno",
                "graphicsDriverConfig=vulkanVersion=1.3;version=Turnip-v27.0.0-R3;maxDeviceMemory=0;gpuName=Device",
                "dxwrapper=dxvk",
                "dxwrapperConfig=version=2.4.1-gplasync,async=1,asyncCache=1,framerate=0",
                "rendererFilterMode=3",
                "graphicsFilterMode=3",
                "frameGen=1",
                "frameGenEngine=lsfg",
                "frameGenMultiplier=3",
                "frameGenFlowScale=85",
                "audioDriver=pulse-audio-gn",
                "execArgs=-myflag",
                "envVars=DXVK_HUD=fps MY_USER=1 TU_DEBUG=gmem"
            )
        )

        // 1. Apply Preset A (Galgame/VN: Grisaia) -> WineD3D + CNC-DDraw + X11 + FFmpeg + autoProxyDlls
        PrismGamePresets.applyPresetToShortcut(null, shortcut, grisaia, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("grisaia_fruit", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_ID))
        assertEquals("java", shortcut.getExtra("displayServer"))
        assertEquals("wined3d", shortcut.getExtra("dxwrapper"))
        assertEquals("ffmpeg", shortcut.getExtra("builtinDecoder"))
        assertEquals("1", shortcut.getExtra("softwareDecoding"))
        assertEquals("1", shortcut.getExtra("autoProxyDlls"))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))
        val vnDxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig"))
        assertEquals("cnc-ddraw", vnDxCfg.get("ddrawrapper"))
        assertEquals("3", vnDxCfg.get("csmt"))
        assertEquals("gl", vnDxCfg.get("renderer"))
        assertEquals("fbo", vnDxCfg.get("OffscreenRenderingMode"))
        // User settings preserved during Preset A
        assertEquals("freedreno", shortcut.getExtra("graphicsDriver"))
        assertEquals("Turnip-v27.0.0-R3", GraphicsDriverConfigDialog.getVersion(shortcut.getExtra("graphicsDriverConfig")))
        assertEquals(3, shortcut.getRendererFilterMode())
        assertEquals("lsfg", shortcut.getExtra("frameGenEngine"))
        assertEquals("3", shortcut.getExtra("frameGenMultiplier"))
        assertEquals("pulse-audio-gn", shortcut.getExtra("audioDriver"))
        val envAfterA = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", envAfterA.get("DXVK_HUD"))
        assertEquals("1", envAfterA.get("MY_USER"))
        assertEquals("gmem", envAfterA.get("TU_DEBUG"))

        // 2. Switch directly to Preset B (Sekiro) -> zero leftover keys from Grisaia!
        PrismGamePresets.applyPresetToShortcut(null, shortcut, sekiro, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("sekiro", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_ID))
        assertEquals("native", shortcut.getExtra("displayServer"))
        assertEquals("", shortcut.getExtra("builtinDecoder"))
        assertEquals("", shortcut.getExtra("softwareDecoding"))
        assertEquals("", shortcut.getExtra("autoProxyDlls"))
        assertEquals("dxvk", shortcut.getExtra("dxwrapper"))
        assertEquals("0", shortcut.getExtra("frameGen"))
        // User's LSFG params still intact even though frameGen was disabled for parry timing
        assertEquals("lsfg", shortcut.getExtra("frameGenEngine"))
        assertEquals("3", shortcut.getExtra("frameGenMultiplier"))
        assertEquals("85", shortcut.getExtra("frameGenFlowScale"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG, shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))
        assertEquals("1", shortcut.getExtra("syncCpuTopology"))
        assertEquals("1", shortcut.getExtra("exclusiveXInput"))
        val sekiroDxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig"))
        // User's installed gplasync DXVK & async flags preserved on 8 Elite
        assertEquals("2.4.1-gplasync", sekiroDxCfg.get("version"))
        assertEquals("1", sekiroDxCfg.get("async"))
        assertEquals("1", sekiroDxCfg.get("maxFrameLatency"))
        assertEquals("30", sekiroDxCfg.get("framerate"))
        val envAfterB = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", envAfterB.get("DXVK_HUD"))
        assertEquals("1", envAfterB.get("MY_USER"))
        assertEquals("gmem", envAfterB.get("TU_DEBUG"))
        assertEquals("0", envAfterB.get("FEX_DYNAMICL1CACHE"))
        assertTrue(envAfterB.get("DXVK_CONFIG").contains("dxvk.numCompilerThreads=2"))

        // 3. Reset via clearPresetBinding -> 100% exact restoration of pre-preset user state!
        assertTrue(PrismGamePresets.clearPresetBinding(shortcut))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_ID))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_SNAPSHOT))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))
        assertEquals("", shortcut.getExtra("syncCpuTopology"))
        assertEquals("freedreno", shortcut.getExtra("graphicsDriver"))
        assertEquals("Turnip-v27.0.0-R3", GraphicsDriverConfigDialog.getVersion(shortcut.getExtra("graphicsDriverConfig")))
        assertEquals("version=2.4.1-gplasync,async=1,asyncCache=1,framerate=0", shortcut.getExtra("dxwrapperConfig"))
        assertEquals(3, shortcut.getRendererFilterMode())
        assertEquals("1", shortcut.getExtra("frameGen"))
        assertEquals("lsfg", shortcut.getExtra("frameGenEngine"))
        assertEquals("pulse-audio-gn", shortcut.getExtra("audioDriver"))
        assertEquals("-myflag", shortcut.getExtra("execArgs"))
        val envRestored = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", envRestored.get("DXVK_HUD"))
        assertEquals("1", envRestored.get("MY_USER"))
        assertEquals("gmem", envRestored.get("TU_DEBUG"))
        assertEquals("", envRestored.get("FEX_DYNAMICL1CACHE"))
        assertEquals("", envRestored.get("DXVK_CONFIG"))
    }

    @Test
    fun prismConfigCodeRoundTripsExpertEnvControlsKeyAndPreservesDxvkHud() {
        val original = PrismConfigPayload(
            version = 2,
            label = "Sekiro",
            screenSize = "1280x720",
            filterMode = 5,
            graphicsDriver = "freedreno",
            dxwrapper = "dxvk",
            emulator = "FEXCore",
            safeEnvVars = "FEX_DYNAMICL1CACHE=0 DXVK_CONFIG=dxvk.numCompilerThreads=2 VKD3D_CONFIG=nodxr",
            controlsProfileKey = PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG
        )
        val encoded = PrismConfigCode.encode(original)
        val decoded = PrismConfigCode.decode(encoded)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.version)
        assertEquals(5, decoded.filterMode)
        assertEquals(PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG, decoded.controlsProfileKey)
        val decEnv = EnvVars(decoded.safeEnvVars)
        assertEquals("0", decEnv.get("FEX_DYNAMICL1CACHE"))
        assertEquals("dxvk.numCompilerThreads=2", decEnv.get("DXVK_CONFIG"))
        assertEquals("nodxr", decEnv.get("VKD3D_CONFIG"))

        // Applying payload merges DXVK_CONFIG and NEVER strips user's DXVK_HUD
        val (_, shortcut) = newTestShortcut(
            name = "ConfigCodeTest",
            execPath = "C:\\Games\\Test\\test.exe",
            extraLines = listOf("envVars=DXVK_HUD=fps DXVK_CONFIG=dxgi.maxFrameLatency=1")
        )
        PrismConfigCode.applyToShortcut(shortcut, decoded)
        val mergedEnv = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", mergedEnv.get("DXVK_HUD"))
        assertEquals("dxgi.maxFrameLatency=1;dxvk.numCompilerThreads=2", mergedEnv.get("DXVK_CONFIG"))
    }
}
