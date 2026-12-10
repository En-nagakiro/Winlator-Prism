package com.winlator.cmod.core.model

import com.winlator.cmod.core.AudioOutputSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContainerConfigCodecAndResolverTest {

    // Realistic Container-1 fixture (Proton 11.0-7 arm64ec / turnip27.0.0 / FEXCore 2611 / 1280x720 Vulkan)
    private val container1FixtureJson = """
        {
          "id": 1,
          "name": "Container-1",
          "screenSize": "1280x720",
          "envVars": "WRAPPER_MAX_IMAGE_COUNT=0 ZINK_DESCRIPTORS=lazy WINEESYNC=1 TU_DEBUG=noconform,sysmem MESA_GL_VERSION_OVERRIDE=3.3",
          "cpuList": "0,1,2,3,4,5,6,7",
          "cpuListWoW64": "4,5,6,7",
          "syncCpuTopology": true,
          "graphicsDriver": "wrapper",
          "graphicsDriverConfig": "vulkanVersion=1.3;version=turnip27.0.0;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device;customDriverOpt=42",
          "rendererNative": false,
          "rendererPresentMode": "fifo",
          "rendererDriverId": "system",
          "emulator": "FEXCore",
          "dxwrapper": "dxvk+vkd3d",
          "dxwrapperConfig": "version=2.3.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl,customDxKey=keepMe",
          "audioDriver": "pulse-audio-gn",
          "wincomponents": "direct3d=1,directsound=0,directmusic=0,directshow=0,directplay=0,xaudio=0,vcrun2010=1",
          "drives": "F:/storage/emulated/0D:/storage/emulated/0/Download/winlator",
          "showFPS": true,
          "fullscreenStretched": false,
          "inputType": 4,
          "startupSelection": 1,
          "box64Version": "0.4.5",
          "fexcorePreset": "PERFORMANCE",
          "fexcoreVersion": "2611",
          "box64Preset": "COMPATIBILITY",
          "desktopTheme": "DARK,IMAGE,#0277bd,0",
          "extraData": {
            "hudMode": "2",
            "mouseWarpOverride": "disable",
            "useDisplayX": "0",
            "surfaceFormat": "bgra8",
            "trueDisplayX": "0",
            "displayXPerformanceMode": "1",
            "displayXPresentAtRefreshRate": "1",
            "displayXBackPressure": "0",
            "displayXPrecisePresentation": "0",
            "oboeProfile": "low",
            "oboeApi": "auto",
            "autoMesaGlVersionOverride": "1",
            "imgVersion": "22",
            "startupSelection_v3": "1",
            "installedOpenGLDriver": "freedreno",
            "nativeFpsLimit": "60",
            "customUnknownKey": "preserve-me"
          },
          "midiSoundFont": "",
          "lc_all": "zh_CN.UTF-8",
          "primaryController": 1,
          "controllerMapping": "\u0000\u0000\u0000\u0000",
          "exclusiveXInput": true,
          "forceSsbs": true,
          "futureTopLevelFlag": "hello"
        }
    """.trimIndent()

    @Test
    fun containerJsonCodecRoundTripsContainer1Losslessly() {
        val decoded = ContainerJsonCodec.decode(container1FixtureJson)

        assertEquals(1, decoded.id)
        assertEquals("Container-1", decoded.name)
        assertEquals(1280, decoded.display.screenSize.width.toInt())
        assertEquals(720, decoded.display.screenSize.height.toInt())
        assertEquals(DisplayServer.NATIVE_X11, decoded.display.displayServer)
        assertEquals(RendererBackend.VULKAN, decoded.display.rendererBackend)
        assertEquals(SurfaceFormat.BGRA8, decoded.display.surfaceFormat)
        assertEquals("mailbox", decoded.display.displayXPresentMode) // migrated from displayXBackPressure=0
        assertEquals(60, decoded.display.fpsLimit)
        assertEquals(2, decoded.display.hudMode)
        assertTrue(decoded.display.showFPS)

        assertEquals("wrapper", decoded.graphics.driver)
        assertEquals("turnip27.0.0", decoded.graphics.version)
        assertEquals("42", decoded.graphics.extraParams["customDriverOpt"])

        assertEquals("dxvk+vkd3d", decoded.dxWrapper.wrapper)
        assertEquals("2.3.1", decoded.dxWrapper.dxvkVersion)
        assertEquals(0, decoded.dxWrapper.framerate)
        assertEquals("keepMe", decoded.dxWrapper.extraParams["customDxKey"])

        assertEquals("FEXCore", decoded.emulator.emulator)
        assertEquals("2611", decoded.emulator.fexcoreVersion)
        assertEquals("PERFORMANCE", decoded.emulator.fexcorePreset)
        assertEquals("0,1,2,3,4,5,6,7", decoded.emulator.cpuList)
        assertEquals("4,5,6,7", decoded.emulator.cpuListWoW64)
        assertTrue(decoded.emulator.syncCpuTopology)
        assertTrue(decoded.emulator.forceSsbs)

        assertEquals("pulse-audio-gn", decoded.audio.driver)
        assertEquals("zh_CN.UTF-8", decoded.wine.lcAll)
        assertEquals(WineConfig.MAIN_WINE_VERSION, decoded.wine.wineVersion)

        assertEquals(
            listOf(
                DriveMapping('F', "/storage/emulated/0"),
                DriveMapping('D', "/storage/emulated/0/Download/winlator"),
            ),
            decoded.drives,
        )

        assertTrue(decoded.hasEnvVar("WINEESYNC"))
        assertTrue(decoded.hasEnvVar("WINEESYNC=1"))
        assertTrue(decoded.hasEnvVar("TU_DEBUG=noconform,sysmem"))
        assertFalse(decoded.hasEnvVar("sysmem"))

        // Unknown extras & top-level fields survive encode -> decode round-trip!
        assertEquals("low", decoded.unknownExtras["oboeProfile"])
        assertEquals("22", decoded.unknownExtras["imgVersion"])
        assertEquals("preserve-me", decoded.unknownExtras["customUnknownKey"])
        assertEquals("\"hello\"", decoded.unknownTopLevel["futureTopLevelFlag"])

        val reEncoded = ContainerJsonCodec.encode(decoded)
        val reDecoded = ContainerJsonCodec.decode(reEncoded)

        assertEquals(decoded.id, reDecoded.id)
        assertEquals(decoded.display, reDecoded.display)
        assertEquals(decoded.graphics, reDecoded.graphics)
        assertEquals(decoded.dxWrapper, reDecoded.dxWrapper)
        assertEquals(decoded.emulator, reDecoded.emulator)
        assertEquals(decoded.audio, reDecoded.audio)
        assertEquals(decoded.video, reDecoded.video)
        assertEquals(decoded.input, reDecoded.input)
        assertEquals(decoded.wine, reDecoded.wine)
        assertEquals(decoded.drives, reDecoded.drives)
        assertEquals(decoded.env, reDecoded.env)
        assertEquals(decoded.winComponents, reDecoded.winComponents)
        assertEquals("preserve-me", reDecoded.unknownExtras["customUnknownKey"])
        assertEquals("low", reDecoded.unknownExtras["oboeProfile"])
        assertEquals("\"hello\"", reDecoded.unknownTopLevel["futureTopLevelFlag"])
    }

    @Test
    fun containerJsonCodecMigratesLegacyFieldsCleanly() {
        val legacyJson = """
            {
              "id": 3,
              "name": "Legacy",
              "graphicsDriver": "turnip-zink",
              "dxwrapper": "original-wined3d",
              "audioDriver": "PulseAudio",
              "dxcomponents": "direct3d=1,xaudio=1,builtinDecoder=ffmpeg,softwareDecoding=1",
              "extraData": {
                "displayxConfig": "backend=displayx,surfaceFormat=rgba8,presentMode=fifo,dynamicRange=hdr,performanceMode=0,presentRR=1"
              }
            }
        """.trimIndent()

        val cfg = ContainerJsonCodec.decode(legacyJson)
        assertEquals("wrapper", cfg.graphics.driver)
        assertEquals("dxvk+vkd3d", cfg.dxWrapper.wrapper)
        assertEquals("pulse-audio-gn", cfg.audio.driver)
        assertEquals(true, cfg.winComponents["direct3d"])
        assertEquals(true, cfg.winComponents["xaudio"])
        assertEquals("ffmpeg", cfg.video.builtinDecoder)
        assertTrue(cfg.video.softwareDecoding)
        assertTrue(cfg.display.trueDisplayX)
        assertEquals(SurfaceFormat.RGBA8, cfg.display.surfaceFormat)
        assertEquals("fifo", cfg.display.displayXPresentMode)
        assertEquals("hdr", cfg.display.displayXDynamicRange)
        assertFalse(cfg.display.displayXPerformanceMode)
        assertTrue(cfg.display.displayXPresentAtRefreshRate)
    }

    @Test
    fun shortcutDesktopCodecPreservesEntriesExtraDataSnapshotAndContainerId() {
        val desktopText = """
            [Desktop Entry]
            Name=Nine Sols
            Exec=env WINEPREFIX="/home/xuser/.wine" wine C:\\Games\\Nine\ Sols\\NineSols.exe
            Type=Application
            StartupWMClass=NineSols.exe
            Icon=ninesols_icon

            [Extra Data]
            screenSize=1600x900
            graphicsDriver=wrapper
            graphicsDriverConfig=vulkanVersion=1.3;version=turnip27.0.0;presentMode=mailbox
            useDisplayX=1
            trueDisplayX=1
            displayXDynamicRange=hdr
            forceSsbs=0
            envVars=WINEESYNC=1 DXVK_HUD=fps
            gameSettingsSnapshot=1
            customPresetTag=ninesols_v2
            container_id:1
        """.trimIndent()

        val spec = ShortcutDesktopCodec.decode(desktopText, "/home/xuser/Desktop/Nine Sols.desktop")
        assertEquals("Nine Sols", spec.name)
        assertEquals("C:\\\\Games\\\\Nine Sols\\\\NineSols.exe", spec.targetPath)
        assertEquals("NineSols.exe", spec.wmClass)
        assertEquals("ninesols_icon", spec.iconName)
        assertTrue(spec.isSnapshotted)
        assertEquals("container_id:1", spec.containerIdLine)
        assertEquals("ninesols_v2", spec.getExtra("customPresetTag"))

        val reEncoded = ShortcutDesktopCodec.encode(spec)
        assertTrue(reEncoded.contains("[Desktop Entry]"))
        assertTrue(reEncoded.contains("[Extra Data]"))
        assertTrue(reEncoded.contains("gameSettingsSnapshot=1"))
        assertTrue(reEncoded.contains("customPresetTag=ninesols_v2"))
        assertTrue(reEncoded.trimEnd().endsWith("container_id:1"))

        val reDecoded = ShortcutDesktopCodec.decode(reEncoded, spec.desktopFilePath)
        assertEquals(spec.overrides, reDecoded.overrides)
        assertEquals(spec.containerIdLine, reDecoded.containerIdLine)
        assertEquals(spec.desktopEntryLines, reDecoded.desktopEntryLines)
    }

    @Test
    fun effectiveLaunchConfigResolverRespectsPrecedenceAndSnapshotRules() {
        val container = ContainerJsonCodec.decode(container1FixtureJson)

        // 1. Non-snapshotted shortcut merges env and strips autoMesaGlVersionOverride from container.
        val unsnapshotted = ShortcutOverrideSpec(
            name = "Game A",
            isSnapshotted = false,
            overrides = linkedMapOf(
                "screenSize" to "1920x1080",
                "useDisplayX" to "1",
                "trueDisplayX" to "1",
                "displayXDynamicRange" to "hdr",
                "audioDriver" to "alsa-oboe",
                AudioOutputSettings.API to AudioOutputSettings.OPENSL_ES,
                AudioOutputSettings.BUFFER to "2048",
                "forceSsbs" to "0",
                "envVars" to "DXVK_HUD=1",
                "builtinDecoder" to "ffmpeg",
                "softwareDecoding" to "1",
            ),
        )
        val merged = EffectiveLaunchConfigResolver.resolve(container, unsnapshotted)
        assertEquals(1920, merged.display.screenSize.width.toInt())
        assertEquals(1080, merged.display.screenSize.height.toInt())
        assertEquals(RendererBackend.DISPLAYX, merged.display.rendererBackend)
        assertEquals(SurfaceFormat.RGBA8, merged.display.surfaceFormat) // auto-switched for DisplayX override
        assertTrue(merged.display.trueDisplayX)
        assertEquals("hdr", merged.display.displayXDynamicRange)
        assertEquals("alsa-oboe", merged.audio.driver)
        assertEquals(AudioOutputSettings.OPENSL_ES, merged.audio.alsaAudioApi)
        assertEquals("2048", merged.audio.alsaBufferSize)
        assertFalse(merged.emulator.forceSsbs)
        assertEquals("ffmpeg", merged.video.builtinDecoder)
        assertTrue(merged.video.softwareDecoding)
        // Inherited container env kept except auto-injected MESA_GL_VERSION_OVERRIDE
        assertEquals("1", merged.env["WINEESYNC"])
        assertEquals("1", merged.env["DXVK_HUD"])
        assertFalse(merged.env.containsKey("MESA_GL_VERSION_OVERRIDE"))

        // 2. Snapshotted shortcut uses its own envVars verbatim (does NOT leak container env).
        val snapshotted = ShortcutOverrideSpec(
            name = "Game B",
            isSnapshotted = true,
            overrides = linkedMapOf(
                "gameSettingsSnapshot" to "1",
                "envVars" to "ONLY_SHORTCUT=1",
                "emulator" to "Box64",
                "box64Preset" to "PERFORMANCE",
                "nativeFpsLimit" to "30",
            ),
        )
        val isolated = EffectiveLaunchConfigResolver.resolve(container, snapshotted)
        assertEquals(mapOf("ONLY_SHORTCUT" to "1"), isolated.env)
        assertEquals("Box64", isolated.emulator.emulator)
        assertEquals("PERFORMANCE", isolated.emulator.box64Preset)
        assertEquals(30, isolated.display.fpsLimit)
        assertTrue(isolated.emulator.forceSsbs) // empty override inherits container default

        // 3. Null shortcut returns exact container config.
        assertNotNull(EffectiveLaunchConfigResolver.resolve(container, null))
        assertEquals(container, EffectiveLaunchConfigResolver.resolve(container, null))
    }

    @Test
    fun containerJsonCodecPreservesSpaceContainingEnvOmittedBox64AndDisabledFrameGenSliders() {
        val original = ContainerConfig(
            id = 7,
            name = "EdgeCases",
            display = DisplayConfig(
                frameGen = FrameGenConfig(
                    engine = "wfg",
                    enabled = false,
                    multiplier = 3,
                    targetRate = 120,
                    flowScale = 85,
                ),
            ),
            emulator = EmulatorConfig(), // box64Version defaults to "" (runtime-resolved)
            env = linkedMapOf(
                "WINEESYNC" to "1",
                "GAME_TITLE" to "Nine Sols",
                "SAVE_DIR" to "/storage/emulated/0/My Games/Nine Sols",
            ),
        )

        assertEquals("", original.emulator.box64Version)

        val encoded = ContainerJsonCodec.encode(original)
        assertFalse("Omitted box64Version should not be serialized as a hardcoded version", encoded.contains("\"box64Version\""))
        assertTrue("Spaces in envVars must be escaped on encode", encoded.contains("Nine\\\\ Sols"))

        val decoded = ContainerJsonCodec.decode(encoded)
        assertEquals("", decoded.emulator.box64Version)
        assertEquals(original.env, decoded.env)
        assertEquals("Nine Sols", decoded.env["GAME_TITLE"])
        assertEquals("/storage/emulated/0/My Games/Nine Sols", decoded.env["SAVE_DIR"])
        assertEquals(original.display.frameGen, decoded.display.frameGen)
        assertFalse(decoded.display.frameGen.enabled)
        assertEquals(3, decoded.display.frameGen.multiplier)
        assertEquals(120, decoded.display.frameGen.targetRate)
        assertEquals(85, decoded.display.frameGen.flowScale)

        // JSON explicitly omitting box64Version also decodes to "" (runtime-resolved).
        val minimal = ContainerJsonCodec.decode("""{"id": 8, "name": "Minimal"}""")
        assertEquals("", minimal.emulator.box64Version)
    }

    @Test
    fun nonSnapshotShortcutMergesCompositeEnvKeysWithoutOverwritingContainerEntries() {
        val container = ContainerConfig(
            id = 9,
            env = linkedMapOf(
                "DXVK_CONFIG" to "dxgi.maxFrameRate=60",
                "WINEDLLOVERRIDES" to "d3dx9_43=n,b",
                "TU_DEBUG" to "sysmem",
                "VKD3D_CONFIG" to "nodxr",
                "MESA_VK_WSI_DEBUG" to "sw",
            ),
        )
        val shortcut = ShortcutOverrideSpec(
            name = "Composite",
            isSnapshotted = false,
            overrides = linkedMapOf(
                "envVars" to "DXVK_CONFIG=dxvk.numCompilerThreads=4 WINEDLLOVERRIDES=icu=n TU_DEBUG=deck_emu VKD3D_CONFIG=single_queue MESA_VK_WSI_DEBUG=forcesync",
            ),
        )
        val effective = EffectiveLaunchConfigResolver.resolve(container, shortcut)
        assertEquals("dxgi.maxFrameRate=60;dxvk.numCompilerThreads=4", effective.env["DXVK_CONFIG"])
        assertEquals("d3dx9_43=n,b;icu=n", effective.env["WINEDLLOVERRIDES"])
        assertEquals("sysmem,deck_emu", effective.env["TU_DEBUG"])
        assertEquals("nodxr,single_queue", effective.env["VKD3D_CONFIG"])
        assertEquals("sw,forcesync", effective.env["MESA_VK_WSI_DEBUG"])
    }
}
