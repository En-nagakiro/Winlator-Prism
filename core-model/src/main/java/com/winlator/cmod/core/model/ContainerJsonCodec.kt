package com.winlator.cmod.core.model

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.winlator.cmod.core.AudioOutputSettings
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.xserver.ScreenInfo

/**
 * Dual-compatible JSON codec for on-device `container.json` / `.container` files.
 *
 * Supports all 4 legacy embedded string encodings (`graphicsDriverConfig` `;`,
 * `dxwrapperConfig`/`wincomponents` `,`, `envVars` space, `drives` `<Letter>:<path>`)
 * and preserves all unrecognized keys in `unknownExtras`, `extraParams`, and `unknownTopLevel`
 * for lossless round-trip migration of existing containers.
 */
object ContainerJsonCodec {
    private val gson = GsonBuilder().disableHtmlEscaping().create()

    private val KNOWN_TOP_LEVEL_KEYS = setOf(
        "id", "name", "schemaVersion", "screenSize", "envVars",
        "cpuList", "cpuListWoW64", "syncCpuTopology",
        "graphicsDriver", "graphicsDriverConfig",
        "rendererNative", "rendererPresentMode", "rendererDriverId",
        "rendererFilterMode", "rendererSwapRB",
        "emulator", "dxwrapper", "dxwrapperConfig",
        "audioDriver", "wincomponents", "dxcomponents",
        "drives", "showFPS", "fullscreenStretched",
        "inputType", "startupSelection",
        "box64Version", "box64Preset", "fexcoreVersion", "fexcorePreset",
        "desktopTheme", "extraData", "midiSoundFont", "lc_all",
        "primaryController", "controllerMapping", "exclusiveXInput",
        "forceSsbs", "wineVersion",
    )

    private val KNOWN_EXTRA_KEYS = setOf(
        "displayServer", "useDisplayX", "displayDriver", "trueDisplayX",
        "surfaceFormat", "displayXPerformanceMode", "displayXPresentAtRefreshRate",
        "displayXPresentMode", "displayXBackPressure", "displayXDynamicRange",
        "displayXPrecisePresentation", "displayxConfig",
        "graphicsFilterMode", "graphicsSharpness", "graphicsPostFXMode", "graphicsColorMode",
        "frameGenEngine", "frameGen", "frameGenMultiplier", "frameGenTargetRate", "frameGenFlowScale",
        "nativeFpsLimit", "nativeFpsLimiterEnabled", "graphicsFpsPreset",
        "hudMode", "simTouchScreen", "freedrenoVersion",
        AudioOutputSettings.API, AudioOutputSettings.BUFFER, AudioOutputSettings.LATENCY,
        "builtinDecoder", "softwareDecoding", "mouseWarpOverride",
    )

    private val KNOWN_GRAPHICS_CONFIG_KEYS = setOf(
        "vulkanVersion", "version", "blacklistedExtensions", "maxDeviceMemory",
        "presentMode", "syncFrame", "disablePresentWait", "resourceType",
        "bcnEmulation", "bcnEmulationType", "bcnEmulationCache", "gpuName",
    )

    private val KNOWN_DXWRAPPER_CONFIG_KEYS = setOf(
        "version", "framerate", "maxFrameLatency", "async", "asyncCache",
        "vkd3dVersion", "vkd3dLevel", "ddrawrapper", "csmt",
        "gpuName", "videoMemorySize", "strict_shader_math",
        "OffscreenRenderingMode", "renderer",
    )

    @JvmStatic
    fun isKnownExtraKey(key: String): Boolean = key in KNOWN_EXTRA_KEYS

