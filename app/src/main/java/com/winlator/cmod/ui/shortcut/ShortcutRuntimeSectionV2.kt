package com.winlator.cmod.ui.shortcut

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.ui.settings.DDrawWrapperChoice
import com.winlator.cmod.ui.settings.DxvkAsyncMode
import com.winlator.cmod.ui.settings.PrismFrameRateSelector
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingInstallChoice
import com.winlator.cmod.ui.settings.SettingMappedChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.filterDxvkForVkd3d
import com.winlator.cmod.ui.settings.isDxvkCompatibleWithVkd3d
import com.winlator.cmod.ui.settings.isVkd3dEnabled
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr

@Suppress("LongParameterList")
@Composable
internal fun ShortcutRuntimeSectionV2(
    s: ShortcutEditorStateV2,
    catalog: SettingsCatalog?,
    wrapperEntries: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    installRuntime: (String, String, (String) -> Unit) -> Unit
) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                }
                if (expertMode) {
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.vkd3d_feature_level),
                        s.vkd3dLevel,
                        listOf("12_0", "12_1", "12_2", "11_1", "11_0", "10_1", "10_0", "9_3", "9_2", "9_1"),
                        hint = uiStr(R.string.prism_adv_hint_vkd3d_level)
                    ) { s.vkd3dLevel = it; s.wrapperValue("vkd3dLevel", it) }
                }
                SettingsDivider()
                PrismFrameRateSelector(
                    currentFrameRate = s.frameRate,
                    hint = uiStr(R.string.prism_hint_frame_rate_cap)
                ) { picked ->
                    s.updateFrameRate(picked)
                }
                if (expertMode) {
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
                }
                SettingsDivider()
                DDrawWrapperChoice(s.ddrawWrapper, hint = uiStr(R.string.prism_adv_hint_ddraw)) { s.ddrawWrapper = it; s.wrapperValue("ddrawrapper", it) }
            } else if (expertMode) {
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
                if (expertMode) {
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
}
