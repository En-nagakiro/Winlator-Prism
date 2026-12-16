package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.FrameGenerationSettings
import com.winlator.cmod.ui.settings.RendererDriverSettingRow
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingDriverChoice
import com.winlator.cmod.ui.settings.SettingMappedChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.isTurnipDriver
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.uiStr

@Suppress("LongParameterList")
@Composable
internal fun ShortcutGraphicsSectionV2(
    s: ShortcutEditorStateV2,
    catalog: SettingsCatalog?,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    gpuNames: List<String>,
    installDriver: (DriverOption) -> Unit,
    context: Context
) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                if (expertMode) {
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
                if (s.renderer != "EGL" && expertMode) {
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
            if (expertMode) {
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
    }
}