    @JvmStatic
    fun decode(json: String): ContainerConfig {
        val root = JsonParser.parseString(json).asJsonObject
        val id = root.optInt("id", 1)
        val name = root.optString("name", "Container-$id")
        val schemaVersion = root.optInt("schemaVersion", ContainerConfig.CURRENT_SCHEMA_VERSION)

        val extraMap = LinkedHashMap<String, String>()
        val extraObj = root.get("extraData")?.takeIf { it.isJsonObject }?.asJsonObject
        if (extraObj != null) {
            for ((k, v) in extraObj.entrySet()) {
                if (!v.isJsonNull) {
                    extraMap[k] = if (v.isJsonPrimitive) v.asString else gson.toJson(v)
                }
            }
        }

        val rawWinComponents = root.optString("wincomponents")
            ?: root.optString("dxcomponents")
            ?: ""
        val rawEnvVars = root.optString("envVars") ?: ""

        // Legacy Pipetto video keys inside wincomponents or envVars
        val legacyBuiltinDecoder = extractKeyFromCsvOrEnv(rawWinComponents, "builtinDecoder", false)
        val legacySoftwareDecode = extractKeyFromCsvOrEnv(rawWinComponents, "softwareDecoding", false)
        val envUseDmo = extractKeyFromCsvOrEnv(rawEnvVars, "WINE_USE_DMO", true)
        val envSoftDecode = extractKeyFromCsvOrEnv(rawEnvVars, "WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", true)

        val video = VideoConfig(
            builtinDecoder = resolveVideoDecoder(
                extraMap["builtinDecoder"],
                legacyBuiltinDecoder,
                envUseDmo,
                VideoConfig.DEFAULT_DECODER,
            ),
            softwareDecoding = resolveSoftwareDecoding(
                extraMap["softwareDecoding"],
                legacySoftwareDecode,
                envSoftDecode,
                false,
            ),
        )

        val legacyDisplayX = extraMap["displayxConfig"]
        val rendererNative = root.optBoolean("rendererNative", false)
        val useDisplayX = extraMap["useDisplayX"]?.let { it == "1" }
            ?: extraMap["displayDriver"]?.equals("displayx", ignoreCase = true)
            ?: false
        val trueDisplayX = extraMap["trueDisplayX"]?.let { it == "1" }
            ?: legacyDisplayXValue(legacyDisplayX, "backend")?.equals("displayx", ignoreCase = true)
            ?: (legacyDisplayXValue(legacyDisplayX, "trueDisplayX") == "1")
        val defaultSurface = if (useDisplayX) SurfaceFormat.RGBA8 else SurfaceFormat.BGRA8
        val surfaceFormat = SurfaceFormat.fromWire(
            extraMap["surfaceFormat"] ?: legacyDisplayXValue(legacyDisplayX, "surfaceFormat"),
            defaultSurface,
        )
        val displayXPresentMode = resolveDisplayXPresentMode(
            explicit = extraMap["displayXPresentMode"],
            legacyConfig = legacyDisplayX,
            backPressure = extraMap["displayXBackPressure"],
            fallback = "auto",
        )
        val showFPS = root.optBoolean("showFPS", false)
        val hudMode = extraMap["hudMode"]?.toIntOrNull() ?: if (showFPS) 2 else 0
        val filterMode = extraMap["graphicsFilterMode"]?.toIntOrNull()
            ?: root.optInt("rendererFilterMode", 0)

        val display = DisplayConfig(
            screenSize = ScreenInfo(root.optString("screenSize", "1280x720")),
            displayServer = DisplayServer.fromWire(extraMap["displayServer"]),
            rendererBackend = RendererBackend.fromFlags(useDisplayX, rendererNative),
            rendererNative = rendererNative,
            useDisplayX = useDisplayX,
            surfaceFormat = surfaceFormat,
            presentMode = root.optString("rendererPresentMode", "fifo"),
            rendererDriverId = root.optString("rendererDriverId", "system"),
            filterMode = filterMode,
            swapRB = root.optBoolean("rendererSwapRB", false),
            fullscreenStretched = root.optBoolean("fullscreenStretched", false),
            simTouchScreen = extraMap["simTouchScreen"] == "1",
            trueDisplayX = trueDisplayX,
            displayXPerformanceMode = (extraMap["displayXPerformanceMode"]
                ?: legacyDisplayXValue(legacyDisplayX, "performanceMode") ?: "1") == "1",
            displayXPresentAtRefreshRate = (extraMap["displayXPresentAtRefreshRate"]
                ?: legacyDisplayXValue(legacyDisplayX, "presentRR") ?: "0") == "1",
            displayXPresentMode = displayXPresentMode,
            displayXDynamicRange = DisplayConfig.normalizeDynamicRange(
                extraMap["displayXDynamicRange"] ?: legacyDisplayXValue(legacyDisplayX, "dynamicRange"),
            ),
            displayXPrecisePresentation = (extraMap["displayXPrecisePresentation"]
                ?: legacyDisplayXValue(legacyDisplayX, "precisePresentation") ?: "0") == "1",
            frameGen = FrameGenConfig(
                engine = extraMap["frameGenEngine"]?.ifBlank { "wfg" } ?: "wfg",
                enabled = extraMap["frameGen"] == "1",
                multiplier = extraMap["frameGenMultiplier"]?.toIntOrNull() ?: 2,
                targetRate = extraMap["frameGenTargetRate"]?.toIntOrNull() ?: -1,
                flowScale = extraMap["frameGenFlowScale"]?.toIntOrNull() ?: 70,
            ),
            postFxMode = extraMap["graphicsPostFXMode"]?.toIntOrNull() ?: 0,
            colorMode = extraMap["graphicsColorMode"]?.toIntOrNull() ?: 0,
            sharpness = extraMap["graphicsSharpness"]?.toIntOrNull() ?: 50,
            fpsLimit = extraMap["nativeFpsLimit"]?.toIntOrNull() ?: 0,
            fpsLimiterEnabled = extraMap["nativeFpsLimiterEnabled"]?.let { it == "1" },
            fpsPreset = extraMap["graphicsFpsPreset"]?.toIntOrNull() ?: 0,
            hudMode = hudMode,
            showFPS = showFPS,
        )

        val graphics = parseGraphicsConfig(
            driver = GraphicsConfig.normalizeLegacyDriver(root.optString("graphicsDriver", GraphicsConfig.DEFAULT_DRIVER)),
            rawConfig = root.optString("graphicsDriverConfig") ?: "",
            freedrenoVersion = extraMap["freedrenoVersion"] ?: "Bundled",
        )

        val dxWrapper = parseDxWrapperConfig(
            wrapper = DxWrapperConfig.normalizeLegacyWrapper(root.optString("dxwrapper", DxWrapperConfig.DEFAULT_WRAPPER)),
            rawConfig = root.optString("dxwrapperConfig") ?: "",
        )

        val emulator = EmulatorConfig(
            emulator = root.optString("emulator")?.ifBlank { null } ?: EmulatorConfig.DEFAULT_EMULATOR,
            box64Version = root.optString("box64Version") ?: "",
            box64Preset = root.optString("box64Preset", "COMPATIBILITY"),
            fexcoreVersion = root.optString("fexcoreVersion") ?: EmulatorConfig.DEFAULT_FEXCORE_VERSION,
            fexcorePreset = root.optString("fexcorePreset", "INTERMEDIATE"),
            forceSsbs = root.optBoolean("forceSsbs", true),
            cpuList = root.optString("cpuList") ?: "",
            cpuListWoW64 = root.optString("cpuListWoW64") ?: "",
            syncCpuTopology = root.optBoolean("syncCpuTopology", false),
        )

        val audio = AudioConfig(
            driver = AudioConfig.normalizeDriver(root.optString("audioDriver", AudioConfig.DEFAULT_DRIVER)),
            alsaAudioApi = extraMap[AudioOutputSettings.API] ?: AudioOutputSettings.AUTO,
            alsaBufferSize = extraMap[AudioOutputSettings.BUFFER] ?: AudioOutputSettings.AUTO,
            pulseLatencyMs = extraMap[AudioOutputSettings.LATENCY] ?: AudioOutputSettings.AUTO,
            midiSoundFont = root.optString("midiSoundFont", ""),
        )

        val input = InputConfig(
            inputType = root.optInt("inputType", 4),
            exclusiveXInput = root.optBoolean("exclusiveXInput", true),
            primaryController = root.optIntOrNull("primaryController"),
            controllerMapping = root.optString("controllerMapping"),
            mouseWarpOverride = extraMap["mouseWarpOverride"],
        )

        val wine = WineConfig(
            wineVersion = root.optString("wineVersion")?.ifBlank { null } ?: WineConfig.MAIN_WINE_VERSION,
            startupSelection = root.optInt("startupSelection", WineConfig.STARTUP_SELECTION_ESSENTIAL.toInt()).toByte(),
            lcAll = root.optString("lc_all", ""),
            desktopTheme = root.optString("desktopTheme", WineConfig.DEFAULT_DESKTOP_THEME),
        )

        val drives = DriveMapping.parseAll(root.optString("drives"))
        val env = EnvVars(rawEnvVars).toMap()
        val winComponents = parseWinComponents(rawWinComponents)

        val unknownExtras = LinkedHashMap<String, String>()
        for ((k, v) in extraMap) {
            if (k !in KNOWN_EXTRA_KEYS) unknownExtras[k] = v
        }
        // Preserve displayXBackPressure in unknownExtras if it was present and no explicit presentMode existed
        if ("displayXBackPressure" in extraMap && "displayXPresentMode" !in extraMap) {
            unknownExtras["displayXBackPressure"] = extraMap.getValue("displayXBackPressure")
        }

        val unknownTopLevel = LinkedHashMap<String, String>()
        for ((k, v) in root.entrySet()) {
            if (k !in KNOWN_TOP_LEVEL_KEYS && !v.isJsonNull) {
                unknownTopLevel[k] = gson.toJson(v)
            }
        }

        return ContainerConfig(
            id = id,
            name = name,
            schemaVersion = schemaVersion,
            display = display,
            graphics = graphics,
            dxWrapper = dxWrapper,
            emulator = emulator,
            audio = audio,
            video = video,
            input = input,
            wine = wine,
            drives = drives,
            env = env,
            winComponents = winComponents,
            unknownExtras = unknownExtras,
            unknownTopLevel = unknownTopLevel,
        )
    }

