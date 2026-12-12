@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.winlator.cmod.ui.container

import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.box64.Box64PresetManager
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.OpenGLDriverDefaults
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.ImageUtils
import com.winlator.cmod.core.PrismFrameRatePolicy
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.core.WineRegistryEditor
import com.winlator.cmod.core.WineThemeManager
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.fexcore.FEXCorePresetManager
import com.winlator.cmod.midi.MidiManager
import com.winlator.cmod.ui.settings.CpuSelectorRow
import com.winlator.cmod.ui.shortcut.DriveLettersEditorV2
import com.winlator.cmod.ui.settings.DDrawWrapperChoice
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.DxvkAsyncMode
import com.winlator.cmod.ui.settings.EnvironmentVariablesEditor
import com.winlator.cmod.ui.settings.FrameGenerationSettings
import com.winlator.cmod.ui.settings.PrismFrameRateSelector
import com.winlator.cmod.ui.settings.PrismSegmentSelector
import com.winlator.cmod.ui.settings.RendererDriverSettingRow
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingDriverChoice
import com.winlator.cmod.ui.settings.SettingHintCaption
import com.winlator.cmod.ui.settings.SettingInstallChoice
import com.winlator.cmod.ui.settings.SettingMappedChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingWineRuntimeChoice
import com.winlator.cmod.ui.settings.AudioDriverOptions
import com.winlator.cmod.ui.settings.audioOutputKeys
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.settings.buildLocalSettingsCatalog
import com.winlator.cmod.ui.settings.buildLocalWineRuntimeOptions
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.defaultNewContainerDxWrapperConfig
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.envPut
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.filterDxvkForVkd3d
import com.winlator.cmod.ui.settings.initialCpuSelection
import com.winlator.cmod.ui.settings.installAdrenoDriver
import com.winlator.cmod.ui.settings.installRuntimeComponent
import com.winlator.cmod.ui.settings.installWineRuntimeComponent
import com.winlator.cmod.ui.settings.isDxvkCompatibleWithVkd3d
import com.winlator.cmod.ui.settings.isTurnipDriver
import com.winlator.cmod.ui.settings.isVkd3dEnabled
import com.winlator.cmod.ui.settings.loadSettingsCatalog
import com.winlator.cmod.ui.settings.loadWineRuntimeOptions
import com.winlator.cmod.ui.settings.localeDisplayValue
import com.winlator.cmod.ui.settings.normalizeLocaleValue
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.settings.withSelectedValues
import com.winlator.cmod.ui.settings.writeConfig
import com.winlator.cmod.winhandler.WinHandler
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

private val containerComponentRowsV2 = listOf(
    "direct3d" to "Direct3D",
    "directsound" to "DirectSound",
    "directmusic" to "DirectMusic",
    "directshow" to "DirectShow",
    "directplay" to "DirectPlay",
    "xaudio" to "XAudio",
    "vcrun2010" to "Visual C++ 2010"
)

internal fun normalizeContainerEmulatorForEditor(rawEmulator: String?, arm64: Boolean): String {
    if (!arm64) return "Box64"
    return if (rawEmulator.equals("FEXCore", ignoreCase = true)) "FEXCore" else "WOWBox64"
}

internal fun resolvePreferredContainerDriver(context: Context): String {
    runCatching { AdrenotoolsManager(context).ensureDriverLibrary(DefaultVersion.WRAPPER_ADRENO) }
    return if (GPUInformation.isDriverSupported(DefaultVersion.WRAPPER_ADRENO, context)) {
        DefaultVersion.WRAPPER_ADRENO
    } else DefaultVersion.WRAPPER
}

internal fun shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting: Boolean, extraFlag: String?): Boolean =
    isEditingExisting || extraFlag == "1"

private class ContainerEditorStateV2(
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

    var displayServer by mutableStateOf(
        if ((editing?.getExtra("displayServer", "native") ?: "native") == "native") "X++"
        else "X11"
    )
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
        PrismFrameRatePolicy.withDxWrapperFramerate(
            editing?.dxWrapperConfig ?: defaultNewContainerDxWrapperConfig(
                Container.DEFAULT_DXWRAPPERCONFIG,
                Container.DEFAULT_FRAME_RATE
            ),
            initialUnifiedFrameRate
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
        displayServer, renderer, rendererPresentMode, rendererDriver, filterMode, surfaceFormat, trueDisplayX,
        displayXPerformanceMode, displayXPresentAtRefreshRate, displayXPresentMode, displayXDynamicRange,
        displayXPrecisePresentation, frameGenEngine, frameGenEnabled, frameGenMultiplier,
        frameGenTargetRate, frameGenFlowScale, graphicsDriver, freedrenoVersion, graphicsConfig,
        wrapper, wrapperConfig, frameRate, emulator, fexVersion, boxVersion, fexPreset, boxPreset, exclusive, xinput, dinput,
        forceSsbs, syncCpu, startup, openGlDefaultInitialized, envVars,
        cpu64.joinToString(), cpu32.joinToString(), components.entries.sortedBy { it.key }.joinToString()
    ).joinToString("|")
}

