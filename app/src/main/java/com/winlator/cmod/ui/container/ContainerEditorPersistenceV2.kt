package com.winlator.cmod.ui.container

import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.PrismFrameRatePolicy
import com.winlator.cmod.core.WineRegistryEditor
import com.winlator.cmod.ui.settings.audioOutputKeys
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.winhandler.WinHandler
import org.json.JSONObject
import java.io.File

internal fun applyContainerMouseWarpV2(container: Container, mouseWarp: String) {
    runCatching {
        WineRegistryEditor(File(container.rootDir, ".wine/user.reg")).use { registry ->
            registry.setStringValue("Software\\Wine\\DirectInput", "MouseWarpOverride", mouseWarp)
        }
    }
}

internal fun saveExistingContainerV2(
    container: Container,
    state: ContainerEditorStateV2,
    arm64: Boolean,
    gameDefaultsPreserved: BooleanArray
) {
    if (!gameDefaultsPreserved[0]) {
        Shortcut.preserveContainerGameSettings(container)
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
    container.putExtra("displayServer", "native")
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
    applyContainerMouseWarpV2(container, state.mouseWarp)
}

internal fun buildCreateContainerJsonV2(
    state: ContainerEditorStateV2,
    manager: ContainerManager,
    arm64: Boolean
): JSONObject = JSONObject().apply {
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
    put(
        "extraData",
        JSONObject(state.audioOptions.toMap())
            .put("freedrenoVersion", state.freedrenoVersion)
            .put("builtinDecoder", state.builtinDecoder)
            .put("softwareDecoding", if (state.softwareDecoding) "1" else "0")
            .put("hudMode", state.hudMode.toString())
            .put("simTouchScreen", if (state.simulatedTouch) "1" else "0")
            .put("mouseWarpOverride", state.mouseWarp)
            .put("displayServer", "native")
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
            .put(PrismFrameRatePolicy.EXTRA_LIMIT, normalizedFps.toString())
    )
}