    @JvmStatic
    fun encode(config: ContainerConfig): String {
        val root = JsonObject()
        root.addProperty("id", config.id)
        root.addProperty("name", config.name)
        root.addProperty("screenSize", config.display.screenSize.toString())
        root.addProperty("envVars", EnvVars(config.env).toEscapedString())
        if (config.emulator.cpuList.isNotEmpty()) root.addProperty("cpuList", config.emulator.cpuList)
        if (config.emulator.cpuListWoW64.isNotEmpty()) root.addProperty("cpuListWoW64", config.emulator.cpuListWoW64)
        if (config.emulator.syncCpuTopology) root.addProperty("syncCpuTopology", true)

        root.addProperty("graphicsDriver", config.graphics.driver)
        root.addProperty("graphicsDriverConfig", formatGraphicsConfig(config.graphics))
        root.addProperty("rendererNative", config.display.rendererNative)
        root.addProperty("rendererPresentMode", config.display.presentMode)
        if (config.display.rendererDriverId.isNotEmpty()) {
            root.addProperty("rendererDriverId", config.display.rendererDriverId)
        }
        if (config.display.filterMode != 0) {
            root.addProperty("rendererFilterMode", config.display.filterMode)
        }
        if (config.display.swapRB) {
            root.addProperty("rendererSwapRB", true)
        }

        root.addProperty("emulator", config.emulator.emulator)
        root.addProperty("dxwrapper", config.dxWrapper.wrapper)
        root.addProperty("dxwrapperConfig", formatDxWrapperConfig(config.dxWrapper))
        root.addProperty("audioDriver", config.audio.driver)
        root.addProperty("wincomponents", formatWinComponents(config.winComponents))
        root.addProperty("drives", DriveMapping.formatAll(config.drives))
        root.addProperty("showFPS", config.display.showFPS)
        root.addProperty("fullscreenStretched", config.display.fullscreenStretched)
        root.addProperty("inputType", config.input.inputType)
        root.addProperty("startupSelection", config.wine.startupSelection.toInt())
        if (config.emulator.box64Version.isNotEmpty()) {
            root.addProperty("box64Version", config.emulator.box64Version)
        }
        root.addProperty("fexcorePreset", config.emulator.fexcorePreset)
        root.addProperty("fexcoreVersion", config.emulator.fexcoreVersion)
        root.addProperty("box64Preset", config.emulator.box64Preset)
        root.addProperty("desktopTheme", config.wine.desktopTheme)

        val extra = JsonObject()
        // Write unknownExtras first so explicitly typed fields win if keys collide
        for ((k, v) in config.unknownExtras) {
            extra.addProperty(k, v)
        }
        extra.addProperty("hudMode", config.display.hudMode.toString())
        if (config.input.mouseWarpOverride != null) {
            extra.addProperty("mouseWarpOverride", config.input.mouseWarpOverride)
        }
        if (config.display.displayServer != DisplayServer.NATIVE_X11) {
            extra.addProperty("displayServer", config.display.displayServer.wireValue)
        }
        extra.addProperty("useDisplayX", flag(config.display.useDisplayX))
        extra.addProperty("surfaceFormat", config.display.surfaceFormat.wireValue)
        extra.addProperty("trueDisplayX", flag(config.display.trueDisplayX))
        extra.addProperty("displayXPerformanceMode", flag(config.display.displayXPerformanceMode))
        extra.addProperty("displayXPresentAtRefreshRate", flag(config.display.displayXPresentAtRefreshRate))
        extra.addProperty("displayXPresentMode", config.display.displayXPresentMode)
        if (config.display.displayXDynamicRange != "sdr") {
            extra.addProperty("displayXDynamicRange", config.display.displayXDynamicRange)
        }
        extra.addProperty("displayXPrecisePresentation", flag(config.display.displayXPrecisePresentation))
        if (config.display.simTouchScreen) {
            extra.addProperty("simTouchScreen", "1")
        }
        if (config.graphics.freedrenoVersion != "Bundled") {
            extra.addProperty("freedrenoVersion", config.graphics.freedrenoVersion)
        }
        if (config.display.sharpness != 50) {
            extra.addProperty("graphicsSharpness", config.display.sharpness.toString())
        }
        if (config.display.postFxMode != 0) {
            extra.addProperty("graphicsPostFXMode", config.display.postFxMode.toString())
        }
        if (config.display.colorMode != 0) {
            extra.addProperty("graphicsColorMode", config.display.colorMode.toString())
        }
        val fg = config.display.frameGen
        if (fg.enabled || fg.engine != "wfg" || fg.multiplier != 2 || fg.targetRate != -1 || fg.flowScale != 70) {
            extra.addProperty("frameGenEngine", fg.engine)
            extra.addProperty("frameGen", flag(fg.enabled))
            extra.addProperty("frameGenMultiplier", fg.multiplier.toString())
            extra.addProperty("frameGenTargetRate", fg.targetRate.toString())
            extra.addProperty("frameGenFlowScale", fg.flowScale.toString())
        }
        if (config.display.fpsLimit > 0) {
            extra.addProperty("nativeFpsLimit", config.display.fpsLimit.toString())
        }
        if (config.display.fpsLimiterEnabled != null) {
            extra.addProperty("nativeFpsLimiterEnabled", flag(config.display.fpsLimiterEnabled))
        }
        if (config.display.fpsPreset != 0) {
            extra.addProperty("graphicsFpsPreset", config.display.fpsPreset.toString())
        }
        if (config.audio.alsaAudioApi != AudioOutputSettings.AUTO) {
            extra.addProperty(AudioOutputSettings.API, config.audio.alsaAudioApi)
        }
        if (config.audio.alsaBufferSize != AudioOutputSettings.AUTO) {
            extra.addProperty(AudioOutputSettings.BUFFER, config.audio.alsaBufferSize)
        }
        if (config.audio.pulseLatencyMs != AudioOutputSettings.AUTO) {
            extra.addProperty(AudioOutputSettings.LATENCY, config.audio.pulseLatencyMs)
        }
        if (config.video.builtinDecoder != VideoConfig.DEFAULT_DECODER) {
            extra.addProperty("builtinDecoder", config.video.builtinDecoder)
        }
        if (config.video.softwareDecoding) {
            extra.addProperty("softwareDecoding", "1")
        }
        root.add("extraData", extra)

        root.addProperty("midiSoundFont", config.audio.midiSoundFont)
        root.addProperty("lc_all", config.wine.lcAll)
        if (config.input.primaryController != null) {
            root.addProperty("primaryController", config.input.primaryController)
        }
        if (config.input.controllerMapping != null) {
            root.addProperty("controllerMapping", config.input.controllerMapping)
        }
        root.addProperty("exclusiveXInput", config.input.exclusiveXInput)
        root.addProperty("forceSsbs", config.emulator.forceSsbs)
        if (config.wine.wineVersion != WineConfig.MAIN_WINE_VERSION) {
            root.addProperty("wineVersion", config.wine.wineVersion)
        }
        for ((k, rawJson) in config.unknownTopLevel) {
            if (!root.has(k)) {
                root.add(k, runCatching { JsonParser.parseString(rawJson) }.getOrElse { JsonPrimitive(rawJson) })
            }
        }
        return gson.toJson(root)
    }

