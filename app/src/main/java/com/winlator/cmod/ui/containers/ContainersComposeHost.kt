package com.winlator.cmod.ui.containers

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.ProtonPackageManager
import com.winlator.cmod.ui.AtelierActionButton
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierSectionEyebrow
import com.winlator.cmod.ui.BindPrismShellHeader
import com.winlator.cmod.ui.PrismAtelierStudioHeader
import com.winlator.cmod.ui.PrismShellHeaderSpacer
import com.winlator.cmod.ui.applyAppFullscreen
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.report.PrismConfigImportDialog
import com.winlator.cmod.ui.report.PrismConfigPayload
import com.winlator.cmod.ui.report.PrismImportTarget
import com.winlator.cmod.ui.report.PrismPerformanceReportDialog
import com.winlator.cmod.ui.report.PrismReportSnapshot
import com.winlator.cmod.ui.report.PrismReportStore
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.WinlatorTechnicalStyle
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ContainerUiModel @JvmOverloads constructor(
    val id: Int,
    val name: String,
    val wineVersion: String,
    val screenSize: String,
    val renderer: String,
    val rootPath: String,
    val driverLabel: String = "",
    val translatorLabel: String = "",
    val driveCBytes: Long = -1L,
    val cacheBytes: Long = -1L,
    val totalBytes: Long = -1L,
    val isRunning: Boolean = false
)

object ContainerSpecFormatters {
    @JvmStatic
    fun formatDriverLabel(graphicsDriver: String?, graphicsDriverConfig: String?): String {
        val version = readConfig(graphicsDriverConfig, "version", ';').trim()
        if (version.isNotEmpty()) return version
        val driver = graphicsDriver.orEmpty().trim()
        return when {
            driver.equals("freedreno", ignoreCase = true) -> "Freedreno"
            driver.equals("wrapper", ignoreCase = true) || driver.isEmpty() -> DefaultVersion.WRAPPER
            else -> driver
        }
    }

    @JvmStatic
    fun formatTranslatorLabel(
        wineVersion: String?,
        emulator: String?,
        fexVersion: String?,
        boxVersion: String?
    ): String {
        val arm64 = wineVersion.orEmpty().contains("arm64ec", ignoreCase = true)
        val rawEmu = emulator.orEmpty().trim()
        val activeEmu = when {
            !arm64 -> "Box64"
            rawEmu.equals("FEXCore", ignoreCase = true) || rawEmu.isEmpty() -> "FEXCore"
            else -> "WOWBox64"
        }
        val ver = when (activeEmu) {
            "FEXCore" -> fexVersion.orEmpty().trim().ifEmpty { DefaultVersion.FEXCORE }
            "WOWBox64" -> boxVersion.orEmpty().trim().ifEmpty { DefaultVersion.WOWBOX64 }
            else -> boxVersion.orEmpty().trim().ifEmpty { DefaultVersion.BOX64 }
        }
        return "$activeEmu $ver".trim()
    }
}

interface ContainersCallbacks {
    fun onAdd()
    fun onRun(containerId: Int)
    fun onEdit(containerId: Int)
    fun onDuplicate(containerId: Int)
    fun onRemove(containerId: Int)
    fun onStorage(containerId: Int)
    fun onRuntimes(containerId: Int) {}
    fun onCopyDiagnostics(containerId: Int) {}
    fun onExportConfigCode(containerId: Int) {}
    fun onImportConfigCode(containerId: Int, payload: PrismConfigPayload) {}
}

class ContainersComposeHost(
    private val context: Context,
    private val callbacks: ContainersCallbacks
) {
    private val containers = mutableStateOf<List<ContainerUiModel>>(emptyList())
    private val refreshNonce = mutableIntStateOf(0)

    fun createView(): ComposeView {
        applyAppFullscreen(context as? MainActivity)
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZTheme {
                    ContainersScreen(containers.value, refreshNonce.intValue, callbacks)
                }
            }
        }
    }

    fun submitList(value: List<ContainerUiModel>) {
        containers.value = value.toList()
        refreshNonce.intValue++
    }
}

