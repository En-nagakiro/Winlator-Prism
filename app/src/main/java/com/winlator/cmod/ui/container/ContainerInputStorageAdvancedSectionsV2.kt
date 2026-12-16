package com.winlator.cmod.ui.container

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.winlator.cmod.ui.settings.CpuSelectorRow
import com.winlator.cmod.ui.settings.EnvironmentVariablesEditor
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingHintCaption
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.shortcut.DriveLettersEditorV2
import com.winlator.cmod.ui.uiStr

@Composable
internal fun ContainerInputSectionV2(s: ContainerEditorStateV2) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        com.winlator.cmod.ui.inputcontrols.PrismControllerHealthCard(
            xinputDisabledInTarget = s.exclusive && !s.xinput
        )
        if (expertMode) {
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
    }
}

@Composable
internal fun ContainerStorageSectionV2(s: ContainerEditorStateV2) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DriveLettersEditorV2(
            initialDrives = s.drives,
            subtitle = uiStr(R.string.ui_changes_are_saved_with_this_container)
        ) { s.drives = it }
    }
}

@Composable
internal fun ContainerEnvironmentSectionV2(s: ContainerEditorStateV2) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingHintCaption(
            uiStr(R.string.prism_adv_hint_env_header),
            Modifier.padding(horizontal = 4.dp)
        )
        EnvironmentVariablesEditor(cleanContainerEnvironment(s.envVars), onChanged = { s.setEnvironment(it) })
    }
}

@Composable
internal fun ContainerAdvancedSectionV2(s: ContainerEditorStateV2) {
    val expertMode = rememberExpertModeEnabled()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard {
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.editing,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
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
            com.winlator.cmod.ui.settings.CodecsSettings(
                s.builtinDecoder,
                s.softwareDecoding,
                { s.builtinDecoder = it },
                { s.softwareDecoding = it }
            )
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