    @JvmStatic
    fun parseGraphicsConfig(
        driver: String,
        rawConfig: String,
        freedrenoVersion: String = "Bundled",
    ): GraphicsConfig {
        val kv = KeyValueSet(rawConfig, ';')
        val extras = LinkedHashMap<String, String>()
        for (pair in kv) {
            if (pair[0] !in KNOWN_GRAPHICS_CONFIG_KEYS) {
                extras[pair[0]] = pair[1]
            }
        }
        return GraphicsConfig(
            driver = driver,
            vulkanVersion = kv.get("vulkanVersion", "1.3").ifEmpty { "1.3" },
            version = kv.get("version", ""),
            blacklistedExtensions = kv.get("blacklistedExtensions", ""),
            maxDeviceMemoryMb = kv.getInt("maxDeviceMemory", 0),
            presentMode = kv.get("presentMode", "mailbox").ifEmpty { "mailbox" },
            syncFrame = kv.getBoolean("syncFrame", false),
            disablePresentWait = kv.getBoolean("disablePresentWait", false),
            resourceType = kv.get("resourceType", "auto").ifEmpty { "auto" },
            bcnEmulation = kv.get("bcnEmulation", "auto").ifEmpty { "auto" },
            bcnEmulationType = kv.get("bcnEmulationType", "compute").ifEmpty { "compute" },
            bcnEmulationCache = kv.getBoolean("bcnEmulationCache", false),
            gpuName = kv.get("gpuName", "Device").ifEmpty { "Device" },
            freedrenoVersion = freedrenoVersion,
            extraParams = extras,
        )
    }

