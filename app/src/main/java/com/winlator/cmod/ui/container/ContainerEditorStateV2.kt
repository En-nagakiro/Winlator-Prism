package com.winlator.cmod.ui.container

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.OpenGLDriverDefaults
import com.winlator.cmod.core.PrismFrameRatePolicy
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.core.WineThemeManager
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.midi.MidiManager
import com.winlator.cmod.ui.settings.DxvkAsyncMode
import com.winlator.cmod.ui.settings.audioOutputKeys
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.defaultNewContainerDxWrapperConfig
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.envPut
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.initialCpuSelection
import com.winlator.cmod.ui.settings.normalizeLocaleValue
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.settings.writeConfig
import com.winlator.cmod.winhandler.WinHandler
import org.json.JSONArray
import java.io.File
import java.util.Locale

internal val containerComponentRowsV2 = listOf(
    "direct3d" to "Direct3D",
    "directsound" to "DirectSound",
    "directmusic" to "DirectMusic",
    "directshow" to "DirectShow",
    "directplay" to "DirectPlay",
    "xaudio" to "XAudio",
    "vcrun2010" to "Visual C++ 2010"
)

internal fun resolvePreferredContainerDriver(context: Context): String {
    runCatching { AdrenotoolsManager(context).ensureDriverLibrary(DefaultVersion.WRAPPER_ADRENO) }
    return if (GPUInformation.isDriverSupported(DefaultVersion.WRAPPER_ADRENO, context)) {
        DefaultVersion.WRAPPER_ADRENO
    } else DefaultVersion.WRAPPER
}

internal fun shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting: Boolean, extraFlag: String?): Boolean =
    isEditingExisting || extraFlag == "1"

