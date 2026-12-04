package com.winlator.cmod.core

import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog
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
    fun builtinCatalogHasSixtyPlusValidEntriesAcrossAllCategories() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertTrue("Expected at least 60 curated presets, got ${catalog.size}", catalog.size >= 60)

        val ids = HashSet<String>()
        for (preset in catalog) {
            assertTrue("Blank preset id", preset.id.isNotBlank())
            assertTrue("Duplicate preset id: ${preset.id}", ids.add(preset.id))
            assertTrue("Blank Chinese title for ${preset.id}", preset.titleCn.isNotBlank())
            assertTrue("Blank English title for ${preset.id}", preset.titleEn.isNotBlank())
            assertTrue("Blank Chinese tip for ${preset.id}", preset.tipCn.isNotBlank())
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
                preset.displayServer == "native" || preset.displayServer == "java"
            )
        }

        for (category in PresetCategory.entries) {
            val count = catalog.count { it.category == category }
            assertTrue("Category $category should have >= 12 games, found $count", count >= 12)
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
            GraphicsDriverConfigDialog.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        // Custom args preserved + Unity flag appended without duplicating
        assertEquals("-windowed -force-gfx-direct", shortcut.getExtra("execArgs"))
        // Custom env preserved + WINEDEBUG merged
        val env = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("42", env.get("MY_CUSTOM"))
        assertEquals("-all", env.get("WINEDEBUG"))
        assertEquals("60", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("framerate"))

        // Applying CatSystem2 (Grisaia) sets X11 displayServer, direct touch, FFmpeg, and Box64
        val (_, vnShortcut) = newTestShortcut("Grisaia", "C:\\Games\\Grisaia\\Grisaia.exe")
        PrismGamePresets.applyPresetToShortcut(null, vnShortcut, grisaia, SocTier.MALI_DIMENSITY)
        assertEquals("java", vnShortcut.getExtra("displayServer"))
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

        // 4. X++ (native) <-> X11 (java) display server switch
        assertEquals("java", PrismCrashRecovery.applyToggleDisplayServerFix(shortcut))
        assertEquals("java", shortcut.getExtra("displayServer"))
        assertEquals("native", PrismCrashRecovery.applyToggleDisplayServerFix(shortcut))
        assertEquals("native", shortcut.getExtra("displayServer"))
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