    @JvmStatic
    fun formatGraphicsConfig(cfg: GraphicsConfig): String {
        val map = LinkedHashMap<String, String>()
        map["vulkanVersion"] = cfg.vulkanVersion
        map["version"] = cfg.version
        map["blacklistedExtensions"] = cfg.blacklistedExtensions
        map["maxDeviceMemory"] = cfg.maxDeviceMemoryMb.toString()
        map["presentMode"] = cfg.presentMode
        map["syncFrame"] = flag(cfg.syncFrame)
        map["disablePresentWait"] = flag(cfg.disablePresentWait)
        map["resourceType"] = cfg.resourceType
        map["bcnEmulation"] = cfg.bcnEmulation
        map["bcnEmulationType"] = cfg.bcnEmulationType
        map["bcnEmulationCache"] = flag(cfg.bcnEmulationCache)
        map["gpuName"] = cfg.gpuName
        for ((k, v) in cfg.extraParams) {
            if (k !in map) map[k] = v
        }
        return GraphicsDriverConfigParser.toGraphicsDriverConfig(map)
    }

    @JvmStatic
    fun parseDxWrapperConfig(wrapper: String, rawConfig: String): DxWrapperConfig {
        val kv = KeyValueSet(rawConfig, ',')
        val extras = LinkedHashMap<String, String>()
        for (pair in kv) {
            if (pair[0] !in KNOWN_DXWRAPPER_CONFIG_KEYS) {
                extras[pair[0]] = pair[1]
            }
        }
        return DxWrapperConfig(
            wrapper = wrapper,
            dxvkVersion = kv.get("version", DxWrapperConfig.DEFAULT_DXVK_VERSION)
                .ifEmpty { DxWrapperConfig.DEFAULT_DXVK_VERSION },
            vkd3dVersion = kv.get("vkd3dVersion", DxWrapperConfig.DEFAULT_VKD3D_VERSION)
                .ifEmpty { DxWrapperConfig.DEFAULT_VKD3D_VERSION },
            vkd3dFeatureLevel = kv.get("vkd3dLevel", "12_1").ifEmpty { "12_1" },
            ddrawWrapper = kv.get("ddrawrapper", "none").ifEmpty { "none" },
            framerate = kv.getInt("framerate", 60),
            maxFrameLatency = kv.getInt("maxFrameLatency", 0),
            async = kv.getBoolean("async", false),
            asyncCache = kv.getBoolean("asyncCache", false),
            csmt = kv.getInt("csmt", 3),
            gpuName = kv.get("gpuName", "NVIDIA GeForce GTX 480").ifEmpty { "NVIDIA GeForce GTX 480" },
            videoMemorySizeMb = kv.getInt("videoMemorySize", 2048),
            strictShaderMath = kv.getBoolean("strict_shader_math", true),
            offscreenRenderingMode = kv.get("OffscreenRenderingMode", "fbo").ifEmpty { "fbo" },
            wineD3dRenderer = kv.get("renderer", "gl").ifEmpty { "gl" },
            extraParams = extras,
        )
    }

