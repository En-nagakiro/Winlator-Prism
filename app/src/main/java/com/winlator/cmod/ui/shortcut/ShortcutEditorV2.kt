@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.winlator.cmod.ui.shortcut

import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.winlator.cmod.ui.AtelierSlider
import com.winlator.cmod.ui.theme.tabularNumbers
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.winlator.cmod.R
import com.winlator.cmod.ShortcutsFragment
import com.winlator.cmod.XrActivity
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.box64.Box64PresetManager
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.container.ShortcutPresetManager
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.GameSaveManager
import com.winlator.cmod.core.OpenGLDriverDefaults
import com.winlator.cmod.core.PrismFrameRatePolicy
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.fexcore.FEXCorePresetManager
import com.winlator.cmod.inputcontrols.InputControlsManager
import com.winlator.cmod.midi.MidiManager
import com.winlator.cmod.steam.SteamLaunch
import com.winlator.cmod.ui.settings.ContainersSettingsActivity
import com.winlator.cmod.ui.settings.CpuSelectorRow
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.DxvkAsyncMode
import com.winlator.cmod.ui.settings.EnvironmentVariablesEditor
import com.winlator.cmod.ui.settings.FrameGenerationSettings
import com.winlator.cmod.ui.settings.DDrawWrapperChoice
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
import com.winlator.cmod.ui.settings.AudioDriverOptions
import com.winlator.cmod.ui.settings.audioOutputKeys
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.settings.applyHideVmFingerprint
import com.winlator.cmod.ui.settings.applyTuRenderingMode
import com.winlator.cmod.ui.settings.buildLocalSettingsCatalog
import com.winlator.cmod.ui.settings.buildLocalWineRuntimeOptions
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.envPut
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.filterDxvkForVkd3d
import com.winlator.cmod.ui.settings.installAdrenoDriver
import com.winlator.cmod.ui.settings.installRuntimeComponent
import com.winlator.cmod.ui.settings.isDxvkCompatibleWithVkd3d
import com.winlator.cmod.ui.settings.isTurnipDriver
import com.winlator.cmod.ui.settings.isVkd3dEnabled
import com.winlator.cmod.ui.settings.isVmFingerprintHidden
import com.winlator.cmod.ui.settings.loadSettingsCatalog
import com.winlator.cmod.ui.settings.loadWineRuntimeOptions
import com.winlator.cmod.ui.settings.localeDisplayValue
import com.winlator.cmod.ui.settings.normalizeLocaleValue
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.settings.resolveTuRenderingMode
import com.winlator.cmod.ui.settings.withSelectedValues
import com.winlator.cmod.ui.settings.writeConfig
import com.winlator.cmod.winhandler.WinHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val shortcutComponentRowsV2 = listOf(
    "direct3d" to "Direct3D",
    "directsound" to "DirectSound",
    "directmusic" to "DirectMusic",
    "directshow" to "DirectShow",
    "directplay" to "DirectPlay",
    "xaudio" to "XAudio",
    "vcrun2010" to "Visual C++ 2010"
)

private val execArgumentPresetsV2 = listOf(
    "-force-gfx-direct",
    "-force-d3d11-singlethreaded",
    "-force-dx9",
    "-force-d3d9",
    "-force-d3d11",
    "--force-gfx-direct",
    "--force-d3d11-singlethreaded",
    "--force-dx9",
    "--force-d3d9",
    "--force-d3d11",
    "/d3d9"
)

private data class ShortcutCategoryItemV2(val label: String, val icon: ImageVector)

private class ShortcutEditorStateV2(val shortcut: Shortcut) {
    val container: Container = shortcut.container
    val arm64 = container.getWineVersion().contains("arm64ec", true)

    var name by mutableStateOf(com.winlator.cmod.steam.SteamGames.displayName(shortcut))
    var screen by mutableStateOf(normalizeResolution(shortcut.getExtra("screenSize", container.getScreenSize())))
    var displayServer by mutableStateOf(
        if (shortcut.getExtra("displayServer", container.getExtra("displayServer", "native")) == "native")
            "X++" else "X11"
    )
    var renderer by mutableStateOf(if (shortcut.getUseDisplayX()) "DisplayX" else if (shortcut.getRendererNative()) "EGL" else "Vulkan")
    var presentMode by mutableStateOf(shortcut.getRendererPresentMode())
    var rendererDriver by mutableStateOf(shortcut.getRendererDriverId())
    var filterMode by mutableIntStateOf(shortcut.getRendererFilterMode())
    var surfaceFormat by mutableStateOf(shortcut.getSurfaceFormat())
    var trueDisplayX by mutableStateOf(shortcut.getTrueDisplayX())
    var displayXPerformanceMode by mutableStateOf(shortcut.getDisplayXPerformanceMode())
    var displayXPresentAtRefreshRate by mutableStateOf(shortcut.getDisplayXPresentAtRefreshRate())
    var displayXDynamicRange by mutableStateOf(shortcut.getDisplayXDynamicRange())
    var displayXPresentMode by mutableStateOf(shortcut.getDisplayXPresentMode())
    var displayXPrecisePresentation by mutableStateOf(shortcut.getDisplayXPrecisePresentation())
    var frameGenEngine by mutableStateOf(
        if (shortcut.getExtra("frameGenEngine", container.getExtra("frameGenEngine", "wfg")) == "lsfg") "lsfg" else "wfg"
    )
    var frameGenEnabled by mutableStateOf(
        shortcut.getExtra("frameGen", container.getExtra("frameGen", "0")) == "1"
    )
    var frameGenMultiplier by mutableIntStateOf(
        shortcut.getExtra("frameGenMultiplier", container.getExtra("frameGenMultiplier", "2"))
            .toIntOrNull()?.coerceIn(2, 4) ?: 2
    )
    var frameGenTargetRate by mutableIntStateOf(
        shortcut.getExtra("frameGenTargetRate", container.getExtra("frameGenTargetRate", "-1"))
            .toIntOrNull()?.coerceAtLeast(-1) ?: -1
    )
    var frameGenFlowScale by mutableIntStateOf(
        shortcut.getExtra("frameGenFlowScale", container.getExtra("frameGenFlowScale", "70"))
            .toIntOrNull()?.coerceIn(25, 100) ?: 70
    )