internal class ContainerEditorStateV2(
    context: Context,
    manager: ContainerManager,
    contents: ContentsManager,
    val editing: Container?
) {
    private val preferredDriver = resolvePreferredContainerDriver(context)

    var runtime by mutableStateOf(editing?.wineVersion.orEmpty())
    var name by mutableStateOf(editing?.name ?: "Container-${manager.nextContainerId}")
    var screen by mutableStateOf(editing?.screenSize ?: Container.DEFAULT_SCREEN_SIZE)
    var builtinDecoder by mutableStateOf(editing?.getBuiltinDecoder() ?: "gstreamer")
    var softwareDecoding by mutableStateOf(editing?.getSoftwareDecoding() ?: false)
    var audio by mutableStateOf(editing?.audioDriver ?: Container.DEFAULT_AUDIO_DRIVER)
    val audioOptions = mutableStateMapOf<String, String>().apply {
        for (key in audioOutputKeys) {
            editing?.getExtra(key)?.takeIf { it.isNotEmpty() }?.let { put(key, it) }
        }
    }
    var hudMode by mutableIntStateOf(
        editing?.getExtra("hudMode", if (editing.isShowFPS) "2" else "0")?.toIntOrNull() ?: 0
    )
    var locale by mutableStateOf(
        editing?.getLC_ALL().orEmpty().ifBlank {
            if (editing == null) {
                val system = Locale.getDefault()
                normalizeLocaleValue("${system.language}_${system.country}")
            } else ""
        }
    )
    var soundFont by mutableStateOf(editing?.getMIDISoundFont().orEmpty())
    var fullscreen by mutableStateOf(editing?.isFullscreenStretched ?: false)
    var simulatedTouch by mutableStateOf((editing?.getExtra("simTouchScreen", "0") ?: "0") == "1")
    var desktopTheme by mutableStateOf(if (editing?.desktopTheme.orEmpty().startsWith("LIGHT", true)) "Light" else "Dark")
    var desktopBackground by mutableStateOf(if (editing?.desktopTheme.orEmpty().contains(",COLOR,", true)) "Solid Color" else "Image")
    var wallpaperStamp by mutableStateOf(
        WineThemeManager.getUserWallpaperFile(context).takeIf { it.isFile }?.lastModified() ?: 0L
    )
    var mouseWarp by mutableStateOf(editing?.getExtra("mouseWarpOverride", "disable") ?: "disable")
    var drives by mutableStateOf(editing?.drives ?: Container.DEFAULT_DRIVES)

    var renderer by mutableStateOf(
        when {
            editing?.getUseDisplayX() == true -> "DisplayX"
            editing?.isRendererNative == true -> "EGL"
            else -> "Vulkan"
        }
    )
    var rendererPresentMode by mutableStateOf(editing?.rendererPresentMode ?: "fifo")
    var rendererDriver by mutableStateOf(editing?.rendererDriverId ?: "system")
    var filterMode by mutableIntStateOf(editing?.rendererFilterMode ?: 0)
    var surfaceFormat by mutableStateOf(editing?.getSurfaceFormat() ?: if (renderer == "DisplayX") "rgba8" else "bgra8")
    var trueDisplayX by mutableStateOf(editing?.getTrueDisplayX() ?: false)
    var displayXPerformanceMode by mutableStateOf(editing?.getDisplayXPerformanceMode() ?: true)
    var displayXPresentAtRefreshRate by mutableStateOf(editing?.getDisplayXPresentAtRefreshRate() ?: false)
    var displayXDynamicRange by mutableStateOf(editing?.getDisplayXDynamicRange() ?: "sdr")
    var displayXPresentMode by mutableStateOf(editing?.getDisplayXPresentMode() ?: "auto")
    var displayXPrecisePresentation by mutableStateOf(editing?.getDisplayXPrecisePresentation() ?: false)
    var frameGenEngine by mutableStateOf(if (editing?.getExtra("frameGenEngine", "wfg") == "lsfg") "lsfg" else "wfg")
    var frameGenEnabled by mutableStateOf((editing?.getExtra("frameGen", "0") ?: "0") == "1")
    var frameGenMultiplier by mutableIntStateOf(
        (editing?.getExtra("frameGenMultiplier", "2") ?: "2").toIntOrNull()?.coerceIn(2, 4) ?: 2
    )
    var frameGenTargetRate by mutableIntStateOf(
        (editing?.getExtra("frameGenTargetRate", "-1") ?: "-1").toIntOrNull()?.coerceAtLeast(-1) ?: -1
    )
    var frameGenFlowScale by mutableIntStateOf(
        (editing?.getExtra("frameGenFlowScale", "70") ?: "70").toIntOrNull()?.coerceIn(25, 100) ?: 70
    )

    var graphicsDriver by mutableStateOf(
        editing?.graphicsDriver ?: if (OpenGLDriverDefaults.shouldUseFreedreno(context, preferredDriver)) {
            "freedreno"
        } else Container.DEFAULT_GRAPHICS_DRIVER
    )
    var graphicsConfig by mutableStateOf(
        (editing?.graphicsDriverConfig ?: Container.DEFAULT_GRAPHICSDRIVERCONFIG).let { original ->
            if (readConfig(original, "version", ';').isBlank()) writeConfig(original, "version", preferredDriver, ';') else original
        }
    )
    var freedrenoVersion by mutableStateOf(editing?.getExtra("freedrenoVersion", "Bundled") ?: "Bundled")
    var driverVersion by mutableStateOf(readConfig(graphicsConfig, "version", ';').ifBlank { preferredDriver })
    var blacklistedExtensions by mutableStateOf(readConfig(graphicsConfig, "blacklistedExtensions", ';'))
    var vulkanVersion by mutableStateOf(readConfig(graphicsConfig, "vulkanVersion", ';').ifBlank { "1.3" })
    var gpuName by mutableStateOf(readConfig(graphicsConfig, "gpuName", ';').ifBlank { "Device" })
    var maxMemory by mutableStateOf(readConfig(graphicsConfig, "maxDeviceMemory", ';').ifBlank { "0" })
    var driverPresentMode by mutableStateOf(readConfig(graphicsConfig, "presentMode", ';').ifBlank { "mailbox" })
    var syncFrame by mutableStateOf(readConfig(graphicsConfig, "syncFrame", ';') == "1")
    var disablePresentWait by mutableStateOf(readConfig(graphicsConfig, "disablePresentWait", ';') == "1")
    var resourceType by mutableStateOf(readConfig(graphicsConfig, "resourceType", ';').ifBlank { "auto" })
    var bcn by mutableStateOf(readConfig(graphicsConfig, "bcnEmulation", ';').ifBlank { "auto" })
    var bcnType by mutableStateOf(readConfig(graphicsConfig, "bcnEmulationType", ';').ifBlank { "compute" })
    var bcnCache by mutableStateOf(readConfig(graphicsConfig, "bcnEmulationCache", ';') == "1")

    private val initialUnifiedFrameRate = if (editing != null) {
        PrismFrameRatePolicy.resolveContainerFpsLimit(editing)
    } else {
        Container.DEFAULT_FRAME_RATE
    }
    var wrapper by mutableStateOf(editing?.dxWrapper ?: Container.DEFAULT_DXWRAPPER)
    var wrapperConfig by mutableStateOf(
        com.winlator.cmod.core.PrismRetiredComponents.sanitizeDxWrapperConfig(
            context,
            PrismFrameRatePolicy.withDxWrapperFramerate(
                editing?.dxWrapperConfig ?: defaultNewContainerDxWrapperConfig(
                    Container.DEFAULT_DXWRAPPERCONFIG,
                    Container.DEFAULT_FRAME_RATE
                ),
                initialUnifiedFrameRate
            )
        )
    )
    var dxvkVersion by mutableStateOf(readConfig(wrapperConfig, "version", ',').ifBlank { DefaultVersion.DXVK })
    var vkd3dVersion by mutableStateOf(readConfig(wrapperConfig, "vkd3dVersion", ',').ifBlank { DefaultVersion.VKD3D })
    var vkd3dLevel by mutableStateOf(readConfig(wrapperConfig, "vkd3dLevel", ',').ifBlank { "12_1" })
    var frameRate by mutableStateOf(initialUnifiedFrameRate.toString())
    var maxFrameLatency by mutableStateOf(readConfig(wrapperConfig, "maxFrameLatency", ',') == "1")
    var async by mutableStateOf(readConfig(wrapperConfig, "async", ',') == "1")
    var asyncCache by mutableStateOf(readConfig(wrapperConfig, "asyncCache", ',') == "1")
    var ddrawWrapper by mutableStateOf(readConfig(wrapperConfig, "ddrawrapper", ',').ifBlank { "none" })

    private val editingIsArm64 = editing?.wineVersion
        ?.ifBlank { WineInfo.MAIN_WINE_VERSION.identifier() }
        ?.let { ver ->
            ver.contains("arm64ec", ignoreCase = true) || runCatching {
                ver.isNotBlank() && WineInfo.fromIdentifier(context, contents, ver).isArm64EC
            }.getOrDefault(false)
        } ?: true

    var emulator by mutableStateOf(
        if (editing == null) "FEXCore"
        else normalizeContainerEmulatorForEditor(editing.emulator, editingIsArm64)
    )
    var fexVersion by mutableStateOf(editing?.fexCoreVersion ?: DefaultVersion.FEXCORE)
    var boxVersion by mutableStateOf(editing?.box64Version ?: DefaultVersion.BOX64)
    var fexPreset by mutableStateOf(editing?.fexCorePreset ?: FEXCorePreset.INTERMEDIATE)
    var boxPreset by mutableStateOf(editing?.box64Preset ?: Box64Preset.COMPATIBILITY)

    var exclusive by mutableStateOf(editing?.isExclusiveXInput ?: true)
    var forceSsbs by mutableStateOf(editing?.isForceSsbs ?: true)
    var xinput by mutableStateOf(editing?.let { (it.inputType and WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt()) != 0 } ?: true)
    var dinput by mutableStateOf(editing?.let { (it.inputType and WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()) != 0 } ?: false)
    var syncCpu by mutableStateOf(editing?.isSyncCpuTopology ?: false)

    private val cpuCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val cpu64 = mutableStateListOf<Boolean>().apply {
        addAll(initialCpuSelection(editing?.getCPUList(true), cpuCount, Container.getFallbackCPUList()))
    }
    val cpu32 = mutableStateListOf<Boolean>().apply {
        addAll(initialCpuSelection(editing?.getCPUListWoW64(true), cpuCount, Container.getFallbackCPUListWoW64()))
    }

    var startup by mutableIntStateOf(editing?.startupSelection?.toInt() ?: Container.STARTUP_SELECTION_ESSENTIAL.toInt())
    var openGlDefaultInitialized by mutableStateOf(
        shouldSkipOpenGlDefaultAutoSwitch(editing != null, editing?.getExtra("openGlDefaultInitialized", "0"))
    )
    private val initialEnvVars = cleanContainerEnvironment(editing?.envVars ?: envPut(Container.DEFAULT_ENV_VARS, "DXVK_HUD", null)).let {
        if (envValue(it, "FD_MESA_DEBUG").isNullOrBlank()) envPut(it, "FD_MESA_DEBUG", "hiprio,sysmem") else it
    }
    var envVars by mutableStateOf(
        OpenGLDriverDefaults.withoutAutomaticMesaOverride(
            initialEnvVars, editing?.getExtra("autoMesaGlVersionOverride", "0") == "1"
        )
    )
    val components = mutableStateMapOf<String, Int>().apply {
        putAll(parseContainerComponentsV2(editing?.winComponents ?: Container.DEFAULT_WINCOMPONENTS))
    }

    fun graphics(key: String, value: String) {
        graphicsConfig = writeConfig(graphicsConfig, key, value, ';')
        if (key == "blacklistedExtensions") blacklistedExtensions = value
    }

    fun selectGraphicsDriver(value: String) {
        graphicsDriver = value
    }

    fun setEnvironment(value: String) {
        envVars = cleanContainerEnvironment(value)
    }

    fun wrapperValue(key: String, value: String) {
        wrapperConfig = writeConfig(wrapperConfig, key, value, ',')
    }

    fun updateFrameRate(picked: String) {
        val normalized = PrismFrameRatePolicy.parseFpsLimit(picked).toString()
        frameRate = normalized
        wrapperValue(PrismFrameRatePolicy.KEY_FRAMERATE, normalized)
    }

    fun selectDxvkVersion(version: String) {
        dxvkVersion = version
        wrapperValue("version", version)
        when (dxvkAsyncMode(version)) {
            DxvkAsyncMode.NONE -> {
                async = false
                asyncCache = false
                wrapperValue("async", "0")
                wrapperValue("asyncCache", "0")
            }
            DxvkAsyncMode.ASYNC -> {
                async = true
                asyncCache = false
                wrapperValue("async", "1")
                wrapperValue("asyncCache", "0")
            }
            DxvkAsyncMode.GPL_ASYNC -> {
                async = true
                asyncCache = true
                wrapperValue("async", "1")
                wrapperValue("asyncCache", "1")
            }
        }
    }

    fun fingerprint(): String = listOf(
        name, screen, audio, audioOptions.toSortedMap(), builtinDecoder, softwareDecoding, hudMode, locale, soundFont,
        fullscreen, simulatedTouch, desktopTheme, desktopBackground, wallpaperStamp, mouseWarp, drives,
        renderer, rendererPresentMode, rendererDriver, filterMode, surfaceFormat, trueDisplayX,
        displayXPerformanceMode, displayXPresentAtRefreshRate, displayXPresentMode, displayXDynamicRange,
        displayXPrecisePresentation, frameGenEngine, frameGenEnabled, frameGenMultiplier,
        frameGenTargetRate, frameGenFlowScale, graphicsDriver, freedrenoVersion, graphicsConfig,
        wrapper, wrapperConfig, frameRate, emulator, fexVersion, boxVersion, fexPreset, boxPreset, exclusive, xinput, dinput,
        forceSsbs, syncCpu, startup, openGlDefaultInitialized, envVars,
        cpu64.joinToString(), cpu32.joinToString(), components.entries.sortedBy { it.key }.joinToString()
    ).joinToString("|")
}