    @JvmStatic
    fun formatDxWrapperConfig(cfg: DxWrapperConfig): String {
        val kv = KeyValueSet()
        kv.put("version", cfg.dxvkVersion)
        kv.put("framerate", cfg.framerate)
        if (cfg.maxFrameLatency != 0) kv.put("maxFrameLatency", cfg.maxFrameLatency)
        kv.put("async", flag(cfg.async))
        kv.put("asyncCache", flag(cfg.asyncCache))
        kv.put("vkd3dVersion", cfg.vkd3dVersion)
        kv.put("vkd3dLevel", cfg.vkd3dFeatureLevel)
        kv.put("ddrawrapper", cfg.ddrawWrapper)
        kv.put("csmt", cfg.csmt)
        kv.put("gpuName", cfg.gpuName)
        kv.put("videoMemorySize", cfg.videoMemorySizeMb)
        kv.put("strict_shader_math", flag(cfg.strictShaderMath))
        kv.put("OffscreenRenderingMode", cfg.offscreenRenderingMode)
        kv.put("renderer", cfg.wineD3dRenderer)
        for ((k, v) in cfg.extraParams) {
            if (!kv.has(k)) kv.put(k, v)
        }
        return kv.toString()
    }

    @JvmStatic
    fun parseWinComponents(raw: String?): Map<String, Boolean> {
        val parsed = KeyValueSet(raw ?: "", ',')
        val result = LinkedHashMap<String, Boolean>()
        for ((key, defaultVal) in ContainerConfig.DEFAULT_WIN_COMPONENTS) {
            result[key] = if (parsed.has(key)) parsed.getBoolean(key, defaultVal) else defaultVal
        }
        return result
    }

