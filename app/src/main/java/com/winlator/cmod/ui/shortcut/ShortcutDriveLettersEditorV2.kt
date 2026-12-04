package com.winlator.cmod.ui.shortcut

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.container.Container
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.toast.WinToast
import kotlinx.coroutines.delay
import java.io.File

private data class ShortcutDriveEntryV2(
    val letter: String,
    val path: String
)

private val shortcutDriveLettersV2 = ('D'..'Z').map { it.toString() }

private fun hasAllFilesAccessForDrives(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

private fun openAllFilesAccessSettingsForDrives(context: Context) {
    val packageIntent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
        data = Uri.parse("package:${context.packageName}")
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(packageIntent) }.onFailure {
        runCatching {
            val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

private fun takePersistableTreePermissionSafe(context: Context, uri: Uri) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }.onFailure {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

private fun isDrivePathReadable(path: String): Boolean {
    val trimmed = path.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("/tree/") || trimmed.startsWith("/document/")) return false
    val file = File(trimmed)
    return file.exists() && file.canRead()
}

@Composable
internal fun ShortcutDriveLettersEditorV2(container: Container) {
    DriveLettersEditorV2(
        initialDrives = container.drives.orEmpty(),
        subtitle = uiStr(R.string.ui_changes_apply_to_this_container)
    ) { serialized ->
        if (serialized != container.drives.orEmpty()) {
            container.setDrives(serialized)
            container.saveData()
        }
    }
}

@Composable
internal fun DriveLettersEditorV2(
    initialDrives: String,
    subtitle: String = "Changes apply to this container",
    onChanged: (String) -> Unit
) {
    val context = LocalContext.current
    val entries = remember {
        mutableStateListOf<ShortcutDriveEntryV2>().apply {
            Container.drivesIterator(initialDrives).forEach { drive ->
                val letter = drive.getOrNull(0).orEmpty().uppercase()
                val path = drive.getOrNull(1).orEmpty()
                if (letter in shortcutDriveLettersV2) add(ShortcutDriveEntryV2(letter, path))
            }
        }
    }
    var browseIndex by remember { mutableIntStateOf(-1) }
    var pendingPermissionIndex by remember { mutableIntStateOf(-1) }
    var resolveFailedIndex by remember { mutableIntStateOf(-1) }
    var committedDrives by remember { mutableStateOf(initialDrives) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val index = browseIndex
        browseIndex = -1
        if (uri == null || index !in entries.indices) return@rememberLauncherForActivityResult
        takePersistableTreePermissionSafe(context, uri)
        val path = FileUtils.getFilePathFromUri(context, uri)
        if (!path.isNullOrBlank() && isDrivePathReadable(path)) {
            entries[index] = entries[index].copy(path = path)
            if (!hasAllFilesAccessForDrives()) {
                WinToast.show(context, uiStr(R.string.prism_sn_sd_permission_msg), Toast.LENGTH_LONG)
            }
        } else {
            resolveFailedIndex = index
            val warnRes = if (!hasAllFilesAccessForDrives()) {
                R.string.prism_sn_sd_permission_msg
            } else {
                R.string.prism_sn_drive_resolve_failed_msg
            }
            WinToast.show(context, uiStr(warnRes), Toast.LENGTH_LONG)
        }
    }

    val serialized = entries
        .filter { it.path.trim().isNotEmpty() }
        .joinToString("") { "${it.letter}:${it.path.trim()}" }

    LaunchedEffect(serialized) {
        delay(180)
        if (serialized != committedDrives) {
            committedDrives = serialized
            onChanged(serialized)
        }
    }

    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(uiStr(R.string.ui_drive_letters), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val nextLetter = shortcutDriveLettersV2.firstOrNull { candidate -> entries.none { it.letter == candidate } }
            IconButton(
                onClick = { if (nextLetter != null) entries.add(ShortcutDriveEntryV2(nextLetter, "")) },
                enabled = nextLetter != null
            ) {
                Icon(Icons.Outlined.Add, uiStr(R.string.ui_add_drive))
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp).padding(top = 1.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    uiStr(R.string.prism_sn_storage_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        if (entries.isEmpty()) {
            Text(
                uiStr(R.string.ui_no_custom_drives),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            entries.forEachIndexed { index, entry ->
                SettingsDivider()
                ShortcutDriveLetterRowV2(
                    entry = entry,
                    availableLetters = shortcutDriveLettersV2.filter { letter ->
                        letter == entry.letter || entries.none { it.letter == letter }
                    },
                    onLetter = { letter -> entries[index] = entry.copy(letter = letter) },
                    onPath = { path -> entries[index] = entry.copy(path = path) },
                    onBrowse = {
                        if (!hasAllFilesAccessForDrives()) {
                            pendingPermissionIndex = index
                        } else {
                            browseIndex = index
                            folderPicker.launch(null)
                        }
                    },
                    onRemove = { entries.removeAt(index) }
                )
            }
        }
    }

    if (pendingPermissionIndex >= 0) {
        val targetIndex = pendingPermissionIndex
        AlertDialog(
            onDismissRequest = { pendingPermissionIndex = -1 },
            title = { Text(uiStr(R.string.prism_sn_sd_permission_title)) },
            text = { Text(uiStr(R.string.prism_sn_sd_permission_msg)) },
            confirmButton = {
                Button(onClick = {
                    pendingPermissionIndex = -1
                    openAllFilesAccessSettingsForDrives(context)
                }) {
                    Text(uiStr(R.string.prism_sn_grant_all_files))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        pendingPermissionIndex = -1
                        if (targetIndex in entries.indices) {
                            browseIndex = targetIndex
                            folderPicker.launch(null)
                        }
                    }) {
                        Text(uiStr(R.string.prism_sn_continue_pick))
                    }
                    TextButton(onClick = { pendingPermissionIndex = -1 }) {
                        Text(uiStr(R.string.cancel))
                    }
                }
            }
        )
    }

    if (resolveFailedIndex >= 0) {
        val targetIndex = resolveFailedIndex
        val missingAllFiles = !hasAllFilesAccessForDrives()
        AlertDialog(
            onDismissRequest = { resolveFailedIndex = -1 },
            title = {
                Text(
                    uiStr(
                        if (missingAllFiles) R.string.prism_sn_sd_permission_title
                        else R.string.prism_sn_drive_resolve_failed_title
                    )
                )
            },
            text = {
                Text(
                    uiStr(
                        if (missingAllFiles) R.string.prism_sn_sd_permission_msg
                        else R.string.prism_sn_drive_resolve_failed_msg
                    )
                )
            },
            confirmButton = {
                if (missingAllFiles) {
                    Button(onClick = {
                        resolveFailedIndex = -1
                        openAllFilesAccessSettingsForDrives(context)
                    }) {
                        Text(uiStr(R.string.prism_sn_grant_all_files))
                    }
                } else {
                    Button(onClick = {
                        resolveFailedIndex = -1
                        if (targetIndex in entries.indices) {
                            browseIndex = targetIndex
                            folderPicker.launch(null)
                        }
                    }) {
                        Text(uiStr(R.string.prism_sn_pick_again))
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (missingAllFiles) {
                        TextButton(onClick = {
                            resolveFailedIndex = -1
                            if (targetIndex in entries.indices) {
                                browseIndex = targetIndex
                                folderPicker.launch(null)
                            }
                        }) {
                            Text(uiStr(R.string.prism_sn_pick_again))
                        }
                    }
                    TextButton(onClick = { resolveFailedIndex = -1 }) {
                        Text(uiStr(R.string.cancel))
                    }
                }
            }
        )
    }
}

@Composable
private fun ShortcutDriveLetterRowV2(
    entry: ShortcutDriveEntryV2,
    availableLetters: List<String>,
    onLetter: (String) -> Unit,
    onPath: (String) -> Unit,
    onBrowse: () -> Unit,
    onRemove: () -> Unit
) {
    var letterMenuOpen by remember(entry.letter) { mutableStateOf(false) }
    val trimmedPath = entry.path.trim()
    val pathBlank = trimmedPath.isEmpty()
    val pathUnreadable = !pathBlank && !isDrivePathReadable(trimmedPath)

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box {
                Surface(
                    onClick = { letterMenuOpen = true },
                    modifier = Modifier.width(72.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${entry.letter}:", fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Outlined.KeyboardArrowDown, null)
                    }
                }
                DropdownMenu(expanded = letterMenuOpen, onDismissRequest = { letterMenuOpen = false }) {
                    availableLetters.forEach { letter ->
                        DropdownMenuItem(
                            text = { Text("$letter:") },
                            onClick = {
                                onLetter(letter)
                                letterMenuOpen = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = entry.path,
                onValueChange = onPath,
                modifier = Modifier.weight(1f),
                singleLine = true,
                isError = pathBlank || pathUnreadable,
                label = { Text(uiStr(R.string.ui_path)) },
                placeholder = { Text(uiStr(R.string.ui_storage_emulated_0), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                shape = RoundedCornerShape(10.dp)
            )
            IconButton(onClick = onBrowse) { Icon(Icons.Outlined.FolderOpen, uiStr(R.string.ui_choose_folder)) }
            IconButton(onClick = onRemove) { Icon(Icons.Outlined.DeleteOutline, uiStr(R.string.ui_remove_drive)) }
        }
        if (pathBlank || pathUnreadable) {
            Text(
                text = uiStr(
                    if (pathBlank) R.string.prism_sn_drive_empty_hint
                    else R.string.prism_sn_drive_unreadable_hint
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 79.dp, top = 4.dp, end = 8.dp)
            )
        }
    }
}
