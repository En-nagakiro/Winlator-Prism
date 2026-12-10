package com.winlator.cmod.core.model

import com.winlator.cmod.core.AudioOutputSettings
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.SsbsSettings
import com.winlator.cmod.xserver.ScreenInfo

/**
 * Pure function resolving the effective [ContainerConfig] for a launch given a container
 * baseline and an optional per-game [ShortcutOverrideSpec].
 *
 * Replaces scattered `shortcut != null ? shortcut.getExtra(...) : container.get...()`
 * ternaries across XServerDisplayActivity and GuestProgramLauncherComponent.
 */
object EffectiveLaunchConfigResolver {

    @JvmStatic
    fun resolve(container: ContainerConfig, shortcut: ShortcutOverrideSpec?): ContainerConfig {
        if (shortcut == null || shortcut.overrides.isEmpty()) return container

        val ov = shortcut.overrides
        val legacyDisplayX = ov["displayxConfig"]

        val rendererNative = ov["rendererNative"]?.let { it == "1" } ?: container.display.rendererNative
        val useDisplayX = ov["useDisplayX"]?.let { it == "1" }
            ?: ov["displayDriver"]?.equals("displayx", ignoreCase = true)
            ?: container.display.useDisplayX
        val trueDisplayX = ov["trueDisplayX"]?.let { it == "1" }
            ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "backend")?.equals("displayx", ignoreCase = true)
            ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "trueDisplayX")?.let { it == "1" }
            ?: container.display.trueDisplayX

        val overridesRenderer = ov.containsKey("rendererNative")
            || ov.containsKey("useDisplayX")
            || ov.containsKey("displayDriver")
        val explicitSurface = ov["surfaceFormat"]?.ifBlank { null }
            ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "surfaceFormat")
        val surfaceFormat = when {
            explicitSurface != null -> SurfaceFormat.fromWire(explicitSurface)
            !overridesRenderer -> container.display.surfaceFormat
            else -> if (useDisplayX) SurfaceFormat.RGBA8 else SurfaceFormat.BGRA8
        }

        val displayXPresentMode = ContainerJsonCodec.resolveDisplayXPresentMode(
            explicit = ov["displayXPresentMode"],
            legacyConfig = legacyDisplayX,
            backPressure = ov["displayXBackPressure"],
            fallback = container.display.displayXPresentMode,
        )

        val filterMode = ov["graphicsFilterMode"]?.toIntOrNull()
            ?: ov["rendererFilterMode"]?.toIntOrNull()
            ?: container.display.filterMode

        val hasShortcutFps = ov.containsKey("nativeFpsLimit")
            || ov.containsKey("nativeFpsLimiterEnabled")
            || ov.containsKey("graphicsFpsPreset")

        val display = container.display.copy(
            screenSize = ov["screenSize"]?.ifBlank { null }?.let { ScreenInfo(it) } ?: container.display.screenSize,
            displayServer = ov["displayServer"]?.ifBlank { null }?.let { DisplayServer.fromWire(it) }
                ?: container.display.displayServer,
            rendererBackend = RendererBackend.fromFlags(useDisplayX, rendererNative),
            rendererNative = rendererNative,
            useDisplayX = useDisplayX,
            surfaceFormat = surfaceFormat,
            presentMode = ov["rendererPresentMode"]?.ifBlank { null } ?: container.display.presentMode,
            rendererDriverId = ov["rendererDriverId"] ?: container.display.rendererDriverId,
            filterMode = filterMode,
            swapRB = ov["rendererSwapRB"]?.let { it == "1" } ?: container.display.swapRB,
            fullscreenStretched = ov["fullscreenStretched"]?.let { it == "1" } ?: container.display.fullscreenStretched,
            simTouchScreen = ov["simTouchScreen"]?.let { it == "1" } ?: container.display.simTouchScreen,
            trueDisplayX = trueDisplayX,
            displayXPerformanceMode = (ov["displayXPerformanceMode"]
                ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "performanceMode"))
                ?.let { it == "1" } ?: container.display.displayXPerformanceMode,
            displayXPresentAtRefreshRate = (ov["displayXPresentAtRefreshRate"]
                ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "presentRR"))
                ?.let { it == "1" } ?: container.display.displayXPresentAtRefreshRate,
            displayXPresentMode = displayXPresentMode,
            displayXDynamicRange = (ov["displayXDynamicRange"]
                ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "dynamicRange"))
                ?.let { DisplayConfig.normalizeDynamicRange(it) } ?: container.display.displayXDynamicRange,
            displayXPrecisePresentation = (ov["displayXPrecisePresentation"]
                ?: ContainerJsonCodec.legacyDisplayXValue(legacyDisplayX, "precisePresentation"))
                ?.let { it == "1" } ?: container.display.displayXPrecisePresentation,
            frameGen = container.display.frameGen.copy(
                engine = ov["frameGenEngine"]?.ifBlank { null } ?: container.display.frameGen.engine,
                enabled = ov["frameGen"]?.let { it == "1" } ?: container.display.frameGen.enabled,
                multiplier = ov["frameGenMultiplier"]?.toIntOrNull() ?: container.display.frameGen.multiplier,
                targetRate = ov["frameGenTargetRate"]?.toIntOrNull() ?: container.display.frameGen.targetRate,
                flowScale = ov["frameGenFlowScale"]?.toIntOrNull() ?: container.display.frameGen.flowScale,
            ),
            postFxMode = ov["graphicsPostFXMode"]?.toIntOrNull() ?: container.display.postFxMode,
            colorMode = ov["graphicsColorMode"]?.toIntOrNull() ?: container.display.colorMode,
            sharpness = ov["graphicsSharpness"]?.toIntOrNull() ?: container.display.sharpness,
            fpsLimit = if (hasShortcutFps) ov["nativeFpsLimit"]?.toIntOrNull() ?: 0 else container.display.fpsLimit,
            fpsLimiterEnabled = if (hasShortcutFps) ov["nativeFpsLimiterEnabled"]?.let { it == "1" } else container.display.fpsLimiterEnabled,
            fpsPreset = if (hasShortcutFps) ov["graphicsFpsPreset"]?.toIntOrNull() ?: 0 else container.display.fpsPreset,
            hudMode = ov["hudMode"]?.toIntOrNull() ?: container.display.hudMode,
        )

        val resolvedDriver = ov["graphicsDriver"]?.ifBlank { null }
            ?.let { GraphicsConfig.normalizeLegacyDriver(it) }
            ?: container.graphics.driver
        val resolvedFreedreno = ov["freedrenoVersion"]?.ifBlank { null } ?: container.graphics.freedrenoVersion
        val graphics = ov["graphicsDriverConfig"]?.ifBlank { null }?.let { raw ->
            ContainerJsonCodec.parseGraphicsConfig(resolvedDriver, raw, resolvedFreedreno)
        } ?: container.graphics.copy(
            driver = resolvedDriver,
            freedrenoVersion = resolvedFreedreno,
        )

        val resolvedDxWrapperName = ov["dxwrapper"]?.ifBlank { null }
            ?.let { DxWrapperConfig.normalizeLegacyWrapper(it) }
            ?: container.dxWrapper.wrapper
        val dxWrapper = ov["dxwrapperConfig"]?.ifBlank { null }?.let { raw ->
            ContainerJsonCodec.parseDxWrapperConfig(resolvedDxWrapperName, raw)
        } ?: container.dxWrapper.copy(wrapper = resolvedDxWrapperName)

        val emulator = container.emulator.copy(
            emulator = ov["emulator"]?.ifBlank { null } ?: container.emulator.emulator,
            box64Version = ov["box64Version"]?.ifBlank { null } ?: container.emulator.box64Version,
            box64Preset = ov["box64Preset"]?.ifBlank { null } ?: container.emulator.box64Preset,
            fexcoreVersion = ov["fexcoreVersion"]?.ifBlank { null } ?: container.emulator.fexcoreVersion,
            fexcorePreset = ov["fexcorePreset"]?.ifBlank { null } ?: container.emulator.fexcorePreset,
            forceSsbs = SsbsSettings.resolve(container.emulator.forceSsbs, ov["forceSsbs"] ?: ""),
            cpuList = ov["cpuList"]?.ifBlank { null } ?: container.emulator.cpuList,
            cpuListWoW64 = ov["cpuListWoW64"]?.ifBlank { null } ?: container.emulator.cpuListWoW64,
            syncCpuTopology = ov["syncCpuTopology"]?.let { it == "1" } ?: container.emulator.syncCpuTopology,
        )

        val audio = container.audio.copy(
            driver = ov["audioDriver"]?.ifBlank { null }?.let { AudioConfig.normalizeDriver(it) }
                ?: container.audio.driver,
            alsaAudioApi = ov[AudioOutputSettings.API]?.ifBlank { null } ?: container.audio.alsaAudioApi,
            alsaBufferSize = ov[AudioOutputSettings.BUFFER]?.ifBlank { null } ?: container.audio.alsaBufferSize,
            pulseLatencyMs = ov[AudioOutputSettings.LATENCY]?.ifBlank { null } ?: container.audio.pulseLatencyMs,
            midiSoundFont = ov["midiSoundFont"] ?: container.audio.midiSoundFont,
        )

        val shortcutEnvRaw = ov["envVars"]
        val shortcutWinCompRaw = ov["wincomponents"]
        val video = VideoConfig(
            builtinDecoder = ContainerJsonCodec.resolveVideoDecoder(
                saved = ov["builtinDecoder"],
                legacy = ContainerJsonCodec.extractKeyFromCsvOrEnv(shortcutWinCompRaw, "builtinDecoder", false),
                envValue = ContainerJsonCodec.extractKeyFromCsvOrEnv(shortcutEnvRaw, "WINE_USE_DMO", true),
                inherited = container.video.builtinDecoder,
            ),
            softwareDecoding = ContainerJsonCodec.resolveSoftwareDecoding(
                saved = ov["softwareDecoding"],
                legacy = ContainerJsonCodec.extractKeyFromCsvOrEnv(shortcutWinCompRaw, "softwareDecoding", false),
                envValue = ContainerJsonCodec.extractKeyFromCsvOrEnv(
                    shortcutEnvRaw,
                    "WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER",
                    true,
                ),
                inherited = container.video.softwareDecoding,
            ),
        )

        val input = container.input.copy(
            inputType = ov["inputType"]?.toIntOrNull() ?: container.input.inputType,
            exclusiveXInput = ov["exclusiveXInput"]?.let { it == "1" } ?: container.input.exclusiveXInput,
            mouseWarpOverride = ov["mouseWarpOverride"] ?: container.input.mouseWarpOverride,
        )

        val wine = container.wine.copy(
            startupSelection = ov["startupSelection"]?.toIntOrNull()?.toByte() ?: container.wine.startupSelection,
            lcAll = ov["lc_all"] ?: container.wine.lcAll,
        )

        val effectiveEnv = resolveEffectiveEnv(container, shortcut)
        val winComponents = if (!shortcutWinCompRaw.isNullOrBlank()) {
            ContainerJsonCodec.parseWinComponents(shortcutWinCompRaw)
        } else {
            container.winComponents
        }

        return container.copy(
            display = display,
            graphics = graphics,
            dxWrapper = dxWrapper,
            emulator = emulator,
            audio = audio,
            video = video,
            input = input,
            wine = wine,
            env = effectiveEnv,
            winComponents = winComponents,
        )
    }

    private fun resolveEffectiveEnv(
        container: ContainerConfig,
        shortcut: ShortcutOverrideSpec,
    ): Map<String, String> {
        val shortcutEnvRaw = shortcut.overrides["envVars"]
        if (shortcut.isSnapshotted) {
            return if (shortcutEnvRaw != null) EnvVars(shortcutEnvRaw).toMap() else container.env
        }
        val merged = EnvVars()
        val stripContainerAutoMesa = container.unknownExtras["autoMesaGlVersionOverride"] == "1"
        for ((k, v) in container.env) {
            if (stripContainerAutoMesa && k == "MESA_GL_VERSION_OVERRIDE") continue
            merged.put(k, v)
        }
        if (!shortcutEnvRaw.isNullOrBlank()) {
            val stripShortcutAutoMesa = shortcut.overrides["autoMesaGlVersionOverride"] == "1"
            val incoming = LinkedHashMap<String, String>()
            for ((k, v) in EnvVars(shortcutEnvRaw).toMap()) {
                if (stripShortcutAutoMesa && k == "MESA_GL_VERSION_OVERRIDE") continue
                incoming[k] = v
            }
            merged.putAllMergingCompositeKeys(incoming)
        }
        return merged.toMap()
    }
}