    @JvmStatic
    fun formatWinComponents(components: Map<String, Boolean>): String {
        val kv = KeyValueSet()
        for ((key, defaultVal) in ContainerConfig.DEFAULT_WIN_COMPONENTS) {
            kv.put(key, flag(components[key] ?: defaultVal))
        }
        return kv.toString()
    }

    internal fun legacyDisplayXValue(config: String?, key: String): String? {
        if (config.isNullOrEmpty()) return null
        val kv = KeyValueSet(config, ',')
        if (!kv.has(key)) return null
        val value = kv.get(key)
        return value.ifEmpty { null }
    }

    internal fun resolveDisplayXPresentMode(
        explicit: String?,
        legacyConfig: String?,
        backPressure: String?,
        fallback: String,
    ): String {
        val direct = explicit?.ifBlank { null } ?: legacyDisplayXValue(legacyConfig, "presentMode")
        if (!direct.isNullOrBlank()) return DisplayConfig.normalizeDisplayXPresentMode(direct)
        val bp = backPressure ?: legacyDisplayXValue(legacyConfig, "backPressure")
        return when (bp) {
            "1" -> "fifo"
            "0" -> "mailbox"
            else -> fallback
        }
    }

    internal fun extractKeyFromCsvOrEnv(text: String?, key: String, isEnv: Boolean): String? {
        if (text.isNullOrEmpty()) return null
        val parts = if (isEnv) EnvVars.tokenizeEnvString(text) else text.split(",")
        for (entry in parts) {
            val sep = entry.indexOf('=')
            if (sep == key.length && entry.regionMatches(0, key, 0, key.length)) {
                val value = entry.substring(sep + 1).trim()
                return value.ifEmpty { null }
            }
        }
        return null
    }