    var graphicsDriver by mutableStateOf(StringUtils.parseIdentifier(shortcut.getExtra("graphicsDriver", container.getGraphicsDriver())))
    private val defaultDriverVersion = runCatching {
        val context = container.manager.context
        if (GPUInformation.isDriverSupported(DefaultVersion.WRAPPER_ADRENO, context)) DefaultVersion.WRAPPER_ADRENO else DefaultVersion.WRAPPER
    }.getOrDefault(DefaultVersion.WRAPPER)
    var graphicsConfig by mutableStateOf(
        shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig()).let { raw ->
            if (readConfig(raw, "version", ';').isBlank()) writeConfig(raw, "version", defaultDriverVersion, ';') else raw
        }
    )
    var freedrenoVersion by mutableStateOf(shortcut.getExtra("freedrenoVersion", container.getExtra("freedrenoVersion", "Bundled")))
    var driverVersion by mutableStateOf(readConfig(graphicsConfig, "version", ';').ifBlank { defaultDriverVersion })
    var vulkanVersion by mutableStateOf(readConfig(graphicsConfig, "vulkanVersion", ';').ifBlank { "1.3" })
    var maxMemory by mutableStateOf(readConfig(graphicsConfig, "maxDeviceMemory", ';').ifBlank { "0" })
    var graphicsPresentMode by mutableStateOf(readConfig(graphicsConfig, "presentMode", ';').ifBlank { "mailbox" })
    var syncFrame by mutableStateOf(readConfig(graphicsConfig, "syncFrame", ';') == "1")
    var disablePresentWait by mutableStateOf(readConfig(graphicsConfig, "disablePresentWait", ';') == "1")
    var resourceType by mutableStateOf(readConfig(graphicsConfig, "resourceType", ';').ifBlank { "auto" })
    var bcn by mutableStateOf(readConfig(graphicsConfig, "bcnEmulation", ';').ifBlank { "auto" })
    var bcnType by mutableStateOf(readConfig(graphicsConfig, "bcnEmulationType", ';').ifBlank { "compute" })
    var bcnCache by mutableStateOf(readConfig(graphicsConfig, "bcnEmulationCache", ';') == "1")
    var gpuName by mutableStateOf(readConfig(graphicsConfig, "gpuName", ';').ifBlank { "Device" })
    var blacklistedExtensions by mutableStateOf(readConfig(graphicsConfig, "blacklistedExtensions", ';'))

    var builtinDecoder by mutableStateOf(shortcut.getBuiltinDecoder())
    var softwareDecoding by mutableStateOf(shortcut.getSoftwareDecoding())
    var audio by mutableStateOf(shortcut.getAudioDriver())
    val audioOptions = mutableStateMapOf<String, String>().apply {
        for (key in audioOutputKeys) {
            shortcut.getExtra(key).takeIf { it.isNotEmpty() }?.let { put(key, it) }
        }
    }
    private val initialUnifiedFrameRate = PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, shortcut)
    var wrapper by mutableStateOf(StringUtils.parseIdentifier(shortcut.getExtra("dxwrapper", container.getDXWrapper())))
    var wrapperConfig by mutableStateOf(
        PrismFrameRatePolicy.withDxWrapperFramerate(
            shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig()).ifBlank { Container.DEFAULT_DXWRAPPERCONFIG },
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
    var ddrawWrapper by mutableStateOf(readConfig(wrapperConfig, "ddrawrapper", ',').ifBlank { "wined3d" })
    var csmt by mutableStateOf(readConfig(wrapperConfig, "csmt", ',') != "0")
    var strictShaderMath by mutableStateOf(readConfig(wrapperConfig, "strict_shader_math", ',') == "1")
    var offscreenMode by mutableStateOf(readConfig(wrapperConfig, "OffscreenRenderingMode", ',').ifBlank { "fbo" })
    var wineRenderer by mutableStateOf(readConfig(wrapperConfig, "renderer", ',').ifBlank { "vulkan" })
    var videoMemory by mutableStateOf(readConfig(wrapperConfig, "videoMemorySize", ',').ifBlank { "2048" })

    private val emulatorRaw = StringUtils.parseIdentifier(shortcut.getExtra("emulator", container.getEmulator()))
    var emulator by mutableStateOf(if (!arm64) "Box64" else if (emulatorRaw.equals("FEXCore", true)) "FEXCore" else "WOWBox64")
    var fexVersion by mutableStateOf(shortcut.getExtra("fexcoreVersion", container.getFEXCoreVersion().orEmpty()))
    var boxVersion by mutableStateOf(shortcut.getExtra("box64Version", container.getBox64Version().orEmpty()))
    var fexPreset by mutableStateOf(shortcut.getExtra("fexcorePreset", container.getFEXCorePreset()))
    var boxPreset by mutableStateOf(shortcut.getExtra("box64Preset", container.getBox64Preset()))

    var controlsProfile by mutableStateOf(shortcut.getExtra("controlsProfile", "0").ifBlank { "0" })
    var fullscreen by mutableStateOf(shortcut.getExtra("fullscreenStretched", if (container.isFullscreenStretched()) "1" else "0") == "1")
    private var inputType by mutableIntStateOf(shortcut.getExtra("inputType", container.getInputType().toString()).toIntOrNull() ?: container.getInputType())
    var exclusive by mutableStateOf(shortcut.getExtra("exclusiveXInput").let { if (it.isBlank()) container.isExclusiveXInput() else it == "1" })
    var forceSsbs by mutableStateOf(shortcut.getExtra("forceSsbs", ""))
    var xinput by mutableStateOf((inputType and WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt()) != 0)
    var dinput by mutableStateOf((inputType and WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()) != 0)
    var disableXInput by mutableStateOf(shortcut.getExtra("disableXinput", "0") == "1")
    var relativeMouse by mutableStateOf(shortcut.getExtra("enableRelativeMouse", "0") == "1")
    var hideCursor by mutableStateOf(shortcut.getExtra("hideCursor", "0") == "1")
    var disableMouse by mutableStateOf(shortcut.getExtra("disableMouse", "0") == "1")
    var simulatedTouch by mutableStateOf(shortcut.getExtra("simTouchScreen", container.getExtra("simTouchScreen", "0")) == "1")
    var autoProxyDlls by mutableStateOf(shortcut.getExtra("autoProxyDlls", "1") != "0")
    var sceneProfile by mutableStateOf(shortcut.getExtra("prismSceneProfile", ""))
    var syncCpu by mutableStateOf(shortcut.getExtra("syncCpuTopology", if (container.isSyncCpuTopology()) "1" else "0") == "1")
    val cpu = mutableStateListOf<Boolean>().apply {
        val count = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val selected = shortcut.getExtra("cpuList", container.getCPUList(true)).split(',').map(String::trim).toSet()
        addAll(List(count) { it.toString() in selected })
    }

    var startup by mutableIntStateOf(shortcut.getExtra("startupSelection", container.getStartupSelection().toString()).toIntOrNull()?.coerceIn(0, 2) ?: 0)
    var sharpnessEffect by mutableStateOf(shortcut.getExtra("sharpnessEffect", "None"))
    var sharpnessLevel by mutableStateOf(shortcut.getExtra("sharpnessLevel", "100"))
    var sharpnessDenoise by mutableStateOf(shortcut.getExtra("sharpnessDenoise", "100"))
    var lcAllFollowsContainer by mutableStateOf(shortcut.getExtra("lc_all", null) == null)
    var lcAll by mutableStateOf(shortcut.getExtra("lc_all", container.getLC_ALL()))
    var midiSoundFont by mutableStateOf(shortcut.getExtra("midiSoundFont", container.getMIDISoundFont()))
    var gameSavesEnabled by mutableStateOf(GameSaveManager.isEnabled(shortcut))
    var autoSaveBackup by mutableStateOf(GameSaveManager.isAutoBackupEnabled(shortcut))
    var execArgs by mutableStateOf(SteamLaunch.gameArguments(shortcut))
    var envVars by mutableStateOf(shortcut.getEffectiveEnvVars())
    var winlatorHudMode by mutableIntStateOf(
        shortcut.getExtra("hudMode", container.getExtra("hudMode", if (container.isShowFPS) "2" else "0")).toIntOrNull() ?: 0
    )
    var dxvkHud by mutableStateOf(!envValue(envVars, "DXVK_HUD").isNullOrBlank())
    var hideVmFingerprint by mutableStateOf(isVmFingerprintHidden(envVars))
    var renderingMode by mutableStateOf(resolveTuRenderingMode(envVars))
    val components = mutableStateMapOf<String, Int>().apply {
        putAll(parseShortcutComponentsV2(shortcut.getExtra("wincomponents", container.getWinComponents())))
    }

    var revision by mutableIntStateOf(0)
    var installing by mutableStateOf<Set<String>>(emptySet())

    private fun save() = shortcut.saveData()

    fun extra(key: String, value: String?) {
        shortcut.putExtra(key, value)
        save()
    }

    fun selectFollowContainerLocale() {
        lcAllFollowsContainer = true
        lcAll = container.getLC_ALL()
        extra("lc_all", null)
    }

    fun selectExplicitLocale(value: String) {
        lcAllFollowsContainer = false
        lcAll = value
        extra("lc_all", value)
    }

    fun setAudioOptions(options: Map<String, String>) {
        audioOptions.putAll(options)
        options.forEach { (key, value) -> shortcut.putExtra(key, value) }
        save()
    }

    fun graphics(key: String, value: String) {
        graphicsConfig = writeConfig(graphicsConfig, key, value, ';')
        shortcut.putExtra("graphicsDriverConfig", graphicsConfig)
        save()
    }

    fun wrapperValue(key: String, value: String) {
        wrapperConfig = writeConfig(wrapperConfig, key, value, ',')
        shortcut.putExtra("dxwrapperConfig", wrapperConfig)
        save()
    }

    fun updateFrameRate(picked: String) {
        val clamped = PrismFrameRatePolicy.parseFpsLimit(picked)
        val normalized = clamped.toString()
        frameRate = normalized
        wrapperConfig = PrismFrameRatePolicy.withDxWrapperFramerate(wrapperConfig, clamped)
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_DXWRAPPER_CONFIG, wrapperConfig)
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_LIMIT, normalized)
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_LEGACY_ENABLED, null)
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, null)
        save()
    }

    fun selectDxvkVersion(version: String) {
        dxvkVersion = version
        wrapperValue("version", version)
        when (dxvkAsyncMode(version)) {
            DxvkAsyncMode.NONE -> {
                async = false; asyncCache = false
                wrapperValue("async", "0"); wrapperValue("asyncCache", "0")
            }
            DxvkAsyncMode.ASYNC -> {
                async = true; asyncCache = false
                wrapperValue("async", "1"); wrapperValue("asyncCache", "0")
            }
            DxvkAsyncMode.GPL_ASYNC -> {
                async = true; asyncCache = true
                wrapperValue("async", "1"); wrapperValue("asyncCache", "1")
            }
        }
    }

    fun setEnvironment(raw: String) {
        envVars = raw
        dxvkHud = !envValue(raw, "DXVK_HUD").isNullOrBlank()
        hideVmFingerprint = isVmFingerprintHidden(raw)
        renderingMode = resolveTuRenderingMode(raw)
        shortcut.putExtra("envVars", raw)
        shortcut.putExtra("autoMesaGlVersionOverride", "0")
        save()
    }

    fun selectGraphicsDriver(value: String) {
        graphicsDriver = value
        shortcut.putExtra("graphicsDriver", value)
        save()
    }

    fun updateDxvkHud(enabled: Boolean) {
        dxvkHud = enabled
        setEnvironment(envPut(envVars, "DXVK_HUD", if (enabled) "fps,devinfo,gpuload,version" else null))
    }

    fun updateHideVmFingerprint(enabled: Boolean) {
        hideVmFingerprint = enabled
        setEnvironment(applyHideVmFingerprint(envVars, enabled))
    }

    fun applyRenderingMode(mode: String) {
        renderingMode = mode
        setEnvironment(applyTuRenderingMode(envVars, mode))
    }

    fun saveRenderer() {
        shortcut.setRendererNative(renderer == "EGL")
        shortcut.setUseDisplayX(renderer == "DisplayX")
        shortcut.setRendererPresentMode(presentMode)
        shortcut.setRendererDriverId(rendererDriver)
        shortcut.setRendererFilterMode(filterMode)
        shortcut.setSurfaceFormat(surfaceFormat)
        shortcut.setTrueDisplayX(trueDisplayX)
        shortcut.setDisplayXPerformanceMode(displayXPerformanceMode)
        shortcut.setDisplayXPresentAtRefreshRate(displayXPresentAtRefreshRate)
        shortcut.setDisplayXDynamicRange(displayXDynamicRange)
        shortcut.setDisplayXPresentMode(displayXPresentMode)
        shortcut.setDisplayXPrecisePresentation(displayXPrecisePresentation)
        save()
    }

    fun saveInput() {
        inputType = 0
        if (xinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt()
        if (dinput) inputType = inputType or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()
        shortcut.putExtra("inputType", inputType.toString())
        shortcut.putExtra("exclusiveXInput", if (exclusive) "1" else "0")
        save()
    }

    fun selectControlsProfile(profileId: String) {
        controlsProfile = profileId
        val resolvedId = profileId.takeUnless { it == "0" }
        shortcut.putExtra("controlsProfile", resolvedId)
        val resolvedKey = resolvedId?.toIntOrNull()?.let { id ->
            runCatching { InputControlsManager(container.manager.context).getProfile(id)?.profileKey }.getOrNull()
        }?.takeIf { it.isNotBlank() }
        shortcut.putExtra("prismControlsProfileKey", resolvedKey)
        save()
    }

    fun saveCpu() {
        shortcut.putExtra("cpuList", cpu.indices.filter { cpu[it] }.joinToString(","))
        shortcut.putExtra("syncCpuTopology", if (syncCpu) "1" else "0")
        save()
    }

    fun saveComponents() {
        shortcut.putExtra("wincomponents", shortcutComponentRowsV2.joinToString(",") { (key, _) -> "$key=${components[key] ?: 0}" })
        save()
    }
}