@Composable
private fun ContainersScreen(
    containers: List<ContainerUiModel>,
    refreshNonce: Int,
    callbacks: ContainersCallbacks
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val activity = context as? MainActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeNonce by remember { mutableIntStateOf(0) }
    val liveNonce = refreshNonce + resumeNonce

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeNonce++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var importTargetId by remember { mutableStateOf<Int?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var pendingDeleteContainer by remember { mutableStateOf<ContainerUiModel?>(null) }
    var lastReportPreview by remember { mutableStateOf<Pair<PrismReportSnapshot, android.graphics.Bitmap?>?>(null) }
    val hasLastReport = remember(containers.size) {
        !BuildConfig.IS_LITE && PrismReportStore.hasLastReport(context)
    }

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    val headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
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

    val hostedByShell = BindPrismShellHeader(
        activity = activity,
        destination = R.id.main_menu_containers,
        actions = headerActions
    )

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
            },
            allowAutoPresetMatch = false
        )
    }

    lastReportPreview?.let { (report, shot) ->
        PrismPerformanceReportDialog(
            report = report,
            screenshot = shot,
            onDismiss = { lastReportPreview = null }
        )
    }

    pendingDeleteContainer?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteContainer = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = uiStr(R.string.ui_remove_container),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = uiStr(R.string.prism_container_delete_confirm, target.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteContainer = null
                        callbacks.onRemove(target.id)
                    }
                ) {
                    Text(
                        text = uiStr(R.string.remove),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteContainer = null }) {
                    Text(uiStr(R.string.cancel))
                }
            }
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!hostedByShell) {
            PrismAtelierStudioHeader(
                activity = activity,
                selectedDestination = R.id.main_menu_containers,
                actions = headerActions
            )
        } else {
            PrismShellHeaderSpacer(activity)
        }

        if (containers.isEmpty()) {
            val tokens = LocalPrismVisualTokens.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = callbacks::onAdd,
                    modifier = Modifier.atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 20.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                    shadowElevation = tokens.cardShadowElevation,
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
                columns = GridCells.Adaptive(400.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                gridItems(items = containers, key = { it.id }) { container ->
                    ContainerCard(
                        container = container,
                        refreshNonce = liveNonce,
                        callbacks = callbacks,
                        compact = true,
                        onRequestImportConfig = {
                            importTargetId = container.id
                            showImportDialog = true
                        },
                        onRequestDelete = { pendingDeleteContainer = container }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item("containers-eyebrow") {
                    AtelierSectionEyebrow(
                        title = uiStr(R.string.prism_section_containers),
                        trailing = uiStr(R.string.prism_containers_count, containers.size)
                    )
                }
                items(items = containers, key = { it.id }) { container ->
                    ContainerCard(
                        container = container,
                        refreshNonce = liveNonce,
                        callbacks = callbacks,
                        compact = false,
                        onRequestImportConfig = {
                            importTargetId = container.id
                            showImportDialog = true
                        },
                        onRequestDelete = { pendingDeleteContainer = container }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContainerCard(
    container: ContainerUiModel,
    refreshNonce: Int,
    callbacks: ContainersCallbacks,
    compact: Boolean,
    onRequestImportConfig: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    var menuExpanded by remember(container.id) { mutableStateOf(false) }
    val cardInteraction = remember(container.id) { MutableInteractionSource() }
    val runInteraction = remember(container.id) { MutableInteractionSource() }
    val isFocused by cardInteraction.collectIsFocusedAsState()

    val activeSession = remember(container.id, container.isRunning, refreshNonce) {
        container.isRunning || ContainerSessionGate.isSessionActive(container.id)
    }
    val initialUsage = remember(container.driveCBytes, container.cacheBytes, container.totalBytes) {
        if (container.totalBytes >= 0L && container.driveCBytes >= 0L && container.cacheBytes >= 0L) {
            StorageUsage(container.driveCBytes, container.cacheBytes, container.totalBytes)
        } else {
            null
        }
    }
    val storageUsage by produceState<StorageUsage?>(
        initialValue = initialUsage,
        key1 = container.rootPath,
        key2 = initialUsage,
        key3 = refreshNonce
    ) {
        if (initialUsage != null) {
            value = initialUsage
        } else {
            value = withContext(Dispatchers.IO) {
                ContainerStorageUsage.measure(File(container.rootPath))
            }
        }
    }

    val runtimeLabel = remember(container.wineVersion) {
        ProtonPackageManager.getPackage(container.wineVersion)?.title ?: container.wineVersion
    }
    val driverLabel = container.driverLabel.ifBlank { DefaultVersion.WRAPPER }
    val translatorLabel = container.translatorLabel.ifBlank {
        if (container.wineVersion.contains("arm64ec", ignoreCase = true)) "FEXCore" else "Box64"
    }
    val displayLabel = "${container.screenSize.replace("x", "×")} · ${container.renderer}"

    val cardShape = RoundedCornerShape(18.dp)
    val useSpectralFocus = isFocused && tokens.isProTitanium
    val borderStroke = when {
        useSpectralFocus -> null
        isFocused -> BorderStroke(1.75.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
    }
    val cardBg = if (isFocused) {
        MaterialTheme.colorScheme.primary
            .copy(alpha = if (isLight) 0.045f else 0.08f)
            .compositeOver(MaterialTheme.colorScheme.surface)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val cardElevation = if (isFocused && isLight) 4.dp else tokens.cardShadowElevation

    Surface(
        onClick = { callbacks.onEdit(container.id) },
        interactionSource = cardInteraction,
        modifier = Modifier
            .fillMaxWidth()
            .atelierPressScale(cardInteraction, pressedScale = 0.985f)
            .then(
                if (useSpectralFocus) {
                    Modifier.prismSpectralBorder(shape = cardShape, width = 1.75.dp, alpha = 1f)
                } else {
                    Modifier.atelierTopSpecular(isLight = isLight, cornerInsetDp = 18.dp)
                }
            ),
        shape = cardShape,
        color = cardBg,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = cardElevation,
        tonalElevation = 0.dp,
        border = borderStroke
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = if (compact) 13.dp else 15.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: status dot + badge + name + overflow + monochrome primary Launch button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierIconBadge(
                    icon = Icons.Outlined.Dns,
                    active = if (tokens.isProTitanium) activeSession else true,
                    size = if (compact) 38.dp else 40.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = container.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeSession) tokens.statusGreen
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                        )
                        Text(
                            text = uiStr(
                                if (activeSession) R.string.prism_container_status_running
                                else R.string.prism_container_status_ready
                            ),
                            style = WinlatorTechnicalStyle.copy(fontSize = 11.sp),
                            color = if (activeSession) tokens.statusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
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
                            leadingIcon = { Icon(Icons.Outlined.Extension, null, modifier = Modifier.size(19.dp)) },
                            text = { Text(uiStr(R.string.prism_wc_title)) },
                            onClick = { menuExpanded = false; callbacks.onRuntimes(container.id) }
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
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(19.dp)) },
                            text = { Text(uiStr(R.string.prism_diag_copy_menu)) },
                            onClick = { menuExpanded = false; callbacks.onCopyDiagnostics(container.id) }
                        )
                        if (!BuildConfig.IS_LITE) {
                            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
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
                        HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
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
                            onClick = { menuExpanded = false; onRequestDelete() }
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    onClick = { callbacks.onRun(container.id) },
                    interactionSource = runInteraction,
                    modifier = Modifier
                        .size(if (compact) 38.dp else 40.dp)
                        .atelierPressScale(runInteraction, pressedScale = 0.92f)
                        .then(
                            if (tokens.isProTitanium) {
                                Modifier.prismSpectralBorder(
                                    shape = CircleShape,
                                    width = 1.dp,
                                    alpha = if (activeSession || isFocused) 0.95f else 0.72f
                                )
                            } else {
                                Modifier
                            }
                        ),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PlayArrow, uiStr(R.string.run), modifier = Modifier.size(21.dp))
                    }
                }
            }

            // 2x2 Industrial Hardware Spec Grid ("About This Device" plate cells)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SpecGridCell(
                        label = uiStr(R.string.prism_container_spec_runtime),
                        value = runtimeLabel,
                        modifier = Modifier.weight(1f)
                    )
                    SpecGridCell(
                        label = uiStr(R.string.prism_container_spec_driver),
                        value = driverLabel,
                        accent = driverLabel.contains("turnip", ignoreCase = true),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SpecGridCell(
                        label = uiStr(R.string.prism_container_spec_translator),
                        value = translatorLabel,
                        modifier = Modifier.weight(1f)
                    )
                    SpecGridCell(
                        label = uiStr(R.string.prism_container_spec_display),
                        value = displayLabel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Monochrome Titanium Segmented Storage Bar (tappable to open Storage details)
            SegmentedContainerStorageBar(
                usage = storageUsage,
                context = context,
                onClick = { callbacks.onStorage(container.id) }
            )

            // Quick Runtimes / Configure Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ContainerQuickFooterButton(
                    icon = Icons.Outlined.Extension,
                    label = uiStr(R.string.prism_container_btn_runtimes),
                    onClick = { callbacks.onRuntimes(container.id) },
                    modifier = Modifier.weight(1f)
                )
                ContainerQuickFooterButton(
                    icon = Icons.Outlined.Tune,
                    label = uiStr(R.string.prism_container_btn_configure),
                    onClick = { callbacks.onEdit(container.id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpecGridCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    val tokens = LocalPrismVisualTokens.current
    val cellBg = if (tokens.isProTitanium) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isLight) 0.62f else 0.92f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isLight) 0.50f else 0.44f)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = cellBg,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.7.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = WinlatorTechnicalStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SegmentedContainerStorageBar(
    usage: StorageUsage?,
    context: Context,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val total = usage?.total?.coerceAtLeast(0L) ?: 0L
    val driveC = usage?.driveC?.coerceAtLeast(0L) ?: 0L
    val cache = usage?.cache?.coerceAtLeast(0L) ?: 0L
    val denom = maxOf(total, driveC + cache, 1L).toFloat()
    val driveFraction = if (usage != null && total > 0L) (driveC / denom).coerceIn(0f, 1f) else 0f
    val cacheFraction = if (usage != null && total > 0L) (cache / denom).coerceIn(0f, 1f - driveFraction) else 0f

    val driveColor = MaterialTheme.colorScheme.primary
    val cacheColor = if (tokens.isProTitanium) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = uiStr(
                    if (usage == null) R.string.prism_container_storage_measuring
                    else R.string.ui_storage_usage
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (usage != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Formatter.formatShortFileSize(context, total),
                    style = WinlatorTechnicalStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }

        // Monochrome titanium segmented visual bar: Drive C + Shader Cache + track remainder
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            shape = CircleShape,
            color = tokens.segmentedTrackColor,
            border = BorderStroke(0.5.dp, tokens.cardBorderColor),
            tonalElevation = 0.dp
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (driveFraction > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(driveFraction)
                            .background(driveColor)
                    )
                }
                if (driveFraction > 0.005f && cacheFraction > 0.005f) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.5.dp)
                            .background(MaterialTheme.colorScheme.surface)
                    )
                }
                if (cacheFraction > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(cacheFraction)
                            .background(cacheColor)
                    )
                }
                val rest = (1f - driveFraction - cacheFraction).coerceAtLeast(0f)
                if (rest > 0.005f) {
                    Spacer(Modifier.weight(rest))
                }
            }
        }

        if (usage != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StorageLegendItem(
                    swatch = driveColor,
                    label = "${uiStr(R.string.prism_container_spec_drive_c)} ${Formatter.formatShortFileSize(context, driveC)}",
                    modifier = Modifier.weight(1f, fill = false)
                )
                StorageLegendItem(
                    swatch = cacheColor,
                    label = "${uiStr(R.string.prism_container_spec_cache)} ${Formatter.formatShortFileSize(context, cache)}",
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun StorageLegendItem(
    swatch: Color,
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(swatch)
        )
        Text(
            text = label,
            style = WinlatorTechnicalStyle.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ContainerQuickFooterButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .height(36.dp)
            .atelierPressScale(interactionSource, pressedScale = 0.965f),
        shape = RoundedCornerShape(11.dp),
        color = if (tokens.isProTitanium) tokens.segmentedTrackColor
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
