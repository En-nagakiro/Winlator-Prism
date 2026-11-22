package com.winlator.cmod.ui.containers

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.core.ProtonPackageManager
import com.winlator.cmod.ui.AtelierActionButton
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierSectionEyebrow
import com.winlator.cmod.ui.PrismAtelierStudioHeader
import com.winlator.cmod.ui.applyAppFullscreen
import com.winlator.cmod.ui.report.PrismConfigImportDialog
import com.winlator.cmod.ui.report.PrismConfigPayload
import com.winlator.cmod.ui.report.PrismImportTarget
import com.winlator.cmod.ui.report.PrismPerformanceReportDialog
import com.winlator.cmod.ui.report.PrismReportSnapshot
import com.winlator.cmod.ui.report.PrismReportStore
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ContainerUiModel(
    val id: Int,
    val name: String,
    val wineVersion: String,
    val screenSize: String,
    val renderer: String,
    val rootPath: String
)

interface ContainersCallbacks {
    fun onAdd()
    fun onRun(containerId: Int)
    fun onEdit(containerId: Int)
    fun onDuplicate(containerId: Int)
    fun onRemove(containerId: Int)
    fun onStorage(containerId: Int)
    fun onExportConfigCode(containerId: Int) {}
    fun onImportConfigCode(containerId: Int, payload: PrismConfigPayload) {}
}

class ContainersComposeHost(
    private val context: Context,
    private val callbacks: ContainersCallbacks
) {
    private val containers = mutableStateOf<List<ContainerUiModel>>(emptyList())

    fun createView(): ComposeView {
        applyAppFullscreen(context as? MainActivity)
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZTheme {
                    ContainersScreen(containers.value, callbacks)
                }
            }
        }
    }

    fun submitList(value: List<ContainerUiModel>) {
        containers.value = value.toList()
    }
}

@Composable
private fun ContainersScreen(
    containers: List<ContainerUiModel>,
    callbacks: ContainersCallbacks
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val activity = context as? MainActivity

    var importTargetId by remember { mutableStateOf<Int?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var lastReportPreview by remember { mutableStateOf<Pair<PrismReportSnapshot, android.graphics.Bitmap?>?>(null) }
    val hasLastReport = remember(containers.size) {
        !BuildConfig.IS_LITE && PrismReportStore.hasLastReport(context)
    }

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    if (!BuildConfig.IS_LITE && showImportDialog) {
        val targets = remember(containers) { containers.map { PrismImportTarget(it.id, it.name) } }
        val targetName = importTargetId?.let { id -> containers.firstOrNull { it.id == id }?.name }
        PrismConfigImportDialog(
            targets = targets,
            initialTargetId = importTargetId,
            targetSubtitle = targetName,
            onDismiss = { showImportDialog = false; importTargetId = null },
            onApply = { targetId, payload ->
                showImportDialog = false
                importTargetId = null
                callbacks.onImportConfigCode(targetId, payload)
            }
        )
    }

    lastReportPreview?.let { (report, shot) ->
        PrismPerformanceReportDialog(
            report = report,
            screenshot = shot,
            onDismiss = { lastReportPreview = null }
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PrismAtelierStudioHeader(
            activity = activity,
            selectedDestination = R.id.main_menu_containers
        ) {
            if (hasLastReport) {
                AtelierActionButton(
                    icon = Icons.Outlined.Assessment,
                    contentDescription = uiStr(R.string.prism_report_last),
                    onClick = {
                        val snap = PrismReportStore.loadLastReport(context)
                        if (snap != null) {
                            lastReportPreview = snap to PrismReportStore.loadScreenshot(snap.screenshotPath)
                        }
                    }
                )
            }
            if (!BuildConfig.IS_LITE && containers.isNotEmpty()) {
                AtelierActionButton(
                    icon = Icons.Outlined.ContentPaste,
                    contentDescription = uiStr(R.string.prism_config_import),
                    onClick = {
                        importTargetId = null
                        showImportDialog = true
                    }
                )
            }
            AtelierActionButton(
                icon = Icons.Outlined.Add,
                contentDescription = uiStr(R.string.ui_add_container),
                accented = true,
                onClick = callbacks::onAdd
            )
        }

        if (containers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = callbacks::onAdd,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AtelierIconBadge(icon = Icons.Outlined.Dns, size = 56.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            uiStr(R.string.ui_no_containers_yet),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            uiStr(R.string.ui_create_a_container_to_prepare_your_first_windows_environment),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (landscape) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(440.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                gridItems(items = containers, key = { it.id }) { container ->
                    ContainerCard(container, callbacks, compact = true) {
                        importTargetId = container.id
                        showImportDialog = true
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item("containers-eyebrow") {
                    AtelierSectionEyebrow(
                        title = uiStr(R.string.prism_section_containers),
                        trailing = uiStr(R.string.prism_containers_count, containers.size)
                    )
                }
                items(items = containers, key = { it.id }) { container ->
                    ContainerCard(container, callbacks, compact = false) {
                        importTargetId = container.id
                        showImportDialog = true
                    }
                }
            }
        }
    }
}

@Composable
private fun ContainerCard(
    container: ContainerUiModel,
    callbacks: ContainersCallbacks,
    compact: Boolean,
    onRequestImportConfig: () -> Unit
) {
    var menuExpanded by remember(container.id) { mutableStateOf(false) }

    Surface(
        onClick = { callbacks.onEdit(container.id) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(
                start = 16.dp,
                top = if (compact) 13.dp else 15.dp,
                end = 14.dp,
                bottom = if (compact) 13.dp else 15.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AtelierIconBadge(
                icon = Icons.Outlined.Dns,
                size = if (compact) 40.dp else 44.dp
            )
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    container.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                val context = LocalContext.current
                val storage by produceState("…", container.rootPath) {
                    value = withContext(Dispatchers.IO) {
                        Formatter.formatFileSize(context, ContainerStorageUsage.measure(File(container.rootPath)).total)
                    }
                }
                val runtime = ProtonPackageManager.getPackage(container.wineVersion)?.title ?: container.wineVersion
                Text(
                    container.renderer + " · " + runtime,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    container.screenSize + " · " + storage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Outlined.MoreHoriz,
                        contentDescription = uiStr(R.string.prism_more_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(19.dp)) },
                        text = { Text(uiStr(R.string.edit)) },
                        onClick = { menuExpanded = false; callbacks.onEdit(container.id) }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(19.dp)) },
                        text = { Text(uiStr(R.string.duplicate)) },
                        onClick = { menuExpanded = false; callbacks.onDuplicate(container.id) }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Storage, null, modifier = Modifier.size(19.dp)) },
                        text = { Text(uiStr(R.string.ui_storage_usage)) },
                        onClick = { menuExpanded = false; callbacks.onStorage(container.id) }
                    )
                    if (!BuildConfig.IS_LITE) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(19.dp)) },
                            text = { Text(uiStr(R.string.prism_config_export)) },
                            onClick = { menuExpanded = false; callbacks.onExportConfigCode(container.id) }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.ContentPaste, null, modifier = Modifier.size(19.dp)) },
                            text = { Text(uiStr(R.string.prism_config_import)) },
                            onClick = { menuExpanded = false; onRequestImportConfig() }
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                null,
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        text = { Text(uiStr(R.string.remove), color = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; callbacks.onRemove(container.id) }
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Surface(
                onClick = { callbacks.onRun(container.id) },
                modifier = Modifier.size(if (compact) 38.dp else 42.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, uiStr(R.string.run), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
