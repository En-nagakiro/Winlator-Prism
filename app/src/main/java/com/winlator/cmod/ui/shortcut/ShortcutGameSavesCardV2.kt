package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.core.GameSaveManager
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ShortcutGameSavesCard(s: ShortcutEditorStateV2, context: Context) {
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