    internal fun resolveVideoDecoder(
        saved: String?,
        legacy: String?,
        envValue: String?,
        inherited: String,
    ): String {
        if (!saved.isNullOrBlank()) return VideoConfig.normalizeDecoder(saved)
        if (!legacy.isNullOrBlank()) return VideoConfig.normalizeDecoder(legacy)
        if (!envValue.isNullOrBlank()) {
            return if (isTruthy(envValue)) "ffmpeg" else VideoConfig.DEFAULT_DECODER
        }
        return VideoConfig.normalizeDecoder(inherited)
    }

    internal fun resolveSoftwareDecoding(
        saved: String?,
        legacy: String?,
        envValue: String?,
        inherited: Boolean,
    ): Boolean {
        if (!saved.isNullOrBlank()) return isTruthy(saved)
        if (!legacy.isNullOrBlank()) return isTruthy(legacy)
        if (!envValue.isNullOrBlank()) return isTruthy(envValue)
        return inherited
    }

    private fun isTruthy(v: String): Boolean = v == "1" || v.equals("true", ignoreCase = true)

    private fun flag(value: Boolean): String = if (value) "1" else "0"

    private fun JsonObject.optString(key: String, default: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: default

    private fun JsonObject.optString(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.optInt(key: String, default: Int): Int =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() } ?: default

    private fun JsonObject.optIntOrNull(key: String): Int? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean {
        val el: JsonElement = get(key) ?: return default
        if (!el.isJsonPrimitive) return default
        val p = el.asJsonPrimitive
        return when {
            p.isBoolean -> p.asBoolean
            p.isNumber -> p.asInt != 0
            p.isString -> p.asString == "1" || p.asString.equals("true", ignoreCase = true)
            else -> default
        }
    }
}
