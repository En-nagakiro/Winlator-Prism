package com.winlator.cmod.ui.shortcut

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.AtelierSlider
import com.winlator.cmod.ui.settings.CpuSelectorRow
import com.winlator.cmod.ui.settings.EnvironmentVariablesEditor
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingHintCaption
import com.winlator.cmod.ui.settings.SettingMappedChoice
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.theme.tabularNumbers
import com.winlator.cmod.ui.uiStr
import kotlin.math.roundToInt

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

@Composable
internal fun ShortcutInputSectionV2(
    s: ShortcutEditorStateV2,
    profiles: Map<String, String>
) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        com.winlator.cmod.ui.inputcontrols.PrismControllerHealthCard(
            xinputDisabledInTarget = s.exclusive && !s.xinput
        )
        SettingsCard {
            SettingMappedChoice(
                uiStr(R.string.ui_controls_profile),
                s.controlsProfile,
                profiles,
                hint = uiStr(R.string.prism_hint_game_controls)
            ) { s.selectControlsProfile(it) }
            if (expertMode) {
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
            }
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
}

@Composable
internal fun ShortcutEnvironmentSectionV2(s: ShortcutEditorStateV2) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingHintCaption(
            uiStr(R.string.prism_adv_hint_env_header),
            Modifier.padding(horizontal = 4.dp)
        )
        EnvironmentVariablesEditor(s.envVars, onChanged = { s.setEnvironment(it) })
    }
}

@Composable
internal fun ShortcutAdvancedSectionV2(s: ShortcutEditorStateV2) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard {
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.container,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
        }
        ExecArgumentsEditorV2(s.execArgs) {
            s.execArgs = it; s.extra("execArgs", it.ifBlank { null })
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
        if (expertMode) {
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
            com.winlator.cmod.ui.settings.CodecsSettings(
                s.builtinDecoder,
                s.softwareDecoding,
                { s.builtinDecoder = it; s.extra("builtinDecoder", it) },
                { s.softwareDecoding = it; s.extra("softwareDecoding", if (it) "1" else "0") }
            )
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
                        DropdownMenuItem(
                            text = { Text(uiStr(R.string.none)) },
                            onClick = {
                                onChanged("")
                                open = false
                            }
                        )
                        HorizontalDivider()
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