@Composable
internal fun ShortcutEditorV2(fragment: Fragment, shortcut: Shortcut, close: () -> Unit) {
    val context = fragment.requireContext()
    var stateReloadVersion by remember { mutableIntStateOf(0) }
    val state = remember(shortcut.file.path, stateReloadVersion) {
        OpenGLDriverDefaults.initialize(context, shortcut.container)
        OpenGLDriverDefaults.migrateAutomaticMesaOverride(shortcut)
        ShortcutEditorStateV2(shortcut)
    }
    val scope = rememberCoroutineScope()
    var presetsMenu by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf<Map<String, String>?>(null) }
    var copyDialog by remember { mutableStateOf(false) }
    var presetGroups by remember { mutableStateOf(ShortcutPresetManager.allGroups().toList()) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching { ShortcutPresetManager.writeSettings(context, uri, shortcut) }
            .onSuccess { Toast.makeText(context, uiStr(R.string.ui_preset_settings_exported), Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(context, uiStr(R.string.ui_preset_export_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { ShortcutPresetManager.read(context, uri) }
            .onSuccess { importDialog = it; presetGroups = ShortcutPresetManager.allGroups().toList() }
            .onFailure { Toast.makeText(context, uiStr(R.string.ui_preset_import_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    val manager = remember { ContainerManager(context) }
    val containers = remember { manager.containers.toList() }

    val initialRuntimeOptions = remember { buildLocalWineRuntimeOptions(context) }
    val runtimeOptions by produceState(initialValue = initialRuntimeOptions) {
        value = initialRuntimeOptions
        value = loadWineRuntimeOptions(context)
    }
    fun environmentLabel(container: Container): String {
        val runtime = runtimeOptions.firstOrNull { it.id == container.wineVersion }?.label
            ?: container.wineVersion
        return "${container.name} · $runtime"
    }

    val screenEntries = remember { context.resources.getStringArray(R.array.screen_size_entries).toList() }
    val graphicsEntries = remember { context.resources.getStringArray(R.array.graphics_driver_entries).toList() }
    val audioEntries = remember { context.resources.getStringArray(R.array.audio_driver_entries).toList() }
    val wrapperEntries = remember { context.resources.getStringArray(R.array.dxwrapper_entries).toList() }
    val localeEntries = remember { listOf("Default") + context.resources.getStringArray(R.array.some_lc_all).toList() }
    val soundFonts = remember { loadShortcutSoundFontsV2(context) }
    val gpuNames = remember { loadShortcutGpuNamesV2(context) }
    val fexPresets = remember { FEXCorePresetManager.getPresets(context).associate { it.id to it.name } }
    val boxPresets = remember { Box64PresetManager.getPresets("box64", context).associate { it.id to it.name } }
    val profiles = remember(stateReloadVersion) {
        linkedMapOf("0" to "None").apply {
            InputControlsManager(context).getProfiles(true).forEach { put(it.id.toString(), it.name) }
        }
    }
    val initialCatalog = remember(state.arm64, state.revision, stateReloadVersion) {
        buildLocalSettingsCatalog(context, state.arm64)
    }
    val baseCatalog by produceState(initialValue = initialCatalog, state.arm64, state.revision, stateReloadVersion) {
        value = initialCatalog
        value = loadSettingsCatalog(context, state.arm64)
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
        if (key in state.installing) return
        state.installing = state.installing + key
        scope.launch {
            val installed = installRuntimeComponent(context, type, version)
            state.installing = state.installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, version), Toast.LENGTH_SHORT).show()
            else {
                done(installed)
                state.revision++
            }
        }
    }

    fun installDriver(option: DriverOption) {
        val key = "driver:${option.remoteUrl ?: option.id}"
        if (key in state.installing) return
        state.installing = state.installing + key
        scope.launch {
            val installed = installAdrenoDriver(context, option)
            state.installing = state.installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_SHORT).show()
            else {
                state.driverVersion = installed
                state.graphics("version", installed)
                state.revision++
            }
        }
    }

    fun closeEditor() {
        renameShortcutV2(context, shortcut, state.name)
        if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
        close()
    }

    fun enterContainer() {
        val activity = fragment.requireActivity()
        if (!XrActivity.isEnabled(context)) {
            activity.startActivity(Intent(activity, XServerDisplayActivity::class.java).putExtra("container_id", state.container.id))
        } else {
            XrActivity.openIntent(activity, state.container.id, null)
        }
    }

    fun createContainer() {
        context.startActivity(Intent(context, ContainersSettingsActivity::class.java))
    }

    fun changeContainer(targetId: Int) {
        val target = containers.firstOrNull { it.id == targetId } ?: return
        if (target.id == state.container.id) return
        if (shortcut.cloneToContainer(target)) {
            shortcut.getExtra("steamAppId").toIntOrNull()?.let { steamId ->
                Shortcut(target, java.io.File(target.desktopDir, shortcut.file.name)).apply { putExtra("steamConfigured", "0"); saveData() }
                context.getSharedPreferences("steam-settings", 0).edit().putInt("steam-container-$steamId", target.id).apply()
                com.winlator.cmod.steam.SteamGames.changed()
            }
            Toast.makeText(context, uiStr(R.string.ui_shortcut_copied_to_1_s, target.name), Toast.LENGTH_SHORT).show()
            if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
            close()
            if (shortcut.getExtra("steamAppId").toIntOrNull() != null) {
                ShortcutSettingsComposeDialog.show(fragment, Shortcut(target, java.io.File(target.desktopDir, shortcut.file.name)))
            }
        }
    }

    var category by remember { mutableStateOf("General") }
    val categories = listOf(
        ShortcutCategoryItemV2("General", Icons.Outlined.Settings),
        ShortcutCategoryItemV2("Video", Icons.Outlined.Monitor),
        ShortcutCategoryItemV2("Compatibility", Icons.Outlined.Tune),
        ShortcutCategoryItemV2("Input", Icons.Outlined.Gamepad),
        ShortcutCategoryItemV2("Environment", Icons.Outlined.Terminal),
        ShortcutCategoryItemV2("Advanced", Icons.Outlined.Extension)
    )
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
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
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            if (showExpertSettings) uiStr(R.string.prism_expert_settings_title) else state.name,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (showExpertSettings) showExpertSettings = false else closeEditor() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { presetsMenu = true }) { Icon(Icons.Outlined.Share, uiStr(R.string.ui_preset_presets)) }
                            DropdownMenu(
                                expanded = presetsMenu,
                                onDismissRequest = { presetsMenu = false },
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_copy_from_game)) }, onClick = { presetsMenu = false; copyDialog = true })
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_import_settings)) }, onClick = { presetsMenu = false; importLauncher.launch("*/*") })
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_export_settings)) }, onClick = { presetsMenu = false; exportLauncher.launch(shortcut.name + "-settings.desktop") })
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                                DropdownMenuItem(
                                    text = { Text(uiStr(R.string.prism_diag_copy_menu)) },
                                    onClick = {
                                        presetsMenu = false
                                        com.winlator.cmod.ui.PrismDiagnosticsBuilder.copyShortcutDiagnosticsAsync(context, shortcut)
                                    }
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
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
                item("primary-shortcut") {
                    PrismShortcutPrimaryBodyV2(
                        s = state,
                        screenEntries = screenEntries,
                        profiles = profiles,
                        context = context,
                        onOpenPresets = {
                            val hostActivity = fragment.activity ?: return@PrismShortcutPrimaryBodyV2
                            com.winlator.cmod.ui.report.PrismPresetCatalogHost.showForShortcut(
                                hostActivity,
                                shortcut
                            ) {
                                stateReloadVersion++
                                if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
                            }
                        },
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
                                uiStr(R.string.ui_shortcut_settings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        items(categories) { item ->
                            ShortcutNavItemV2(item.label, item.icon, category == item.label, pill = false) { category = item.label }
                        }
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(category) {
                        ShortcutCategoryV2(
                            category, state, catalog, screenEntries, graphicsEntries, audioEntries,
                            wrapperEntries, localeEntries, soundFonts, gpuNames, fexPresets, boxPresets,
                            profiles, containers, ::environmentLabel, ::changeContainer, ::createContainer, ::enterContainer,
                            ::installRuntime, ::installDriver, context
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
                    items(categories) { item ->
                        ShortcutNavItemV2(item.label, item.icon, category == item.label, pill = true) { category = item.label }
                    }
                }
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(category) {
                        ShortcutCategoryV2(
                            category, state, catalog, screenEntries, graphicsEntries, audioEntries,
                            wrapperEntries, localeEntries, soundFonts, gpuNames, fexPresets, boxPresets,
                            profiles, containers, ::environmentLabel, ::changeContainer, ::createContainer, ::enterContainer,
                            ::installRuntime, ::installDriver, context
                        )
                    }
                }
            }
        }
    }
    if (copyDialog) {
        val otherGames = remember { manager.loadShortcuts().filter { it.file.absolutePath != shortcut.file.absolutePath } }
        AlertDialog(
            onDismissRequest = { copyDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.ui_preset_copy_settings_from_game)) },
            text = {
                LazyColumn {
                    items(otherGames) { source ->
                        TextButton(onClick = {
                            importDialog = ShortcutPresetManager.effectiveSettings(source)
                            presetGroups = ShortcutPresetManager.allGroups().toList()
                            copyDialog = false
                        }) { Text(source.name) }
                    }
                    if (otherGames.isEmpty()) item { Text(uiStr(R.string.ui_preset_no_other_games)) }
                }
            },
            confirmButton = { TextButton(onClick = { copyDialog = false }) { Text(uiStr(R.string.ui_preset_cancel)) } }
        )
    }
    importDialog?.let { values ->
        AlertDialog(
            onDismissRequest = { importDialog = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.ui_preset_apply_game_settings)) },
            text = {
                Column {
                    Text(uiStr(R.string.ui_preset_choose_groups))
                    val groupLabels = listOf(
                        uiStr(R.string.ui_preset_group_graphics_renderer),
                        uiStr(R.string.ui_preset_group_dxvk_vkd3d),
                        uiStr(R.string.ui_preset_group_box64_fexcore),
                        uiStr(R.string.ui_preset_group_environment),
                        uiStr(R.string.ui_preset_group_display),
                        uiStr(R.string.ui_preset_group_controls)
                    )
                    groupLabels.forEachIndexed { index, label ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = presetGroups[index], onCheckedChange = { enabled ->
                                presetGroups = presetGroups.toMutableList().also { it[index] = enabled }
                            })
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { ShortcutPresetManager.apply(shortcut, values, presetGroups.toBooleanArray()) }
                        .onSuccess {
                            Toast.makeText(context, uiStr(R.string.ui_preset_settings_applied), Toast.LENGTH_SHORT).show()
                            importDialog = null
                            closeEditor()
                        }
                        .onFailure { Toast.makeText(context, uiStr(R.string.ui_preset_apply_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
                }) { Text(uiStr(R.string.ui_apply)) }
            },
            dismissButton = { TextButton(onClick = { importDialog = null }) { Text(uiStr(R.string.ui_preset_cancel)) } }
        )
    }
}

