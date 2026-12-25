package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.GameSaveManager
import com.winlator.cmod.core.PrismFrameRatePolicy
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.inputcontrols.InputControlsManager
import com.winlator.cmod.midi.MidiManager
import com.winlator.cmod.steam.SteamLaunch
import com.winlator.cmod.ui.settings.DxvkAsyncMode
import com.winlator.cmod.ui.settings.applyHideVmFingerprint
import com.winlator.cmod.ui.settings.applyTuRenderingMode
import com.winlator.cmod.ui.settings.audioOutputKeys
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.envPut
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.isVmFingerprintHidden
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.settings.resolveTuRenderingMode
import com.winlator.cmod.ui.settings.writeConfig
import com.winlator.cmod.winhandler.WinHandler
import org.json.JSONArray
import java.io.File

internal val shortcutComponentRowsV2 = listOf(
    "direct3d" to "Direct3D",
    "directsound" to "DirectSound",
    "directmusic" to "DirectMusic",
    "directshow" to "DirectShow",
    "directplay" to "DirectPlay",
    "xaudio" to "XAudio",
    "vcrun2010" to "Visual C++ 2010"
)

internal class ShortcutEditorStateV2(val shortcut: Shortcut) {
    val container: Container = shortcut.container
    val arm64 = container.getWineVersion().contains("arm64ec", true)

    var name by mutableStateOf(com.winlator.cmod.steam.SteamGames.displayName(shortcut))
    var screen by mutableStateOf(normalizeResolution(shortcut.getExtra("screenSize", container.getScreenSize())))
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
        com.winlator.cmod.core.PrismRetiredComponents.sanitizeDxWrapperConfig(
            container.manager.context,
            PrismFrameRatePolicy.withDxWrapperFramerate(
                shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig()).ifBlank { Container.DEFAULT_DXWRAPPERCONFIG },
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
        shortcut.putExtra(com.winlator.cmod.core.PrismGameCompatEngine.EXTRA_LOCALE_EXPLICIT, "1")
        shortcut.putExtra(com.winlator.cmod.core.PrismGameCompatEngine.EXTRA_LOCALE_AUTO, null)
        extra("lc_all", null)
    }

    fun selectExplicitLocale(value: String) {
        lcAllFollowsContainer = false
        lcAll = value
        shortcut.putExtra(com.winlator.cmod.core.PrismGameCompatEngine.EXTRA_LOCALE_EXPLICIT, "1")
        shortcut.putExtra(com.winlator.cmod.core.PrismGameCompatEngine.EXTRA_LOCALE_AUTO, null)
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

internal fun loadShortcutGpuNamesV2(context: Context): List<String> {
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

internal fun loadShortcutSoundFontsV2(context: Context): List<String> {
    val result = linkedSetOf("Disabled", MidiManager.DEFAULT_SF2_FILE)
    MidiManager.getSoundFontDir(context).listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() }?.forEach { result.add(it.name) }
    return result.toList()
}

internal fun parseShortcutComponentsV2(raw: String): Map<String, Int> {
    val result = mutableMapOf<String, Int>()
    raw.split(',').forEach { token ->
        val split = token.indexOf('=')
        if (split > 0) result[token.substring(0, split)] = token.substring(split + 1).toIntOrNull()?.coerceIn(0, 1) ?: 0
    }
    shortcutComponentRowsV2.forEach { (key, _) -> result.putIfAbsent(key, 0) }
    return result
}

internal fun renameShortcutV2(context: Context, shortcut: Shortcut, requested: String) {
    val clean = requested.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
    if (clean.isBlank() || clean == shortcut.name) return

    if (shortcut.getExtra("gogGameId").isNotBlank() || shortcut.getExtra("ludashiStore").isNotBlank()) {
        shortcut.putExtra("storeDisplayName", clean)
        shortcut.saveData()
        return
    }
    val parent = shortcut.file.parentFile
    val oldName = shortcut.name
    val oldBase = FileUtils.getBasename(shortcut.file.path).ifBlank { oldName }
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
