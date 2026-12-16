package com.winlator.cmod.ui.container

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
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.dxvkAsyncMode
import com.winlator.cmod.ui.settings.filterDxvkForVkd3d
import com.winlator.cmod.ui.settings.isDxvkCompatibleWithVkd3d
import com.winlator.cmod.ui.settings.isVkd3dEnabled
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.uiStr

@Suppress("LongParameterList")
@Composable
internal fun ContainerRuntimeSectionV2(
    s: ContainerEditorStateV2,
    arm64: Boolean,
    wrapperEntries: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installRuntime: (String, String, (String) -> Unit) -> Unit
) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                if (expertMode) {
                    SettingsDivider()
                    SettingChoice(
                        uiStr(R.string.vkd3d_feature_level),
                        s.vkd3dLevel,
                        listOf("12_0", "12_1", "12_2", "11_1", "11_0", "10_1", "10_0", "9_3", "9_2", "9_1"),
                        hint = uiStr(R.string.prism_adv_hint_vkd3d_level)
                    ) {
                        s.vkd3dLevel = it; s.wrapperValue("vkd3dLevel", it)
                    }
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
                if (expertMode) {
                    SettingsDivider()
                    SettingToggle(
                        uiStr(R.string.ui_force_ssbs_cpu_speed_fix),
                        s.forceSsbs,
                        hint = uiStr(R.string.prism_adv_hint_force_ssbs)
                    ) { s.forceSsbs = it }
                }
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
}
