package com.winlator.cmod.core

import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.core.PrismRetiredComponents
import com.winlator.cmod.inputcontrols.InputControlsManager
import com.winlator.cmod.ui.report.ControlStyle
import com.winlator.cmod.ui.report.DriverMode
import com.winlator.cmod.ui.report.GraphicsBackend
import com.winlator.cmod.ui.report.PresetCategory
import com.winlator.cmod.ui.report.PresetWorkload
import com.winlator.cmod.ui.report.PrismComponentQuickInstaller
import com.winlator.cmod.ui.report.PrismConfigCode
import com.winlator.cmod.ui.report.PrismConfigPayload
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import com.winlator.cmod.ui.settings.isVmFingerprintHidden
import com.winlator.cmod.winhandler.WinHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
            appendLine("Exec=$execPath")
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
    fun all187PresetsHaveValidSchemaV2ControlsKeysAndRuntimePacks() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertEquals(187, catalog.size)

        val validDdrawWrappers = setOf("none", "cnc-ddraw", "d7vk", "dd7to9", "nglide")
        for (preset in catalog) {
            assertTrue("Blank preset id", preset.id.isNotBlank())
            assertTrue("Blank Chinese title for ${preset.id}", preset.titleCn.isNotBlank())
            assertTrue("Blank summaryCn for ${preset.id}", preset.summaryCn.isNotBlank())
            assertTrue("Engine must be normalized on ${preset.id}", preset.engine == preset.engine.lowercase())
            assertTrue(
                "Invalid ddrawWrapper '${preset.ddrawWrapper}' on ${preset.id}",
                preset.ddrawWrapper in validDdrawWrappers
            )
            if (preset.graphics == GraphicsBackend.DXVK_VKD3D) {
                assertEquals("Only DXVK backend may request VKD3D capability", GraphicsBackend.DXVK_VKD3D, preset.graphics)
            }
            if (preset.graphics == GraphicsBackend.WINED3D) {
                assertEquals("WineD3D preset ${preset.id} should keep modern default profile", com.winlator.cmod.ui.report.DxvkProfile.MODERN, preset.dxvkProfile)
            }

            val ctrlKey = preset.recommendedControlsKey
            if (ctrlKey != null) {
                assertTrue(
                    "Dangling recommendedControlsKey '$ctrlKey' on ${preset.id}",
                    ctrlKey in PrismGamePresets.VALID_CONTROLS_PROFILE_KEYS
                )
            }

            assertTrue(
                "Preset ${preset.id} must declare at least one runtimePack",
                preset.runtimePacks.isNotEmpty()
            )
            for (packId in preset.runtimePacks) {
                assertTrue("Invalid runtime pack '$packId' on ${preset.id}", packId in PrismGamePresets.VALID_RUNTIME_PACK_IDS)
            }

            for (text in listOf(preset.summaryCn, preset.summaryEn, preset.knownIssuesCn, preset.knownIssuesEn)) {
                assertFalse("Cringe prefix in note of ${preset.id}", text.contains("棱镜 ·") || text.contains("棱镜·"))
                assertFalse("Legacy tuning claim in note of ${preset.id}", text.contains("实证精调") || text.contains("精调"))
                assertFalse("Specific version leak in note of ${preset.id}: $text", Regex("""(?<!\d)\d+\.\d+(?:\.\d+)?""").containsMatchIn(text) && text.contains("DXVK"))
            }
            if (preset.isUnity) {
                assertTrue(
                    "Unity preset ${preset.id} should include -force-gfx-direct",
                    preset.execArgs.contains("-force-gfx-direct", ignoreCase = true)
                )
            }
        }

        assertEquals(PresetWorkload.entries.toSet(), catalog.map { it.workload }.toSet())
        assertTrue(catalog.any { it.fixes.box64Compat })
        assertTrue(catalog.any { it.graphics == GraphicsBackend.DXVK_VKD3D })
        assertTrue(catalog.any { it.dxvkProfile == com.winlator.cmod.ui.report.DxvkProfile.CLASSIC_DX9 })
        assertTrue(catalog.any { it.locale == "ja_JP.UTF-8" })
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
            "WINEFSYNC",
            "FEX_VOLATILEMETADATA"
        )
        val allowedFexKeys = setOf(
            "FEX_TSOENABLED", "FEX_HALFBARRIERTSOENABLED", "FEX_VECTORTSOENABLED",
            "FEX_MEMCPYSETTSOENABLED", "FEX_MULTIBLOCK",
            "FEX_X87REDUCEDPRECISION", "FEX_MONOHACKS", "FEX_SMCCHECKS",
            "FEX_DYNAMICL1CACHE", "FEX_DISABLEL2CACHE", "FEX_MAXINST",
            "FEX_HOSTFEATURES", "FEX_SMALLTSCSCALE", "FEX_HIDEHYPERVISORBIT"
        )

        for (preset in PrismGamePresets.BUILTIN_PRESETS) {
            // Unity + Turnip must NEVER include DXVK 3.1.* in the resolved policy chain
            if (preset.isUnity) {
                assertTrue(
                    "Unity preset ${preset.id} must not include DXVK 3.1.* in policy chain",
                    PrismGamePresets.dxvkChainForPreset(preset).none { PrismHardwareTuning.isDxvk31Series(it) }
                )
            }
            for (tier in tiers) {
                val resolved = PrismGamePresets.resolveForSoc(preset, tier)
                val env = EnvVars(resolved.extraEnvVars)
                for (key in env) {
                    val value = env.get(key)
                    assertFalse(
                        "Forbidden placebo/redundant env '$key=$value' in ${preset.id} @ $tier",
                        key in forbiddenKeys
                    )
                    assertFalse(
                        "FEX_DYNAMICL1CACHE=0 must NEVER be emitted in ${preset.id} @ $tier",
                        key == "FEX_DYNAMICL1CACHE" && value.trim() == "0"
                    )
                    if (key == "TU_DEBUG") {
                        assertFalse(
                            "Dead 'noconform' must never be emitted in ${preset.id} @ $tier",
                            value.contains("noconform", ignoreCase = true)
                        )
                        assertEquals(
                            "TU_DEBUG should only be auto-injected on Snapdragon 8 Elite (Adreno 830) (${preset.id} @ $tier)",
                            SocTier.SNAPDRAGON_8_ELITE,
                            tier
                        )
                    }
                    if (key.startsWith("FEX_")) {
                        assertFalse(
                            "FEX_* var '$key' must not be emitted on Box64 compat preset ${preset.id}",
                            preset.fixes.box64Compat
                        )
                        assertTrue("Unwhitelisted FEX key '$key' on ${preset.id}", key in allowedFexKeys)
                        assertFalse("Never disable TSO globally on ${preset.id}", key == "FEX_TSOENABLED" && value == "0")
                        assertFalse("Never set FEX_SMCCHECKS=none on ${preset.id}", key == "FEX_SMCCHECKS" && value == "none")
                        assertFalse("Never force enablesve on ${preset.id}", key == "FEX_HOSTFEATURES" && value == "enablesve")
                    }
                    if (key.startsWith("BOX64_")) {
                        assertTrue(
                            "BOX64_* var '$key' must not be emitted on FEXCore preset ${preset.id}",
                            preset.fixes.box64Compat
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
    fun all100ActionShooterPresetsCarryControlsKeyAndAll87GalgameMouseStayClean() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        val galgames = catalog.filter { it.category == PresetCategory.GALGAME_VN }
        val directTouch = catalog.filter { it.controlStyle == ControlStyle.DIRECT_TOUCH }
        val actionOrShooter = catalog.filter { it.controlStyle != ControlStyle.DIRECT_TOUCH }

        assertEquals(38, galgames.size)
        assertEquals(87, directTouch.size)
        assertEquals(100, actionOrShooter.size)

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

        // PC key-layout outliers with native controller support default to the standard gamepad layout.
        val gamepadFpsIds = listOf(
            "cyberpunk_2077", "fallout_4", "skyrim_se", "skyrim_le",
            "resident_evil_2", "resident_evil_3", "resident_evil_7", "resident_evil_village"
        )
        for (id in gamepadFpsIds) {
            val p = catalog.first { it.id == id }
            assertEquals("FPS $id should default to GAMEPAD", ControlStyle.GAMEPAD, p.controlStyle)
            assertEquals("FPS $id should mount action_3d_minimal", PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, p.recommendedControlsKey)
        }

        // Remaining PC shooters keep RELATIVE_MOUSE + the updated fps_tps_touch layout.
        val fpsIds = listOf(
            "bioshock_remastered", "bioshock_infinite", "dishonored", "dishonored_2",
            "metro_2033_redux", "portal_2", "risk_of_rain_2", "subnautica",
            "prey_2017", "fallout_3_goty", "fallout_new_vegas", "oblivion_goty",
            "gunfire_reborn", "outer_wilds", "obra_dinn", "borderlands_2"
        )
        for (id in fpsIds) {
            val p = catalog.first { it.id == id }
            assertEquals("FPS $id should use RELATIVE_MOUSE", ControlStyle.RELATIVE_MOUSE, p.controlStyle)
            assertEquals("FPS $id should mount fps_tps_touch", PrismGamePresets.CONTROLS_KEY_FPS_TPS_TOUCH, p.recommendedControlsKey)
        }
    }

    @Test
    fun flagshipPresetsExposeCompatibilityWorkloadsAndPolicyFixes() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }

        // Nine Sols: 2D parry action
        val nineSols = PrismGamePresets.resolveForSoc(byId.getValue("nine_sols"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(PresetWorkload.TWO_D, nineSols.preset.workload)
        assertEquals(GraphicsBackend.DXVK, nineSols.preset.graphics)
        assertEquals(PrismGamePresets.CONTROLS_KEY_NINE_SOLS_PARRY_2D, nineSols.recommendedControlsKey)
        assertEquals("九日", nineSols.recommendedControlsLabel())
        assertEquals(true, nineSols.effectiveExpertTuning.dxvkMaxFrameLatency)
        assertFalse(nineSols.payload.frameGenEnabled)
        assertEquals("fifo", nineSols.payload.presentMode)
        assertEquals("fifo", nineSols.effectiveExpertTuning.rendererPresentMode)
        assertEquals("3.2.1", nineSols.dxvkVersion)
        assertTrue(nineSols.execArgs.contains("-force-gfx-direct"))
        assertTrue(nineSols.expertSummaryLabel().contains("帧队列延迟=1"))

        // Sekiro: 3D heavy soulslike; hideHypervisor fix now mapped through structured fixes
        val sekiro = PrismGamePresets.resolveForSoc(byId.getValue("sekiro"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(PresetWorkload.THREE_D_HEAVY, sekiro.preset.workload)
        assertEquals(PrismGamePresets.CONTROLS_KEY_SEKIRO_PARRY_3D, sekiro.recommendedControlsKey)
        assertEquals("只狼：影逝二度", sekiro.recommendedControlsLabel())
        assertEquals(true, sekiro.effectiveExpertTuning.dxvkMaxFrameLatency)
        assertFalse(sekiro.payload.frameGenEnabled)
        val sekiroEnv = EnvVars(sekiro.extraEnvVars)
        assertEquals("", sekiroEnv.get("FEX_DYNAMICL1CACHE"))
        assertEquals("", sekiroEnv.get("FEX_VOLATILEMETADATA"))
        assertEquals("1", sekiroEnv.get("FEX_HIDEHYPERVISORBIT"))
        assertTrue(sekiroEnv.get("DXVK_CONFIG").contains("dxvk.numCompilerThreads=4"))
        assertEquals(true, sekiro.effectiveExpertTuning.syncCpuTopology)
        assertEquals(true, sekiro.effectiveExpertTuning.exclusiveXInput)
        assertTrue(sekiro.knownFrictionNote(true).isNotBlank())
        assertTrue(sekiro.knownFrictionNote(false).isNotBlank())

        // DX12 titles: bundled VKD3D 3.2 + 12_1 + nodxr resolved by policy.
        // RE Engine remakes (RE2/RE3/RE7/RE8) must use the DX12 + VKD3D path on Android.
        for (dx12Id in listOf(
            "elden_ring", "black_myth_wukong", "cyberpunk_2077",
            "resident_evil_2", "resident_evil_3", "resident_evil_7", "resident_evil_village"
        )) {
            val r = PrismGamePresets.resolveForSoc(byId.getValue(dx12Id), SocTier.SNAPDRAGON_TURNIP)
            assertEquals(GraphicsBackend.DXVK_VKD3D, r.preset.graphics)
            assertEquals("3.2", r.vkd3dVersion)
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

        // Catalog structure: all workloads used, Box64 compat flag preserved, notes are version-free
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertEquals(PresetWorkload.entries.toSet(), catalog.map { it.workload }.toSet())
        assertTrue(catalog.any { it.fixes.box64Compat })
        assertTrue(catalog.any { it.dxvkProfile == com.winlator.cmod.ui.report.DxvkProfile.CLASSIC_DX9 })

        val all24FlaggedIds = listOf(
            "project_zomboid", "elden_ring", "kenshi", "red_alert_2",
            "metro_2033_redux", "oblivion_goty", "pvz_goty", "heroes3_hota",
            "slay_the_spire", "sleeping_dogs_de", "gta_v", "bloodstained_rotn",
            "rimworld", "devil_may_cry_5", "resident_evil_7", "devil_may_cry_4_se",
            "fate_stay_night", "aoe2_hd", "resident_evil_village", "gunfire_reborn",
            "dishonored_2", "zero_escape_nonary", "clannad", "crusader_kings_3"
        )
        for (id in all24FlaggedIds) {
            val p = byId.getValue(id)
            assertTrue("Flagged game $id missing knownIssuesCn", p.knownIssuesCn.isNotBlank())
            assertTrue("Flagged game $id missing knownIssuesEn", p.knownIssuesEn.isNotBlank())
            assertFalse("Flagged game $id CN/EN notes should be distinct", p.knownIssuesCn == p.knownIssuesEn)
        }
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
                "nativeFpsLimit=90",
                "nativeFpsLimiterEnabled=1",
                "graphicsFpsPreset=90",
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

        // 1. Apply Preset A (Galgame/VN: Grisaia) -> WineD3D + CNC-DDraw + Native X++ + FFmpeg + autoProxyDlls
        PrismGamePresets.applyPresetToShortcut(null, shortcut, grisaia, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("grisaia_fruit", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_ID))
        assertEquals("native", shortcut.getExtra("displayServer"))
        assertEquals("wined3d", shortcut.getExtra("dxwrapper"))
        assertEquals("ffmpeg", shortcut.getExtra("builtinDecoder"))
        assertEquals("1", shortcut.getExtra("softwareDecoding"))
        assertEquals("1", shortcut.getExtra("autoProxyDlls"))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))
        val vnDxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig"))
        assertEquals("cnc-ddraw", vnDxCfg.get("ddrawrapper"))
        assertEquals("60", vnDxCfg.get("framerate"))
        assertEquals("60", shortcut.getExtra("nativeFpsLimit"))
        assertEquals("", shortcut.getExtra("nativeFpsLimiterEnabled"))
        assertEquals("", shortcut.getExtra("graphicsFpsPreset"))
        assertEquals("3", vnDxCfg.get("csmt"))
        assertEquals("gl", vnDxCfg.get("renderer"))
        assertEquals("fbo", vnDxCfg.get("OffscreenRenderingMode"))
        // User settings preserved during Preset A
        assertEquals("freedreno", shortcut.getExtra("graphicsDriver"))
        assertEquals("Turnip-v27.0.0-R3", GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig")))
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
        assertEquals("30", shortcut.getExtra("nativeFpsLimit"))
        assertEquals("", shortcut.getExtra("nativeFpsLimiterEnabled"))
        assertEquals("", shortcut.getExtra("graphicsFpsPreset"))
        val envAfterB = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", envAfterB.get("DXVK_HUD"))
        assertEquals("1", envAfterB.get("MY_USER"))
        assertEquals("gmem", envAfterB.get("TU_DEBUG"))
        assertEquals("", envAfterB.get("FEX_DYNAMICL1CACHE"))
        assertTrue(envAfterB.get("DXVK_CONFIG").contains("dxvk.numCompilerThreads=4"))
        assertTrue("Sekiro BIG_MID_CORES should write cpuList", shortcut.getExtra("cpuList").isNotBlank())
        assertEquals("6144", GraphicsDriverConfigParser.parseGraphicsDriverConfig(shortcut.getExtra("graphicsDriverConfig"))["maxDeviceMemory"])

        // 3. Reset via clearPresetBinding -> 100% exact restoration of pre-preset user state!
        assertTrue(PrismGamePresets.clearPresetBinding(shortcut))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_ID))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_PRESET_SNAPSHOT))
        assertEquals("", shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))
        assertEquals("", shortcut.getExtra("syncCpuTopology"))
        assertEquals("", shortcut.getExtra("cpuList"))
        assertEquals("", shortcut.getExtra("cpuListWoW64"))
        assertEquals("freedreno", shortcut.getExtra("graphicsDriver"))
        assertEquals("Turnip-v27.0.0-R3", GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig")))
        assertEquals("0", GraphicsDriverConfigParser.parseGraphicsDriverConfig(shortcut.getExtra("graphicsDriverConfig"))["maxDeviceMemory"])
        assertEquals("version=2.4.1-gplasync,async=1,asyncCache=1,framerate=0", shortcut.getExtra("dxwrapperConfig"))
        assertEquals("90", shortcut.getExtra("nativeFpsLimit"))
        assertEquals("1", shortcut.getExtra("nativeFpsLimiterEnabled"))
        assertEquals("90", shortcut.getExtra("graphicsFpsPreset"))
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
    fun unverifiedGpuModelFallsBackToSystemVulkanInAutoDriverMode() {
        val preset = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "nine_sols" }
        val freqs = intArrayOf(1800000, 1800000, 1800000, 1800000, 2500000, 2500000, 2500000, 3000000)
        val hwUnverified = PrismHardwareTuning.classifyHardware("Adreno (TM) 851", "Xiaomi", 16384L, freqs)
        assertEquals(GpuFamily.ADRENO_85X, hwUnverified.gpuFamily)
        assertFalse(PrismHardwareTuning.isGpuModelVerifiedForDriver(hwUnverified))

        val auto = PrismGamePresets.resolveForSoc(
            preset = preset,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hwUnverified,
            installedDriversOverride = listOf("Turnip-Rutabaga-v3", "turnip27.0.0")
        )
        assertEquals("System", auto.driverVersion)
        assertTrue(auto.driverResolution.isOptimalInstalled)
        assertEquals("", auto.driverResolution.missingDownloadHint)
        assertNull(PrismComponentQuickInstaller.buildPlanForResolved(auto).driverSpec)
        assertTrue(auto.socAdaptationNote.contains("未通过驱动验证"))

        val manualTurnip = PrismGamePresets.resolveForSoc(
            preset = preset,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hwUnverified,
            installedDriversOverride = listOf("Turnip-Rutabaga-v3"),
            driverMode = DriverMode.TURNIP
        )
        assertEquals("Turnip-Rutabaga-v3", manualTurnip.driverVersion)
        assertTrue(manualTurnip.driverResolution.isOptimalInstalled)
        assertTrue(manualTurnip.socAdaptationNote.contains("手动选择使用 Turnip"))
    }

    @Test
    fun hardwareAwareResolutionHandlesAdreno840GmemAdreno830SysmemAdreno6xxSarekAndDynamicRamVram() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }
        val eldenRing = byId.getValue("elden_ring")
        val hollowKnight = byId.getValue("hollow_knight")
        val sekiro = byId.getValue("sekiro")

        val freqsOryon = intArrayOf(3532800, 3532800, 3532800, 3532800, 3532800, 3532800, 4320000, 4320000)
        val freqsHetero = intArrayOf(1804800, 1804800, 2419200, 2419200, 2419200, 2841600, 2841600, 3200000)

        // 1. Adreno 840 (16GB, 8 Elite Gen 5) -> AUTO falls back to System Vulkan; manual TURNIP keeps GMEM,
        // 8192MB VRAM on ULTRA_3A, auto-selects installed optimal components
        val hw840_16g = PrismHardwareTuning.classifyHardware("Adreno (TM) 840", "Xiaomi", 16384L, freqsOryon)
        val elden840 = PrismGamePresets.resolveForSoc(
            preset = eldenRing,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840_16g,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            installedDxvkOverride = listOf("2.7.1-arm64ec-gplasync-fix-leegao"),
            installedVkd3dOverride = listOf("3.0.1-gamesir")
        )
        assertEquals("", EnvVars(elden840.extraEnvVars).get("TU_DEBUG"))
        assertEquals("System", elden840.driverVersion)
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", elden840.dxvkVersion)
        assertEquals("3.2", elden840.vkd3dVersion)
        assertTrue(elden840.driverResolution.isOptimalInstalled)
        assertTrue(elden840.dxvkResolution!!.supportsAsync)
        assertFalse(elden840.hasMissingOptimalComponent())
        assertEquals(8192, elden840.resolvedMaxDeviceMemoryMb)

        val elden840ManualTurnip = PrismGamePresets.resolveForSoc(
            preset = eldenRing,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840_16g,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            installedDxvkOverride = listOf("2.7.1-arm64ec-gplasync-fix-leegao"),
            installedVkd3dOverride = listOf("3.0.1-gamesir"),
            driverMode = DriverMode.TURNIP
        )
        assertEquals("Turnip_Gen8_V41_patched", elden840ManualTurnip.driverVersion)
        assertEquals("", EnvVars(elden840ManualTurnip.extraEnvVars).get("TU_DEBUG"))

        // Recent 8e5/8e6 derivatives (845/850/829/835) also fall back to System in AUTO mode.
        for ((renderer, family) in listOf(
            "Adreno (TM) 845" to GpuFamily.ADRENO_845,
            "Adreno (TM) 850" to GpuFamily.ADRENO_85X,
            "Adreno 829" to GpuFamily.ADRENO_83X,
            "Adreno (TM) 835" to GpuFamily.ADRENO_83X
        )) {
            val hw = PrismHardwareTuning.classifyHardware(renderer, "Xiaomi", 16384L, freqsOryon)
            assertEquals(family, hw.gpuFamily)
            val autoResolved = PrismGamePresets.resolveForSoc(
                preset = eldenRing,
                requestedTier = SocTier.AUTO,
                hardwareProfileOverride = hw,
                installedDriversOverride = listOf("Turnip-Rutabaga-v3", "Turnip_Gen8_V41_patched", "Turnip_v27.0.0-R4")
            )
            assertEquals("System", autoResolved.driverVersion)
            assertNull(PrismComponentQuickInstaller.buildPlanForResolved(autoResolved).driverSpec)
        }

        // Fresh install: bundled DXVK 3.2.1 satisfies the 3.2.1-arm64ec chain entry and needs no extra DXVK download.
        val eldenFresh840 = PrismGamePresets.resolveForSoc(
            preset = eldenRing,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840_16g,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        assertEquals("3.2.1", eldenFresh840.dxvkVersion)
        assertEquals("3.2", eldenFresh840.vkd3dVersion)
        assertTrue(eldenFresh840.dxvkResolution!!.isOptimalInstalled)
        assertTrue(eldenFresh840.vkd3dResolution!!.isOptimalInstalled)
        assertFalse(eldenFresh840.hasMissingOptimalComponent())

        // Dynamic RAM VRAM scaling on same ULTRA_3A preset (8GB -> 4096, 12GB -> 6144, 16GB -> 8192)
        val hw840_8g = hw840_16g.copy(totalRamMb = 8192L)
        val hw840_12g = hw840_16g.copy(totalRamMb = 12288L)
        assertEquals(4096, PrismGamePresets.resolveForSoc(eldenRing, SocTier.AUTO, hardwareProfileOverride = hw840_8g).resolvedMaxDeviceMemoryMb)
        assertEquals(6144, PrismGamePresets.resolveForSoc(eldenRing, SocTier.AUTO, hardwareProfileOverride = hw840_12g).resolvedMaxDeviceMemoryMb)

        // 2. Adreno 825 (SM8735) -> keeps GMEM (NO TU_DEBUG=sysmem)
        val hw825 = PrismHardwareTuning.classifyHardware("Adreno (TM) 825", "OnePlus", 12288L, freqsHetero, "SM8735")
        val sekiro825 = PrismGamePresets.resolveForSoc(sekiro, SocTier.AUTO, hardwareProfileOverride = hw825)
        assertEquals("", EnvVars(sekiro825.extraEnvVars).get("TU_DEBUG"))

        // 3. Adreno 830 -> emits TU_DEBUG=sysmem on Turnip, skips TU_DEBUG=sysmem if shortcut uses proprietary Qualcomm driver
        val hw830 = PrismHardwareTuning.classifyHardware("Adreno (TM) 830", "OnePlus", 12288L, freqsOryon)
        val sekiro830 = PrismGamePresets.resolveForSoc(sekiro, SocTier.AUTO, hardwareProfileOverride = hw830)
        assertEquals("sysmem", EnvVars(sekiro830.extraEnvVars).get("TU_DEBUG"))

        val (_, propShortcut) = newTestShortcut(
            name = "SekiroQcom",
            execPath = "C:\\Games\\Sekiro\\sekiro.exe",
            extraLines = listOf("graphicsDriverConfig=vulkanVersion=1.3;version=v891.17;maxDeviceMemory=0;gpuName=Device")
        )
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = propShortcut,
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            forceOptimalDriver = false,
            hardwareProfileOverride = hw830,
            installedDriversOverride = listOf("Turnip_v27.0.0-R3"),
            installedDxvkOverride = listOf("2.7.1-arm64ec-gplasync-fix-leegao")
        )
        assertEquals("v891.17", GraphicsDriverConfigParser.getVersion(propShortcut.getExtra("graphicsDriverConfig")))
        assertEquals("", EnvVars(propShortcut.getExtra("envVars")).get("TU_DEBUG"))
        // Normal preset apply keeps the shortcut's existing DXVK version and async flags
        val dxCfgOptimal = KeyValueSet(propShortcut.getExtra("dxwrapperConfig"))
        assertEquals("3.2.1", dxCfgOptimal.get("version"))
        assertEquals("0", dxCfgOptimal.get("async"))
        assertEquals("0", dxCfgOptimal.get("asyncCache"))

        // Explicit component download/try with installedDriverIdOverride switches driver to Turnip_v27.0.0-R3
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = propShortcut,
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            forceOptimalDriver = true,
            hardwareProfileOverride = hw830,
            installedDriversOverride = listOf("Turnip_v27.0.0-R3"),
            installedDxvkOverride = emptyList(),
            installedDriverIdOverride = "Turnip_v27.0.0-R3"
        )
        assertEquals("Turnip_v27.0.0-R3", GraphicsDriverConfigParser.getVersion(propShortcut.getExtra("graphicsDriverConfig")))
        val dxCfgFallback = KeyValueSet(propShortcut.getExtra("dxwrapperConfig"))
        assertEquals("3.2.1", dxCfgFallback.get("version"))
        assertEquals("0", dxCfgFallback.get("async"))
        assertEquals("0", dxCfgFallback.get("asyncCache"))

        // 4. Adreno 650 + Unity -> enforces Sarek/1.10.3 and blocks DXVK 3.1.* even if installed
        val hw650 = PrismHardwareTuning.classifyHardware("Adreno (TM) 650", "OnePlus", 8192L, freqsHetero)
        val hk650 = PrismGamePresets.resolveForSoc(
            preset = hollowKnight,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw650,
            installedDxvkOverride = listOf("3.1-arm64ec-gplasync", "3.1-a6xx", "1.12.0-sarek")
        )
        assertEquals("1.12.0-sarek", hk650.dxvkVersion)
        assertFalse(PrismHardwareTuning.isDxvk31Series(hk650.dxvkVersion))

        // 5. applyPresetToContainer on Adreno 830 with proprietary driver strips TU_DEBUG from BOTH container & returned payload
        val propContainerRoot = tempFolder.newFolder("prop_container_830")
        val propContainer = Container(2).apply {
            setRootDir(propContainerRoot)
            setGraphicsDriverConfig("vulkanVersion=1.3;version=v891.17;maxDeviceMemory=0;gpuName=Device")
            putExtra("nativeFpsLimiterEnabled", "1")
            putExtra("graphicsFpsPreset", "60")
        }
        val returnedResolved = PrismGamePresets.applyPresetToContainer(
            context = null,
            container = propContainer,
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            forceOptimalDriver = false,
            hardwareProfileOverride = hw830
        )
        assertEquals("30", propContainer.getExtra("nativeFpsLimit"))
        assertEquals("", propContainer.getExtra("nativeFpsLimiterEnabled"))
        assertEquals("", propContainer.getExtra("graphicsFpsPreset"))
        assertEquals("", EnvVars(propContainer.envVars).get("TU_DEBUG"))
        assertEquals("", EnvVars(returnedResolved.payload.safeEnvVars).get("TU_DEBUG"))
        // Downstream host callback applying returnedResolved.payload must NEVER re-inject TU_DEBUG=sysmem
        PrismConfigCode.applyToContainer(propContainer, returnedResolved.payload, save = false)
        assertEquals("", EnvVars(propContainer.envVars).get("TU_DEBUG"))
    }

    @Test
    fun verifiedPerGameFixesApplyDllOverridesRegistryPatchesAndAudioDifferentiation() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }

        // 1. Stardew Valley -> merges WINEDLLOVERRIDES=icu=n without clobbering existing overrides
        val (_, sdvShortcut) = newTestShortcut(
            name = "Stardew",
            execPath = "C:\\Games\\Stardew Valley\\Stardew Valley.exe",
            extraLines = listOf("envVars=WINEDLLOVERRIDES=version=n,b")
        )
        PrismGamePresets.applyPresetToShortcut(null, sdvShortcut, byId.getValue("stardew_valley"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals("version=n,b;icu=n", EnvVars(sdvShortcut.getExtra("envVars")).get("WINEDLLOVERRIDES"))

        // 2. Danganronpa 2 -> d3dx9_43 + d3dcompiler_43 native,builtin (audio driver left to device policy)
        val (_, dr2Shortcut) = newTestShortcut("DR2", "C:\\Games\\DR2\\DR2_us.exe")
        PrismGamePresets.applyPresetToShortcut(null, dr2Shortcut, byId.getValue("danganronpa_2"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(
            "d3dx9_43=native,builtin;d3dcompiler_43=native,builtin",
            EnvVars(dr2Shortcut.getExtra("envVars")).get("WINEDLLOVERRIDES")
        )
        assertEquals("", dr2Shortcut.getExtra("audioDriver"))

        // 3. Rain World -> winhttp=native,builtin env + user.reg AppDefaults DllOverrides (idempotent)
        val (rwContainer, rwShortcut) = newTestShortcut("RainWorld", "C:\\Games\\Rain World\\RainWorld.exe")
        val rwWine = File(rwContainer.rootDir, ".wine").apply { mkdirs() }
        val rwUserReg = File(rwWine, "user.reg").apply { writeText("WINE REGISTRY Version 2\n") }
        PrismGamePresets.applyPresetToShortcut(null, rwShortcut, byId.getValue("rain_world"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals("winhttp=native,builtin", EnvVars(rwShortcut.getExtra("envVars")).get("WINEDLLOVERRIDES"))
        val userRegText = rwUserReg.readText()
        assertTrue(userRegText.contains("[Software\\\\Wine\\\\AppDefaults\\\\RainWorld.exe\\\\DllOverrides]"))
        assertTrue(userRegText.contains("\"winhttp\"=\"native,builtin\""))
        // Second apply stays idempotent (no duplicate sections)
        PrismGamePresets.applyPresetToShortcut(null, rwShortcut, byId.getValue("rain_world"), SocTier.SNAPDRAGON_TURNIP)
        assertEquals(1, Regex("""RainWorld\.exe\\\\DllOverrides""").findAll(rwUserReg.readText()).count())

        // 4. Bethesda trilogy (Fallout NV, Fallout 3, Oblivion) -> system.reg Installed Path + LAA + PERF_4_CORES
        val bethesdaCases = listOf(
            Triple("fallout_new_vegas", "D:\\Games\\Fallout New Vegas\\FalloutNV.exe", "FalloutNV"),
            Triple("fallout_3_goty", "C:\\Games\\Fallout 3\\Fallout3.exe", "Fallout3"),
            Triple("oblivion_goty", "D:\\Steam\\Oblivion\\Oblivion.exe", "Oblivion")
        )
        for ((presetId, exePath, subkey) in bethesdaCases) {
            val (c, s) = newTestShortcut(subkey, exePath)
            val wineDir = File(c.rootDir, ".wine").apply { mkdirs() }
            val sysReg = File(wineDir, "system.reg").apply { writeText("WINE REGISTRY Version 2\n") }
            PrismGamePresets.applyPresetToShortcut(null, s, byId.getValue(presetId), SocTier.SNAPDRAGON_TURNIP)
            val regContent = sysReg.readText()
            assertTrue("Missing Bethesda reg section for $presetId", regContent.contains("Bethesda Softworks\\\\$subkey]"))
            assertTrue("Missing Installed Path value for $presetId", regContent.contains("\"Installed Path\"="))
            assertEquals("1", EnvVars(s.getExtra("envVars")).get("WINE_LARGE_ADDRESS_AWARE"))
            assertEquals("", s.getExtra("audioDriver"))
            assertEquals(4, s.getExtra("cpuList").split(",").count { it.isNotBlank() })
        }

        // 4b. Android FileManager POSIX shortcut paths map cleanly via container.drivesIterator() / Z:\ into Bethesda system.reg
        val (posixContainer, posixShortcut) = newTestShortcut("FO3Posix", "/storage/emulated/0/Download/Fallout 3/Fallout3.exe")
        posixContainer.setDrives("D:/storage/emulated/0/DownloadE:/storage/emulated/0")
        val posixWine = File(posixContainer.rootDir, ".wine").apply { mkdirs() }
        val posixSysReg = File(posixWine, "system.reg").apply { writeText("WINE REGISTRY Version 2\n") }
        PrismGamePresets.applyPresetToShortcut(null, posixShortcut, byId.getValue("fallout_3_goty"), SocTier.SNAPDRAGON_TURNIP)
        val posixRegText = posixSysReg.readText()
        assertTrue(posixRegText.contains("Bethesda Softworks\\\\Fallout3]"))
        assertTrue(
            "Expected longest-prefix D: mount mapping in system.reg, got:\n$posixRegText",
            posixRegText.contains("\"Installed Path\"=\"D:\\\\Fallout 3\\\\\"")
        )
        assertEquals(
            "Z:\\custom\\Oblivion\\",
            PrismGamePresets.extractWindowsGameDir(posixContainer, "/custom/Oblivion/Oblivion.exe")
        )
        assertEquals(
            "C:\\Games\\FalloutNV\\",
            PrismGamePresets.extractWindowsGameDir(posixContainer, "/home/xuser/.wine/dosdevices/c:/Games/FalloutNV/FalloutNV.exe")
        )

        // 5. Heroes 3 HotA -> backbuffer + cnc-ddraw + PERF_4_CORES
        val (_, h3Shortcut) = newTestShortcut("H3", "C:\\Games\\H3\\h3hota.exe")
        PrismGamePresets.applyPresetToShortcut(null, h3Shortcut, byId.getValue("heroes3_hota"), SocTier.SNAPDRAGON_TURNIP)
        val h3Dx = KeyValueSet(h3Shortcut.getExtra("dxwrapperConfig"))
        assertEquals("backbuffer", h3Dx.get("OffscreenRenderingMode"))
        assertEquals("cnc-ddraw", h3Dx.get("ddrawrapper"))
        assertEquals("", h3Shortcut.getExtra("audioDriver"))

        // 6. Undertale -> Box64 compatibility flag switches emulator; gamepad controls use policy input defaults
        val (_, utShortcut) = newTestShortcut("Undertale", "C:\\Games\\Undertale\\UNDERTALE.exe")
        val utPreset = byId.getValue("undertale")
        assertTrue(utPreset.fixes.box64Compat)
        PrismGamePresets.applyPresetToShortcut(null, utShortcut, utPreset, SocTier.SNAPDRAGON_TURNIP)
        assertEquals("Box64", utShortcut.getExtra("emulator"))
        assertEquals("4", utShortcut.getExtra("inputType"))
        assertEquals("1", utShortcut.getExtra("exclusiveXInput"))
        assertEquals("", utShortcut.getExtra("audioDriver"))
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
            safeEnvVars = "WINEDLLOVERRIDES=icu=n DXVK_CONFIG=dxvk.numCompilerThreads=2 VKD3D_CONFIG=nodxr",
            controlsProfileKey = PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG
        )
        val encoded = PrismConfigCode.encode(original)
        val decoded = PrismConfigCode.decode(encoded)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.version)
        assertEquals(5, decoded.filterMode)
        assertEquals(PrismGamePresets.CONTROLS_KEY_SOULS_SEKIRO_ARPG, decoded.controlsProfileKey)
        val decEnv = EnvVars(decoded.safeEnvVars)
        assertEquals("icu=n", decEnv.get("WINEDLLOVERRIDES"))
        assertEquals("dxvk.numCompilerThreads=2", decEnv.get("DXVK_CONFIG"))
        assertEquals("nodxr", decEnv.get("VKD3D_CONFIG"))

        // Applying payload merges DXVK_CONFIG & WINEDLLOVERRIDES and NEVER strips user's DXVK_HUD
        val (_, shortcut) = newTestShortcut(
            name = "ConfigCodeTest",
            execPath = "C:\\Games\\Test\\test.exe",
            extraLines = listOf("envVars=DXVK_HUD=fps DXVK_CONFIG=dxgi.maxFrameLatency=1 WINEDLLOVERRIDES=version=n,b")
        )
        PrismConfigCode.applyToShortcut(shortcut, decoded)
        val mergedEnv = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("fps", mergedEnv.get("DXVK_HUD"))
        assertEquals("dxgi.maxFrameLatency=1;dxvk.numCompilerThreads=2", mergedEnv.get("DXVK_CONFIG"))
        assertEquals("version=n,b;icu=n", mergedEnv.get("WINEDLLOVERRIDES"))
    }

    @Test
    fun bundledCatalogUsesSchemaV2WithoutLegacyVersionOrPerformanceFields() {
        val raw = RuntimeEnvironment.getApplication().assets
            .open(PrismGamePresets.ASSET_CATALOG_PATH)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val root = JSONObject(raw)
        assertEquals(2, root.getInt("schemaVersion"))
        val forbidden = setOf(
            "screenSize", "fpsLimit", "dxwrapper", "dxvkVersion", "vkd3dVersion",
            "preferredDxvkChain", "preferredVkd3dChain", "preferProprietaryDriverFallback",
            "fpsLimit", "frameGenRecommended", "fullscreenStretched", "vramTier",
            "cpuAffinityProfile", "emulator", "fexCorePreset", "box64Preset",
            "tuningArchetype", "expertTuning", "evidenceTier", "tipCn",
            "recommendedRuntimePackIds", "recommendedRuntimes", "recommendedRemoteComponentNote",
            "knownFrictionNoteCn", "knownFrictionNoteEn", "startupSelection",
            "displayServer", "renderer", "audioDriver", "extraEnvVars", "execArgs",
            "hideVm", "ffmpegSoftVideo"
        )
        for (arrayName in listOf("presets", "engineBaselines")) {
            val arr = root.getJSONArray(arrayName)
            assertTrue(arr.length() > 0)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "?")
                for (key in forbidden) {
                    assertFalse(
                        "Legacy field '$key' leaked into v2 catalog item '$id' ($arrayName)",
                        obj.has(key)
                    )
                }
                assertTrue(obj.has("workload"))
                assertTrue(obj.has("graphics"))
                assertTrue(obj.has("summaryCn"))
            }
        }
    }

    @Test
    fun splitsDdlcPlusAndSkyrimLeAccuratelyAndKeepsJsonAssetSyncedWithRepoMirror() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }

        // 1. DDLC Original (Ren'Py OpenGL) vs DDLC Plus! (Unity DX11)
        val ddlc = byId.getValue("doki_doki_lc")
        val ddlcPlus = byId.getValue("doki_doki_lc_plus")
        assertEquals(listOf(698780), ddlc.steamAppIds)
        assertEquals(listOf("DDLC.exe"), ddlc.exeNames)
        assertEquals(GraphicsBackend.WINED3D, ddlc.graphics)
        assertFalse(ddlc.isUnity)
        assertNull(ddlc.recommendedControlsKey)

        assertEquals(listOf(1388880), ddlcPlus.steamAppIds)
        assertEquals(listOf("Doki Doki Literature Club Plus.exe"), ddlcPlus.exeNames)
        assertEquals(GraphicsBackend.DXVK, ddlcPlus.graphics)
        assertTrue(ddlcPlus.isUnity)
        assertTrue(ddlcPlus.execArgs.contains("-force-gfx-direct"))
        assertEquals(ControlStyle.DIRECT_TOUCH, ddlcPlus.controlStyle)
        assertNull(ddlcPlus.recommendedControlsKey)

        assertEquals("doki_doki_lc", PrismGamePresets.matchPresets("", "C:\\Games\\DDLC\\DDLC.exe", 698780).first().preset.id)
        assertEquals("doki_doki_lc_plus", PrismGamePresets.matchPresets("", "C:\\Games\\DDLC+\\Doki Doki Literature Club Plus.exe", 1388880).first().preset.id)

        // 2. Skyrim SE (64-bit DX11) vs Skyrim LE (32-bit DX9 + LAA)
        val skyrimSe = byId.getValue("skyrim_se")
        val skyrimLe = byId.getValue("skyrim_le")
        assertEquals(listOf(489830), skyrimSe.steamAppIds)
        assertEquals(listOf("SkyrimSE.exe", "SkyrimSELauncher.exe"), skyrimSe.exeNames)
        assertEquals(GraphicsBackend.DXVK, skyrimSe.graphics)
        assertEquals(PresetWorkload.THREE_D_STANDARD, skyrimSe.workload)

        assertEquals(listOf(72850), skyrimLe.steamAppIds)
        assertEquals(listOf("TESV.exe", "SkyrimLauncher.exe"), skyrimLe.exeNames)
        assertEquals(com.winlator.cmod.ui.report.DxvkProfile.CLASSIC_DX9, skyrimLe.dxvkProfile)
        assertEquals(true, skyrimLe.fixes.largeAddressAware)
        assertEquals("1", EnvVars(PrismGamePresets.resolveForSoc(skyrimLe, SocTier.SNAPDRAGON_TURNIP).extraEnvVars).get("WINE_LARGE_ADDRESS_AWARE"))

        assertEquals("skyrim_se", PrismGamePresets.matchPresets("", "C:\\Games\\SkyrimSE\\SkyrimSE.exe", 489830).first().preset.id)
        assertEquals("skyrim_le", PrismGamePresets.matchPresets("", "C:\\Games\\Skyrim\\TESV.exe", 72850).first().preset.id)

        // 3. Asset JSON matches repo presets/ mirror byte-for-byte
        val assetFile = listOf(
            File("src/main/assets/prism_catalog/prism_game_presets.json"),
            File("app/src/main/assets/prism_catalog/prism_game_presets.json")
        ).firstOrNull { it.isFile }
        val mirrorFile = listOf(
            File("../presets/prism_game_presets.json"),
            File("presets/prism_game_presets.json")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected bundled prism_game_presets.json asset on disk", assetFile)
        assertNotNull("Expected repo presets/prism_game_presets.json mirror on disk", mirrorFile)
        assertEquals(assetFile!!.readText(), mirrorFile!!.readText())
    }

    @Test
    fun flagshipControlsV3BindingsAndLegacyAliasesResolveCleanly() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }

        // 7 Flagship dedicated layouts
        assertEquals(PrismGamePresets.CONTROLS_KEY_SEKIRO_PARRY_3D, byId.getValue("sekiro").recommendedControlsKey)
        assertEquals(PrismGamePresets.CONTROLS_KEY_NINE_SOLS_PARRY_2D, byId.getValue("nine_sols").recommendedControlsKey)
        for (soulsId in listOf("elden_ring", "dark_souls_r", "dark_souls_2_sotfs", "dark_souls_3")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_ELDEN_SOULS_3D, byId.getValue(soulsId).recommendedControlsKey)
        }
        assertEquals(PrismGamePresets.CONTROLS_KEY_HOLLOW_KNIGHT_2D, byId.getValue("hollow_knight").recommendedControlsKey)
        assertEquals(PrismGamePresets.CONTROLS_KEY_HOLLOW_KNIGHT_2D, byId.getValue("hollow_knight_silksong").recommendedControlsKey)
        assertEquals(PrismGamePresets.CONTROLS_KEY_BLACK_MYTH_WUKONG_3D, byId.getValue("black_myth_wukong").recommendedControlsKey)
        for (dmcId in listOf("devil_may_cry_5", "devil_may_cry_4_se", "dmc_hd_collection")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_DMC_COMBO_3D, byId.getValue(dmcId).recommendedControlsKey)
        }
        assertEquals(ControlStyle.GAMEPAD, byId.getValue("cyberpunk_2077").controlStyle)
        assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, byId.getValue("cyberpunk_2077").recommendedControlsKey)

        // Action roguelikes / isometric action get the dedicated face-button gamepad layout
        for (rogueId in listOf("hades", "hades_2", "warm_snow", "realm_of_ink", "realm_of_taiwu", "grim_dawn", "signalis", "core_keeper")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_ROGUELIKE_GAMEPAD, byId.getValue(rogueId).recommendedControlsKey)
        }

        // Minimal archetypes + twin-stick exception
        for (tsId in listOf("enter_the_gungeon", "isaac_repentance", "hotline_miami", "brotato", "noita")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_TWINSTICK_SHOOTER, byId.getValue(tsId).recommendedControlsKey)
        }
        for (p2dId in listOf("celeste", "dead_cells", "ori_wotw", "blasphemous", "vampire_survivors", "touhou_shmup")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_PLATFORM_2D_MINIMAL, byId.getValue(p2dId).recommendedControlsKey)
        }
        for (a3dId in listOf("witcher_3", "nier_automata", "god_of_war", "persona_5_royal")) {
            assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, byId.getValue(a3dId).recommendedControlsKey)
        }

        // Legacy v2 controls key aliases normalize cleanly to v3 canonical keys
        assertEquals(PrismGamePresets.CONTROLS_KEY_SEKIRO_PARRY_3D, PrismGamePresets.normalizeControlsProfileKey("souls_sekiro_arpg"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_NINE_SOLS_PARRY_2D, PrismGamePresets.normalizeControlsProfileKey("parry_2d_nine_sols"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_PLATFORM_2D_MINIMAL, PrismGamePresets.normalizeControlsProfileKey("metroidvania_2d"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, PrismGamePresets.normalizeControlsProfileKey("hack_slash_3d"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_TWINSTICK_SHOOTER, PrismGamePresets.normalizeControlsProfileKey("isometric_action_shmup"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, PrismGamePresets.normalizeControlsProfileKey("standard_gamepad"))
        assertEquals("只狼：影逝二度", PrismGamePresets.controlsProfileLabelForKey("souls_sekiro_arpg"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_ROGUELIKE_GAMEPAD, PrismGamePresets.normalizeControlsProfileKey("action_roguelike_gamepad"))
        assertEquals(12, PrismGamePresets.VALID_CONTROLS_PROFILE_KEYS.size)

        // Remote JSON using a legacy key normalizes transparently
        val legacyParsed = PrismGamePresets.parseRemoteCatalogJson(
            """
            {"schemaVersion":2,"presets":[{"id":"legacy_alias_test","titleCn":"旧键测试","titleEn":"Legacy Test","category":"3d","workload":"3d_standard","graphics":"dxvk","exeNames":["Legacy.exe"],"recommendedControlsKey":"hack_slash_3d","summaryCn":"测试"}]}
            """.trimIndent()
        )
        assertEquals(1, legacyParsed.size)
        assertEquals(PrismGamePresets.CONTROLS_KEY_ACTION_3D_MINIMAL, legacyParsed.first().recommendedControlsKey)
    }

    @Test
    fun realDesktopShortcutApplyPresetPersistsAllSettingsAndRestoresOnReset() {
        val app = RuntimeEnvironment.getApplication()
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }
        val eldenRing = byId.getValue("elden_ring")
        val danganronpa2 = byId.getValue("danganronpa_2")
        val hollowKnight = byId.getValue("hollow_knight")
        val sekiro = byId.getValue("sekiro")

        val profilesDir = InputControlsManager.getProfilesDir(app).apply { mkdirs() }
        val customProfileFile = File(profilesDir, "controls-200.icp")

        val freqsOryon = intArrayOf(3532800, 3532800, 3532800, 3532800, 3532800, 3532800, 4320000, 4320000)
        val hw830_16g = PrismHardwareTuning.classifyHardware("Adreno (TM) 830", "OnePlus", 16384L, freqsOryon)
        val hwMali_12g = PrismHardwareTuning.classifyHardware("Mali-G720", "MediaTek", 12288L, freqsOryon)

        fun createRealDesktopShortcut(
            containerName: String,
            name: String,
            execPath: String,
            extras: List<String>
        ): Pair<Container, File> {
            val root = tempFolder.newFolder("${containerName}_${System.nanoTime()}")
            val container = Container(10).apply {
                setRootDir(root)
                setName(containerName)
                setScreenSize("1280x720")
                setGraphicsDriver("freedreno")
                setGraphicsDriverConfig("vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device")
                setDXWrapper("dxvk")
                setDXWrapperConfig("version=2.4.1-arm64ec-gplasync,async=1,asyncCache=1,framerate=60,vkd3dVersion=None,maxFrameLatency=0")
                setEmulator("FEXCore")
                setAudioDriver("alsa-oboe")
            }
            val desktopDir = container.desktopDir.apply { mkdirs() }
            val desktopFile = File(desktopDir, "$name.desktop")
            desktopFile.writeText(buildString {
                appendLine("[Desktop Entry]")
                appendLine("Name=$name")
                appendLine("Exec=$execPath")
                appendLine()
                appendLine("[Extra Data]")
                extras.forEach { appendLine(it) }
            })
            return container to desktopFile
        }

        try {
            val expectedEldenCtrlId = InputControlsManager(app)
                .resolveProfileIdByKey(PrismGamePresets.CONTROLS_KEY_ELDEN_SOULS_3D)
            assertTrue("Expected bundled elden_souls_3d profile ID > 0", expectedEldenCtrlId > 0)
            assertFalse("Expected elden_souls_3d ID to differ from initial built-in 102", expectedEldenCtrlId == 102)
            customProfileFile.writeText("""{"id":200,"name":"User Custom Pad","cursorSpeed":1,"elements":[]}""")

            // 1. Real desktopDir Shortcut triggering preserveGameSettings() -> applyPresetToShortcut(forceOptimalDriver=false)
            val (container, desktopFile) = createRealDesktopShortcut(
                containerName = "real_elden",
                name = "EldenRing",
                execPath = "C:\\Games\\EldenRing\\eldenring.exe",
                extras = listOf(
                    "graphicsDriver=freedreno",
                    "graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device",
                    "dxwrapper=dxvk",
                    "dxwrapperConfig=version=2.4.1-arm64ec-gplasync,async=1,asyncCache=1,framerate=60,vkd3dVersion=None,maxFrameLatency=0",
                    "audioDriver=alsa-oboe",
                    "controlsProfile=102",
                    "envVars=TU_DEBUG=deck_emu MY_KEEP=1",
                    "nativeFpsLimit=60",
                    "execArgs=-existing"
                )
            )
            val shortcut = Shortcut(container, desktopFile)
            PrismGamePresets.applyPresetToShortcut(
                context = app,
                shortcut = shortcut,
                preset = eldenRing,
                requestedTier = SocTier.AUTO,
                forceOptimalDriver = false,
                hardwareProfileOverride = hw830_16g,
                installedDriversOverride = listOf("turnip27.0.0", "Mesa Turnip Driver v27.0.0 - Revision 3"),
                installedDxvkOverride = listOf("2.4.1-arm64ec-gplasync", "dxvk-2.7.1-arm64ec-gplasync-fix-leegao"),
                installedVkd3dOverride = listOf("3.0.1-Gamesir")
            )

            // Reload from disk to verify real persistence
            val reloaded = Shortcut(container, desktopFile)
            val gfx = GraphicsDriverConfigParser.parseGraphicsDriverConfig(reloaded.getExtra("graphicsDriverConfig"))
            assertEquals("turnip27.0.0", gfx["version"])
            assertEquals("8192", gfx["maxDeviceMemory"])
            assertEquals("dxvk+vkd3d", reloaded.getExtra("dxwrapper"))
            val dxCfg = KeyValueSet(reloaded.getExtra("dxwrapperConfig"))
            assertEquals("2.4.1-arm64ec-gplasync", dxCfg.get("version"))
            assertEquals("1", dxCfg.get("async"))
            assertEquals("1", dxCfg.get("asyncCache"))
            assertEquals("None", dxCfg.get("vkd3dVersion"))
            assertEquals("12_1", dxCfg.get("vkd3dLevel"))
            assertEquals("1", dxCfg.get("maxFrameLatency"))
            assertEquals("30", dxCfg.get("framerate"))
            assertEquals("30", reloaded.getExtra("nativeFpsLimit"))
            assertEquals(expectedEldenCtrlId.toString(), reloaded.getExtra("controlsProfile"))
            val env = EnvVars(reloaded.getExtra("envVars"))
            assertEquals("deck_emu,sysmem", env.get("TU_DEBUG"))
            assertEquals("1", env.get("FEX_HIDEHYPERVISORBIT"))
            assertTrue(env.get("VKD3D_CONFIG").contains("nodxr"))
            assertTrue(env.get("DXVK_CONFIG").isNotBlank())
            assertEquals("1", env.get("MY_KEEP"))
            assertTrue(isVmFingerprintHidden(reloaded.getExtra("envVars")))
            assertTrue(isVmFingerprintHidden("FEX_HIDEHYPERVISORBIT=1"))
            assertFalse(isVmFingerprintHidden("TU_DEBUG=deck_emu"))

            // Reset via clearPresetBinding() -> reload from disk -> 100% exact restore!
            assertTrue(PrismGamePresets.clearPresetBinding(reloaded))
            val restored = Shortcut(container, desktopFile)
            val restoredGfx = GraphicsDriverConfigParser.parseGraphicsDriverConfig(restored.getExtra("graphicsDriverConfig"))
            assertEquals("turnip27.0.0", restoredGfx["version"])
            assertEquals("4096", restoredGfx["maxDeviceMemory"])
            assertEquals("dxvk", restored.getExtra("dxwrapper"))
            val restoredDx = KeyValueSet(restored.getExtra("dxwrapperConfig"))
            assertEquals("2.4.1-arm64ec-gplasync", restoredDx.get("version"))
            assertEquals("60", restoredDx.get("framerate"))
            assertEquals("60", restored.getExtra("nativeFpsLimit"))
            assertEquals("alsa-oboe", restored.getExtra("audioDriver"))
            assertEquals("102", restored.getExtra("controlsProfile"))
            assertEquals("deck_emu", EnvVars(restored.getExtra("envVars")).get("TU_DEBUG"))
            assertEquals("", EnvVars(restored.getExtra("envVars")).get("FEX_HIDEHYPERVISORBIT"))
            assertEquals("-existing", restored.getExtra("execArgs"))
            assertEquals("", restored.getExtra(PrismGamePresets.EXTRA_PRESET_ID))

            // 2. Real shortcut apply keeps pre-existing audioDriver AND direct-touch clears built-in controlsProfile=102
            val (dr2Container, dr2File) = createRealDesktopShortcut(
                containerName = "real_dr2",
                name = "DR2",
                execPath = "C:\\Games\\DR2\\DR2_us.exe",
                extras = listOf(
                    "audioDriver=alsa-oboe",
                    "controlsProfile=102",
                    "graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device"
                )
            )
            val dr2Shortcut = Shortcut(dr2Container, dr2File)
            PrismGamePresets.applyPresetToShortcut(
                context = app,
                shortcut = dr2Shortcut,
                preset = danganronpa2,
                requestedTier = SocTier.AUTO,
                hardwareProfileOverride = hw830_16g
            )
            val dr2Reloaded = Shortcut(dr2Container, dr2File)
            assertEquals("alsa-oboe", dr2Reloaded.getExtra("audioDriver"))
            assertEquals("", dr2Reloaded.getExtra("controlsProfile"))
            assertEquals("1", dr2Reloaded.getExtra("simTouchScreen"))
            assertTrue(PrismGamePresets.clearPresetBinding(dr2Reloaded))
            val dr2Restored = Shortcut(dr2Container, dr2File)
            assertEquals("alsa-oboe", dr2Restored.getExtra("audioDriver"))
            assertEquals("102", dr2Restored.getExtra("controlsProfile"))

            // 3. User-created custom controls profile (id=200) is NEVER overwritten or cleared
            val (customCtrlContainer, customCtrlFile) = createRealDesktopShortcut(
                containerName = "custom_ctrl",
                name = "CustomCtrl",
                execPath = "C:\\Games\\DR2\\DR2_us.exe",
                extras = listOf("controlsProfile=200")
            )
            val customCtrlShortcut = Shortcut(customCtrlContainer, customCtrlFile)
            PrismGamePresets.applyPresetToShortcut(app, customCtrlShortcut, eldenRing, SocTier.AUTO, hardwareProfileOverride = hw830_16g)
            assertEquals("200", Shortcut(customCtrlContainer, customCtrlFile).getExtra("controlsProfile"))
            PrismGamePresets.applyPresetToShortcut(app, customCtrlShortcut, danganronpa2, SocTier.AUTO, hardwareProfileOverride = hw830_16g)
            assertEquals("200", Shortcut(customCtrlContainer, customCtrlFile).getExtra("controlsProfile"))

            // 4. Normal preset apply does NOT automatically switch the user's installed DXVK version
            val (hkContainer, hkFile) = createRealDesktopShortcut(
                containerName = "unity_31",
                name = "HollowKnight",
                execPath = "C:\\Games\\HK\\hollow_knight.exe",
                extras = listOf(
                    "dxwrapperConfig=version=3.1-arm64ec-gplasync,async=1,asyncCache=1,framerate=60",
                    "graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device"
                )
            )
            val hkShortcut = Shortcut(hkContainer, hkFile)
            PrismGamePresets.applyPresetToShortcut(
                context = app,
                shortcut = hkShortcut,
                preset = hollowKnight,
                requestedTier = SocTier.AUTO,
                forceOptimalDriver = false,
                hardwareProfileOverride = hw830_16g,
                installedDxvkOverride = emptyList()
            )
            val hkReloaded = Shortcut(hkContainer, hkFile)
            val hkDx = KeyValueSet(hkReloaded.getExtra("dxwrapperConfig"))
            assertEquals("3.1-arm64ec-gplasync", hkDx.get("version"))
            assertEquals("1", hkDx.get("async"))
            assertEquals("1", hkDx.get("asyncCache"))
            assertTrue(hkReloaded.getExtra("execArgs").contains("-force-gfx-direct"))

            // 5. Mali / Dimensity keeps the existing driver/component versions and updates VRAM
            val (maliContainer, maliFile) = createRealDesktopShortcut(
                containerName = "mali_switch",
                name = "EldenMali",
                execPath = "C:\\Games\\EldenRing\\eldenring.exe",
                extras = listOf(
                    "graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device",
                    "dxwrapperConfig=version=2.4.1-gplasync,async=1,asyncCache=1,framerate=60"
                )
            )
            val maliShortcut = Shortcut(maliContainer, maliFile)
            PrismGamePresets.applyPresetToShortcut(
                context = app,
                shortcut = maliShortcut,
                preset = eldenRing,
                requestedTier = SocTier.AUTO,
                forceOptimalDriver = false,
                hardwareProfileOverride = hwMali_12g
            )
            val maliReloaded = Shortcut(maliContainer, maliFile)
            val maliGfx = GraphicsDriverConfigParser.parseGraphicsDriverConfig(maliReloaded.getExtra("graphicsDriverConfig"))
            assertEquals("turnip27.0.0", maliGfx["version"])
            assertEquals("6144", maliGfx["maxDeviceMemory"])
            assertEquals("dxvk", maliReloaded.getExtra("dxwrapper"))
            assertEquals("2.4.1-gplasync", KeyValueSet(maliReloaded.getExtra("dxwrapperConfig")).get("version"))
            assertEquals("None", KeyValueSet(maliReloaded.getExtra("dxwrapperConfig")).get("vkd3dVersion"))
            assertEquals("", EnvVars(maliReloaded.getExtra("envVars")).get("TU_DEBUG"))

            // 6. User-pinned TU_AUTOTUNE_ALGO=profiled prevents TU_DEBUG=sysmem injection; explicit quick-install overrides always win
            val (autoContainer, autoFile) = createRealDesktopShortcut(
                containerName = "autotune_override",
                name = "SekiroAuto",
                execPath = "C:\\Games\\Sekiro\\sekiro.exe",
                extras = listOf(
                    "envVars=TU_AUTOTUNE_ALGO=profiled",
                    "graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;maxDeviceMemory=4096;gpuName=Device"
                )
            )
            val autoShortcut = Shortcut(autoContainer, autoFile)
            PrismGamePresets.applyPresetToShortcut(
                context = app,
                shortcut = autoShortcut,
                preset = sekiro,
                requestedTier = SocTier.AUTO,
                forceOptimalDriver = true,
                hardwareProfileOverride = hw830_16g,
                installedDriversOverride = emptyList(),
                installedDxvkOverride = emptyList(),
                installedDriverIdOverride = "Turnip_JustInstalled_R3",
                installedDxvkVersionOverride = "dxvk-2.7.1-just-installed-gplasync"
            )
            val autoReloaded = Shortcut(autoContainer, autoFile)
            assertEquals("", EnvVars(autoReloaded.getExtra("envVars")).get("TU_DEBUG"))
            assertEquals("profiled", EnvVars(autoReloaded.getExtra("envVars")).get("TU_AUTOTUNE_ALGO"))
            assertEquals("Turnip_JustInstalled_R3", GraphicsDriverConfigParser.getVersion(autoReloaded.getExtra("graphicsDriverConfig")))
            val autoDx = KeyValueSet(autoReloaded.getExtra("dxwrapperConfig"))
            assertEquals("dxvk-2.7.1-just-installed-gplasync", autoDx.get("version"))
            assertEquals("1", autoDx.get("async"))
            assertEquals("1", autoDx.get("asyncCache"))
        } finally {
            customProfileFile.delete()
        }
    }

    @Test
    fun applyingPresetPreservesUserSelectedDriverAndDxvkAcrossLegacySnapshotAndSanitizesRetiredDxvk() {
        val byId = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }
        val dmc4se = byId.getValue("devil_may_cry_4_se")

        val legacySnapshot = JSONObject().apply {
            put("v", 1)
            put("extras", JSONObject().apply {
                put("dxwrapperConfig", "version=2.3.1,framerate=60,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=Device,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl")
                put("graphicsDriverConfig", "vulkanVersion=1.3;version=turnip27.0.0;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device")
            })
        }
        val (_, shortcut) = newTestShortcut(
            name = "DMC4Snapshot",
            execPath = "C:\\Games\\DMC4\\DevilMayCry4SpecialEdition.exe",
            extraLines = listOf(
                "prismPresetId=devil_may_cry_4_se",
                "prismPresetSnapshot=" + legacySnapshot.toString(),
                "graphicsDriverConfig=vulkanVersion=1.3;version=Turnip_v27.0.0-R4;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device",
                "dxwrapperConfig=version=3.2.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=Device,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"
            )
        )

        // Re-applying a preset must not restore stale snapshot versions over the user's current choices.
        PrismGamePresets.applyPresetToShortcut(null, shortcut, dmc4se, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals(
            "Turnip_v27.0.0-R4",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals("3.2.1", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))

        // Resetting the preset sanitizes the legacy snapshot's retired/uninstalled DXVK 2.3.1 instead of selecting it.
        PrismGamePresets.clearPresetBinding(shortcut, null)
        val resetDx = KeyValueSet(shortcut.getExtra("dxwrapperConfig"))
        assertEquals(DefaultVersion.DXVK, resetDx.get("version"))
        assertFalse(resetDx.get("version") == "2.3.1")

        // Explicit quick-install overrides still win when the user deliberately downloads/applies components.
        val resolved = PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = dmc4se,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE,
            forceOptimalDriver = true,
            installedDriverIdOverride = "Turnip_v27.0.0-R3",
            installedDxvkVersionOverride = "2.7.1-arm64ec-gplasync-fix-leegao"
        )
        assertEquals(
            "Turnip_v27.0.0-R3",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", resolved.dxvkVersion)
    }

    @Test
    fun retiredDxvk231VariantsAreRecognizedAndSanitizedUnlessLocallyInstalled() {
        assertTrue(PrismRetiredComponents.isRetiredDxvkVersion("2.3.1"))
        assertTrue(PrismRetiredComponents.isRetiredDxvkVersion("2.3.1-gplasync"))
        assertTrue(PrismRetiredComponents.isRetiredDxvkVersion("2.3.1-arm64ec-gplasync"))
        assertTrue(PrismRetiredComponents.isRetiredDxvkVersion("dxvk-2.3.1-gplasync.wcp"))
        assertFalse(PrismRetiredComponents.isRetiredDxvkVersion("2.3.10-gplasync"))
        assertFalse(PrismRetiredComponents.isRetiredDxvkVersion("2.4.1-arm64ec-gplasync"))
        assertTrue(PrismRetiredComponents.isRetiredVkd3dVersion("2.14.1"))
        assertTrue(PrismRetiredComponents.isRetiredVkd3dVersion("2.14.1-arm64ec"))
        assertFalse(PrismRetiredComponents.isRetiredVkd3dVersion("3.2"))

        // Without a locally installed copy, every retired variant migrates to the bundled fallback.
        val sanitized = PrismRetiredComponents.sanitizeDxWrapperConfig(
            null,
            "version=2.3.1-gplasync,async=1,asyncCache=1,framerate=60,vkd3dVersion=2.14.1-arm64ec"
        )
        val cfg = KeyValueSet(sanitized)
        assertEquals(DefaultVersion.DXVK, cfg.get("version"))
        assertEquals("0", cfg.get("async"))
        assertEquals("0", cfg.get("asyncCache"))
        assertEquals("3.2", cfg.get("vkd3dVersion"))
    }

    @Test
    fun installedRecommendedComponentTagDefaultsSelectedWhenShortcutAlreadyUsesRecommendedVersions() {
        val dmc4se = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }.getValue("devil_may_cry_4_se")
        val freqs = intArrayOf(2035200, 2035200, 2035200, 2803200, 2803200, 3187200, 3187200, 3187200)
        val hw = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "Xiaomi", 12288L, freqs)
        val installedDrivers = listOf("Turnip_v27.0.0-R4")
        val (_, shortcut) = newTestShortcut("DMC4RecommendedApplied", "C:\\Games\\DMC4\\DevilMayCry4SpecialEdition.exe")
        val recommended = PrismGamePresets.resolveForSoc(
            preset = dmc4se,
            requestedTier = SocTier.AUTO,
            context = null,
            hardwareProfileOverride = hw,
            installedDriversOverride = installedDrivers,
            installedDxvkOverride = emptyList()
        )
        assertFalse(recommended.isUsingRecommendedComponents(PrismGamePresets.readShortcutComponentVersions(shortcut)))

        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = dmc4se,
            requestedTier = SocTier.AUTO,
            forceOptimalDriver = true,
            hardwareProfileOverride = hw,
            installedDriversOverride = installedDrivers,
            installedDxvkOverride = emptyList(),
            installedDriverIdOverride = recommended.optimalDriverVersionOverride(),
            installedDxvkVersionOverride = recommended.optimalDxvkVersionOverride(),
            installedVkd3dVersionOverride = recommended.optimalVkd3dVersionOverride()
        )
        val current = PrismGamePresets.readShortcutComponentVersions(shortcut)
        assertTrue(recommended.isUsingRecommendedComponents(current))
        assertFalse(
            recommended.isUsingRecommendedComponents(current.copy(dxvkVersion = "2.4.1-arm64ec-gplasync"))
        )
        assertFalse(
            recommended.isUsingRecommendedComponents(current.copy(driverVersion = "Turnip_v26.3.0-R6"))
        )
    }

    @Test
    fun installedRecommendedComponentTagOnlySwitchesVersionsWhenExplicitlyApplied() {
        val dmc4se = PrismGamePresets.BUILTIN_PRESETS.associateBy { it.id }.getValue("devil_may_cry_4_se")
        val freqs = intArrayOf(2035200, 2035200, 2035200, 2803200, 2803200, 3187200, 3187200, 3187200)
        val hw = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "Xiaomi", 12288L, freqs)
        val installedDrivers = listOf("Turnip_v27.0.0-R4")

        val (_, shortcut) = newTestShortcut(
            name = "DMC4ComponentTag",
            execPath = "C:\\Games\\DMC4\\DevilMayCry4SpecialEdition.exe",
            extraLines = listOf(
                "graphicsDriverConfig=vulkanVersion=1.3;version=Turnip_v26.3.0-R6;blacklistedExtensions=;maxDeviceMemory=4096;presentMode=fifo;gpuName=Device",
                "dxwrapperConfig=version=2.7.1-arm64ec-gplasync-fix-leegao,framerate=60,async=1,asyncCache=1,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=Device,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"
            )
        )

        // Tag availability: all recommended components are installed; default apply keeps current versions.
        val recommended = PrismGamePresets.resolveForSoc(
            preset = dmc4se,
            requestedTier = SocTier.AUTO,
            context = null,
            hardwareProfileOverride = hw,
            installedDriversOverride = installedDrivers,
            installedDxvkOverride = emptyList()
        )
        assertTrue(recommended.hasInstalledRecommendedComponents())
        assertTrue(recommended.isRecommendedComponentSwitchAvailable())
        val labels = recommended.recommendedComponentLabels("System Vulkan")
        assertTrue(labels.any { it.contains("Turnip_v27.0.0-R4") })
        assertTrue(labels.any { it.startsWith("DXVK ") })
        assertEquals("Turnip_v27.0.0-R4", recommended.optimalDriverVersionOverride())
        assertNotNull(recommended.optimalDxvkVersionOverride())
        assertNull(recommended.optimalVkd3dVersionOverride())

        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = dmc4se,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw,
            installedDriversOverride = installedDrivers,
            installedDxvkOverride = emptyList()
        )
        assertEquals(
            "Turnip_v26.3.0-R6",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals(
            "2.7.1-arm64ec-gplasync-fix-leegao",
            KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version")
        )

        // Selecting the tag passes the optimal overrides explicitly and switches the versions.
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = dmc4se,
            requestedTier = SocTier.AUTO,
            forceOptimalDriver = true,
            hardwareProfileOverride = hw,
            installedDriversOverride = installedDrivers,
            installedDxvkOverride = emptyList(),
            installedDriverIdOverride = recommended.optimalDriverVersionOverride(),
            installedDxvkVersionOverride = recommended.optimalDxvkVersionOverride(),
            installedVkd3dVersionOverride = recommended.optimalVkd3dVersionOverride()
        )
        assertEquals(
            "Turnip_v27.0.0-R4",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals(
            recommended.optimalDxvkVersionOverride(),
            KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version")
        )
    }

    @Test
    fun softwareVideoDecodeDefaultsOnlyForVnRetroAndKnownVideoIssues() {
        val byId = (PrismGamePresets.BUILTIN_PRESETS + PrismGamePresets.getEngineBaselines(null)).associateBy { it.id }

        val removedDefaultIds = listOf(
            "nier_automata", "persona_5_royal", "yakuza_0",
            "nier_replicant", "god_of_war", "resident_evil_hd", "yakuza_kiwami"
        )
        for (id in removedDefaultIds) {
            assertFalse("$id should use normal hardware video decoding by default", byId.getValue(id).fixes.softVideoDecode)
        }

        val keptDefaultIds = listOf(
            "grisaia_fruit",
            "engine_galgame_vn_baseline",
            "engine_classic_ddraw_baseline",
            "engine_classic_dx9_baseline",
            "engine_nwjs_rpgmaker_baseline",
            "bloodstained_rotn",
            "devil_may_cry_4_se",
            "dmc_hd_collection"
        )
        for (id in keptDefaultIds) {
            assertTrue("$id has known OP/WMV/bk2 or VN/retro video issue", byId.getValue(id).fixes.softVideoDecode)
        }

        // A removed 3D preset no longer forces software decoding when applied to a fresh shortcut.
        val (_, nierShortcut) = newTestShortcut("NieR", "C:\\Games\\NieR\\NieRAutomata.exe")
        PrismGamePresets.applyPresetToShortcut(null, nierShortcut, byId.getValue("nier_automata"), SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("", nierShortcut.getExtra("builtinDecoder"))
        assertEquals("", nierShortcut.getExtra("softwareDecoding"))

        // A known WMV-cutscene title still applies FFmpeg software decoding.
        val (_, dmcShortcut) = newTestShortcut("DMC4", "C:\\Games\\DMC4\\DMC4SE.exe")
        val dmcResolved = PrismGamePresets.applyPresetToShortcut(null, dmcShortcut, byId.getValue("devil_may_cry_4_se"), SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("ffmpeg", dmcShortcut.getExtra("builtinDecoder"))
        assertEquals("1", dmcShortcut.getExtra("softwareDecoding"))
        assertEquals("fifo", dmcResolved.payload.presentMode)
        assertEquals("fifo", dmcShortcut.getRendererPresentMode())
        val dmcGfx = GraphicsDriverConfigParser.parseGraphicsDriverConfig(
            dmcShortcut.getExtra("graphicsDriverConfig", dmcShortcut.container.graphicsDriverConfig)
        )
        assertEquals("mailbox", dmcGfx["presentMode"])
    }
}