@Composable
private fun PrismShortcutPrimaryBodyV2(
    s: ShortcutEditorStateV2,
    screenEntries: List<String>,
    profiles: Map<String, String>,
    context: Context,
    onOpenPresets: () -> Unit,
    onOpenExpert: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Name & Input Controls
        SettingsCard {
            SettingText(uiStr(R.string.name), s.name) { s.name = it }
            SettingsDivider()
            val currentMode = when {
                s.simulatedTouch -> 1
                s.relativeMouse -> 2
                else -> 0
            }
            val pointerModes = listOf(
                1 to uiStr(R.string.prism_touch_mode_direct),
                0 to uiStr(R.string.prism_touch_mode_trackpad),
                2 to uiStr(R.string.prism_touch_mode_relative)
            )
            PrismSegmentSelector(
                title = uiStr(R.string.prism_touch_mode_title),
                options = pointerModes,
                selected = currentMode,
                hint = uiStr(R.string.prism_hint_game_pointer)
            ) { id ->
                s.simulatedTouch = id == 1
                s.relativeMouse = id == 2
                s.extra("simTouchScreen", if (id == 1) "1" else "0")
                s.extra("enableRelativeMouse", if (id == 2) "1" else "0")
            }
            SettingsDivider()
            SettingMappedChoice(
                uiStr(R.string.ui_controls_profile),
                s.controlsProfile,
                profiles,
                hint = uiStr(R.string.prism_hint_game_controls)
            ) {
                s.selectControlsProfile(it)
            }
        }

        // 2. Display & Performance
        SettingsCard {
            var customScreenSelected by remember(s) {
                mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
            }
            val screenChoice = if (customScreenSelected) "Custom"
            else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
            SettingChoice(uiStr(R.string.screen_size), screenChoice, screenEntries) {
                if (it.equals("Custom", true)) {
                    customScreenSelected = true
                } else {
                    customScreenSelected = false
                    s.screen = normalizeResolution(it)
                    s.extra("screenSize", s.screen)
                }
            }
            if (screenChoice == "Custom") {
                SettingsDivider()
                SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { value ->
                    s.screen = value
                    if (Regex("\\d{2,5}x\\d{2,5}").matches(value.trim())) s.extra("screenSize", normalizeResolution(value))
                }
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.ui_fullscreen_stretched),
                s.fullscreen,
                hint = uiStr(R.string.prism_hint_game_stretch)
            ) {
                s.fullscreen = it; s.extra("fullscreenStretched", if (it) "1" else "0")
            }
            SettingsDivider()
            PrismFrameRateSelector(
                currentFrameRate = s.frameRate,
                hint = uiStr(R.string.prism_hint_frame_rate_cap)
            ) { picked ->
                s.updateFrameRate(picked)
            }
            if (s.renderer == "Vulkan") {
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.prism_lite_framegen_title),
                    s.frameGenEnabled,
                    hint = uiStr(R.string.prism_hint_game_framegen)
                ) { enabled ->
                    s.frameGenEnabled = enabled
                    s.extra("frameGen", if (enabled) "1" else "0")
                    if (enabled) {
                        s.frameGenEngine = "wfg"
                        s.extra("frameGenEngine", "wfg")
                        if (s.frameGenMultiplier < 2) {
                            s.frameGenMultiplier = 2
                            s.extra("frameGenMultiplier", "2")
                        }
                    }
                }
            }
            SettingsDivider()
            val hudEntries = listOf("Off", "Modern")
            val currentHud = if (s.winlatorHudMode == 0) "Off" else "Modern"
            SettingChoice(
                uiStr(R.string.ui_winlator_hud),
                currentHud,
                hudEntries,
                hint = uiStr(R.string.prism_adv_hint_hud)
            ) {
                s.winlatorHudMode = if (it == "Off") 0 else 2
                s.extra("hudMode", s.winlatorHudMode.toString())
            }
        }

        // 3. Compatibility & Troubleshooting
        SettingsCard {
            Surface(
                onClick = onOpenPresets,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.winlator.cmod.ui.AtelierIconBadge(
                        icon = Icons.Outlined.AutoAwesome,
                        active = true
                    )
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = uiStr(R.string.prism_shortcut_preset_entry_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = uiStr(R.string.prism_shortcut_preset_entry_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            SettingsDivider()
            PrismQuickLocaleBar(
                currentLocale = if (s.lcAllFollowsContainer) "" else s.lcAll.ifBlank { "__default__" },
                includeFollowContainer = true,
                hint = uiStr(R.string.prism_hint_game_locale)
            ) { picked ->
                if (picked.isBlank()) s.selectFollowContainerLocale()
                else s.selectExplicitLocale(picked)
            }
            SettingsDivider()
            val isWineD3d = s.wrapper.equals("wined3d", ignoreCase = true)
            PrismSegmentSelector(
                title = uiStr(R.string.prism_compat_dx_mode_title),
                options = listOf(
                    "dxvk" to uiStr(R.string.prism_compat_dx_dxvk),
                    "wined3d" to uiStr(R.string.prism_compat_dx_wined3d)
                ),
                selected = if (isWineD3d) "wined3d" else "dxvk",
                hint = uiStr(R.string.prism_hint_game_dx)
            ) { picked ->
                s.wrapper = picked
                s.extra("dxwrapper", picked)
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_soft_video_title),
                s.softwareDecoding,
                hint = uiStr(R.string.prism_hint_game_video)
            ) { enabled ->
                s.softwareDecoding = enabled
                s.extra("softwareDecoding", if (enabled) "1" else "0")
                if (enabled) {
                    s.builtinDecoder = "ffmpeg"
                    s.extra("builtinDecoder", "ffmpeg")
                }
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_auto_proxy_dlls),
                s.autoProxyDlls,
                hint = uiStr(R.string.prism_hint_game_proxy)
            ) {
                s.autoProxyDlls = it
                s.extra("autoProxyDlls", if (it) "1" else "0")
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_hide_vm_title),
                s.hideVmFingerprint,
                hint = uiStr(R.string.prism_hint_game_hide_vm)
            ) {
                s.updateHideVmFingerprint(it)
            }
            SettingsDivider()
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.container,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
        }

        // 4. Game Saves
        ShortcutGameSavesCard(s, context)

        // 5. Expert Advanced Settings Drill-Down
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
                            uiStr(R.string.prism_expert_game_sub),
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
private fun ShortcutGameSavesCard(s: ShortcutEditorStateV2, context: Context) {
    val globalEnabled = GameSaveManager.isGlobalAutoBackupEnabled(context)
    val active = globalEnabled || s.gameSavesEnabled
    val scope = rememberCoroutineScope()
    var roots by remember(s.shortcut.file.path) { mutableStateOf<List<String>>(emptyList()) }
    var latestBackup by remember(s.shortcut.file.path) {
        mutableStateOf(GameSaveManager.getLatestBackup(s.shortcut))
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(active, refreshKey) {
        if (active) {
            roots = withContext(Dispatchers.IO) { GameSaveManager.getSaveRoots(s.shortcut) }
            latestBackup = GameSaveManager.getLatestBackup(s.shortcut)
        } else {
            roots = emptyList()
            latestBackup = GameSaveManager.getLatestBackup(s.shortcut)
        }
    }

    SettingsCard {
        SettingToggle(
            uiStr(R.string.ui_game_saves),
            active,
            enabled = !globalEnabled
        ) { enabled ->
            s.gameSavesEnabled = enabled
            if (!enabled) s.autoSaveBackup = false
            GameSaveManager.setEnabled(s.shortcut, enabled)
        }

        if (globalEnabled) {
            SettingsDivider()
            Text(
                uiStr(R.string.ui_enabled_globally_in_winlator_settings_all_shortcuts_are_backed_up),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (active) {
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.ui_automatic_backup),
                globalEnabled || s.autoSaveBackup,
                enabled = !globalEnabled
            ) { enabled ->
                s.autoSaveBackup = enabled
                GameSaveManager.setAutoBackupEnabled(s.shortcut, enabled)
            }

            SettingsDivider()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(uiStr(R.string.ui_backup_folder), style = MaterialTheme.typography.labelLarge)
                Text(
                    uiStr(R.string.ui_winlator_saves_1_s, GameSaveManager.getGameDir(s.shortcut).name),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(uiStr(R.string.ui_latest_backup), style = MaterialTheme.typography.labelLarge)
                Text(
                    latestBackup?.let(::shortcutBackupLabel) ?: uiStr(R.string.ui_no_backup_yet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(uiStr(R.string.ui_save_locations), style = MaterialTheme.typography.labelLarge)
                if (roots.isEmpty()) {
                    Text(
                        uiStr(R.string.ui_no_specific_save_folder_detected),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    roots.forEach { root ->
                        Text("• $root", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            SettingsDivider()
            OutlinedButton(
                onClick = {
                    if (!busy) {
                        busy = true
                        message = uiStr(R.string.ui_scanning_save_locations)
                        scope.launch {
                            roots = withContext(Dispatchers.IO) {
                                GameSaveManager.rediscoverSaveRoots(s.shortcut)
                            }
                            message = if (roots.isEmpty()) {
                                uiStr(R.string.ui_no_per_game_save_folder_detected)
                            } else {
                                uiStr(R.string.ui_detected_1_s_save_location_2_s, roots.size)
                            }
                            refreshKey++
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                enabled = !busy
            ) {
                Text(uiStr(R.string.ui_rescan_save_locations))
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!busy) {
                            busy = true
                            message = uiStr(R.string.ui_backing_up_saves)
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    GameSaveManager.backup(s.shortcut, false)
                                }
                                message = when {
                                    result.ok && result.wholeProfile ->
                                        uiStr(R.string.ui_backup_complete_1_s_files_the_wine_profile_was_used_because_no_pe, result.fileCount)
                                    result.ok -> uiStr(R.string.ui_backup_complete_1_s_files, result.fileCount)
                                    else -> uiStr(R.string.ui_backup_failed_1_s, result.error ?: "unknown error")
                                }
                                refreshKey++
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy
                ) {
                    Text(uiStr(R.string.ui_back_up_now))
                }

                OutlinedButton(
                    onClick = {
                        if (!busy) {
                            busy = true
                            message = uiStr(R.string.ui_restoring_latest_backup)
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    GameSaveManager.restoreLatest(s.shortcut)
                                }
                                message = if (result.ok) {
                                    "Restored ${result.fileCount} files."
                                } else {
                                    uiStr(R.string.ui_restore_failed_1_s, result.error ?: "unknown error")
                                }
                                refreshKey++
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy && latestBackup != null
                ) {
                    Text(uiStr(R.string.ui_restore))
                }
            }

            message?.let {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun shortcutBackupLabel(file: File): String {
    val date = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
    return "${file.name}\n$date"
}

@Composable
private fun ShortcutNavItemV2(label: String, icon: ImageVector, selected: Boolean, pill: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = if (pill) Modifier else Modifier.fillMaxWidth().padding(vertical = 1.dp),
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
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (pill) 7.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, null, modifier = Modifier.size(15.dp))
            Text(
                uiOptionLabel(label),
                style = if (pill) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ShortcutCategoryV2(
    category: String,
    s: ShortcutEditorStateV2,
    catalog: SettingsCatalog?,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    audioEntries: List<String>,
    wrapperEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    profiles: Map<String, String>,
    containers: List<Container>,
    environmentLabel: (Container) -> String,
    changeContainer: (Int) -> Unit,
    createContainer: () -> Unit,
    enterContainer: () -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit,
    installDriver: (DriverOption) -> Unit,
    context: Context
) {
    when (category) {
        "General" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard { SettingText(uiStr(R.string.name), s.name) { s.name = it } }
            SettingsCard {
                val currentLabel = environmentLabel(s.container)
                if (containers.size > 1) {
                    val labels = containers.associate { it.id to environmentLabel(it) }
                    SettingChoice(
                        uiStr(R.string.ui_environment),
                        currentLabel,
                        labels.values.toList(),
                        hint = uiStr(R.string.prism_adv_hint_environment)
                    ) { selected ->
                        labels.entries.firstOrNull { it.value == selected }?.key?.let(changeContainer)
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(uiStr(R.string.ui_environment), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(currentLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                            SettingHintCaption(uiStr(R.string.prism_adv_hint_environment))
                        }
                        IconButton(onClick = createContainer) { Icon(Icons.Outlined.Add, uiStr(R.string.ui_create_container)) }
                    }
                }
                SettingsDivider()
                Button(onClick = enterContainer, modifier = Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.PlayArrow, null)
                    Spacer(Modifier.size(7.dp))
                    Text(uiStr(R.string.ui_enter_container))
                }
            }
            SettingsCard {
                AudioDriverOptions(
                    s.audio,
                    audioEntries,
                    value = { s.audioOptions[it].orEmpty() },
                    inherited = { s.shortcut.container.getExtra(it) },
                    hint = uiStr(R.string.prism_adv_hint_audio),
                    onDriverChanged = {
                        s.audio = it
                        s.extra("audioDriver", it)
                    },
                    onOptionsConfirmed = s::setAudioOptions
                )
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_fullscreen_stretched),
                    s.fullscreen,
                    hint = uiStr(R.string.prism_hint_game_stretch)
                ) {
                    s.fullscreen = it; s.extra("fullscreenStretched", if (it) "1" else "0")
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.prism_touch_direct_toggle),
                    s.simulatedTouch,
                    hint = uiStr(R.string.prism_hint_container_touch)
                ) {
                    s.simulatedTouch = it
                    s.extra("simTouchScreen", if (it) "1" else "0")
                    if (it) { s.relativeMouse = false; s.extra("enableRelativeMouse", "0") }
                }
            }
            SettingsCard {
                val hudEntries = listOf("Off", "Classic", "Modern")
                SettingChoice(
                    uiStr(R.string.ui_winlator_hud),
                    hudEntries.getOrElse(s.winlatorHudMode) { "Off" },
                    hudEntries,
                    hint = uiStr(R.string.prism_adv_hint_hud)
                ) {
                    s.winlatorHudMode = hudEntries.indexOf(it).coerceAtLeast(0)
                    s.extra("hudMode", s.winlatorHudMode.toString())
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_dxvk_hud),
                    s.dxvkHud,
                    hint = uiStr(R.string.prism_adv_hint_dxvk_hud)
                ) { s.updateDxvkHud(it) }
            }
            SettingsCard {
                PrismQuickLocaleBar(s.lcAll, hint = uiStr(R.string.prism_hint_game_locale)) { picked ->
                    s.selectExplicitLocale(picked)
                }
                SettingsDivider()
                val locale = localeDisplayValue(s.lcAll)
                SettingChoice(uiStr(R.string.ui_locale_lc_all), locale, localeEntries) {
                    s.selectExplicitLocale(normalizeLocaleValue(it))
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.prism_compat_auto_proxy_dlls),
                    s.autoProxyDlls,
                    hint = uiStr(R.string.prism_hint_game_proxy)
                ) {
                    s.autoProxyDlls = it
                    s.extra("autoProxyDlls", if (it) "1" else "0")
                }
                SettingsDivider()
                val sound = s.midiSoundFont.ifBlank { "Disabled" }
                SettingChoice(
                    uiStr(R.string.midi_sound_font),
                    sound,
                    soundFonts,
                    hint = uiStr(R.string.prism_adv_hint_midi)
                ) {
                    s.midiSoundFont = if (it == "Disabled") "" else it; s.extra("midiSoundFont", s.midiSoundFont)
                }
            }
            ShortcutGameSavesCard(s, context)
        }

        "Video" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                var customScreenSelected by remember(s) {
                    mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
                }
                val screenChoice = if (customScreenSelected) "Custom"
                else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
                SettingChoice(uiStr(R.string.screen_size), screenChoice, screenEntries) {
                    if (it.equals("Custom", true)) {
                        customScreenSelected = true
                    } else {
                        customScreenSelected = false
                        s.screen = normalizeResolution(it)
                        s.extra("screenSize", s.screen)
                    }
                }
                if (screenChoice == "Custom") {
                    SettingsDivider()
                    SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { value ->
                        s.screen = value
                        if (Regex("\\d{2,5}x\\d{2,5}").matches(value.trim())) s.extra("screenSize", normalizeResolution(value))
                    }
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_display_server),
                    s.displayServer,
                    listOf("X11", "X++"),
                    hint = uiStr(R.string.prism_adv_hint_display_server)
                ) {
                    s.displayServer = it
                    s.extra("displayServer", if (it == "X++") "native" else "java")
                }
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
                    s.saveRenderer()
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_surface_format),
                    if (s.surfaceFormat == "bgra8") "BGRA" else "RGBA",
                    listOf("RGBA", "BGRA"),
                    hint = uiStr(R.string.prism_adv_hint_surface_format)
                ) {
                    s.surfaceFormat = if (it == "BGRA") "bgra8" else "rgba8"
                    s.saveRenderer()
                }
                if (s.renderer == "DisplayX") {
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_displayx_backend),
                        if (s.trueDisplayX) "DisplayX+" else "X11",
                        listOf("X11", "DisplayX+"),
                        hint = uiStr(R.string.prism_adv_hint_dx_backend)
                    ) {
                        s.trueDisplayX = it == "DisplayX+"
                        s.saveRenderer()
                    }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_performance_mode),
                        s.displayXPerformanceMode,
                        hint = uiStr(R.string.prism_adv_hint_dx_perf)
                    ) {
                        s.displayXPerformanceMode = it
                        s.saveRenderer()
                    }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_present_at_refresh_rate),
                        s.displayXPresentAtRefreshRate,
                        hint = uiStr(R.string.prism_adv_hint_dx_refresh)
                    ) {
                        s.displayXPresentAtRefreshRate = it
                        s.saveRenderer()
                    }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_present_mode),
                        s.displayXPresentMode,
                        listOf("auto", "mailbox", "fifo"),
                        hint = uiStr(R.string.prism_adv_hint_present_mode)
                    ) {
                        s.displayXPresentMode = it
                        s.saveRenderer()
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
                            s.saveRenderer()
                        }
                    }
                } else {
                    if (s.renderer != "EGL") {
                        SettingsDivider()
                        SettingChoice(
                            uiStr(R.string.ui_present_mode),
                            s.presentMode,
                            listOf("mailbox", "fifo"),
                            hint = uiStr(R.string.prism_adv_hint_present_mode)
                        ) {
                            s.presentMode = it
                            s.saveRenderer()
                        }
                        catalog?.let { c ->
                            SettingsDivider()
                            RendererDriverSettingRow(
                                selectedId = s.rendererDriver,
                                rendererDrivers = c.rendererDrivers
                            ) {
                                s.rendererDriver = it
                                s.saveRenderer()
                            }
                        }
                    }
                    SettingsDivider()
                    val filters = if (s.renderer == "EGL") listOf("Bilinear", "Nearest neighbor")
                    else listOf("Bilinear", "Nearest neighbor", "Snapdragon Super Resolution", "AMD FidelityFX Super Resolution", "Lanczos 2 (16-tap)", "Color Boost")
                    SettingChoice(
                        uiStr(R.string.ui_texture_filter),
                        filters.getOrElse(s.filterMode) { filters.first() },
                        filters,
                        hint = uiStr(R.string.prism_adv_hint_texture_filter)
                    ) {
                        s.filterMode = filters.indexOf(it).coerceAtLeast(0)
                        s.saveRenderer()
                    }
                }
            }
            if (s.renderer == "Vulkan") {
                FrameGenerationSettings(
                    engine = s.frameGenEngine,
                    onEngineChanged = {
                        s.frameGenEngine = it
                        s.extra("frameGenEngine", it)
                    },
                    enabled = s.frameGenEnabled,
                    multiplier = s.frameGenMultiplier,
                    targetRate = s.frameGenTargetRate,
                    flowScale = s.frameGenFlowScale,
                    onEnabledChanged = {
                        s.frameGenEnabled = it
                        s.extra("frameGen", if (it) "1" else "0")
                    },
                    onMultiplierChanged = {
                        s.frameGenMultiplier = it
                        s.extra("frameGenMultiplier", it.toString())
                    },
                    onTargetRateChanged = {
                        s.frameGenTargetRate = it
                        s.extra("frameGenTargetRate", it.toString())
                    },
                    onFlowScaleChanged = {
                        s.frameGenFlowScale = it
                        s.extra("frameGenFlowScale", it.toString())
                    },
                )
            }
            SettingsCard {
                SettingChoice(
                    uiStr(R.string.graphics_driver),
                    graphicsEntries.firstOrNull { StringUtils.parseIdentifier(it).equals(s.graphicsDriver, true) } ?: s.graphicsDriver,
                    graphicsEntries,
                    hint = uiStr(R.string.prism_adv_hint_gl_driver)
                ) {
                    s.selectGraphicsDriver(StringUtils.parseIdentifier(it))
                }
                if (s.graphicsDriver.equals("freedreno", true)) {
                    SettingsDivider()
                    SettingMappedChoice(
                        "Freedreno OpenGL",
                        s.freedrenoVersion,
                        com.winlator.cmod.contents.OpenGLDriverManager(context).versionLabels(s.freedrenoVersion),
                        hint = uiStr(R.string.prism_adv_hint_freedreno_ver)
                    ) {
                        s.freedrenoVersion = it
                        s.extra("freedrenoVersion", it)
                    }
                }
                catalog?.let { c ->
                    SettingsDivider()
                    SettingDriverChoice(
                        uiStr(R.string.ui_driver_version),
                        s.driverVersion,
                        c.drivers,
                        s.installing,
                        installDriver,
                        hint = uiStr(R.string.prism_hint_container_driver)
                    ) {
                        s.driverVersion = it; s.graphics("version", it)
                    }
                }
                SettingsDivider()
                ShortcutVulkanExtensionsV2(context, s.driverVersion, s.blacklistedExtensions) {
                    s.blacklistedExtensions = it; s.graphics("blacklistedExtensions", it)
                }
                if (isTurnipDriver(s.driverVersion)) {
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_rendering_mode),
                        s.renderingMode,
                        listOf("None", "Sysmem", "Gmem", "Autotuner Profiled"),
                        hint = uiStr(R.string.prism_adv_hint_turnip_mode)
                    ) { s.applyRenderingMode(it) }
                }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.graphics_driver_vulkan_version),
                    s.vulkanVersion,
                    listOf("1.1", "1.2", "1.3"),
                    hint = uiStr(R.string.prism_adv_hint_vk_version)
                ) { s.vulkanVersion = it; s.graphics("vulkanVersion", it) }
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
                    s.graphicsPresentMode,
                    listOf("mailbox", "fifo", "immediate", "relaxed"),
                    hint = uiStr(R.string.prism_adv_hint_driver_present)
                ) {
                    s.graphicsPresentMode = it; s.graphics("presentMode", it)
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
                ) { s.disablePresentWait = it; s.graphics("disablePresentWait", if (it) "1" else "0") }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_resource_type),
                    s.resourceType,
                    listOf("auto", "dmabuf", "ahb", "opaque"),
                    hint = uiStr(R.string.prism_adv_hint_resource_type)
                ) { s.resourceType = it; s.graphics("resourceType", it) }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_bcn_emulation),
                    s.bcn,
                    listOf("none", "partial", "full", "auto"),
                    hint = uiStr(R.string.prism_adv_hint_bcn)
                ) { s.bcn = it; s.graphics("bcnEmulation", it) }
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.ui_bcn_emulation_type),
                    s.bcnType,
                    listOf("software", "compute"),
                    hint = uiStr(R.string.prism_adv_hint_bcn_type)
                ) { s.bcnType = it; s.graphics("bcnEmulationType", it) }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_bcn_emulation_cache),
                    s.bcnCache,
                    hint = uiStr(R.string.prism_adv_hint_bcn_cache)
                ) { s.bcnCache = it; s.graphics("bcnEmulationCache", if (it) "1" else "0") }
            }
        }

        "Compatibility" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                val shown = wrapperEntries.firstOrNull { StringUtils.parseIdentifier(it).equals(s.wrapper, true) } ?: s.wrapper
                SettingChoice(
                    uiStr(R.string.dxwrapper),
                    shown,
                    wrapperEntries,
                    hint = uiStr(R.string.prism_hint_game_dx)
                ) { s.wrapper = StringUtils.parseIdentifier(it); s.extra("dxwrapper", s.wrapper) }
                if (s.wrapper.contains("dxvk", true)) {
                    catalog?.let { c ->
                        val dxvkCatalog = filterDxvkForVkd3d(c.dxvk, s.vkd3dVersion)
                        SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.dxvk_version),
                            s.dxvkVersion,
                            dxvkCatalog,
                            s.installing,
                            "DXVK",
                            { v -> installRuntime("DXVK", v) { installed -> s.selectDxvkVersion(installed) } },
                            hint = uiStr(R.string.prism_adv_hint_dxvk_ver)
                        ) { s.selectDxvkVersion(it) }
                        SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.vkd3d_version),
                            s.vkd3dVersion,
                            c.vkd3d,
                            s.installing,
                            "VKD3D",
                            { v -> installRuntime("VKD3D", v) { installed ->
                                s.vkd3dVersion = installed
                                s.wrapperValue("vkd3dVersion", installed)
                                if (isVkd3dEnabled(installed) && !isDxvkCompatibleWithVkd3d(s.dxvkVersion)) {
                                    c.dxvk.all.firstOrNull { candidate -> isDxvkCompatibleWithVkd3d(candidate) && candidate in c.dxvk.installed }?.let(s::selectDxvkVersion)
                                }
                            } },
                            hint = uiStr(R.string.prism_adv_hint_vkd3d_ver)
                        ) {
                            s.vkd3dVersion = it
                            s.wrapperValue("vkd3dVersion", it)
                            if (isVkd3dEnabled(it) && !isDxvkCompatibleWithVkd3d(s.dxvkVersion)) {
                                c.dxvk.all.firstOrNull { candidate -> isDxvkCompatibleWithVkd3d(candidate) && candidate in c.dxvk.installed }?.let(s::selectDxvkVersion)
                            }
                        }
                    }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.vkd3d_feature_level),
                        s.vkd3dLevel,
                        listOf("12_0", "12_1", "12_2", "11_1", "11_0", "10_1", "10_0", "9_3", "9_2", "9_1"),
                        hint = uiStr(R.string.prism_adv_hint_vkd3d_level)
                    ) { s.vkd3dLevel = it; s.wrapperValue("vkd3dLevel", it) }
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
                    ) { s.maxFrameLatency = it; s.wrapperValue("maxFrameLatency", if (it) "1" else "0") }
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
                    DDrawWrapperChoice(s.ddrawWrapper, hint = uiStr(R.string.prism_adv_hint_ddraw)) { s.ddrawWrapper = it; s.wrapperValue("ddrawrapper", it) }
                } else {
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_csmt),
                        s.csmt,
                        hint = uiStr(R.string.prism_adv_hint_csmt)
                    ) { s.csmt = it; s.wrapperValue("csmt", if (it) "3" else "0") }
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.strict_shader_math),
                        s.strictShaderMath,
                        hint = uiStr(R.string.prism_adv_hint_strict_shader)
                    ) { s.strictShaderMath = it; s.wrapperValue("strict_shader_math", if (it) "1" else "0") }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.offscreen_rendering_mode),
                        s.offscreenMode,
                        listOf("fbo", "backbuffer"),
                        hint = uiStr(R.string.prism_adv_hint_offscreen)
                    ) { s.offscreenMode = it; s.wrapperValue("OffscreenRenderingMode", it) }
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.ui_wine_renderer),
                        s.wineRenderer,
                        listOf("vulkan", "gl"),
                        hint = uiStr(R.string.prism_adv_hint_wine_renderer)
                    ) { s.wineRenderer = it; s.wrapperValue("renderer", it) }
                    SettingsDivider()
                    SettingText(
                        uiStr(R.string.ui_video_memory),
                        s.videoMemory,
                        hint = uiStr(R.string.prism_adv_hint_vram_size)
                    ) { s.videoMemory = it.filter(Char::isDigit).take(6); s.wrapperValue("videoMemorySize", s.videoMemory) }
                }
            }
            SettingsCard {
                if (s.arm64) {
                    SettingChoice(
                        uiStr(R.string.ui_32_bit_emulator),
                        s.emulator,
                        listOf("FEXCore", "WOWBox64"),
                        hint = uiStr(R.string.prism_adv_hint_emu32)
                    ) {
                        s.emulator = it; s.extra("emulator", if (it == "FEXCore") "FEXCore" else "Box64")
                    }
                    catalog?.let { c ->
                        SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.fexcore_version),
                            s.fexVersion,
                            c.fex,
                            s.installing,
                            "FEXCore",
                            { v -> installRuntime("FEXCore", v) { installed -> s.fexVersion = installed; s.extra("fexcoreVersion", installed) } },
                            hint = uiStr(R.string.prism_adv_hint_emu_ver)
                        ) {
                            s.fexVersion = it; s.extra("fexcoreVersion", it)
                        }
                    }
                    SettingsDivider()
                    SettingMappedChoice(
                        uiStr(R.string.fexcore_preset),
                        s.fexPreset,
                        fexPresets,
                        hint = uiStr(R.string.prism_adv_hint_emu_preset)
                    ) { s.fexPreset = it; s.extra("fexcorePreset", it) }
                    SettingsDivider()
                    val ssbsDefault = uiStr(R.string.ui_container_default_1_s, uiOptionLabel(if (s.container.isForceSsbs) "On" else "Off"))
                    val ssbsOptions = listOf(ssbsDefault, "On", "Off")
                    SettingChoice(
                        uiStr(R.string.ui_force_ssbs_cpu_speed_fix),
                        when (s.forceSsbs) {
                            "1" -> "On"; "0" -> "Off"; else -> ssbsDefault
                        },
                        ssbsOptions,
                        hint = uiStr(R.string.prism_adv_hint_force_ssbs)
                    ) {
                        s.forceSsbs = when (it) { "On" -> "1"; "Off" -> "0"; else -> "" }
                        s.extra("forceSsbs", s.forceSsbs.ifEmpty { null })
                    }
                }
                if (!s.arm64 || s.emulator == "WOWBox64") {
                    catalog?.let { c ->
                        val versionCatalog = if (s.arm64) c.wow else c.box
                        val type = if (s.arm64) "WOWBox64" else "Box64"
                        SettingsDivider()
                        SettingInstallChoice(
                            uiStr(R.string.ui_1_s_version, type),
                            s.boxVersion,
                            versionCatalog,
                            s.installing,
                            type,
                            { v -> installRuntime(type, v) { installed -> s.boxVersion = installed; s.extra("box64Version", installed) } },
                            hint = uiStr(R.string.prism_adv_hint_emu_ver)
                        ) {
                            s.boxVersion = it; s.extra("box64Version", it)
                        }
                    }
                    SettingsDivider()
                    SettingMappedChoice(
                        uiStr(R.string.box64_preset),
                        s.boxPreset,
                        boxPresets,
                        hint = uiStr(R.string.prism_adv_hint_emu_preset)
                    ) { s.boxPreset = it; s.extra("box64Preset", it) }
                }
            }
        }

        "Input" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                SettingMappedChoice(
                    uiStr(R.string.ui_controls_profile),
                    s.controlsProfile,
                    profiles,
                    hint = uiStr(R.string.prism_hint_game_controls)
                ) { s.selectControlsProfile(it) }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_exclusive_input),
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_exclusive_input)
                ) {
                    s.exclusive = it
                    if (!it) { s.xinput = true; s.dinput = true } else if (s.xinput && s.dinput) s.dinput = false
                    s.saveInput()
                }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_enable_xinput),
                    s.xinput,
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_xinput)
                ) { s.xinput = it; if (s.exclusive && it && s.dinput) s.dinput = false; s.saveInput() }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_enable_dinput),
                    s.dinput,
                    s.exclusive,
                    hint = uiStr(R.string.prism_adv_hint_dinput)
                ) { s.dinput = it; if (s.exclusive && it && s.xinput) s.xinput = false; s.saveInput() }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_relative_mouse),
                    s.relativeMouse,
                    hint = uiStr(R.string.prism_adv_hint_rel_mouse)
                ) { s.relativeMouse = it; s.extra("enableRelativeMouse", if (it) "1" else null) }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_hide_cursor),
                    s.hideCursor,
                    hint = uiStr(R.string.prism_adv_hint_hide_cursor)
                ) { s.hideCursor = it; s.extra("hideCursor", if (it) "1" else null) }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_disable_mouse),
                    s.disableMouse,
                    hint = uiStr(R.string.prism_adv_hint_disable_mouse)
                ) { s.disableMouse = it; s.extra("disableMouse", if (it) "1" else null) }
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.ui_simulated_touchscreen),
                    s.simulatedTouch,
                    hint = uiStr(R.string.prism_hint_container_touch)
                ) { s.simulatedTouch = it; s.extra("simTouchScreen", if (it) "1" else "0") }
            }
        }

        "Environment" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHintCaption(
                uiStr(R.string.prism_adv_hint_env_header),
                Modifier.padding(horizontal = 4.dp)
            )
            EnvironmentVariablesEditor(s.envVars, onChanged = { s.setEnvironment(it) })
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
                    startupEntries[s.startup],
                    startupEntries,
                    hint = uiStr(R.string.prism_adv_hint_startup)
                ) {
                    s.startup = startupEntries.indexOf(it).coerceAtLeast(0); s.extra("startupSelection", s.startup.toString())
                }
            }
            SettingsCard {
                SettingToggle(
                    uiStr(R.string.ui_sync_cpu_topology),
                    s.syncCpu,
                    hint = uiStr(R.string.prism_adv_hint_sync_cpu)
                ) { s.syncCpu = it; s.saveCpu() }
                SettingsDivider()
                CpuSelectorRow(
                    uiStr(R.string.processor_affinity),
                    s.cpu,
                    hint = uiStr(R.string.prism_hint_cpu_wow64_no_cpu0)
                ) { index, checked -> s.cpu[index] = checked; s.saveCpu() }
            }
            com.winlator.cmod.ui.settings.CodecsSettings(s.builtinDecoder, s.softwareDecoding,
                { s.builtinDecoder = it; s.extra("builtinDecoder", it) },
                { s.softwareDecoding = it; s.extra("softwareDecoding", if (it) "1" else "0") })
            SettingsCard {
                com.winlator.cmod.components.WindowsComponentsEntry(
                    container = s.container,
                    hint = uiStr(R.string.prism_hint_runtimes_entry)
                )
            }
            SettingsCard {
                SettingChoice(
                    uiStr(R.string.vkbasalt_sharpness_effects),
                    s.sharpnessEffect,
                    listOf("None", "CAS", "DLS"),
                    hint = uiStr(R.string.prism_adv_hint_sharpness)
                ) {
                    s.sharpnessEffect = it; s.extra("sharpnessEffect", it)
                }
                SettingsDivider()
                SharpnessSliderV2(uiStr(R.string.vkbasalt_sharpness_level), s.sharpnessLevel) {
                    s.sharpnessLevel = it; s.extra("sharpnessLevel", it)
                }
                SettingsDivider()
                SharpnessSliderV2(uiStr(R.string.ui_sharpness_denoise), s.sharpnessDenoise) {
                    s.sharpnessDenoise = it; s.extra("sharpnessDenoise", it)
                }
            }
            ExecArgumentsEditorV2(s.execArgs) {
                s.execArgs = it; s.extra("execArgs", it.ifBlank { null })
            }
            SettingsCard {
                var legacyDllsExpanded by remember { mutableStateOf(false) }
                val nativeOverrideCount = shortcutComponentRowsV2.count { (key, _) -> (s.components[key] ?: 0) == 1 }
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
                        val ctx = LocalContext.current
                        TextButton(
                            onClick = { com.winlator.cmod.components.WindowsComponents.show(ctx, s.container) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                uiStr(R.string.prism_legacy_dll_open_center),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    shortcutComponentRowsV2.forEachIndexed { index, (key, label) ->
                        val entries = listOf("Builtin (Wine)", "Native (Windows)")
                        val selected = entries[(s.components[key] ?: 0).coerceIn(0, 1)]
                        SettingChoice(label, selected, entries) {
                            s.components[key] = entries.indexOf(it).coerceAtLeast(0); s.saveComponents()
                        }
                        if (index != shortcutComponentRowsV2.lastIndex) SettingsDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SharpnessSliderV2(label: String, value: String, onChanged: (String) -> Unit) {
    val numeric = value.toFloatOrNull()?.coerceIn(0f, 100f) ?: 100f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                numeric.roundToInt().toString(),
                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = numeric,
            onValueChange = { onChanged(it.roundToInt().coerceIn(0, 100).toString()) },
            valueRange = 0f..100f
        )
    }
}

@Composable
private fun ExecArgumentsEditorV2(value: String, onChanged: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onChanged,
                    label = { Text(uiStr(R.string.exec_arguments)) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Box {
                    TextButton(onClick = { open = true }) { Text("⋮", style = MaterialTheme.typography.headlineSmall) }
                    DropdownMenu(
                        expanded = open,
                        onDismissRequest = { open = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        execArgumentPresetsV2.forEach { arg ->
                            DropdownMenuItem(
                                text = { Text(arg) },
                                onClick = {
                                    if (!value.split(' ').contains(arg)) onChanged(listOf(value.trim(), arg).filter(String::isNotBlank).joinToString(" "))
                                    open = false
                                }
                            )
                        }
                    }
                }
            }
            SettingHintCaption(uiStr(R.string.prism_adv_hint_exec_args), Modifier.padding(horizontal = 2.dp))
        }
    }
}

@Composable
private fun ShortcutVulkanExtensionsV2(context: Context, driver: String, blacklisted: String, onChanged: (String) -> Unit) {
    val extensions = remember(driver) { runCatching { GPUInformation.enumerateExtensions(driver, context).toList().sorted() }.getOrDefault(emptyList()) }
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
        val selected = remember(blacklisted, open, extensions) { mutableStateListOf<String>().apply { addAll(extensions.filter { it !in disabled }) } }
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surface,
            confirmButton = {
                TextButton(onClick = { onChanged(extensions.filterNot { it in selected }.joinToString(",")); open = false }) { Text(uiStr(R.string.ui_done)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(uiStr(R.string.cancel)) } },
            title = { Text(uiStr(R.string.ui_vulkan_extensions)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(extensions) { extension ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = extension in selected,
                                onCheckedChange = { checked -> if (checked) { if (extension !in selected) selected.add(extension) } else selected.remove(extension) }
                            )
                            Text(extension, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                        }
                    }
                }
            }
        )
    }
}

