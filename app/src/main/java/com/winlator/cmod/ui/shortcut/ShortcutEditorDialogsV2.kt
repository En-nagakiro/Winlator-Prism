package com.winlator.cmod.ui.shortcut

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.container.ShortcutPresetManager
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.ui.settings.SettingHintCaption
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.toast.WinToast
import com.winlator.cmod.ui.uiStr

@Composable
internal fun ShortcutPresetDialogsV2(
    context: Context,
    manager: ContainerManager,
    shortcut: Shortcut,
    copyDialog: Boolean,
    onDismissCopyDialog: () -> Unit,
    onSelectCopySource: (Map<String, String>) -> Unit,
    importDialog: Map<String, String>?,
    presetGroups: List<Boolean>,
    onPresetGroupsChange: (List<Boolean>) -> Unit,
    onDismissImportDialog: () -> Unit,
    onApplied: () -> Unit
) {
    if (copyDialog) {
        val otherGames = remember { manager.loadShortcuts().filter { it.file.absolutePath != shortcut.file.absolutePath } }
        AlertDialog(
            onDismissRequest = onDismissCopyDialog,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.ui_preset_copy_settings_from_game)) },
            text = {
                LazyColumn {
                    items(otherGames) { source ->
                        TextButton(onClick = {
                            onSelectCopySource(ShortcutPresetManager.effectiveSettings(source))
                        }) { Text(source.name) }
                    }
                    if (otherGames.isEmpty()) item { Text(uiStr(R.string.ui_preset_no_other_games)) }
                }
            },
            confirmButton = { TextButton(onClick = onDismissCopyDialog) { Text(uiStr(R.string.ui_preset_cancel)) } }
        )
    }
    importDialog?.let { values ->
        AlertDialog(
            onDismissRequest = onDismissImportDialog,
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
                                onPresetGroupsChange(presetGroups.toMutableList().also { it[index] = enabled })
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
                            WinToast.show(context, uiStr(R.string.ui_preset_settings_applied), Toast.LENGTH_SHORT)
                            onDismissImportDialog()
                            onApplied()
                        }
                        .onFailure { WinToast.show(context, uiStr(R.string.ui_preset_apply_failed, it.message ?: ""), Toast.LENGTH_LONG) }
                }) { Text(uiStr(R.string.ui_apply)) }
            },
            dismissButton = { TextButton(onClick = onDismissImportDialog) { Text(uiStr(R.string.ui_preset_cancel)) } }
        )
    }
}

@Composable
internal fun ShortcutVulkanExtensionsV2(context: Context, driver: String, blacklisted: String, onChanged: (String) -> Unit) {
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