@Composable
internal fun ContainerEditorV2(editId: Int?, onBack: () -> Unit, onCreated: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { ContainerManager(context) }
    val contents = remember { ContentsManager(context).apply { syncContents() } }
    val editing = remember(editId) { editId?.let(manager::getContainerById) }
    val state = remember(editing?.id) { ContainerEditorStateV2(context, manager, contents, editing) }
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf("General") }
    val categories = listOf("General", "Video", "Compatibility", "Input", "Storage", "Environment", "Advanced")
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    var revision by remember { mutableIntStateOf(0) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var creating by remember { mutableStateOf(false) }

    val initialRuntimeOptions = remember(revision) { buildLocalWineRuntimeOptions(context) }
    val runtimeOptions by produceState(initialValue = initialRuntimeOptions, revision) {
        value = initialRuntimeOptions
        value = loadWineRuntimeOptions(context)
    }
    LaunchedEffect(runtimeOptions, editing?.id) {
        if (state.runtime.isBlank()) state.runtime = runtimeOptions.firstOrNull { it.installed }?.id.orEmpty()
    }
    LaunchedEffect(editing?.id, state.driverVersion) {
        if (!state.openGlDefaultInitialized) {
            if (OpenGLDriverDefaults.shouldUseFreedreno(context, state.driverVersion)) {
                state.selectGraphicsDriver("freedreno")
            }
            state.openGlDefaultInitialized = true
        }
    }

    val selectedRuntimeLabel = runtimeOptions.firstOrNull { it.id == state.runtime }?.label.orEmpty()
    val arm64 = selectedRuntimeLabel.contains("arm64ec", true) || runCatching {
        state.runtime.isNotBlank() && WineInfo.fromIdentifier(context, contents, state.runtime).isArm64EC
    }.getOrDefault(false)

    LaunchedEffect(arm64, editing?.id) {
        if (editing == null) {
            if (arm64) {
                if (state.emulator != "FEXCore" && state.emulator != "WOWBox64") state.emulator = "FEXCore"
                if (state.boxVersion == DefaultVersion.BOX64) state.boxVersion = DefaultVersion.WOWBOX64
            } else {
                state.emulator = "Box64"
                if (state.boxVersion == DefaultVersion.WOWBOX64) state.boxVersion = DefaultVersion.BOX64
            }
        } else if (arm64 && state.emulator.equals("Box64", ignoreCase = true)) {
            state.emulator = "WOWBox64"
        }
    }

    val screenEntries = remember { context.resources.getStringArray(R.array.screen_size_entries).toList() }
    val graphicsEntries = remember { context.resources.getStringArray(R.array.graphics_driver_entries).toList() }
    val wrapperEntries = remember { context.resources.getStringArray(R.array.dxwrapper_entries).toList() }
    val audioEntries = remember { context.resources.getStringArray(R.array.audio_driver_entries).toList() }
    val localeEntries = remember { listOf("Default") + context.resources.getStringArray(R.array.some_lc_all).toList() }
    val soundFonts = remember(revision) { loadContainerSoundFontsV2(context) }
    val gpuNames = remember { loadContainerGpuNamesV2(context) }
    val fexPresets = remember { FEXCorePresetManager.getPresets(context).associate { it.id to it.name } }
    val boxPresets = remember { Box64PresetManager.getPresets("box64", context).associate { it.id to it.name } }

    val initialCatalog = remember(arm64, revision) {
        buildLocalSettingsCatalog(context, arm64)
    }
    val baseCatalog by produceState(initialValue = initialCatalog, arm64, revision) {
        value = initialCatalog
        value = loadSettingsCatalog(context, arm64)
    }
    val catalog = remember(
        baseCatalog,
        state.dxvkVersion,
        state.vkd3dVersion,
        state.fexVersion,
        state.boxVersion,
        state.driverVersion
    ) {
        baseCatalog.withSelectedValues(
            selectedDxvk = state.dxvkVersion,
            selectedVkd3d = state.vkd3dVersion,
            selectedFex = state.fexVersion,
            selectedBox = state.boxVersion,
            selectedDriver = state.driverVersion
        )
    }

    fun installRuntime(type: String, version: String, done: (String) -> Unit) {
        val key = "$type:$version"
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installed = installRuntimeComponent(context, type, version)
            installing = installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, version), Toast.LENGTH_SHORT).show()
            else {
                done(installed)
                revision++
            }
        }
    }

    fun installWine(option: WineRuntimeOption) {
        val key = "wine:${option.id}"
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installedId = installWineRuntimeComponent(context, option)
            installing = installing - key
            if (installedId == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_LONG).show()
            else {
                state.runtime = installedId
                contents.syncContents()
                revision++
            }
        }
    }

    fun installDriver(option: DriverOption) {
        val key = "driver:${option.remoteUrl ?: option.id}"
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installed = installAdrenoDriver(context, option)
            installing = installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_SHORT).show()
            else {
                state.driverVersion = installed
                state.graphics("version", installed)
                revision++
            }
        }
    }

    fun applyMouseWarp(container: Container) {
        runCatching {
            WineRegistryEditor(File(container.rootDir, ".wine/user.reg")).use { registry ->
                registry.setStringValue("Software\\Wine\\DirectInput", "MouseWarpOverride", state.mouseWarp)
            }
        }
    }

    val gameDefaultsPreserved = remember(editing?.id) { booleanArrayOf(false) }
    fun saveExisting(container: Container) {
        if (!gameDefaultsPreserved[0]) {
            com.winlator.cmod.container.Shortcut.preserveContainerGameSettings(container)
            gameDefaultsPreserved[0] = true
        }
        container.setName(state.name.trim().ifBlank { container.name })
        container.setScreenSize(normalizeResolution(state.screen))
        container.setEnvVars(cleanContainerEnvironment(state.envVars))
        container.setDrives(state.drives)
        container.setCPUList(state.cpu64.indices.filter { state.cpu64[it] }.joinToString(","))
        container.setCPUListWoW64(state.cpu32.indices.filter { state.cpu32[it] }.joinToString(","))
        container.setSyncCpuTopology(state.syncCpu)
        container.putExtra("freedrenoVersion", state.freedrenoVersion)
        container.setGraphicsDriver(state.graphicsDriver)
        container.setGraphicsDriverConfig(state.graphicsConfig)
        container.putExtra("displayServer", if (state.displayServer == "X++") "native" else "java")
        container.setRendererNative(state.renderer == "EGL")
        container.setRendererPresentMode(state.rendererPresentMode)
        container.setRendererDriverId(state.rendererDriver)
        container.setRendererFilterMode(state.filterMode)
        container.setUseDisplayX(state.renderer == "DisplayX")
        container.setSurfaceFormat(state.surfaceFormat)
        container.setTrueDisplayX(state.trueDisplayX)
        container.setDisplayXPerformanceMode(state.displayXPerformanceMode)
        container.setDisplayXPresentAtRefreshRate(state.displayXPresentAtRefreshRate)
        container.setDisplayXDynamicRange(state.displayXDynamicRange)
        container.setDisplayXPresentMode(state.displayXPresentMode)
        container.setDisplayXPrecisePresentation(state.displayXPrecisePresentation)
        container.putExtra("frameGenEngine", state.frameGenEngine)
        container.putExtra("frameGen", if (state.frameGenEnabled) "1" else "0")
        container.putExtra("frameGenMultiplier", state.frameGenMultiplier.toString())
        container.putExtra("frameGenTargetRate", state.frameGenTargetRate.toString())
        container.putExtra("frameGenFlowScale", state.frameGenFlowScale.toString())
        container.setDXWrapper(state.wrapper)
        container.setDXWrapperConfig(state.wrapperConfig)
        PrismFrameRatePolicy.writeContainerFpsLimit(container, PrismFrameRatePolicy.parseFpsLimit(state.frameRate))
        container.setBuiltinDecoder(state.builtinDecoder)
        container.setSoftwareDecoding(state.softwareDecoding)
        container.setAudioDriver(state.audio)
        for (key in audioOutputKeys) {
            container.putExtra(key, state.audioOptions[key])
        }
        container.setEmulator(if (arm64) if (state.emulator == "FEXCore") "FEXCore" else "Box64" else "Box64")
        container.setWinComponents(serializeContainerComponentsV2(state.components))
        container.setShowFPS(state.hudMode != 0)
        container.setFullscreenStretched(state.fullscreen)
        container.setExclusiveXInput(state.exclusive)
        container.setForceSsbs(state.forceSsbs)
        var inputType = 0
        if (state.xinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt()
        if (state.dinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()
        container.setInputType(inputType)
        container.setStartupSelection(state.startup.toByte())
        container.setBox64Version(state.boxVersion)
        container.setBox64Preset(state.boxPreset)
        container.setFEXCoreVersion(state.fexVersion)
        container.setFEXCorePreset(state.fexPreset)
        container.setDesktopTheme(containerDesktopThemeValueV2(state.desktopTheme, state.desktopBackground, state.wallpaperStamp))
        container.setMidiSoundFont(state.soundFont)
        container.setLC_ALL(state.locale)
        container.putExtra("hudMode", state.hudMode.toString())
        container.putExtra("simTouchScreen", if (state.simulatedTouch) "1" else "0")
        container.putExtra("mouseWarpOverride", state.mouseWarp)
        container.putExtra("openGlDefaultInitialized", if (state.openGlDefaultInitialized) "1" else "0")
        container.putExtra("autoMesaGlVersionOverride", "0")
        container.saveData()
        applyMouseWarp(container)
    }

    val fingerprint = state.fingerprint()
    LaunchedEffect(editing?.id, fingerprint, arm64) {
        if (editing != null) runCatching { saveExisting(editing) }
    }

    fun createContainer() {
        if (creating || state.runtime.isBlank()) return
        val wineInfo = WineInfo.fromIdentifier(context, contents, state.runtime)
        if (wineInfo.path.isNullOrBlank()) {
            Toast.makeText(context, uiStr(R.string.ui_selected_wine_proton_is_not_installed), Toast.LENGTH_LONG).show()
            return
        }
        creating = true
        try {
            val data = JSONObject().apply {
                put("name", state.name.trim().ifBlank { "Container-${manager.nextContainerId}" })
                put("screenSize", normalizeResolution(state.screen))
                put("envVars", cleanContainerEnvironment(state.envVars))
                put("cpuList", state.cpu64.indices.filter { state.cpu64[it] }.joinToString(","))
                put("cpuListWoW64", state.cpu32.indices.filter { state.cpu32[it] }.joinToString(","))
                if (state.syncCpu) put("syncCpuTopology", true)
                put("graphicsDriver", state.graphicsDriver)
                put("graphicsDriverConfig", state.graphicsConfig)
                put("rendererNative", state.renderer == "EGL")
                put("rendererPresentMode", state.rendererPresentMode)
                if (state.rendererDriver.isNotBlank()) put("rendererDriverId", state.rendererDriver)
                if (state.filterMode != 0) put("rendererFilterMode", state.filterMode)
                val normalizedFps = PrismFrameRatePolicy.parseFpsLimit(state.frameRate)
                put("dxwrapper", state.wrapper)
                put("dxwrapperConfig", PrismFrameRatePolicy.withDxWrapperFramerate(state.wrapperConfig, normalizedFps))
                put("audioDriver", state.audio)
                put("emulator", if (arm64) if (state.emulator == "FEXCore") "FEXCore" else "Box64" else "Box64")
                put("wincomponents", serializeContainerComponentsV2(state.components))
                put("drives", state.drives)
                put("showFPS", state.hudMode != 0)
                put("fullscreenStretched", state.fullscreen)
                put("exclusiveXInput", state.exclusive)
                put("forceSsbs", state.forceSsbs)
                var inputType = 0
                if (state.xinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt()
                if (state.dinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()
                put("inputType", inputType)
                put("startupSelection", state.startup)
                put("box64Version", state.boxVersion)
                put("box64Preset", state.boxPreset)
                put("fexcoreVersion", state.fexVersion)
                put("fexcorePreset", state.fexPreset)
                put("desktopTheme", containerDesktopThemeValueV2(state.desktopTheme, state.desktopBackground, state.wallpaperStamp))
                put("wineVersion", state.runtime)
                put("midiSoundFont", state.soundFont)
                put("lc_all", state.locale)
                put("extraData", JSONObject(state.audioOptions.toMap()).put("freedrenoVersion", state.freedrenoVersion)
                    .put("builtinDecoder", state.builtinDecoder)
                    .put("softwareDecoding", if (state.softwareDecoding) "1" else "0")
                    .put("hudMode", state.hudMode.toString())
                    .put("simTouchScreen", if (state.simulatedTouch) "1" else "0")
                    .put("mouseWarpOverride", state.mouseWarp)
                    .put("displayServer", if (state.displayServer == "X++") "native" else "java")
                    .put("useDisplayX", if (state.renderer == "DisplayX") "1" else "0")
                    .put("surfaceFormat", state.surfaceFormat)
                    .put("trueDisplayX", if (state.trueDisplayX) "1" else "0")
                    .put("displayXPerformanceMode", if (state.displayXPerformanceMode) "1" else "0")
                    .put("displayXPresentAtRefreshRate", if (state.displayXPresentAtRefreshRate) "1" else "0")
                    .put("displayXDynamicRange", state.displayXDynamicRange)
                    .put("displayXPresentMode", state.displayXPresentMode)
                    .put("displayXPrecisePresentation", if (state.displayXPrecisePresentation) "1" else "0")
                    .put("frameGenEngine", state.frameGenEngine)
                    .put("frameGen", if (state.frameGenEnabled) "1" else "0")
                    .put("frameGenMultiplier", state.frameGenMultiplier.toString())
                    .put("frameGenTargetRate", state.frameGenTargetRate.toString())
                    .put("frameGenFlowScale", state.frameGenFlowScale.toString())
                    .put("openGlDefaultInitialized", if (state.openGlDefaultInitialized) "1" else "0")
                    .put("autoMesaGlVersionOverride", "0")
                    .put(PrismFrameRatePolicy.EXTRA_LIMIT, normalizedFps.toString()))
            }
            manager.createContainerAsync(data, contents) { created ->
                creating = false
                if (created == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_create_container), Toast.LENGTH_LONG).show()
                else {
                    applyMouseWarp(created)
                    onCreated()
                }
            }
        } catch (_: Exception) {
            creating = false
            Toast.makeText(context, uiStr(R.string.ui_unable_to_create_container), Toast.LENGTH_LONG).show()
        }
    }

    val runtimeChoices = if (editing == null) runtimeOptions else runtimeOptions.filter { it.id == state.runtime }
    var showExpertSettings by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = showExpertSettings) {
        showExpertSettings = false
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            when {
                                showExpertSettings -> uiStr(R.string.prism_expert_settings_title)
                                editing == null -> uiStr(R.string.ui_new_container)
                                else -> state.name
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (showExpertSettings) showExpertSettings = false else onBack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        },
        bottomBar = {
            if (editing == null) {
                Surface(
                    modifier = Modifier.navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Button(
                        onClick = ::createContainer,
                        enabled = state.runtime.isNotBlank() && !creating,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp).height(50.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (creating) uiStr(R.string.ui_creating) else uiStr(R.string.ui_create_container), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) { padding ->
        if (!showExpertSettings) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = if (landscape) 24.dp else 14.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item("primary-container") {
                    PrismContainerPrimaryBodyV2(
                        s = state,
                        runtimes = runtimeChoices,
                        screenEntries = screenEntries,
                        catalog = catalog,
                        installing = installing,
                        installWine = ::installWine,
                        installDriver = ::installDriver,
                        onOpenExpert = { showExpertSettings = true }
                    )
                }
            }
        } else if (landscape) {
            Row(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    Modifier.width(220.dp).fillMaxHeight(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item {
                            Text(
                                uiStr(R.string.ui_container_settings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        items(categories) { item -> ContainerNavItemV2(item, category == item, pill = false) { category = item } }
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(category) {
                        ContainerCategoryV2(
                            category, state, runtimeChoices, arm64, screenEntries, graphicsEntries,
                            wrapperEntries, audioEntries, localeEntries, soundFonts, gpuNames, fexPresets,
                            boxPresets, catalog, installing, ::installWine, ::installDriver, ::installRuntime
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding)) {
                LazyRow(
                    Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(categories) { item -> ContainerNavItemV2(item, category == item, pill = true) { category = item } }
                }
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(category) {
                        ContainerCategoryV2(
                            category, state, runtimeChoices, arm64, screenEntries, graphicsEntries,
                            wrapperEntries, audioEntries, localeEntries, soundFonts, gpuNames, fexPresets,
                            boxPresets, catalog, installing, ::installWine, ::installDriver, ::installRuntime
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrismContainerPrimaryBodyV2(
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    screenEntries: List<String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit,
    installDriver: (DriverOption) -> Unit,
    onOpenExpert: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Base runtime environment
        SettingsCard {
            SettingText(uiStr(R.string.name), s.name) { s.name = it }
            SettingsDivider()
            SettingWineRuntimeChoice(
                uiStr(R.string.ui_wine_proton),
                s.runtime,
                runtimes,
                installing,
                installWine,
                hint = uiStr(R.string.prism_hint_container_runtime)
            ) { s.runtime = it }
        }

        // 2. Default display, driver & frame rate
        SettingsCard {
            var customScreenSelected by remember {
                mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
            }
            val shownScreen = if (customScreenSelected) "Custom"
            else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
            SettingChoice(uiStr(R.string.screen_size), shownScreen, screenEntries) {
                if (it.equals("Custom", true)) {
                    customScreenSelected = true
                } else {
                    customScreenSelected = false
                    s.screen = normalizeResolution(it)
                }
            }
            if (shownScreen == "Custom") {
                SettingsDivider()
                SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { s.screen = it }
            }
            catalog?.let { c ->
                SettingsDivider()
                SettingDriverChoice(
                    uiStr(R.string.ui_driver_version),
                    s.driverVersion,
                    c.drivers,
                    installing,
                    installDriver,
                    hint = uiStr(R.string.prism_hint_container_driver)
                ) {
                    s.driverVersion = it
                    s.graphics("version", it)
                }
            }
            SettingsDivider()
            PrismFrameRateSelector(
                currentFrameRate = s.frameRate,
                hint = uiStr(R.string.prism_hint_frame_rate_cap)
            ) { picked ->
                s.updateFrameRate(picked)
            }
        }

        // 3. Default touch & locale
        SettingsCard {
            SettingToggle(
                uiStr(R.string.prism_touch_direct_toggle),
                s.simulatedTouch,
                hint = uiStr(R.string.prism_hint_container_touch)
            ) { s.simulatedTouch = it }
            SettingsDivider()
            val quickLocales = listOf(
                "zh_CN.UTF-8" to uiStr(R.string.prism_locale_zh_cn),
                "ja_JP.UTF-8" to uiStr(R.string.prism_locale_ja_jp),
                "zh_TW.UTF-8" to uiStr(R.string.prism_locale_zh_tw)
            )
            PrismSegmentSelector(
                title = uiStr(R.string.prism_locale_quick_title),
                options = quickLocales,
                selected = quickLocales.firstOrNull { it.first.equals(s.locale, ignoreCase = true) }?.first ?: "",
                hint = uiStr(R.string.prism_hint_game_locale)
            ) { s.locale = it }
        }

        // 4. Windows runtimes & fixes
        SettingsCard {
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.editing,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
        }

        // 5. Expert advanced settings drill-down
        SettingsCard {
            Surface(onClick = onOpenExpert, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            uiStr(R.string.prism_expert_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            uiStr(R.string.prism_expert_container_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContainerNavItemV2(label: String, selected: Boolean, pill: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = if (pill) CircleShape else RoundedCornerShape(12.dp),
        color = if (selected) {
            if (pill) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else Color.Transparent,
        border = if (pill) {
            BorderStroke(
                0.75.dp,
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        } else null,
        modifier = if (pill) Modifier else Modifier.fillMaxWidth().padding(vertical = 1.dp)
    ) {
        Text(
            uiOptionLabel(label),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (pill) 7.dp else 10.dp),
            style = if (pill) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun ContainerCategoryV2(
    category: String,
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    arm64: Boolean,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    wrapperEntries: List<String>,
    audioEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit,
    installDriver: (DriverOption) -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                val bitmap = ImageUtils.getBitmapFromUri(context, uri, 1280) ?: error(uiStr(R.string.ui_unable_to_decode_image))
                val target = WineThemeManager.getUserWallpaperFile(context)
                target.parentFile?.mkdirs()
                if (!ImageUtils.save(bitmap, target, Bitmap.CompressFormat.PNG, 100)) error(uiStr(R.string.ui_unable_to_save_image))
                val stamp = target.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                s.desktopBackground = "Image"
                s.wallpaperStamp = stamp
            }.onFailure {
                Toast.makeText(context, uiStr(R.string.ui_unable_to_set_wallpaper_image), Toast.LENGTH_SHORT).show()
            }
        }
    }

    when (category) {
        "General" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                SettingText(uiStr(R.string.name), s.name) { s.name = it }
                SettingsDivider()
                SettingWineRuntimeChoice(
                    uiStr(R.string.ui_wine_proton),
                    s.runtime,
                    runtimes,
                    installing,
                    installWine,
                    hint = uiStr(R.string.prism_hint_container_runtime)
                ) { s.runtime = it }
            }
            SettingsCard {
                AudioDriverOptions(
                    s.audio,
                    audioEntries,
                    value = { s.audioOptions[it].orEmpty() },
                    hint = uiStr(R.string.prism_adv_hint_audio),
                    onDriverChanged = { s.audio = it },
                    onOptionsConfirmed = { s.audioOptions.putAll(it) }
                )
                SettingsDivider()
                val hudEntries = listOf("Off", "Classic", "Modern")
                SettingChoice(
                    uiStr(R.string.ui_winlator_hud),
                    hudEntries.getOrElse(s.hudMode) { "Off" },
                    hudEntries,
                    hint = uiStr(R.string.prism_adv_hint_hud)
                ) {
                    s.hudMode = hudEntries.indexOf(it).coerceAtLeast(0)
                }
            }
            SettingsCard {
                SettingToggle(
                    uiStr(R.string.ui_dxvk_hud),
                    !envValue(s.envVars, "DXVK_HUD").isNullOrBlank(),
                    hint = uiStr(R.string.prism_adv_hint_dxvk_hud)
                ) {
                    s.setEnvironment(envPut(s.envVars, "DXVK_HUD", if (it) "fps,devinfo,gpuload,version" else null))
                }
            }
            SettingsCard {
                SettingChoice(
                    uiStr(R.string.ui_locale_lc_all),
                    localeDisplayValue(s.locale),
                    localeEntries,
                    hint = uiStr(R.string.prism_hint_game_locale)
                ) {
                    s.locale = normalizeLocaleValue(it)
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.midi_sound_font),
                    s.soundFont.ifBlank { "Disabled" },
                    soundFonts,
                    hint = uiStr(R.string.prism_adv_hint_midi)
                ) {
                    s.soundFont = if (it == "Disabled") "" else it
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_fullscreen_stretched),
                    s.fullscreen,
                    hint = uiStr(R.string.prism_hint_game_stretch)
                ) { s.fullscreen = it }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.prism_touch_direct_toggle),
                    s.simulatedTouch,
                    hint = uiStr(R.string.prism_hint_container_touch)
                ) { s.simulatedTouch = it }
            }
            SettingsCard {
                SettingChoice(uiStr(R.string.ui_desktop_theme), s.desktopTheme, listOf("Dark", "Light")) { s.desktopTheme = it }
                SettingsDivider()
                SettingChoice(uiStr(R.string.ui_desktop_background), s.desktopBackground, listOf("Image", "Solid Color")) { s.desktopBackground = it }
                if (s.desktopBackground == "Image") {
                    SettingsDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                uiStr(R.string.ui_wallpaper_image),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                if (s.wallpaperStamp > 0L) uiStr(R.string.ui_custom_image) else uiStr(R.string.ui_default_wallpaper),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        TextButton(onClick = { wallpaperPicker.launch("image/*") }) {
                            Text(if (s.wallpaperStamp > 0L) uiStr(R.string.ui_change) else uiStr(R.string.ui_choose))
                        }
                    }
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.mouse_warp_override),
                    s.mouseWarp,
                    listOf("disable", "enable", "force"),
                    hint = uiStr(R.string.prism_adv_hint_mouse_warp)
                ) { s.mouseWarp = it }
            }
        }

        "Video" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                var customScreenSelected by remember {
                    mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
                }
                val shownScreen = if (customScreenSelected) "Custom"
                else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
                SettingChoice(uiStr(R.string.screen_size), shownScreen, screenEntries) {
                    if (it.equals("Custom", true)) {
                        customScreenSelected = true
                    } else {
                        customScreenSelected = false
                        s.screen = normalizeResolution(it)
                    }
                }
                if (shownScreen == "Custom") {
                    SettingsDivider()
                    SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { s.screen = it }
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_display_server),
                    s.displayServer,
                    listOf("X11", "X++"),
                    hint = uiStr(R.string.prism_adv_hint_display_server)
                ) { s.displayServer = it }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_renderer),
                    s.renderer,
                    listOf("Vulkan", "EGL", "DisplayX"),
                    hint = uiStr(R.string.prism_adv_hint_renderer)
                ) {
                    s.renderer = it
                    s.surfaceFormat = if (it == "DisplayX") "rgba8" else "bgra8"
                    if (it == "EGL" && s.filterMode > 1) s.filterMode = 0
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_surface_format),
                    if (s.surfaceFormat == "bgra8") "BGRA" else "RGBA",
                    listOf("RGBA", "BGRA"),
                    hint = uiStr(R.string.prism_adv_hint_surface_format)
                ) { s.surfaceFormat = if (it == "BGRA") "bgra8" else "rgba8" }
                if (s.renderer == "DisplayX") {
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_displayx_backend),
                        if (s.trueDisplayX) "DisplayX+" else "X11",
                        listOf("X11", "DisplayX+"),
                        hint = uiStr(R.string.prism_adv_hint_dx_backend)
                    ) {
                        s.trueDisplayX = it == "DisplayX+"
                    }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_performance_mode),
                        s.displayXPerformanceMode,
                        hint = uiStr(R.string.prism_adv_hint_dx_perf)
                    ) {
                        s.displayXPerformanceMode = it
                    }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_present_at_refresh_rate),
                        s.displayXPresentAtRefreshRate,
                        hint = uiStr(R.string.prism_adv_hint_dx_refresh)
                    ) {
                        s.displayXPresentAtRefreshRate = it
                    }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_present_mode),
                        s.displayXPresentMode,
                        listOf("auto", "mailbox", "fifo"),
                        hint = uiStr(R.string.prism_adv_hint_present_mode)
                    ) {
                        s.displayXPresentMode = it
                    }
                    if (s.trueDisplayX) {
                        SettingsDivider()
                        SettingChoice(
                            uiStr(R.string.ui_dynamic_range),
                            s.displayXDynamicRange.uppercase(),
                            listOf("SDR", "HDR"),
                            hint = uiStr(R.string.prism_adv_hint_dx_hdr)
                        ) {
                            s.displayXDynamicRange = it.lowercase()
                        }
                    }
                } else {
                    if (s.renderer != "EGL") {
                        SettingsDivider()
                        SettingChoice(
                            uiStr(R.string.ui_present_mode),
                            s.rendererPresentMode,
                            listOf("fifo", "mailbox"),
                            hint = uiStr(R.string.prism_adv_hint_present_mode)
                        ) {
                            s.rendererPresentMode = it
                        }
                        catalog?.let { c ->
                            SettingsDivider()
                            RendererDriverSettingRow(
                                selectedId = s.rendererDriver,
                                rendererDrivers = c.rendererDrivers
                            ) {
                                s.rendererDriver = it
                            }
                        }
                    }
                    SettingsDivider()
                    val filters = if (s.renderer == "EGL") listOf("Bilinear", "Nearest neighbor")
                    else listOf(
                        "Bilinear",
                        "Nearest neighbor",
                        "Snapdragon Super Resolution",
                        "AMD FidelityFX Super Resolution",
                        "Lanczos 2 (16-tap)",
                        "Color Boost"
                    )
                    SettingChoice(
                        uiStr(R.string.ui_texture_filter),
                        filters.getOrElse(s.filterMode) { filters.first() },
                        filters,
                        hint = uiStr(R.string.prism_adv_hint_texture_filter)
                    ) {
                        s.filterMode = filters.indexOf(it).coerceAtLeast(0)
                    }
                }
            }
            if (s.renderer == "Vulkan") {
                FrameGenerationSettings(
                    engine = s.frameGenEngine,
                    onEngineChanged = { s.frameGenEngine = it },
                    enabled = s.frameGenEnabled,
                    multiplier = s.frameGenMultiplier,
                    targetRate = s.frameGenTargetRate,
                    flowScale = s.frameGenFlowScale,
                    onEnabledChanged = { s.frameGenEnabled = it },
                    onMultiplierChanged = { s.frameGenMultiplier = it },
                    onTargetRateChanged = { s.frameGenTargetRate = it },
                    onFlowScaleChanged = { s.frameGenFlowScale = it },
                )
            }
            SettingsCard {
                SettingChoice(
                    uiStr(R.string.graphics_driver),
                    graphicsEntries.firstOrNull { StringUtils.parseIdentifier(it).equals(s.graphicsDriver, true) } ?: s.graphicsDriver,
                    graphicsEntries,
                    hint = uiStr(R.string.prism_adv_hint_gl_driver)
                ) { s.selectGraphicsDriver(StringUtils.parseIdentifier(it)) }
                if (s.graphicsDriver.equals("freedreno", true)) {
                    SettingsDivider()
                    SettingMappedChoice(
                        "Freedreno OpenGL",
                        s.freedrenoVersion,
                        com.winlator.cmod.contents.OpenGLDriverManager(context).versionLabels(s.freedrenoVersion),
                        hint = uiStr(R.string.prism_adv_hint_freedreno_ver)
                    ) { s.freedrenoVersion = it }
                }
                catalog?.let { c ->
                    SettingsDivider()
                    SettingDriverChoice(
                        uiStr(R.string.ui_driver_version),
                        s.driverVersion,
                        c.drivers,
                        installing,
                        installDriver,
                        hint = uiStr(R.string.prism_hint_container_driver)
                    ) {
                        s.driverVersion = it
                        s.graphics("version", it)
                    }
                    SettingsDivider()
                    ContainerVulkanExtensionsV2(context, s.driverVersion, s.blacklistedExtensions) {
                        s.graphics("blacklistedExtensions", it)
                    }
                    SettingsDivider()
                }
                SettingChoice(
                    uiStr(R.string.graphics_driver_vulkan_version),
                    s.vulkanVersion,
                    listOf("1.1", "1.2", "1.3"),
                    hint = uiStr(R.string.prism_adv_hint_vk_version)
                ) {
                    s.vulkanVersion = it; s.graphics("vulkanVersion", it)
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.gpu_name),
                    s.gpuName,
                    gpuNames,
                    hint = uiStr(R.string.prism_adv_hint_gpu_name)
                ) { s.gpuName = it; s.graphics("gpuName", it) }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.max_device_memory),
                    s.maxMemory,
                    listOf("0", "512", "1024", "2048", "3072", "4096", "6144", "8192", "12288", "16384"),
                    hint = uiStr(R.string.prism_adv_hint_max_vram)
                ) {
                    s.maxMemory = it; s.graphics("maxDeviceMemory", it)
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_driver_present_mode),
                    s.driverPresentMode,
                    listOf("mailbox", "fifo", "immediate", "relaxed"),
                    hint = uiStr(R.string.prism_adv_hint_driver_present)
                ) {
                    s.driverPresentMode = it; s.graphics("presentMode", it)
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_sync_frame),
                    s.syncFrame,
                    hint = uiStr(R.string.prism_adv_hint_sync_frame)
                ) { s.syncFrame = it; s.graphics("syncFrame", if (it) "1" else "0") }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_disable_present_wait),
                    s.disablePresentWait,
                    hint = uiStr(R.string.prism_adv_hint_no_present_wait)
                ) {
                    s.disablePresentWait = it; s.graphics("disablePresentWait", if (it) "1" else "0")
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_resource_type),
                    s.resourceType,
                    listOf("auto", "dmabuf", "ahb", "opaque"),
                    hint = uiStr(R.string.prism_adv_hint_resource_type)
                ) {
                    s.resourceType = it; s.graphics("resourceType", it)
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_bcn_emulation),
                    s.bcn,
                    listOf("none", "partial", "full", "auto"),
                    hint = uiStr(R.string.prism_adv_hint_bcn)
                ) {
                    s.bcn = it; s.graphics("bcnEmulation", it)
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_bcn_emulation_type),
                    s.bcnType,
                    listOf("software", "compute"),
                    hint = uiStr(R.string.prism_adv_hint_bcn_type)
                ) {
                    s.bcnType = it; s.graphics("bcnEmulationType", it)
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_bcn_emulation_cache),
                    s.bcnCache,
                    hint = uiStr(R.string.prism_adv_hint_bcn_cache)
                ) {
                    s.bcnCache = it; s.graphics("bcnEmulationCache", if (it) "1" else "0")
                }
            }
        }

        "Compatibility" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                val shownWrapper = wrapperEntries.firstOrNull { StringUtils.parseIdentifier(it).equals(s.wrapper, true) } ?: s.wrapper
                SettingChoice(
                    uiStr(R.string.dxwrapper),
                    shownWrapper,
                    wrapperEntries,
                    hint = uiStr(R.string.prism_hint_game_dx)
                ) { s.wrapper = StringUtils.parseIdentifier(it) }
                if (s.wrapper.contains("dxvk", true)) catalog?.let { c ->
                    val dxvkCatalog = filterDxvkForVkd3d(c.dxvk, s.vkd3dVersion)
                    SettingsDivider()
                    SettingInstallChoice(
                        uiStr(R.string.dxvk_version),
                        s.dxvkVersion,
                        dxvkCatalog,
                        installing,
                        "DXVK",
                        { v -> installRuntime("DXVK", v) { installed -> s.selectDxvkVersion(installed) } },
                        hint = uiStr(R.string.prism_adv_hint_dxvk_ver)
                    ) { s.selectDxvkVersion(it) }
                    SettingsDivider()
                    SettingInstallChoice(
                        uiStr(R.string.vkd3d_version),
                        s.vkd3dVersion,
                        c.vkd3d,
                        installing,
                        "VKD3D",
                        { v ->
                            installRuntime("VKD3D", v) { installed ->
                                s.vkd3dVersion = installed
                                s.wrapperValue("vkd3dVersion", installed)
                                if (isVkd3dEnabled(installed) && !isDxvkCompatibleWithVkd3d(s.dxvkVersion)) {
                                    c.dxvk.all.firstOrNull { candidate -> isDxvkCompatibleWithVkd3d(candidate) && candidate in c.dxvk.installed }?.let(s::selectDxvkVersion)
                                }
                            }
                        },
                        hint = uiStr(R.string.prism_adv_hint_vkd3d_ver)
                    ) {
                        s.vkd3dVersion = it
                        s.wrapperValue("vkd3dVersion", it)
                        if (isVkd3dEnabled(it) && !isDxvkCompatibleWithVkd3d(s.dxvkVersion)) {
                            c.dxvk.all.firstOrNull { candidate -> isDxvkCompatibleWithVkd3d(candidate) && candidate in c.dxvk.installed }?.let(s::selectDxvkVersion)
                        }
                    }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.vkd3d_feature_level),
                        s.vkd3dLevel,
                        listOf("12_0", "12_1", "12_2", "11_1", "11_0", "10_1", "10_0", "9_3", "9_2", "9_1"),
                        hint = uiStr(R.string.prism_adv_hint_vkd3d_level)
                    ) {
                        s.vkd3dLevel = it; s.wrapperValue("vkd3dLevel", it)
                    }
                    SettingsDivider()
                    PrismFrameRateSelector(
                        currentFrameRate = s.frameRate,
                        hint = uiStr(R.string.prism_hint_frame_rate_cap)
                    ) { picked ->
                        s.updateFrameRate(picked)
                    }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_max_frame_latency),
                        s.maxFrameLatency,
                        hint = uiStr(R.string.prism_adv_hint_max_latency)
                    ) {
                        s.maxFrameLatency = it; s.wrapperValue("maxFrameLatency", if (it) "1" else "0")
                    }
                    val asyncMode = dxvkAsyncMode(s.dxvkVersion)
                    if (asyncMode != DxvkAsyncMode.NONE) {
                        SettingsDivider()
                        SettingToggle(
                            uiStr(R.string.ui_async),
                            s.async,
                            hint = uiStr(R.string.prism_adv_hint_async)
                        ) { s.async = it; s.wrapperValue("async", if (it) "1" else "0") }
                    }
                    if (asyncMode == DxvkAsyncMode.GPL_ASYNC) {
                        SettingsDivider()
                        SettingToggle(
                            uiStr(R.string.ui_async_cache),
                            s.asyncCache,
                            hint = uiStr(R.string.prism_adv_hint_async_cache)
                        ) { s.asyncCache = it; s.wrapperValue("asyncCache", if (it) "1" else "0") }
                    }
                    SettingsDivider()
                    DDrawWrapperChoice(s.ddrawWrapper, hint = uiStr(R.string.prism_adv_hint_ddraw)) {
                        s.ddrawWrapper = it; s.wrapperValue("ddrawrapper", it)
                    }
                }
            }
            SettingsCard {
                if (arm64) {
                    SettingChoice(
                        uiStr(R.string.ui_32_bit_emulator),
                        s.emulator,
                        listOf("FEXCore", "WOWBox64"),
                        hint = uiStr(R.string.prism_adv_hint_emu32)
                    ) { s.emulator = it }
                    catalog?.let { c ->
                        SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.fexcore_version),
                            s.fexVersion,
                            c.fex,
                            installing,
                            "FEXCore",
                            { v -> installRuntime("FEXCore", v) { installed -> s.fexVersion = installed } },
                            hint = uiStr(R.string.prism_adv_hint_emu_ver)
                        ) { s.fexVersion = it }
                    }
                    SettingsDivider()
                    SettingMappedChoice(
                        uiStr(R.string.fexcore_preset),
                        s.fexPreset,
                        fexPresets,
                        hint = uiStr(R.string.prism_adv_hint_emu_preset)
                    ) { s.fexPreset = it }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_force_ssbs_cpu_speed_fix),
                        s.forceSsbs,
                        hint = uiStr(R.string.prism_adv_hint_force_ssbs)
                    ) { s.forceSsbs = it }
                }
                if (!arm64 || s.emulator == "WOWBox64") {
                    catalog?.let { c ->
                        val type = if (arm64) "WOWBox64" else "Box64"
                        val versions = if (arm64) c.wow else c.box
                        if (arm64) SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.ui_1_s_version, type),
                            s.boxVersion,
                            versions,
                            installing,
                            type,
                            { v -> installRuntime(type, v) { installed -> s.boxVersion = installed } },
                            hint = uiStr(R.string.prism_adv_hint_emu_ver)
                        ) { s.boxVersion = it }
                    }
                    SettingsDivider()
                    SettingMappedChoice(
                        uiStr(R.string.box64_preset),
                        s.boxPreset,
                        boxPresets,
                        hint = uiStr(R.string.prism_adv_hint_emu_preset)
                    ) { s.boxPreset = it }
                }
            }
        }

        "Input" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                SettingToggle(
                    uiStr(R.string.ui_exclusive_input),
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_exclusive_input)
                ) { enabled ->
                    s.exclusive = enabled
                    if (!enabled) {
                        s.xinput = true; s.dinput = true
                    } else if (s.xinput && s.dinput) s.dinput = false
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_enable_xinput),
                    s.xinput,
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_xinput)
                ) {
                    s.xinput = it; if (s.exclusive && it && s.dinput) s.dinput = false
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_enable_dinput),
                    s.dinput,
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_dinput)
                ) {
                    s.dinput = it; if (s.exclusive && it && s.xinput) s.xinput = false
                }
            }
        }

        "Storage" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DriveLettersEditorV2(
                initialDrives = s.drives,
                subtitle = uiStr(R.string.ui_changes_are_saved_with_this_container)
            ) { s.drives = it }
        }

        "Environment" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHintCaption(
                uiStr(R.string.prism_adv_hint_env_header),
                Modifier.padding(horizontal = 4.dp)
            )
            EnvironmentVariablesEditor(cleanContainerEnvironment(s.envVars), onChanged = { s.setEnvironment(it) })
        }

        else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                val startupEntries = listOf(
                    "Normal (Load all services)",
                    "Essential (Load only essential services)",
                    "Aggressive (Stop services on startup)"
                )
                SettingChoice(
                    uiStr(R.string.startup_selection),
                    startupEntries[s.startup.coerceIn(0, 2)],
                    startupEntries,
                    hint = uiStr(R.string.prism_adv_hint_startup)
                ) {
                    s.startup = startupEntries.indexOf(it).coerceAtLeast(0)
                }
            }
            SettingsCard {
                SettingToggle(
                    uiStr(R.string.ui_sync_cpu_topology),
                    s.syncCpu,
                    hint = uiStr(R.string.prism_adv_hint_sync_cpu)
                ) { s.syncCpu = it }
                SettingsDivider()
                CpuSelectorRow(
                    uiStr(R.string.processor_affinity),
                    s.cpu64,
                    hint = uiStr(R.string.prism_adv_hint_cpu64)
                ) { index, checked -> s.cpu64[index] = checked }
                SettingsDivider()
                CpuSelectorRow(
                    uiStr(R.string.processor_affinity_32_bit_apps),
                    s.cpu32,
                    hint = uiStr(R.string.prism_hint_cpu_wow64_no_cpu0)
                ) { index, checked -> s.cpu32[index] = checked }
            }
            com.winlator.cmod.ui.settings.CodecsSettings(s.builtinDecoder, s.softwareDecoding,
                { s.builtinDecoder = it }, { s.softwareDecoding = it })
            SettingsCard {
                com.winlator.cmod.components.WindowsComponentsEntry(
                    container = s.editing,
                    hint = uiStr(R.string.prism_hint_runtimes_entry)
                )
            }
            SettingsCard {
                var legacyDllsExpanded by remember { mutableStateOf(false) }
                val nativeOverrideCount = containerComponentRowsV2.count { (key, _) -> (s.components[key] ?: 0) == 1 }
                val summaryText = if (nativeOverrideCount > 0) {
                    uiStr(R.string.prism_legacy_dll_native_count, nativeOverrideCount)
                } else {
                    uiStr(R.string.prism_legacy_dll_all_builtin)
                }
                Surface(
                    onClick = { legacyDllsExpanded = !legacyDllsExpanded },
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                uiStr(R.string.prism_legacy_dll_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                summaryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            if (legacyDllsExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                }
                if (legacyDllsExpanded) {
                    SettingsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingHintCaption(
                            uiStr(R.string.prism_legacy_dll_hint),
                            Modifier.weight(1f)
                        )
                        val targetContainer = s.editing
                        if (targetContainer != null) {
                            val ctx = LocalContext.current
                            TextButton(
                                onClick = { com.winlator.cmod.components.WindowsComponents.show(ctx, targetContainer) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    uiStr(R.string.prism_legacy_dll_open_center),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    containerComponentRowsV2.forEachIndexed { index, (key, label) ->
                        val entries = listOf("Builtin (Wine)", "Native (Windows)")
                        val selected = entries[(s.components[key] ?: 0).coerceIn(0, 1)]
                        SettingChoice(label, selected, entries) { s.components[key] = entries.indexOf(it).coerceAtLeast(0) }
                        if (index != containerComponentRowsV2.lastIndex) SettingsDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun ContainerVulkanExtensionsV2(
    context: Context,
    driver: String,
    blacklisted: String,
    onChanged: (String) -> Unit
) {
    val extensions = remember(driver) {
        runCatching { GPUInformation.enumerateExtensions(driver, context).toList().sorted() }.getOrDefault(emptyList())
    }
    if (extensions.isEmpty()) {
        SettingText(
            uiStr(R.string.ui_disabled_vulkan_extensions),
            blacklisted,
            2,
            hint = uiStr(R.string.prism_adv_hint_vk_extensions)
        ) { onChanged(it.replace(" ", "")) }
        return
    }
    val disabled = blacklisted.split(',').map(String::trim).filter(String::isNotBlank).toSet()
    val enabledCount = extensions.count { it !in disabled }
    var open by remember { mutableStateOf(false) }
    Surface(onClick = { open = true }, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(uiStr(R.string.ui_vulkan_extensions), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(uiStr(R.string.ui_1_s_of_2_s_enabled, enabledCount, extensions.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            SettingHintCaption(uiStr(R.string.prism_adv_hint_vk_extensions))
        }
    }
    if (open) {
        val selected = remember(blacklisted, open, extensions) {
            mutableStateListOf<String>().apply { addAll(extensions.filter { it !in disabled }) }
        }
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surface,
            confirmButton = {
                TextButton(onClick = {
                    onChanged(extensions.filterNot { it in selected }.joinToString(",")); open = false
                }) { Text(uiStr(R.string.ui_done)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(uiStr(R.string.cancel)) } },
            title = { Text(uiStr(R.string.ui_vulkan_extensions)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(extensions) { extension ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = extension in selected,
                                onCheckedChange = { checked ->
                                    if (checked) { if (extension !in selected) selected.add(extension) } else selected.remove(extension)
                                }
                            )
                            Text(extension, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                        }
                    }
                }
            }
        )
    }
}

private fun loadContainerGpuNamesV2(context: Context): List<String> {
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

private fun loadContainerSoundFontsV2(context: Context): List<String> {
    val result = linkedSetOf("Disabled", MidiManager.DEFAULT_SF2_FILE)
    MidiManager.getSoundFontDir(context).listFiles()?.filter(File::isFile)?.sortedBy { it.name.lowercase() }?.forEach { result.add(it.name) }
    return result.toList()
}

private fun parseContainerComponentsV2(raw: String): Map<String, Int> {
    val result = mutableMapOf<String, Int>()
    raw.split(',').forEach { token ->
        val split = token.indexOf('=')
        if (split > 0) result[token.substring(0, split)] = token.substring(split + 1).toIntOrNull()?.coerceIn(0, 1) ?: 0
    }
    containerComponentRowsV2.forEach { (key, _) -> result.putIfAbsent(key, 0) }
    return result
}

private fun serializeContainerComponentsV2(values: Map<String, Int>): String = containerComponentRowsV2.joinToString(",") { (key, _) ->
    "$key=${values[key] ?: 0}"
}

private fun containerDesktopThemeValueV2(theme: String, background: String, wallpaperStamp: Long): String {
    val themeId = if (theme.equals("Light", true)) WineThemeManager.Theme.LIGHT else WineThemeManager.Theme.DARK
    val backgroundId = if (background.equals("Solid Color", true)) WineThemeManager.BackgroundType.COLOR else WineThemeManager.BackgroundType.IMAGE
    return if (backgroundId == WineThemeManager.BackgroundType.IMAGE)
        "$themeId,$backgroundId,#0277bd,$wallpaperStamp"
    else
        "$themeId,$backgroundId,#0277bd"
}
