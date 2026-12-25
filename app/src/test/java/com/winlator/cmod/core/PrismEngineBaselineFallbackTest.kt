package com.winlator.cmod.core

import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.ui.report.GraphicsBackend
import com.winlator.cmod.ui.report.MatchReason
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [AudioDriverMigrationTest.GpuShadow::class])
class PrismEngineBaselineFallbackTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** Builds a minimal valid PE32 or PE32+ file importing [dllNames]. */
    private fun writeSyntheticPe(
        file: File,
        is64Bit: Boolean,
        dllNames: List<String>,
        appendGdpcTrailer: Boolean = false
    ) {
        val peOffset = 0x80
        val optHeaderSize = if (is64Bit) 240 else 224
        val sectionOffset = peOffset + 24 + optHeaderSize
        val rawOffset = 0x400
        val virtualAddr = 0x1000
        val importRva = virtualAddr
        val descCount = dllNames.size + 1
        val namesStartOffset = descCount * 20

        val nameOffsets = ArrayList<Int>(dllNames.size)
        var cursor = namesStartOffset
        for (dll in dllNames) {
            nameOffsets.add(cursor)
            cursor += dll.length + 1
        }

        val totalSize = rawOffset + maxOf(cursor + 32, 0x200) + if (appendGdpcTrailer) 16 else 0
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // DOS header
        buf.put(0, 'M'.code.toByte())
        buf.put(1, 'Z'.code.toByte())
        buf.putInt(0x3C, peOffset)

        // PE\0\0 + COFF header
        buf.put(peOffset, 'P'.code.toByte())
        buf.put(peOffset + 1, 'E'.code.toByte())
        buf.putShort(peOffset + 6, 1.toShort()) // NumberOfSections = 1
        buf.putShort(peOffset + 20, optHeaderSize.toShort())

        // Optional header
        val optOff = peOffset + 24
        buf.putShort(optOff, (if (is64Bit) 0x020B else 0x010B).toShort())
        val importDirOff = optOff + if (is64Bit) 120 else 104
        buf.putInt(importDirOff, importRva)
        buf.putInt(importDirOff + 4, descCount * 20)

        // Section 0 (.idata)
        buf.putInt(sectionOffset + 8, maxOf(cursor + 32, 0x200)) // VirtualSize
        buf.putInt(sectionOffset + 12, virtualAddr)              // VirtualAddress
        buf.putInt(sectionOffset + 16, maxOf(cursor + 32, 0x200)) // SizeOfRawData
        buf.putInt(sectionOffset + 20, rawOffset)                 // PointerToRawData

        // Import descriptors + ASCII DLL strings
        for (i in dllNames.indices) {
            val dOff = rawOffset + i * 20
            buf.putInt(dOff, importRva + namesStartOffset)        // OriginalFirstThunk (non-zero)
            buf.putInt(dOff + 12, importRva + nameOffsets[i])     // Name RVA
            buf.putInt(dOff + 16, importRva + namesStartOffset)   // FirstThunk (non-zero)

            val strBytes = dllNames[i].toByteArray(StandardCharsets.US_ASCII)
            for (bIdx in strBytes.indices) {
                buf.put(rawOffset + nameOffsets[i] + bIdx, strBytes[bIdx])
            }
            buf.put(rawOffset + nameOffsets[i] + strBytes.size, 0)
        }

        if (appendGdpcTrailer) {
            val tail = totalSize - 4
            buf.put(tail, 'G'.code.toByte())
            buf.put(tail + 1, 'D'.code.toByte())
            buf.put(tail + 2, 'P'.code.toByte())
            buf.put(tail + 3, 'C'.code.toByte())
        }

        file.parentFile?.mkdirs()
        file.writeBytes(buf.array())
    }

    private fun newShortcutForExe(exeFile: File, title: String, steamAppId: Int? = null): Shortcut {
        val root = tempFolder.newFolder("c_${title.hashCode()}_${System.nanoTime()}")
        val container = Container(1).apply {
            setRootDir(root)
            setName("Test")
            setScreenSize("1280x720")
            setGraphicsDriver("freedreno")
            setDXWrapper("dxvk")
            setEmulator("FEXCore")
            setAudioDriver("alsa-oboe")
        }
        val desktopFile = File(root, "$title.desktop")
        val content = buildString {
            appendLine("[Desktop Entry]")
            appendLine("Name=$title")
            appendLine("Exec=env WINEPREFIX=\"${root.absolutePath}/.wine\" wine \"${exeFile.absolutePath}\"")
            appendLine("Type=Application")
            if (steamAppId != null) {
                appendLine()
                appendLine("[Extra Data]")
                appendLine("steamAppId=$steamAppId")
            }
        }
        desktopFile.writeText(content)
        return Shortcut(container, desktopFile)
    }

    @Test
    fun engineBaselinesNeverExposeRecommendedComponentSwitch() {
        val context = RuntimeEnvironment.getApplication()
        PrismGamePresets.resetCatalogCacheForTest()
        val baselines = PrismGamePresets.getEngineBaselines(context)
        assertTrue(baselines.isNotEmpty())
        for (baseline in baselines) {
            val resolved = PrismGamePresets.resolveForSoc(baseline, SocTier.AUTO, context = context)
            assertFalse(
                "Engine baseline ${baseline.id} must stay non-destructive",
                resolved.isRecommendedComponentSwitchAvailable()
            )
        }
    }

    @Test
    fun allNineEngineBaselinesLoadCleanlyAndResolveAcrossAllSocTiers() {
        val context = RuntimeEnvironment.getApplication()
        PrismGamePresets.resetCatalogCacheForTest()
        val baselines = PrismGamePresets.getEngineBaselines(context)
        assertEquals(10, baselines.size)
        assertTrue(baselines.any { it.id == "engine_godot_opengl_baseline" && it.execArgs.contains("--rendering-driver opengl3") })

        val expectedEngines = listOf(
            PrismPeInspector.DetectedEngine.UNITY,
            PrismPeInspector.DetectedEngine.GODOT,
            PrismPeInspector.DetectedEngine.UNREAL,
            PrismPeInspector.DetectedEngine.MODERN_DX12,
            PrismPeInspector.DetectedEngine.CHROMIUM_NWJS,
            PrismPeInspector.DetectedEngine.GALGAME_VN,
            PrismPeInspector.DetectedEngine.CLASSIC_DDRAW,
            PrismPeInspector.DetectedEngine.LEGACY_OPENGL,
            PrismPeInspector.DetectedEngine.CLASSIC_DX9
        )
        for (engine in expectedEngines) {
            val preset = PrismGamePresets.findEngineBaseline(engine, context)
            assertNotNull("Expected engine baseline for $engine", preset)
            assertTrue(preset!!.runtimePacks.all { it in PrismGamePresets.VALID_RUNTIME_PACK_IDS })
            val resolved = PrismGamePresets.resolveForSoc(preset, SocTier.SNAPDRAGON_8_ELITE, context = context)
            assertTrue(resolved.driverVersion.isNotBlank())
        }
    }

    @Test
    fun unlistedGamesFallBackToEngineBaselinesWhileListedGamesStayExact() {
        val context = RuntimeEnvironment.getApplication()

        // 1. Unlisted Godot 4 game -> matches Godot baseline with --rendering-driver opengl3
        val godotDir = tempFolder.newFolder("UnlistedGodot")
        val godotExe = File(godotDir, "MyRandomGodotQuest.exe")
        writeSyntheticPe(godotExe, is64Bit = true, dllNames = listOf("kernel32.dll", "vulkan-1.dll"), appendGdpcTrailer = true)
        val godotShortcut = newShortcutForExe(godotExe, "MyRandomGodotQuest")

        assertTrue(PrismGamePresets.matchPresetsForShortcut(godotShortcut, PrismGamePresets.getCatalog(context)).isEmpty())
        val godotFallback = PrismGamePresets.matchPresetsOrEngineBaselineForShortcut(godotShortcut, context)
        assertEquals(1, godotFallback.size)
        assertEquals("engine_godot_baseline", godotFallback[0].preset.id)
        assertEquals(MatchReason.ENGINE_CATEGORY, godotFallback[0].reason)
        assertEquals("Godot", godotFallback[0].detectedEngineLabel)
        assertTrue(godotFallback[0].preset.execArgs.contains("--rendering-driver vulkan"))

        // 2. Unlisted DX12-only 3D game -> matches Modern DX12 baseline with dxvk+vkd3d
        val dx12Dir = tempFolder.newFolder("UnlistedDx12")
        val dx12Exe = File(dx12Dir, "FutureTechDemo.exe")
        writeSyntheticPe(dx12Exe, is64Bit = true, dllNames = listOf("kernel32.dll", "d3d12.dll"))
        val dx12Shortcut = newShortcutForExe(dx12Exe, "FutureTechDemo")
        val dx12Fallback = PrismGamePresets.matchPresetsOrEngineBaselineForShortcut(dx12Shortcut, context)
        assertEquals(1, dx12Fallback.size)
        assertEquals("engine_dx12_modern_baseline", dx12Fallback[0].preset.id)
        assertEquals("dxvk_vkd3d", dx12Fallback[0].preset.graphics.id)
        assertEquals(
            "3.2",
            PrismGamePresets.resolveForSoc(dx12Fallback[0].preset, SocTier.SNAPDRAGON_8_ELITE, context = context).vkd3dVersion
        )

        // 3. Unlisted 32-bit DX9 game -> matches Classic 32-bit DX8/DX9 baseline with LAA
        val dx9Dir = tempFolder.newFolder("UnlistedDx9")
        val dx9Exe = File(dx9Dir, "OldAction2007.exe")
        writeSyntheticPe(dx9Exe, is64Bit = false, dllNames = listOf("kernel32.dll", "d3d9.dll"))
        val dx9Shortcut = newShortcutForExe(dx9Exe, "OldAction2007")
        val dx9Fallback = PrismGamePresets.matchPresetsOrEngineBaselineForShortcut(dx9Shortcut, context)
        assertEquals(1, dx9Fallback.size)
        assertEquals("engine_classic_dx9_baseline", dx9Fallback[0].preset.id)
        assertTrue(dx9Fallback[0].preset.fixes.largeAddressAware)

        // 4. Listed game (Hollow Knight, Steam AppID 367520) MUST still prefer exact preset over Unity baseline
        val hkDir = tempFolder.newFolder("HollowKnightExact")
        File(hkDir, "UnityPlayer.dll").writeText("unity")
        val hkExe = File(hkDir, "hollow_knight.exe").apply { writeBytes(byteArrayOf(1)) }
        val hkShortcut = newShortcutForExe(hkExe, "Hollow Knight", steamAppId = 367520)
        val hkMatch = PrismGamePresets.matchPresetsOrEngineBaselineForShortcut(hkShortcut, context)
        assertEquals("hollow_knight", hkMatch.first().preset.id)
        assertEquals(MatchReason.STEAM_APP_ID, hkMatch.first().reason)
    }

    @Test
    fun autoDetectionProtectsNewUnlistedShortcutsWithoutClobberingExplicitUserArgs() {
        // Godot new shortcut stays non-invasive on first import (does NOT force opengl3, avoiding Vulkan-only regressions)
        val godotDir = tempFolder.newFolder("AutoGodot")
        val godotExe = File(godotDir, "IndieGodot.exe")
        writeSyntheticPe(godotExe, is64Bit = true, dllNames = listOf("kernel32.dll"), appendGdpcTrailer = true)
        val scGodot = newShortcutForExe(godotExe, "IndieGodot")
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scGodot, godotExe)
        assertEquals("engine_godot", scGodot.getExtra("prismSceneProfile"))
        assertEquals("", scGodot.getExtra("execArgs"))

        // NW.js / RPG Maker new shortcut gets Chromium sandbox-disable flags (mandatory under Wine)
        // but keeps the default DXVK wrapper instead of forcing a generic WineD3D switch.
        val nwDir = tempFolder.newFolder("AutoNwjs")
        File(nwDir, "nw.dll").writeText("nw")
        val nwExe = File(nwDir, "Game.exe").apply { writeBytes(byteArrayOf(1)) }
        val scNw = newShortcutForExe(nwExe, "AutoNwjs")
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scNw, nwExe)
        assertTrue(scNw.getExtra("execArgs").contains("--no-sandbox"))
        assertEquals("", scNw.getExtra("dxwrapper"))

        // Pure OpenGL auto-detection also leaves the wrapper untouched.
        val glDir = tempFolder.newFolder("AutoOpenGl")
        val glExe = File(glDir, "LegacyGl.exe")
        writeSyntheticPe(glExe, is64Bit = false, dllNames = listOf("kernel32.dll", "opengl32.dll"))
        val scGl = newShortcutForExe(glExe, "AutoOpenGl")
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scGl, glExe)
        assertEquals("engine_opengl", scGl.getExtra("prismSceneProfile"))
        assertEquals("", scGl.getExtra("dxwrapper"))

        // Unity new shortcut with blank execArgs gets -force-gfx-direct (prevents ARM64/Wine deadlocks)
        val unityFreshDir = tempFolder.newFolder("AutoUnityFresh")
        File(unityFreshDir, "UnityPlayer.dll").writeText("unity")
        val unityFreshExe = File(unityFreshDir, "FreshUnity.exe").apply { writeBytes(byteArrayOf(1)) }
        val scUnityFresh = newShortcutForExe(unityFreshExe, "FreshUnity")
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scUnityFresh, unityFreshExe)
        assertEquals("-force-gfx-direct", scUnityFresh.getExtra("execArgs"))

        // Existing user execArgs must NOT be overwritten
        val unityDir = tempFolder.newFolder("AutoUnityKeepArgs")
        File(unityDir, "UnityPlayer.dll").writeText("unity")
        val unityExe = File(unityDir, "CustomUnity.exe").apply { writeBytes(byteArrayOf(1)) }
        val scUnity = newShortcutForExe(unityExe, "CustomUnity")
        scUnity.putExtra("execArgs", "-windowed")
        scUnity.saveData()
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scUnity, unityExe)
        assertEquals("-windowed", scUnity.getExtra("execArgs"))

        // DX12-only new shortcut automatically enables dxvk+vkd3d + 3.2
        val dx12Dir = tempFolder.newFolder("AutoDx12")
        val dx12Exe = File(dx12Dir, "NewDx12Title.exe")
        writeSyntheticPe(dx12Exe, is64Bit = true, dllNames = listOf("kernel32.dll", "d3d12.dll"))
        val scDx12 = newShortcutForExe(dx12Exe, "NewDx12Title")
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(scDx12, dx12Exe)
        assertEquals("dxvk+vkd3d", scDx12.getExtra("dxwrapper"))
        assertTrue(scDx12.getExtra("dxwrapperConfig").contains("vkd3dVersion=3.2"))
    }

    @Test
    fun engineBaselinesNeverForceWineD3dAndPreserveExistingWrapper() {
        val context = RuntimeEnvironment.getApplication()
        PrismGamePresets.resetCatalogCacheForTest()
        val baselines = PrismGamePresets.getEngineBaselines(context)
        assertEquals(10, baselines.size)
        for (baseline in baselines) {
            assertTrue("${baseline.id} should be marked as an engine fallback baseline", baseline.isEngineBaseline)
            assertFalse(
                "Generic engine baseline ${baseline.id} must never force WineD3D",
                baseline.graphics == GraphicsBackend.WINED3D
            )
        }

        // Even an older/remote baseline payload that still declares wined3d is normalized to
        // DXVK on parse so generic fallback cannot switch away from Prism's default pipeline.
        val parsed = PrismGamePresets.parseEngineBaselinesJson(
            """{"schemaVersion":2,"engineBaselines":[{"id":"engine_remote_wined3d_test","titleCn":"测试兜底","summaryCn":"测试","category":"galgame","workload":"2d","graphics":"wined3d"}]}"""
        )
        assertEquals(1, parsed.size)
        assertEquals(GraphicsBackend.DXVK, parsed[0].graphics)
        assertTrue(parsed[0].isEngineBaseline)

        // Specific per-game presets keep their explicit backend choice untouched.
        val grisaia = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "grisaia_fruit" }
        assertFalse(grisaia.isEngineBaseline)

        val galgameBaseline = baselines.first { it.id == "engine_galgame_vn_baseline" }
        val galDir = tempFolder.newFolder("PoisonLikeFallback")
        val galExe = File(galDir, "TVP.exe").apply { writeBytes(byteArrayOf(1)) }

        // Fresh shortcut (default DXVK) + generic VN baseline -> stays on DXVK.
        val scDefault = newShortcutForExe(galExe, "PoisonLikeDefault")
        val resolvedDefault = PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = scDefault,
            preset = galgameBaseline,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        assertEquals("dxvk", scDefault.getExtra("dxwrapper"))
        assertEquals("dxvk", resolvedDefault.payload.dxwrapper)
        assertEquals("ffmpeg", scDefault.getExtra("builtinDecoder"))
        assertEquals("1", scDefault.getExtra("softwareDecoding"))

        // User's existing manual WineD3D choice is preserved by a generic fallback baseline.
        val scManual = newShortcutForExe(galExe, "PoisonLikeManualWine")
        scManual.putExtra("dxwrapper", "wined3d")
        val resolvedManual = PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = scManual,
            preset = galgameBaseline,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        assertEquals("wined3d", scManual.getExtra("dxwrapper"))
        assertEquals("wined3d", resolvedManual.payload.dxwrapper)
        // Legacy migration must not override a manual WineD3D choice recorded in the snapshot.
        assertFalse(PrismGamePresets.applyLaunchEngineBaselineWrapperMigration(scManual))
        assertEquals("wined3d", scManual.getExtra("dxwrapper"))

        // Shortcuts that previously applied an engine baseline and got forced onto WineD3D
        // are repaired at launch back to their pre-preset/container DXVK wrapper.
        val scLegacyBroken = newShortcutForExe(galExe, "PoisonLikeLegacyBroken")
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = scLegacyBroken,
            preset = galgameBaseline,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        scLegacyBroken.putExtra("dxwrapper", "wined3d")
        scLegacyBroken.saveData()
        assertTrue(PrismGamePresets.applyLaunchEngineBaselineWrapperMigration(scLegacyBroken))
        assertEquals("dxvk", scLegacyBroken.getExtra("dxwrapper"))

        // Explicit per-game Grisaia preset still applies its validated WineD3D setup.
        val grisaiaSc = newShortcutForExe(galExe, "GrisaiaExplicit")
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = grisaiaSc,
            preset = grisaia,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        assertEquals("wined3d", grisaiaSc.getExtra("dxwrapper"))
        // Migration only touches generic engine baseline shortcuts.
        assertFalse(PrismGamePresets.applyLaunchEngineBaselineWrapperMigration(grisaiaSc))
        assertEquals("wined3d", grisaiaSc.getExtra("dxwrapper"))
    }

    @Test
    fun gpuCardsJsonHasValid16BitPciIdsAndModernCards() {
        val context = RuntimeEnvironment.getApplication()
        val raw = context.assets.open("gpu_cards.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(raw)
        val names = HashSet<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name")
            val devId = obj.getLong("deviceID")
            assertTrue("Corrupted PCI deviceID $devId on $name", devId in 1L..65535L)
            names.add(name)
        }
        assertTrue("NVIDIA GeForce RTX 4060" in names)
        assertTrue("NVIDIA GeForce RTX 4070" in names)
        assertTrue("NVIDIA GeForce RTX 4090" in names)
        assertTrue("AMD Radeon RX 7800 XT" in names)
        assertTrue("Intel(R) Arc(TM) A770 Graphics" in names)
    }

    @Test
    fun v6OtaCatalogUrlsAndCachesAreIsolatedFromLegacy50Branch() {
        assertTrue(PrismGamePresets.DEFAULT_REMOTE_CATALOG_URL.contains("/prism-v6-presets/presets/prism_game_presets.json"))
        assertFalse(PrismGamePresets.DEFAULT_REMOTE_CATALOG_URL.contains("/prism-5.0/"))
        assertTrue(PrismHardwareTuning.DEFAULT_REMOTE_RULES_URL.contains("/prism-v6-presets/presets/prism_hardware_rules.json"))
        assertFalse(PrismHardwareTuning.DEFAULT_REMOTE_RULES_URL.contains("/prism-5.0/"))
        assertTrue(PrismGamePresets.CACHE_FILENAME.startsWith("prism_v6_"))
        assertTrue(PrismHardwareTuning.CACHE_HARDWARE_RULES_FILENAME.startsWith("prism_v6_"))
    }
}