private fun loadShortcutGpuNamesV2(context: Context): List<String> {
    val result = linkedSetOf("Device")
    runCatching {
        val data = FileUtils.readString(context, "gpu_cards.json")
        val array = JSONArray(data)
        for (index in 0 until array.length()) {
            val name = array.optJSONObject(index)?.optString("name").orEmpty()
            if (name.isNotBlank()) result.add(name)
        }
    }
    return result.toList()
}

private fun loadShortcutSoundFontsV2(context: Context): List<String> {
    val result = linkedSetOf("Disabled", MidiManager.DEFAULT_SF2_FILE)
    MidiManager.getSoundFontDir(context).listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() }?.forEach { result.add(it.name) }
    return result.toList()
}

private fun parseShortcutComponentsV2(raw: String): Map<String, Int> {
    val result = mutableMapOf<String, Int>()
    raw.split(',').forEach { token ->
        val split = token.indexOf('=')
        if (split > 0) result[token.substring(0, split)] = token.substring(split + 1).toIntOrNull()?.coerceIn(0, 1) ?: 0
    }
    shortcutComponentRowsV2.forEach { (key, _) -> result.putIfAbsent(key, 0) }
    return result
}

private fun renameShortcutV2(context: Context, shortcut: Shortcut, requested: String) {
    val clean = requested.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
    if (clean.isBlank() || clean == shortcut.name) return

    if (shortcut.getExtra("gogGameId").isNotBlank() || shortcut.getExtra("ludashiStore").isNotBlank()) {
        shortcut.putExtra("storeDisplayName", clean)
        shortcut.saveData()
        return
    }
    val parent = shortcut.file.parentFile
    val oldName = shortcut.name
    val oldBase = com.winlator.cmod.core.FileUtils.getBasename(shortcut.file.path).ifBlank { oldName }
    val ext = shortcut.file.extension.takeIf { it.isNotBlank() } ?: "desktop"
    val target = File(parent, "$clean.$ext")
    if (target.exists() || !shortcut.file.renameTo(target)) return

    // Keep Name= inside [Desktop Entry] synchronized with the renamed filename.
    runCatching {
        if (ext.equals("desktop", ignoreCase = true) && target.isFile) {
            val lines = target.readLines()
            var inExtra = false
            var replaced = false
            val updated = lines.map { line ->
                if (line.trim() == "[Extra Data]") inExtra = true
                if (!inExtra && !replaced && line.startsWith("Name=")) {
                    replaced = true
                    "Name=$clean"
                } else {
                    line
                }
            }
            if (replaced) {
                target.writeText(updated.joinToString("\n") + "\n")
            }
        }
    }

    val oldLink = File(parent, "$oldBase.lnk")
    if (oldLink.isFile) {
        val newLink = File(parent, "$clean.lnk")
        if (!newLink.exists()) oldLink.renameTo(newLink)
    }

    // Preserve user custom artwork across renames, and evict/clear stale auto-artwork caches.
    runCatching {
        val extRoot = android.os.Environment.getExternalStorageDirectory()
        val oldUserArt = File(extRoot, "Winlator/icons/$oldBase.user.png")
        val newUserArt = File(extRoot, "Winlator/icons/$clean.user.png")
        if (oldUserArt.isFile && !newUserArt.exists()) {
            oldUserArt.renameTo(newUserArt)
        }
        val oldCover = File(extRoot, "Winlator/covers/$oldBase.png")
        val oldBanner = File(extRoot, "Winlator/banners/$oldBase.png")
        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(
            context,
            com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.COVER,
            oldBase,
            oldCover
        )
        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(
            context,
            com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
            oldBase,
            oldBanner
        )
        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.clearArtworkCacheForShortcut(
            context, oldBase, oldName, null
        )
        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.clearArtworkCacheForShortcut(
            context, clean, clean, null
        )
        com.winlator.cmod.ui.library.LibraryImageCache.notifyArtworkChanged()
    }
}

@Composable
private fun PrismQuickLocaleBar(
    currentLocale: String,
    includeFollowContainer: Boolean = false,
    hint: String? = null,
    onSelect: (String) -> Unit
) {
    val quickLocales = buildList {
        if (includeFollowContainer) add("" to uiStr(R.string.prism_locale_follow))
        add("zh_CN.UTF-8" to uiStr(R.string.prism_locale_zh_cn))
        add("ja_JP.UTF-8" to uiStr(R.string.prism_locale_ja_jp))
        add("zh_TW.UTF-8" to uiStr(R.string.prism_locale_zh_tw))
    }
    val selectedCode = if (currentLocale.isBlank() && includeFollowContainer) ""
    else quickLocales.firstOrNull { it.first.isNotEmpty() && it.first.equals(currentLocale, ignoreCase = true) }?.first ?: "__other__"
    PrismSegmentSelector(
        title = uiStr(R.string.prism_locale_quick_title),
        options = quickLocales,
        selected = selectedCode,
        hint = hint,
        onSelect = onSelect
    )
}
