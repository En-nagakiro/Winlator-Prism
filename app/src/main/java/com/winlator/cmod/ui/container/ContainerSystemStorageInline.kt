package com.winlator.cmod.ui.container

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.WineRegistryEditor
import com.winlator.cmod.core.WineThemeManager
import com.winlator.cmod.ui.toast.WinToast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private data class InlineDrive(val letter: String, val path: String)

private fun hasAllFilesAccessInline(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

private fun openAllFilesAccessSettingsInline(context: Context) {
    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
        data = Uri.parse("package:${context.packageName}")
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

private fun takePersistableTreePermissionInline(context: Context, uri: Uri) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }.onFailure {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

private fun isInlineDrivePathReadable(path: String): Boolean {
    val trimmed = path.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("/tree/") || trimmed.startsWith("/document/")) return false
    val file = File(trimmed)
    return file.exists() && file.canRead()
}

@Composable
internal fun ContainerSystemInline(containerId: Int, callbacks: ContainerInlineCallbacks) {
    val context = LocalContext.current
    val container = remember(containerId) { ContainerManager(context).getContainerById(containerId) } ?: return
    val themeInfo = remember(container.getDesktopTheme()) {
        runCatching { WineThemeManager.ThemeInfo(container.getDesktopTheme()) }
            .getOrElse { WineThemeManager.ThemeInfo(WineThemeManager.DEFAULT_DESKTOP_THEME) }
    }
    var name by remember { mutableStateOf(container.getName()) }
    var hudMode by remember {
        mutableStateOf(container.getExtra("hudMode").toIntOrNull() ?: if (container.isShowFPS()) 2 else 0)
    }
    var desktopTheme by remember {
        mutableStateOf(if (themeInfo.theme == WineThemeManager.Theme.LIGHT) "Light" else "Dark")
    }
    var backgroundType by remember {
        mutableStateOf(if (themeInfo.backgroundType == WineThemeManager.BackgroundType.COLOR) "Color" else "Image")
    }
    var backgroundColor by remember {
        mutableStateOf(String.format(Locale.US, "#%06X", 0xFFFFFF and themeInfo.backgroundColor))
    }
    val userReg = remember(container.getRootDir()) { File(container.getRootDir(), ".wine/user.reg") }
    var mouseWarp by remember {
        mutableStateOf(runCatching {
            WineRegistryEditor(userReg).use {
                it.getStringValue("Software\\Wine\\DirectInput", "MouseWarpOverride", "disable")
            }
        }.getOrDefault("disable").lowercase(Locale.ENGLISH))
    }
    var wallpaperLabel by remember {
        mutableStateOf(if (WineThemeManager.getUserWallpaperFile(context).isFile) "Custom image" else "Default image")
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val target = WineThemeManager.getUserWallpaperFile(context)
            target.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
            wallpaperLabel = "Custom image"
            backgroundType = "Image"
        }
    }

    SSPanel {
        SSReadOnly("Wine", container.getWineVersion())
        SSDivider()
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
            label = { Text(uiStr(R.string.ui_container_name)) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )
        SSDivider()
        SSChoice("HUD", arrayOf("Off", "Classic", "Modern")[hudMode.coerceIn(0, 2)], arrayOf("Off", "Classic", "Modern")) {
            hudMode = arrayOf("Off", "Classic", "Modern").indexOf(it).coerceAtLeast(0)
        }
        SSDivider()
        SSChoice(uiStr(R.string.theme), desktopTheme, arrayOf("Light", "Dark")) { desktopTheme = it }
        SSDivider()
        SSChoice(uiStr(R.string.background), backgroundType, arrayOf("Image", "Color")) { backgroundType = it }
        if (backgroundType == "Image") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(wallpaperLabel, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { imagePicker.launch("image/*") }) { Text(uiStr(R.string.ui_choose_image)) }
            }
        } else {
            OutlinedTextField(
                value = backgroundColor,
                onValueChange = { backgroundColor = it.take(7) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                label = { Text(uiStr(R.string.ui_background_color)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )
        }
        SSDivider()
        SSChoice(
            uiStr(R.string.mouse_warp_override),
            mouseWarp.replaceFirstChar { it.uppercase() },
            arrayOf("Disable", "Enable", "Force")
        ) { mouseWarp = it.lowercase(Locale.ENGLISH) }
        SSSave {
            name.trim().takeIf { it.isNotEmpty() }?.let(container::setName)
            container.setShowFPS(hudMode != 0)
            container.putExtra("hudMode", hudMode.toString())
            container.setDesktopTheme(
                "${desktopTheme.uppercase(Locale.ENGLISH)},${backgroundType.uppercase(Locale.ENGLISH)},${normalizeDesktopColor(backgroundColor)}"
            )
            runCatching {
                WineRegistryEditor(userReg).use {
                    it.setStringValue("Software\\Wine\\DirectInput", "MouseWarpOverride", mouseWarp)
                }
            }
            container.saveData()
            callbacks.onSaved()
        }
    }
}

@Composable
internal fun ContainerStorageInline(containerId: Int, callbacks: ContainerInlineCallbacks) {
    val context = LocalContext.current
    val container = remember(containerId) { ContainerManager(context).getContainerById(containerId) } ?: return
    val drives = remember(container.getDrives()) {
        mutableStateListOf<InlineDrive>().apply {
            container.drivesIterator().forEach { entry ->
                if (entry.size >= 2) add(InlineDrive(entry[0].uppercase(Locale.ENGLISH) + ":", entry[1]))
            }
        }
    }
    var browseIndex by remember { mutableIntStateOf(-1) }
    var pendingPermissionIndex by remember { mutableIntStateOf(-1) }
    var resolveFailedIndex by remember { mutableIntStateOf(-1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val index = browseIndex
        browseIndex = -1
        if (uri == null || index !in drives.indices) return@rememberLauncherForActivityResult
        takePersistableTreePermissionInline(context, uri)
        val resolved = FileUtils.getFilePathFromUri(context, uri)
        if (!resolved.isNullOrBlank() && isInlineDrivePathReadable(resolved)) {
            drives[index] = drives[index].copy(path = resolved)
            if (!hasAllFilesAccessInline()) {
                WinToast.show(context, uiStr(R.string.prism_sn_sd_permission_msg), Toast.LENGTH_LONG)
            }
        } else {
            resolveFailedIndex = index
            val warnRes = if (!hasAllFilesAccessInline()) {
                R.string.prism_sn_sd_permission_msg
            } else {
                R.string.prism_sn_drive_resolve_failed_msg
            }
            WinToast.show(context, uiStr(warnRes), Toast.LENGTH_LONG)
        }
    }
    val letters = remember { ('A'..'Z').filter { it != 'C' }.map { "$it:" }.toTypedArray() }

    SSPanel(indented = false) {
        Text(
            uiStr(R.string.drives),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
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
        drives.forEachIndexed { index, drive ->
            val trimmedPath = drive.path.trim()
            val pathBlank = trimmedPath.isEmpty()
            val pathUnreadable = !pathBlank && !isInlineDrivePathReadable(trimmedPath)
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(Modifier.width(68.dp)) {
                        Text(
                            uiStr(R.string.letter),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                        )
                        SSCompactChoice(drive.letter, letters) { drives[index] = drive.copy(letter = it) }
                    }
                    OutlinedTextField(
                        value = drive.path,
                        onValueChange = { drives[index] = drive.copy(path = it) },
                        modifier = Modifier.weight(1f),
                        isError = pathBlank || pathUnreadable,
                        label = { Text(uiStr(R.string.target_path)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedButton(
                        onClick = {
                            if (!hasAllFilesAccessInline()) {
                                pendingPermissionIndex = index
                            } else {
                                browseIndex = index
                                picker.launch(null)
                            }
                        },
                        modifier = Modifier.size(42.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Icon(Icons.Outlined.Folder, uiStr(R.string.browse)) }
                    OutlinedButton(
                        onClick = { if (index in drives.indices) drives.removeAt(index) },
                        modifier = Modifier.size(42.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Icon(Icons.Outlined.Delete, uiStr(R.string.ui_delete)) }
                }
                if (pathBlank || pathUnreadable) {
                    Text(
                        text = uiStr(
                            if (pathBlank) R.string.prism_sn_drive_empty_hint
                            else R.string.prism_sn_drive_unreadable_hint
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 74.dp, top = 4.dp, end = 6.dp)
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                val used = drives.map { it.letter }.toSet()
                drives.add(InlineDrive(letters.firstOrNull { it !in used } ?: "E:", "/storage/emulated/0"))
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)
        ) { Text(uiStr(R.string.add)) }
        SSSave {
            val blankDrive = drives.firstOrNull { it.path.trim().isEmpty() }
            if (blankDrive != null) {
                WinToast.show(context, uiStr(R.string.prism_sn_drive_blank_warning, blankDrive.letter), Toast.LENGTH_LONG)
                return@SSSave
            }
            val brokenDrive = drives.firstOrNull {
                val p = it.path.trim()
                p.startsWith("/tree/") || p.startsWith("/document/")
                    || (p.startsWith("/mnt/media_rw/") && !isInlineDrivePathReadable(p))
            }
            if (brokenDrive != null) {
                WinToast.show(context, uiStr(R.string.prism_sn_drive_unreadable_warning, brokenDrive.letter), Toast.LENGTH_LONG)
                return@SSSave
            }
            val unreadableDrive = drives.firstOrNull { !isInlineDrivePathReadable(it.path.trim()) }
            if (unreadableDrive != null) {
                WinToast.show(context, uiStr(R.string.prism_sn_drive_unreadable_warning, unreadableDrive.letter), Toast.LENGTH_LONG)
            }
            val serialized = drives.joinToString("") {
                "${it.letter.removeSuffix(":")}:${it.path.trim()}"
            }
            container.setDrives(serialized)
            container.saveData()
            callbacks.onSaved()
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
                    openAllFilesAccessSettingsInline(context)
                }) {
                    Text(uiStr(R.string.prism_sn_grant_all_files))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        pendingPermissionIndex = -1
                        if (targetIndex in drives.indices) {
                            browseIndex = targetIndex
                            picker.launch(null)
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
        val missingAllFiles = !hasAllFilesAccessInline()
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
                        openAllFilesAccessSettingsInline(context)
                    }) {
                        Text(uiStr(R.string.prism_sn_grant_all_files))
                    }
                } else {
                    Button(onClick = {
                        resolveFailedIndex = -1
                        if (targetIndex in drives.indices) {
                            browseIndex = targetIndex
                            picker.launch(null)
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
                            if (targetIndex in drives.indices) {
                                browseIndex = targetIndex
                                picker.launch(null)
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
private fun SSPanel(indented: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(
            start = if (indented) 58.dp else 12.dp,
            end = 12.dp,
            bottom = 10.dp
        ),
        shape = RoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .20f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .58f))
    ) { Column(Modifier.padding(vertical = 4.dp), content = content) }
}

@Composable
private fun SSReadOnly(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SSChoice(label: String, selected: String, entries: Array<String>, onSelected: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { open = true }, color = Color.Transparent) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(uiOptionLabel(selected), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { value ->
                DropdownMenuItem(
                    text = { Text(uiOptionLabel(value)) },
                    trailingIcon = { if (value.equals(selected, true)) Icon(Icons.Outlined.Check, null) },
                    onClick = { open = false; onSelected(value) }
                )
            }
        }
    }
}

@Composable
private fun SSCompactChoice(selected: String, entries: Array<String>, onSelected: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(9.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(uiOptionLabel(selected), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Icon(Icons.Outlined.KeyboardArrowDown, null, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { value ->
                DropdownMenuItem(
                    text = { Text(uiOptionLabel(value)) },
                    trailingIcon = { if (value == selected) Icon(Icons.Outlined.Check, null) },
                    onClick = { open = false; onSelected(value) }
                )
            }
        }
    }
}

@Composable
private fun SSSave(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(uiStr(R.string.save), fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SSDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .48f)
    )
}

private fun normalizeDesktopColor(value: String): String = runCatching {
    val parsed = AndroidColor.parseColor(value)
    String.format(Locale.US, "#%06X", 0xFFFFFF and parsed)
}.getOrDefault("#0277BD")
