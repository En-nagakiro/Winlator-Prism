package com.winlator.cmod.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.ui.theme.WinZShapes
import com.winlator.cmod.ui.uiStr
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SteamNativeCloudPanel(id: Int, container: Container, close: () -> Unit, onBackup: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var direction by remember(id, container.id) { mutableStateOf<SteamNativeCloud.Direction?>(null) }
    var plan by remember(id, container.id) { mutableStateOf<SteamNativeCloud.Plan?>(null) }
    var previewLoading by remember(id, container.id) { mutableStateOf(true) }
    var transferring by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf("") }
    var transferError by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var finished by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var snapshots by remember(id, container.id) { mutableStateOf<List<PrismSteamSaveSnapshot.SnapshotInfo>>(emptyList()) }
    var snapshotRefresh by remember { mutableIntStateOf(0) }
    var restoringSnapshot by remember { mutableStateOf(false) }
    var snapshotNotice by remember { mutableStateOf("") }
    var snapshotError by remember { mutableStateOf("") }

    LaunchedEffect(id, container.id, snapshotRefresh, result) {
        snapshots = withContext(Dispatchers.IO) {
            runCatching { PrismSteamSaveSnapshot.listSnapshots(context.filesDir, id) }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(id, container.id, refresh) {
        previewLoading = true
        plan = null
        previewError = ""
        val loaded = withContext(Dispatchers.IO) { runCatching { SteamNativeCloud.preview(context, id, container) } }
        loaded.onSuccess { plan = it }.onFailure { previewError = it.message ?: uiStr(R.string.steam_cloud_failed) }
        previewLoading = false
    }
    val remote = plan?.entries.orEmpty().filter { it.remoteSha != null }
    val local = plan?.entries.orEmpty().filter { it.localSha != null }
    val entries = if (direction == SteamNativeCloud.Direction.Download) remote else local
    val needsTransfer = entries.count { it.localSha != it.remoteSha }
    val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    fun saveDate(count: Int, timestamp: Long, emptyLabel: Int): String = when {
        count == 0 -> uiStr(emptyLabel)
        timestamp <= 0 -> uiStr(R.string.steam_cloud_date_unknown)
        else -> uiStr(R.string.steam_cloud_last_saved, format.format(Date(timestamp)))
    }
    val remoteDate = saveDate(remote.size, remote.maxOfOrNull { it.time * 1000L } ?: 0L, R.string.steam_cloud_no_remote)
    val localDate = saveDate(local.size, local.maxOfOrNull { it.local.lastModified() } ?: 0L, R.string.steam_cloud_no_local)

    Dialog(onDismissRequest = { if (!transferring && !restoringSnapshot) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(0f)
            }
            onDispose { }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.fillMaxWidth(.88f).widthIn(max = 440.dp),
                shape = WinZShapes.Large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = .68f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(uiStr(R.string.steam_cloud_saves), style = MaterialTheme.typography.titleMedium)
                    Text(container.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (previewLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(uiStr(R.string.steam_native_cloud_checking), style = MaterialTheme.typography.bodySmall)
                    } else if (previewError.isNotBlank()) {
                        Text(previewError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { refresh++ }) { Text(uiStr(R.string.steam_cloud_retry)) }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CloudDownload, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(uiStr(R.string.steam_cloud_remote_label), style = MaterialTheme.typography.labelLarge)
                                Text(remoteDate, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Storage, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(uiStr(R.string.steam_cloud_local_label), style = MaterialTheme.typography.labelLarge)
                                Text(localDate, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (direction == null && result.isBlank()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(modifier = Modifier.weight(1f), enabled = remote.isNotEmpty(),
                                    onClick = { direction = SteamNativeCloud.Direction.Download; transferError = "" }) {
                                    Text(uiStr(R.string.steam_cloud_download_action), maxLines = 2)
                                }
                                OutlinedButton(modifier = Modifier.weight(1f), enabled = local.isNotEmpty(),
                                    onClick = { direction = SteamNativeCloud.Direction.Upload; transferError = "" }) {
                                    Text(uiStr(R.string.steam_cloud_upload_action), maxLines = 2)
                                }
                            }
                        } else if (transferring) {
                            if (total > 0) {
                                LinearProgressIndicator(progress = { (finished.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                                Text("$finished / $total", style = MaterialTheme.typography.bodySmall)
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(uiStr(R.string.steam_native_cloud_checking), style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (result.isNotBlank()) {
                            Text(uiStr(R.string.steam_cloud_transfer_done), style = MaterialTheme.typography.bodySmall)
                        } else if (direction != null) {
                            Text(uiStr(R.string.steam_cloud_files_found, entries.size), style = MaterialTheme.typography.bodySmall)
                            Text(if (needsTransfer == 0) uiStr(R.string.steam_cloud_already_updated)
                                 else uiStr(R.string.steam_cloud_pending_files, needsTransfer), style = MaterialTheme.typography.bodySmall)
                            if (transferError.isNotBlank()) Text(transferError, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    val latestSnapshot = snapshots.firstOrNull()
                    if (latestSnapshot != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.History, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(uiStr(R.string.prism_steam_snapshot_section_title), style = MaterialTheme.typography.labelLarge)
                                Text(
                                    uiStr(
                                        R.string.prism_steam_snapshot_summary,
                                        snapshots.size,
                                        format.format(Date(latestSnapshot.createdAt)),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (snapshotNotice.isNotBlank()) {
                            Text(snapshotNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (snapshotError.isNotBlank()) {
                            Text(snapshotError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        OutlinedButton(
                            enabled = !transferring && !restoringSnapshot && !SteamSession.gameActive && !SteamNativeCloud.busy,
                            onClick = {
                                restoringSnapshot = true
                                snapshotNotice = ""
                                snapshotError = ""
                                val chosen = latestSnapshot
                                scope.launch {
                                    val restored = withContext(Dispatchers.IO) {
                                        runCatching {
                                            check(ContainerSessionGate.edit(container.id)) {
                                                "Close this container before restoring saves"
                                            }
                                            try {
                                                PrismSteamSaveSnapshot.restoreSnapshot(chosen)
                                            } finally {
                                                ContainerSessionGate.edited(container.id)
                                            }
                                        }
                                    }
                                    restoringSnapshot = false
                                    restored.onSuccess { info ->
                                        snapshotNotice = uiStr(R.string.prism_steam_snapshot_restored, info.restoredFiles, info.snapshotId)
                                        snapshotRefresh++
                                        if (previewError.isBlank()) refresh++
                                    }.onFailure { err ->
                                        snapshotError = uiStr(R.string.prism_steam_snapshot_restore_failed, err.message.orEmpty())
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(uiStr(R.string.prism_steam_snapshot_restore_latest))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (direction == null) {
                            if (onBackup != null) TextButton(onClick = onBackup) { Text(uiStr(R.string.steam_cloud_backup)) }
                            TextButton(onClick = close) { Text(uiStr(R.string.ui_close)) }
                        } else {
                            TextButton(enabled = !transferring, onClick = { if (result.isNotBlank()) close() else direction = null }) {
                                Text(if (result.isNotBlank()) uiStr(R.string.ui_close) else uiStr(R.string.steam_ui_back))
                            }
                            if (!previewLoading && previewError.isBlank() && result.isBlank() && transferError.isBlank() && !transferring && needsTransfer > 0) {
                                TextButton(onClick = {
                                    transferring = true
                                    finished = 0
                                    total = 0
                                    val selected = direction!!
                                    val selectedPlan = plan!!
                                    scope.launch {
                                        val synced = withContext(Dispatchers.IO) {
                                            runCatching { SteamNativeCloud.synchronize(context, selectedPlan, selected) { done, count ->
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { finished = done; total = count }
                                            } }
                                        }
                                        transferring = false
                                        synced.onSuccess { result = it }.onFailure { transferError = it.message ?: uiStr(R.string.steam_cloud_failed) }
                                    }
                                }) {
                                    Text(uiStr(if (direction == SteamNativeCloud.Direction.Download) R.string.steam_cloud_apply_download else R.string.steam_cloud_confirm_upload))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
