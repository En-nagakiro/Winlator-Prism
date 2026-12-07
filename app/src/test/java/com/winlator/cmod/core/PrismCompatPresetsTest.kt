package com.winlator.cmod.core

import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.ui.report.ControlStyle
import com.winlator.cmod.ui.report.MatchReason
import com.winlator.cmod.ui.report.PresetCategory
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [AudioDriverMigrationTest.GpuShadow::class])
class PrismCompatPresetsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newTestShortcut(
        name: String = "TestGame",
        execPath: String = "C:\\Games\\TestGame\\Game.exe",
        extraLines: List<String> = emptyList()
    ): Pair<Container, Shortcut> {
        val root = tempFolder.newFolder("container_${System.nanoTime()}")
        val container = Container(1).apply { setRootDir(root) }
        val desktop = File(root, "$name.desktop")
        val content = buildString {
            append("[Desktop Entry]\n")
            append("Name=").append(name).append('\n')
            append("Exec=").append(execPath).append('\n')
            if (extraLines.isNotEmpty()) {
                append("\n[Extra Data]\n")
                for (line in extraLines) append(line).append('\n')
            }
        }
        desktop.writeText(content)
        return container to Shortcut(container, desktop)
    }

    // -------------------------------------------------------------------------
    // 1. Preset Catalog Integrity
    // -------------------------------------------------------------------------

    @Test
    fun builtinCatalogHasHundredPlusValidEntriesAcrossAllCategories() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertTrue("Expected at least 100 curated presets, got ${catalog.size}", catalog.size >= 100)

        val validDxWrappers = setOf("dxvk", "dxvk+vkd3d", "wined3d")
        val validDdrawWrappers = setOf("none", "cnc-ddraw")
        val validEmulators = setOf("FEXCore", "Box64")
        val validRenderers = setOf("Vulkan", "DisplayX", "EGL")
        val validFexPresets = setOf(
            FEXCorePreset.STABILITY,
            FEXCorePreset.COMPATIBILITY,
            FEXCorePreset.INTERMEDIATE,
            FEXCorePreset.PERFORMANCE,
            FEXCorePreset.EXTREME
        )
        val validBox64Presets = setOf(
            Box64Preset.STABILITY,
            Box64Preset.COMPATIBILITY,
            Box64Preset.INTERMEDIATE,
            Box64Preset.PERFORMANCE
        )

        val ids = HashSet<String>()
        val steamAppIds = HashSet<Int>()
        for (preset in catalog) {
            assertTrue("Blank preset id", preset.id.isNotBlank())
            assertTrue("Duplicate preset id: ${preset.id}", ids.add(preset.id))
            assertTrue("Blank Chinese title for ${preset.id}", preset.titleCn.isNotBlank())
            assertTrue("Blank English title for ${preset.id}", preset.titleEn.isNotBlank())
            assertTrue("Blank Chinese tip for ${preset.id}", preset.tipCn.isNotBlank())
            assertTrue("Empty exeNames for ${preset.id}", preset.exeNames.isNotEmpty())
            for (exe in preset.exeNames) {
                assertTrue("Blank exeName in ${preset.id}", exe.isNotBlank())
                assertTrue(
                    "exeName '$exe' in ${preset.id} must end with .exe",
                    exe.endsWith(".exe", ignoreCase = true)
                )
            }
            for (alias in preset.aliases) {
                assertTrue("Blank alias in ${preset.id}", alias.isNotBlank())
            }
            for (appId in preset.steamAppIds) {
                assertTrue("Non-positive steamAppId $appId in ${preset.id}", appId > 0)
                assertTrue("Duplicate steamAppId $appId in ${preset.id}", steamAppIds.add(appId))
            }
            assertTrue(
                "Invalid screenSize ${preset.screenSize} for ${preset.id}",
                preset.screenSize.matches(Regex("""\d{3,4}x\d{3,4}"""))
            )
            assertTrue(
                "Invalid fpsLimit ${preset.fpsLimit} for ${preset.id}",
                preset.fpsLimit in 0..120
            )
            assertTrue(
                "Invalid displayServer ${preset.displayServer} for ${preset.id}",
                preset.displayServer == "native"
            )
            assertTrue(
                "Invalid renderer ${preset.renderer} for ${preset.id}",
                preset.renderer in validRenderers
            )
            assertTrue(
                "Invalid dxwrapper ${preset.dxwrapper} for ${preset.id}",
                preset.dxwrapper in validDxWrappers
            )
            if (preset.dxwrapper == "wined3d") {
                assertTrue(
                    "wined3d preset ${preset.id} should have blank dxvkVersion",
                    preset.dxvkVersion.isBlank()
                )
            } else {
                assertTrue(
                    "dxvk preset ${preset.id} must specify dxvkVersion",
                    preset.dxvkVersion.isNotBlank()
                )
            }
            if (preset.dxwrapper == "dxvk+vkd3d") {
                assertFalse(
                    "dxvk+vkd3d preset ${preset.id} must specify vkd3dVersion",
                    preset.vkd3dVersion.equals("None", ignoreCase = true) || preset.vkd3dVersion.isBlank()
                )
            }
            assertTrue(
                "Invalid ddrawWrapper ${preset.ddrawWrapper} for ${preset.id}",
                preset.ddrawWrapper in validDdrawWrappers
            )
            assertTrue(
                "Invalid emulator ${preset.emulator} for ${preset.id}",
                preset.emulator in validEmulators
            )
            assertTrue(
                "Invalid fexCorePreset ${preset.fexCorePreset} for ${preset.id}",
                preset.fexCorePreset in validFexPresets
            )
            assertTrue(
                "Invalid box64Preset ${preset.box64Preset} for ${preset.id}",
                preset.box64Preset in validBox64Presets
            )
            if (preset.isUnity) {
                assertTrue(
                    "Unity preset ${preset.id} should include -force-gfx-direct",
                    preset.execArgs.contains("-force-gfx-direct", ignoreCase = true)
                )
            }
        }

        for (category in PresetCategory.entries) {
            val count = catalog.count { it.category == category }
            assertTrue("Category $category should have >= 20 games, found $count", count >= 20)
        }
    }

    // -------------------------------------------------------------------------
    // 2. Fuzzy Matching & Search (Chinese, English, .exe, Folder, Steam AppID)
    // -------------------------------------------------------------------------

    @Test
    fun matchesPresetsByAppIdExeChineseAliasAndFolder() {
        val byAppId = PrismGamePresets.matchPresets("Unknown Name", "C:\\x\\run.exe", steamAppId = 367520)
        assertTrue(byAppId.isNotEmpty())
        assertEquals("hollow_knight", byAppId.first().preset.id)
        assertEquals(MatchReason.STEAM_APP_ID, byAppId.first().reason)

        val byExe = PrismGamePresets.matchPresets("My Strategy", "D:\\Games\\S11\\San11PK.exe")
        assertTrue(byExe.isNotEmpty())
        assertEquals("san11_pk", byExe.first().preset.id)
        assertEquals(MatchReason.EXE_NAME, byExe.first().reason)

        val byChineseAlias = PrismGamePresets.matchPresets("老头环", null)
        assertTrue(byChineseAlias.isNotEmpty())
        assertEquals("elden_ring", byChineseAlias.first().preset.id)

        val byCnTitle = PrismGamePresets.matchPresets("千恋万花", "C:\\Games\\VN\\start.exe")
        assertTrue(byCnTitle.isNotEmpty())
        assertEquals("senren_banka", byCnTitle.first().preset.id)

        val byFolder = PrismGamePresets.matchPresets("Launcher", "D:\\Games\\White Album\\start.exe")
        assertTrue(byFolder.isNotEmpty())
        assertEquals("white_album_2", byFolder.first().preset.id)

        val searchByAppId = PrismGamePresets.searchCatalog("271590")
        assertTrue(searchByAppId.any { it.id == "gta_v" })

        val searchGal = PrismGamePresets.searchCatalog("柚子社", PresetCategory.GALGAME_VN)
        assertTrue(searchGal.any { it.id == "senren_banka" })
    }

    @Test
    fun matchesNineSolsAndExpandedVerifiedPresetsAcrossAllCategories() {
        // Mandatory: Nine Sols (九日) by exe, Steam AppID, and Chinese title
        val nineSolsByExe = PrismGamePresets.matchPresets("Unknown", "D:\\Games\\NineSols\\NineSols.exe")
        assertTrue(nineSolsByExe.isNotEmpty())
        assertEquals("nine_sols", nineSolsByExe.first().preset.id)
        assertEquals(MatchReason.EXE_NAME, nineSolsByExe.first().reason)
        assertTrue(nineSolsByExe.first().preset.isUnity)
        assertTrue(nineSolsByExe.first().preset.execArgs.contains("-force-gfx-direct"))

        val nineSolsByAppId = PrismGamePresets.matchPresets("Random", "C:\\app.exe", steamAppId = 1809540)
        assertEquals("nine_sols", nineSolsByAppId.first().preset.id)
        assertEquals(MatchReason.STEAM_APP_ID, nineSolsByAppId.first().reason)

        val nineSolsByTitle = PrismGamePresets.matchPresets("九日", null)
        assertEquals("nine_sols", nineSolsByTitle.first().preset.id)

        // INDIE_LIGHT additions
        assertEquals("dyson_sphere_program", PrismGamePresets.matchPresets("", "D:\\DSP\\DSPGAME.exe").first().preset.id)
        assertEquals("sands_of_salzaar", PrismGamePresets.matchPresets("", "D:\\Sands\\DesertLegend.exe").first().preset.id)
        assertEquals(
            "wandering_sword",
            PrismGamePresets.matchPresets("", "D:\\Wandering_Sword\\Binaries\\Win64\\JH-Win64-Shipping.exe").first().preset.id
        )
        assertEquals("michangsheng", PrismGamePresets.matchPresets("", "C:\\Games\\MCS\\觅长生.exe").first().preset.id)
        assertEquals("brotato", PrismGamePresets.matchPresets("", "C:\\Games\\Brotato\\Brotato.exe").first().preset.id)

        // GALGAME_VN additions
        assertEquals("fata_morgana", PrismGamePresets.matchPresets("", "C:\\VN\\Fata\\fata.exe").first().preset.id)
        assertEquals("ace_attorney_trilogy", PrismGamePresets.matchPresets("", "C:\\Games\\PWAAT\\PWAAT.exe").first().preset.id)
        assertEquals("va11_hall_a", PrismGamePresets.matchPresets("", "C:\\Games\\VA11\\VA-11 Hall A.exe").first().preset.id)
        assertEquals("hungry_lamb", PrismGamePresets.matchPresets("", "C:\\Games\\Lamb\\The Hungry Lamb.exe").first().preset.id)
        assertEquals(
            "umineko_when_they_cry",
            PrismGamePresets.matchPresets("", "C:\\VN\\Umineko5to8.exe", steamAppId = 639490).first().preset.id
        )
        val searchUmineko = PrismGamePresets.searchCatalog("海猫", PresetCategory.GALGAME_VN)
        assertTrue(searchUmineko.any { it.id == "umineko_when_they_cry" })
        assertFalse(searchUmineko.any { it.id == "fata_morgana" })
        val searchFata = PrismGamePresets.searchCatalog("海馆", PresetCategory.GALGAME_VN)
        assertTrue(searchFata.any { it.id == "fata_morgana" })

        // RETRO_STRATEGY additions
        assertEquals("heros_adventure", PrismGamePresets.matchPresets("", "C:\\Games\\Wulin\\Wulin.exe").first().preset.id)
        assertEquals("aoe2_de", PrismGamePresets.matchPresets("", "C:\\Games\\AoE2DE\\AoE2DE_s.exe").first().preset.id)
        assertEquals("aoe2_hd", PrismGamePresets.matchPresets("", "C:\\Games\\AoE2\\AoK HD.exe", steamAppId = 221380).first().preset.id)
        assertEquals("divinity_os2", PrismGamePresets.matchPresets("", "D:\\DOS2\\DefEd\\bin\\EoCApp.exe").first().preset.id)
        assertEquals("trails_in_the_sky_fc", PrismGamePresets.matchPresets("", "C:\\Games\\ED6\\ed6_win_DX9.exe").first().preset.id)

        // POPULAR_3D_STEAM additions
        assertEquals("yakuza_0", PrismGamePresets.matchPresets("", "D:\\Yakuza0\\media\\yakuza0.exe").first().preset.id)
        assertEquals("monster_hunter_world", PrismGamePresets.matchPresets("", "D:\\MHW\\MonsterHunterWorld.exe").first().preset.id)
        assertEquals("resident_evil_3", PrismGamePresets.matchPresets("", "D:\\RE3\\re3.exe").first().preset.id)
        assertEquals(
            "nier_replicant",
            PrismGamePresets.matchPresets("", "D:\\NieR\\NieR Replicant ver.1.22474487139.exe").first().preset.id
        )
        assertEquals("god_of_war", PrismGamePresets.matchPresets("", "D:\\GoW\\GoW.exe").first().preset.id)
        assertEquals("trails_of_cold_steel", PrismGamePresets.matchPresets("", "D:\\CS1\\bin\\Win32\\ed8.exe").first().preset.id)
        assertEquals("sleeping_dogs_de", PrismGamePresets.matchPresets("", "D:\\SD\\sdhdship.exe").first().preset.id)
    }

    // -------------------------------------------------------------------------
    // 3. SoC-Tier Detection & Safe Preset Adaptation
    // -------------------------------------------------------------------------

    @Test
    fun detectsSocTiersAccuratelyAcrossAdrenoTurnip8EliteMaliAndGeneric() {
        assertEquals(SocTier.SNAPDRAGON_TURNIP, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 750"))
        assertEquals(SocTier.SNAPDRAGON_TURNIP, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 650"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 830"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 825", "SM8735"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Immortalis-G720 MC12"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Mali-G715-Immortalis MC11"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Maleoon 910", "Kirin 9000S"))
        assertEquals(SocTier.GENERIC_LOW_END, PrismGamePresets.detectSocTierFromInfo("PowerVR Rogue GE8320"))
    }

    @Test
    fun resolvesAndAppliesPresetSafelyAcrossSocTiers() {
        val eldenRing = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "elden_ring" }
        val ds3 = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "dark_souls_3" }
        val hollowKnight = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "hollow_knight" }
        val grisaia = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "grisaia_fruit" }

        // Mali must downgrade DXVK+VKD3D to safe DXVK 1.10.3, disable VKD3D & FrameGen, and use System driver
        val maliElden = PrismGamePresets.resolveForSoc(eldenRing, SocTier.MALI_DIMENSITY)
        assertEquals("System", maliElden.driverVersion)
        assertEquals("dxvk", maliElden.payload.dxwrapper)
        assertEquals("1.10.3", maliElden.dxvkVersion)
        assertEquals("None", maliElden.vkd3dVersion)
        assertFalse(maliElden.payload.frameGenEnabled)

        val maliDs3 = PrismGamePresets.resolveForSoc(ds3, SocTier.MALI_DIMENSITY)
        assertEquals("1.10.3", maliDs3.dxvkVersion)
        assertFalse(maliDs3.payload.frameGenEnabled)
        assertEquals("960x544", maliDs3.payload.screenSize)

        // Snapdragon 8 Elite must use System safe wrapper instead of legacy Turnip
        val eliteDs3 = PrismGamePresets.resolveForSoc(ds3, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("System", eliteDs3.driverVersion)
        assertEquals("2.3.1", eliteDs3.dxvkVersion)
        assertFalse(eliteDs3.payload.frameGenEnabled)

        // Snapdragon Turnip keeps Turnip + recommended FrameGen & VKD3D
        val turnipElden = PrismGamePresets.resolveForSoc(eldenRing, SocTier.SNAPDRAGON_TURNIP)
        assertEquals("turnip27.0.0", turnipElden.driverVersion)
        assertEquals("dxvk+vkd3d", turnipElden.payload.dxwrapper)
        assertEquals("2.14.1", turnipElden.vkd3dVersion)
        assertTrue(turnipElden.extraEnvVars.contains("FEX_HIDEHYPERVISORBIT=1"))

        // Apply Hollow Knight preset to a shortcut with existing custom Turnip driver + custom arg + custom env
        val (_, shortcut) = newTestShortcut(
            name = "Hollow Knight",
            execPath = "C:\\Games\\HollowKnight\\hollow_knight.exe",
            extraLines = listOf(
                "execArgs=-windowed",
                "envVars=MY_CUSTOM=42",
                "graphicsDriverConfig=vulkanVersion=1.3;version=turnip-25.2.0-custom;maxDeviceMemory=0;gpuName=Device"
            )
        )
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = hollowKnight,
            requestedTier = SocTier.SNAPDRAGON_TURNIP
        )
        // Local path preserved
        assertEquals("C:\\Games\\HollowKnight\\hollow_knight.exe", shortcut.path)
        // Custom user Turnip driver preserved on Snapdragon Turnip
        assertEquals(
            "turnip-25.2.0-custom",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        // Custom args preserved + Unity flag appended without duplicating
        assertEquals("-windowed -force-gfx-direct", shortcut.getExtra("execArgs"))
        // Custom env preserved + WINEDEBUG merged
        val env = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("42", env.get("MY_CUSTOM"))
        assertEquals("-all", env.get("WINEDEBUG"))
        assertEquals("60", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("framerate"))

        // Applying CatSystem2 (Grisaia) uses native X++ displayServer, direct touch, FFmpeg, and Box64
        val (_, vnShortcut) = newTestShortcut("Grisaia", "C:\\Games\\Grisaia\\Grisaia.exe")
        PrismGamePresets.applyPresetToShortcut(null, vnShortcut, grisaia, SocTier.MALI_DIMENSITY)
        assertEquals("native", vnShortcut.getExtra("displayServer"))
        assertEquals("wined3d", vnShortcut.getExtra("dxwrapper"))
        assertEquals("1", vnShortcut.getExtra("simTouchScreen"))
        assertEquals("Box64", vnShortcut.getExtra("emulator"))
        assertEquals("ffmpeg", vnShortcut.getExtra("builtinDecoder"))
        assertEquals("1", vnShortcut.getExtra("softwareDecoding"))
    }

    @Test
    fun parsesRemoteCatalogJsonAndSkipsMalformedItems() {
        val json = """
            {
              "presets": [
                {
                  "id": "custom_test_game",
                  "titleCn": "测试游戏",
                  "titleEn": "Test Game",
                  "category": "indie",
                  "exeNames": ["TestGame.exe"],
                  "steamAppIds": [999999],
                  "fpsLimit": 60,
                  "controlStyle": "touch",
                  "tipCn": "测试提示"
                },
                {
                  "id": "",
                  "titleCn": "Missing ID Should Skip"
                }
              ]
            }
        """.trimIndent()
        val parsed = PrismGamePresets.parseRemoteCatalogJson(json)
        assertEquals(1, parsed.size)
        assertEquals("custom_test_game", parsed.first().id)
        assertEquals(ControlStyle.DIRECT_TOUCH, parsed.first().controlStyle)
        assertEquals(listOf(999999), parsed.first().steamAppIds)
    }

    // -------------------------------------------------------------------------
    // 4. PrismGameCompatEngine: Non-ASCII Path, Unity Detection & GPU Proxy Opt-in
    // -------------------------------------------------------------------------

    @Test
    fun detectsNonAsciiPathsAndDDriveGalgameHint() {
        assertFalse(PrismGamePresets.BUILTIN_PRESETS.isEmpty())
        assertFalse(PrismGameCompatEngine.hasNonAsciiPath(null))
        assertFalse(PrismGameCompatEngine.hasNonAsciiPath("C:\\Games\\HollowKnight\\hollow_knight.exe"))
        assertTrue(PrismGameCompatEngine.hasNonAsciiPath("D:\\下载\\千恋万花\\SenrenBanka.exe"))
        assertTrue(PrismGameCompatEngine.hasNonAsciiPath("/storage/emulated/0/Download/ゲーム/game.exe"))

        val galDir = tempFolder.newFolder("krkr_d_drive")
        File(galDir, "data.xp3").writeText("xp3")
        val analysis = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Galgame\\千恋万花\\SenrenBanka.exe",
            galDir
        )
        assertTrue(analysis.hasNonAscii)
        assertTrue(analysis.shouldWarnBeforeLaunch)
        assertEquals(listOf("千恋万花"), analysis.nonAsciiSegments)
        assertTrue(analysis.isOnExternalDDrive)
        assertTrue(analysis.isSmallFileGalgameHint)
    }

    @Test
    fun detectsUnityEngineDirectories() {
        val unityDir = tempFolder.newFolder("unity_game")
        File(unityDir, "UnityPlayer.dll").writeText("unity")
        assertTrue(PrismGameCompatEngine.isUnityGame(unityDir))
        assertEquals("Unity", PrismGameCompatEngine.detectGameProfile(File(unityDir, "Game.exe")).engineLabel)

        val unityDataDir = tempFolder.newFolder("unity_data_only")
        val dataSub = File(unityDataDir, "MyGame_Data").apply { mkdirs() }
        File(dataSub, "globalgamemanagers").writeText("mgr")
        assertTrue(PrismGameCompatEngine.isUnityGame(unityDataDir))

        val plainDir = tempFolder.newFolder("plain_game")
        File(plainDir, "readme.txt").writeText("hi")
        assertFalse(PrismGameCompatEngine.isUnityGame(plainDir))
    }

    @Test
    fun optInGpuProxyDllEscapeHatchAllowsD3d9AndDdrawWithoutBreakingDefaultExclusion() {
        val dir = tempFolder.newFolder("cn_hook_game")
        File(dir, "version.dll").writeText("hook")
        File(dir, "d3d9.dll").writeText("cn-hook")
        File(dir, "ddraw.dll").writeText("cn-ddraw")
        File(dir, "dxgi.dll").writeText("must-still-exclude")
        File(dir, "d3d11.dll").writeText("must-still-exclude")

        // Default remains strictly excluded
        assertEquals(listOf("version"), PrismGameCompatEngine.detectLocalProxyDlls(dir))
        assertEquals(
            "version=n,b",
            PrismGameCompatEngine.mergeDllOverrides("", listOf("version", "d3d9", "ddraw", "dxgi"))
        )

        // Opt-in allows d3d9 & ddraw while still blocking dxgi/d3d11
        assertEquals(
            listOf("d3d9", "ddraw", "version"),
            PrismGameCompatEngine.detectLocalProxyDlls(dir, allowGpuProxyDll = true)
        )
        assertEquals(
            "version,d3d9,ddraw=n,b",
            PrismGameCompatEngine.mergeDllOverrides(
                "",
                listOf("version", "d3d9", "ddraw", "dxgi", "d3d11"),
                allowGpuProxyDll = true
            )
        )

        // End-to-end applyLaunchCompat honors shortcut extra prismAllowGpuProxyDll=1 (OS-independent Wine C: drive path)
        val (container, shortcut) = newTestShortcut("CnHook", "C:\\Games\\cn_hook_game\\Game.exe")
        val wineGameDir = File(container.rootDir, ".wine/drive_c/Games/cn_hook_game").apply { mkdirs() }
        File(wineGameDir, "Game.exe").writeText("exe")
        File(wineGameDir, "version.dll").writeText("hook")
        File(wineGameDir, "d3d9.dll").writeText("cn-hook")
        File(wineGameDir, "ddraw.dll").writeText("cn-ddraw")
        File(wineGameDir, "dxgi.dll").writeText("must-still-exclude")

        val envDefault = EnvVars()
        PrismGameCompatEngine.applyLaunchCompat(null, container, shortcut, envDefault)
        assertEquals("version=n,b", envDefault.get("WINEDLLOVERRIDES"))

        shortcut.putExtra(PrismGameCompatEngine.EXTRA_ALLOW_GPU_PROXY_DLL, "1")
        val envOptIn = EnvVars()
        PrismGameCompatEngine.applyLaunchCompat(null, container, shortcut, envOptIn)
        assertEquals("d3d9,ddraw,version=n,b", envOptIn.get("WINEDLLOVERRIDES"))
    }

    // -------------------------------------------------------------------------
    // 5. PrismCrashRecovery: 4 New Rescue Actions & Diagnostic Hint Analyzer
    // -------------------------------------------------------------------------

    @Test
    fun crashRecoveryToggleEmulatorUnityFixDxvk231AndDisplayServer() {
        val (_, shortcut) = newTestShortcut("UnityTitle", "C:\\Games\\UnityTitle\\Game.exe")

        // 1. FEXCore <-> Box64 toggle
        assertEquals("Box64", PrismCrashRecovery.applyToggleEmulatorFix(shortcut))
        assertEquals("Box64", shortcut.getExtra("emulator"))
        assertEquals(Box64Preset.COMPATIBILITY, shortcut.getExtra("box64Preset"))
        assertEquals("FEXCore", PrismCrashRecovery.applyToggleEmulatorFix(shortcut))
        assertEquals("FEXCore", shortcut.getExtra("emulator"))

        // 2. Unity 1-tap fix deduplicates -force-gfx-direct & sets WINEDEBUG=-all
        shortcut.putExtra("execArgs", "-screen-fullscreen 0")
        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = false)
        assertEquals("-screen-fullscreen 0 -force-gfx-direct", shortcut.getExtra("execArgs"))
        // Running a second time must NOT duplicate -force-gfx-direct
        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = false)
        assertEquals("-screen-fullscreen 0 -force-gfx-direct", shortcut.getExtra("execArgs"))
        assertEquals("-all", EnvVars(shortcut.getExtra("envVars")).get("WINEDEBUG"))
        assertEquals("2.3.1", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))
        assertEquals("0", shortcut.getExtra("frameGen"))

        // 3. DXVK 2.3.1 rollback
        shortcut.putExtra("dxwrapper", "wined3d")
        PrismCrashRecovery.applyDxvk231RollbackFix(shortcut)
        assertEquals("dxvk", shortcut.getExtra("dxwrapper"))
        assertEquals("2.3.1", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))
    }

    @Test
    fun crashRecoveryDetectsEventfdTooManyOpenFiles() {
        val hints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "C:\\Games\\Sekiro\\sekiro.exe",
            exeDir = null,
            recentLogText = "0128:err:esync:create_eventfd eventfd: Too many open files\n"
        )
        assertTrue(
            "expected ESYNC FD exhaustion hint, got: $hints",
            hints.any { it.message.contains("eventfd: Too many open files") && it.message.contains("WINEESYNC=0") }
        )
    }

    @Test
    fun legacyJavaDisplayServerConfigNormalizesToNative() {
        val legacyJson = """
            {
              "presets": [
                {
                  "id": "legacy_java_display_test",
                  "titleCn": "旧版配置归一化",
                  "titleEn": "Legacy Display Normalization",
                  "category": "galgame_vn",
                  "displayServer": "java",
                  "tipCn": "旧配置自动归一化为原生 X++"
                }
              ]
            }
        """.trimIndent()
        val parsed = PrismGamePresets.parseRemoteCatalogJson(legacyJson)
        assertEquals(1, parsed.size)
        assertEquals("native", parsed.first().displayServer)
    }

    @Test
    fun crashRecoveryDiagnosticsIdentifyMissingDllChinesePathUnityAndFexCrash() {
        val unityDir = tempFolder.newFolder("diag_unity")
        File(unityDir, "UnityPlayer.dll").writeText("unity")
        val log = """
            0024:err:module:import_dll Library d3dx9_43.dll (which is needed by L"Z:\\game.exe") not found
            0024:err:seh:raise_exception Unhandled exception 0xc0000005 in libwow64fex.dll
        """.trimIndent()

        val hints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "D:\\中文目录\\Game\\MyUnity.exe",
            exeDir = unityDir,
            recentLogText = log
        )
        assertTrue(hints.any { it.missingDll == "d3dx9_43.dll" && it.recommendedAction == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER })
        assertTrue(hints.any { it.message.contains("中文字符") })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.UNITY_FIX })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.EMULATOR_SWITCH })

        val extracted = PrismCrashRecovery.extractMissingDll("Failed to load 'vcruntime140_1.dll' in Wine")
        assertNotNull(extracted)
        assertEquals("vcruntime140_1.dll", extracted)
    }
}