internal fun loadContainerGpuNamesV2(context: Context): List<String> {
    val result = linkedSetOf("Device")
    runCatching {
        val array = JSONArray(FileUtils.readString(context, "gpu_cards.json"))
        for (index in 0 until array.length()) {
            val name = array.optJSONObject(index)?.optString("name").orEmpty()
            if (name.isNotBlank()) result.add(name)
        }
    }
    return result.toList()
}

internal fun loadContainerSoundFontsV2(context: Context): List<String> {
    val result = linkedSetOf("Disabled", MidiManager.DEFAULT_SF2_FILE)
    MidiManager.getSoundFontDir(context).listFiles()?.filter(File::isFile)?.sortedBy { it.name.lowercase() }?.forEach { result.add(it.name) }
    return result.toList()
}

internal fun parseContainerComponentsV2(raw: String): Map<String, Int> {
    val result = mutableMapOf<String, Int>()
    raw.split(',').forEach { token ->
        val split = token.indexOf('=')
        if (split > 0) result[token.substring(0, split)] = token.substring(split + 1).toIntOrNull()?.coerceIn(0, 1) ?: 0
    }
    containerComponentRowsV2.forEach { (key, _) -> result.putIfAbsent(key, 0) }
    return result
}

internal fun serializeContainerComponentsV2(values: Map<String, Int>): String = containerComponentRowsV2.joinToString(",") { (key, _) ->
    "$key=${values[key] ?: 0}"
}

internal fun containerDesktopThemeValueV2(theme: String, background: String, wallpaperStamp: Long): String {
    val themeId = if (theme.equals("Light", true)) WineThemeManager.Theme.LIGHT else WineThemeManager.Theme.DARK
    val backgroundId = if (background.equals("Solid Color", true)) WineThemeManager.BackgroundType.COLOR else WineThemeManager.BackgroundType.IMAGE
    return if (backgroundId == WineThemeManager.BackgroundType.IMAGE)
        "$themeId,$backgroundId,#0277bd,$wallpaperStamp"
    else
        "$themeId,$backgroundId,#0277bd"
}
