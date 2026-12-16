package com.winlator.cmod.ui.report

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.winlator.cmod.R
import com.winlator.cmod.components.WindowsComponents
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.DriverSpec
import com.winlator.cmod.core.GpuFamily
import com.winlator.cmod.core.PrismHardwareTuning
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.PrismVisualTokens
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PrismPresetCatalogHost {
    @JvmStatic
    fun clearPresetBinding(shortcut: Shortcut): Boolean =
        PrismGamePresets.clearPresetBinding(shortcut)

    /**
     * Opens the Game Preset Catalog dialog for a specific Shortcut,
     * auto-matching the game by Steam AppID / .exe / title / folder name.
     */
    @JvmStatic
    @JvmOverloads
    fun showForShortcut(
        activity: Activity,
        shortcut: Shortcut,
        onApplied: Runnable? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val catalog = PrismGamePresets.getCatalog(activity)
        val engineBaselines = PrismGamePresets.getEngineBaselines(activity)
        val matches = PrismGamePresets.matchPresetsOrEngineBaselineForShortcut(shortcut, activity, catalog)
        val boundPresetId = shortcut.getExtra("prismPresetId").trim()
        val boundPresetLabel = if (boundPresetId.isNotEmpty()) {
            (catalog + engineBaselines).firstOrNull { it.id == boundPresetId }?.titleCn ?: boundPresetId
        } else null

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setContentView(ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        PrismPresetCatalogCard(
                            targetSubtitle = shortcut.name,
                            targets = emptyList(),
                            initialTargetId = shortcut.container?.id ?: 0,
                            matchedPresets = matches,
                            appliedPresetLabel = boundPresetLabel,
                            onClearPreset = if (boundPresetLabel != null) {
                                {
                                    clearPresetBinding(shortcut)
                                    dialog.dismiss()
                                    Toast.makeText(
                                        activity,
                                        uiStr(R.string.prism_preset_reset_toast),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onApplied?.run()
                                }
                            } else null,
                            onOpenRuntimePacks = shortcut.container?.let { container ->
                                { packIds ->
                                    WindowsComponents.show(activity, container, packIds)
                                }
                            },
                            onDismiss = { dialog.dismiss() },
                            onApplyPreset = { _, preset, socTier, _ ->
                                val resolved = PrismGamePresets.applyPresetToShortcut(activity, shortcut, preset, socTier)
                                dialog.dismiss()
                                Toast.makeText(
                                    activity,
                                    uiStr(
                                        R.string.prism_preset_applied_toast,
                                        shortcut.name,
                                        preset.titleCn,
                                        socTierShortLabel(resolved.effectiveSocTier)
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                                onApplied?.run()
                            },
                            onApplyWithOptimalDriver = { _, preset, socTier, freshResolved ->
                                val isWineD3d = freshResolved.payload.dxwrapper.equals("wined3d", ignoreCase = true)
                                val resolved = PrismGamePresets.applyPresetToShortcut(
                                    context = activity,
                                    shortcut = shortcut,
                                    preset = preset,
                                    requestedTier = socTier,
                                    forceOptimalDriver = true,
                                    installedDriverIdOverride = freshResolved.driverVersion.takeIf {
                                        freshResolved.driverResolution.isOptimalInstalled && it.isNotBlank()
                                    },
                                    installedDxvkVersionOverride = freshResolved.dxvkVersion.takeIf {
                                        !isWineD3d && freshResolved.dxvkResolution?.isOptimalInstalled == true && it.isNotBlank()
                                    },
                                    installedVkd3dVersionOverride = freshResolved.vkd3dVersion.takeIf {
                                        !isWineD3d && freshResolved.vkd3dResolution?.isOptimalInstalled == true &&
                                            it.isNotBlank() && !it.equals("None", ignoreCase = true)
                                    }
                                )
                                dialog.dismiss()
                                Toast.makeText(
                                    activity,
                                    uiStr(
                                        R.string.prism_preset_applied_toast,
                                        shortcut.name,
                                        preset.titleCn,
                                        socTierShortLabel(resolved.effectiveSocTier)
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                                onApplied?.run()
                            }
                        )
                    }
                }
            }
        })
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
}

@Composable
fun PrismPresetCatalogDialog(
    targetSubtitle: String? = null,
    targets: List<PrismImportTarget> = emptyList(),
    initialTargetId: Int? = null,
    matchedPresets: List<PresetMatch> = emptyList(),
    onDismiss: () -> Unit,
    onApplyPreset: (targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit,
    onApplyWithOptimalDriver: ((targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        PrismPresetCatalogCard(
            targetSubtitle = targetSubtitle,
            targets = targets,
            initialTargetId = initialTargetId,
            matchedPresets = matchedPresets,
            onDismiss = onDismiss,
            onApplyPreset = onApplyPreset,
            onApplyWithOptimalDriver = onApplyWithOptimalDriver
        )
    }
}

@Composable
internal fun PrismPresetCatalogCard(
    targetSubtitle: String?,
    targets: List<PrismImportTarget>,
    initialTargetId: Int?,
    matchedPresets: List<PresetMatch>,
    onDismiss: () -> Unit,
    onApplyPreset: (targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit,
    appliedPresetLabel: String? = null,
    onClearPreset: (() -> Unit)? = null,
    onOpenRuntimePacks: ((List<String>) -> Unit)? = null,
    onApplyWithOptimalDriver: ((targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val isZh = remember(config) {
        val primary = if (!config.locales.isEmpty) config.locales[0]?.language.orEmpty() else ""
        primary.equals("zh", ignoreCase = true)
    }

    var catalog by remember { mutableStateOf(PrismGamePresets.getCatalog(context)) }
    var installedCatalogRevision by remember { mutableStateOf(0) }
    val detectedTier = remember { PrismGamePresets.detectDeviceSocTier(context) }
    val detectedGpuLabel = remember { PrismGamePresets.getDetectedGpuLabel(context) }
    val hardwareProfile = remember(installedCatalogRevision) { PrismHardwareTuning.detectHardware(context) }

    var selectedSocTier by remember { mutableStateOf(SocTier.AUTO) }
    var socMenuOpen by remember { mutableStateOf(false) }

    var selectedTargetId by remember(targets, initialTargetId) {
        mutableStateOf(initialTargetId ?: targets.firstOrNull()?.id ?: 0)
    }
    var targetDropdownOpen by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<PresetCategory?>(null) }
    var showEngineBaselines by remember { mutableStateOf(false) }
    var expandedPresetId by remember(matchedPresets) {
        mutableStateOf(matchedPresets.firstOrNull()?.preset?.id)
    }
    var refreshing by remember { mutableStateOf(false) }
    var activeInstallPresetId by remember { mutableStateOf<String?>(null) }
    var activeInstallProgress by remember { mutableStateOf<InstallProgress?>(null) }

    val effectiveTier = if (selectedSocTier == SocTier.AUTO) detectedTier else selectedSocTier
    val engineBaselines = remember(catalog, installedCatalogRevision) { PrismGamePresets.getEngineBaselines(context) }
    val filtered = remember(catalog, engineBaselines, query, selectedCategory, showEngineBaselines) {
        if (showEngineBaselines) {
            PrismGamePresets.searchCatalog(query, null, engineBaselines)
        } else {
            val baseMatches = PrismGamePresets.searchCatalog(query, selectedCategory, catalog)
            if (query.isNotBlank() && selectedCategory == null && engineBaselines.isNotEmpty()) {
                val engineHits = PrismGamePresets.searchCatalog(query, null, engineBaselines)
                (baseMatches + engineHits).distinctBy { it.id }
            } else {
                baseMatches
            }
        }
    }
    val bestMatch = matchedPresets.firstOrNull()
    val displayPresets = remember(filtered, bestMatch, query, selectedCategory, showEngineBaselines) {
        val pinCategory = if (showEngineBaselines) null else selectedCategory
        orderCatalogForDisplay(filtered, bestMatch, query, pinCategory, showEngineBaselines)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(query, selectedCategory, showEngineBaselines, bestMatch?.preset?.id) {
        if (displayPresets.isNotEmpty() &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.animateScrollToItem(0)
        }
    }

    val startQuickInstall: (PrismGamePreset, ResolvedPreset) -> Unit = { preset, resolved ->
        val plan = PrismComponentQuickInstaller.buildPlanForResolved(resolved)
        if (!plan.isEmpty() && activeInstallPresetId == null) {
            activeInstallPresetId = preset.id
            activeInstallProgress = InstallProgress(
                itemLabel = plan.summaryLabels().firstOrNull().orEmpty(),
                itemIndex = 1,
                itemCount = plan.itemCount,
                percent = 0,
                fetchingCatalog = true
            )
            scope.launch {
                val result = try {
                    withContext(Dispatchers.IO) {
                        PrismComponentQuickInstaller.installPlan(
                            context = context,
                            plan = plan,
                            onProgress = { progress ->
                                scope.launch { activeInstallProgress = progress }
                            },
                            isCancelled = { !isActive }
                        )
                    }
                } finally {
                    installedCatalogRevision++
                    activeInstallPresetId = null
                    activeInstallProgress = null
                }
                if (!isActive) return@launch
                val installedDriverId = result.outcomes
                    .firstOrNull { it.kind == InstallItemKind.DRIVER && it.ok }
                    ?.installedId?.trim()?.takeIf { it.isNotEmpty() }
                val installedDxvkVersion = result.outcomes
                    .firstOrNull { it.kind == InstallItemKind.DXVK && it.ok }
                    ?.installedId?.trim()?.takeIf { it.isNotEmpty() }
                val installedVkd3dVersion = result.outcomes
                    .firstOrNull { it.kind == InstallItemKind.VKD3D && it.ok }
                    ?.installedId?.trim()?.takeIf { it.isNotEmpty() }

                fun resolveWithInstalledOutcomes(): ResolvedPreset {
                    val base = PrismGamePresets.resolveForSoc(
                        preset, selectedSocTier, detectedTier, context = context
                    )
                    val patchedDriverRes = if (installedDriverId != null) {
                        base.driverResolution.copy(
                            selectedVersion = installedDriverId,
                            isOptimalInstalled = true,
                            missingDownloadHint = ""
                        )
                    } else base.driverResolution
                    val patchedDxvkRes = if (installedDxvkVersion != null) {
                        val supportsAsync = PrismHardwareTuning.supportsAsyncDxvkVersion(installedDxvkVersion)
                        (base.dxvkResolution ?: com.winlator.cmod.core.ComponentResolution(
                            selectedVersion = installedDxvkVersion,
                            preferredVersion = installedDxvkVersion,
                            isOptimalInstalled = true,
                            supportsAsync = supportsAsync,
                            missingDownloadHint = ""
                        )).copy(
                            selectedVersion = installedDxvkVersion,
                            isOptimalInstalled = true,
                            supportsAsync = supportsAsync,
                            missingDownloadHint = ""
                        )
                    } else base.dxvkResolution
                    val patchedVkd3dRes = if (installedVkd3dVersion != null) {
                        (base.vkd3dResolution ?: com.winlator.cmod.core.ComponentResolution(
                            selectedVersion = installedVkd3dVersion,
                            preferredVersion = installedVkd3dVersion,
                            isOptimalInstalled = true,
                            supportsAsync = false,
                            missingDownloadHint = ""
                        )).copy(
                            selectedVersion = installedVkd3dVersion,
                            isOptimalInstalled = true,
                            missingDownloadHint = ""
                        )
                    } else base.vkd3dResolution
                    return base.copy(
                        driverVersion = installedDriverId ?: base.driverVersion,
                        dxvkVersion = installedDxvkVersion ?: base.dxvkVersion,
                        vkd3dVersion = installedVkd3dVersion ?: base.vkd3dVersion,
                        driverResolution = patchedDriverRes,
                        dxvkResolution = patchedDxvkRes,
                        vkd3dResolution = patchedVkd3dRes
                    )
                }

                when {
                    result.allSucceeded -> {
                        val freshResolved = resolveWithInstalledOutcomes()
                        Toast.makeText(
                            context,
                            uiStr(R.string.prism_preset_quick_install_ok, result.succeededLabels.joinToString(" · ")),
                            Toast.LENGTH_LONG
                        ).show()
                        val applyOptimal = onApplyWithOptimalDriver
                        if (applyOptimal != null) {
                            applyOptimal(selectedTargetId, preset, selectedSocTier, freshResolved)
                        } else {
                            onApplyPreset(selectedTargetId, preset, selectedSocTier, freshResolved)
                        }
                    }
                    result.anySucceeded -> {
                        val freshResolved = resolveWithInstalledOutcomes()
                        Toast.makeText(
                            context,
                            uiStr(R.string.prism_preset_quick_install_partial, result.succeededLabels.joinToString(" · ")),
                            Toast.LENGTH_LONG
                        ).show()
                        val applyOptimal = onApplyWithOptimalDriver
                        if (applyOptimal != null) {
                            applyOptimal(selectedTargetId, preset, selectedSocTier, freshResolved)
                        } else {
                            onApplyPreset(selectedTargetId, preset, selectedSocTier, freshResolved)
                        }
                    }
                    else -> {
                        Toast.makeText(
                            context,
                            uiStr(R.string.prism_preset_quick_install_fail, result.firstError.ifBlank { "network error" }),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    val startProprietaryDriverInstall: (PrismGamePreset, DriverSpec) -> Unit = { preset, spec ->
        if (activeInstallPresetId == null) {
            activeInstallPresetId = preset.id
            activeInstallProgress = InstallProgress(
                itemLabel = spec.displayName,
                itemIndex = 1,
                itemCount = 1,
                percent = 0,
                fetchingCatalog = true
            )
            scope.launch {
                val outcome = try {
                    withContext(Dispatchers.IO) {
                        PrismComponentQuickInstaller.installSingleDriver(
                            context = context,
                            spec = spec,
                            onProgress = { progress ->
                                scope.launch { activeInstallProgress = progress }
                            },
                            isCancelled = { !isActive }
                        )
                    }
                } finally {
                    installedCatalogRevision++
                    activeInstallPresetId = null
                    activeInstallProgress = null
                }
                if (!isActive) return@launch
                if (outcome.ok) {
                    Toast.makeText(
                        context,
                        uiStr(R.string.prism_preset_prop_driver_installed, outcome.installedId ?: spec.displayName),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        uiStr(R.string.prism_preset_quick_install_fail, outcome.error ?: "download failed"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp.coerceAtLeast(360.dp)
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
    Surface(
        modifier = Modifier
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .heightIn(max = maxCardHeight)
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = {}
            )
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 24.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = if (isLight) 10.dp else 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = uiStr(R.string.prism_preset_dialog_eyebrow),
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = uiStr(R.string.prism_preset_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!targetSubtitle.isNullOrBlank()) {
                        Text(
                            text = targetSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (!refreshing) {
                                refreshing = true
                                scope.launch {
                                    val (res, rulesOk) = withContext(Dispatchers.IO) {
                                        val presetRes = PrismGamePresets.refreshRemoteCatalog(context)
                                        val hwOk = PrismHardwareTuning.refreshRemoteRules(context)
                                        presetRes to hwOk
                                    }
                                    catalog = PrismGamePresets.getCatalog(context)
                                    installedCatalogRevision++
                                    refreshing = false
                                    Toast.makeText(
                                        context,
                                        if (res.ok || rulesOk) uiStr(R.string.prism_preset_refresh_ok, res.mergedCount)
                                        else uiStr(R.string.prism_preset_refresh_offline, res.mergedCount),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 1.8.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = uiStr(R.string.prism_preset_refresh_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = uiStr(R.string.ui_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // 2. Device SoC Adaptation Badge (tappable to override) + Catalog Count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { socMenuOpen = true },
                        shape = CircleShape,
                        color = if (tokens.isProTitanium) tokens.segmentedTrackColor
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                        border = BorderStroke(
                            if (tokens.isProTitanium) 0.5.dp else 0.75.dp,
                            if (tokens.isProTitanium) tokens.cardBorderColor
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            val socBadgeText = if (selectedSocTier == SocTier.AUTO) {
                                uiStr(R.string.prism_preset_soc_detected, socTierShortLabel(detectedTier))
                            } else {
                                uiStr(R.string.prism_preset_soc_override, socTierShortLabel(selectedSocTier))
                            }
                            Text(
                                text = socBadgeText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = socMenuOpen,
                        onDismissRequest = { socMenuOpen = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        val socChoices = listOf(
                            SocTier.AUTO to uiStr(R.string.prism_preset_soc_auto, socTierShortLabel(detectedTier)),
                            SocTier.SNAPDRAGON_TURNIP to uiStr(R.string.prism_preset_soc_turnip),
                            SocTier.SNAPDRAGON_8_ELITE to uiStr(R.string.prism_preset_soc_8elite),
                            SocTier.XCLIPSE_RDNA to uiStr(R.string.prism_preset_soc_xclipse),
                            SocTier.MALI_DIMENSITY to uiStr(R.string.prism_preset_soc_mali),
                            SocTier.GENERIC_LOW_END to uiStr(R.string.prism_preset_soc_generic)
                        )
                        socChoices.forEach { (tier, label) ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(label, style = MaterialTheme.typography.bodyMedium)
                                        if (tier == SocTier.AUTO && detectedGpuLabel.isNotBlank()) {
                                            Text(
                                                detectedGpuLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                trailingIcon = {
                                    if (selectedSocTier == tier) {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedSocTier = tier
                                    socMenuOpen = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = uiStr(R.string.prism_preset_count_badge, displayPresets.size),
                    style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 2b. Compact Detected Hardware Line (GPU Family + Physical RAM)
            val ramGb = PrismHardwareTuning.estimatePhysicalRamGb(hardwareProfile.totalRamMb)
            val hwName = hardwareProfile.gpuRenderer.ifBlank { gpuFamilyLabel(hardwareProfile.gpuFamily) }
            Text(
                text = uiStr(R.string.prism_preset_hw_banner, hwName, ramGb),
                style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Optional target container dropdown (when opened from Containers screen with multiple containers)
            if (targets.size > 1 && initialTargetId == null) {
                val selectedName = targets.firstOrNull { it.id == selectedTargetId }?.name.orEmpty()
                Box {
                    Surface(
                        onClick = { targetDropdownOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = tokens.segmentedTrackColor,
                        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    uiStr(R.string.prism_config_select_target),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    selectedName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DropdownMenu(
                        expanded = targetDropdownOpen,
                        onDismissRequest = { targetDropdownOpen = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        targets.forEach { target ->
                            DropdownMenuItem(
                                text = { Text(target.name) },
                                onClick = {
                                    selectedTargetId = target.id
                                    targetDropdownOpen = false
                                }
                            )
                        }
                    }
                }
            }

            // 3. Search Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                color = tokens.segmentedTrackColor,
                border = BorderStroke(0.5.dp, tokens.cardBorderColor)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = uiStr(R.string.prism_preset_search_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(22.dp)) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = uiStr(R.string.ui_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // 4. Category Filter Pills
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PresetCategoryPill(
                    label = uiStr(R.string.prism_preset_cat_all),
                    selected = selectedCategory == null && !showEngineBaselines,
                    tokens = tokens,
                    onClick = {
                        selectedCategory = null
                        showEngineBaselines = false
                    }
                )
                if (engineBaselines.isNotEmpty()) {
                    PresetCategoryPill(
                        label = uiStr(R.string.prism_preset_cat_engine),
                        selected = showEngineBaselines,
                        tokens = tokens,
                        onClick = {
                            showEngineBaselines = !showEngineBaselines
                            if (showEngineBaselines) selectedCategory = null
                        }
                    )
                }
                PresetCategory.entries.forEach { cat ->
                    PresetCategoryPill(
                        label = categoryLabel(cat),
                        selected = !showEngineBaselines && selectedCategory == cat,
                        tokens = tokens,
                        onClick = {
                            showEngineBaselines = false
                            selectedCategory = if (selectedCategory == cat) null else cat
                        }
                    )
                }
            }

            // 4b. Currently Bound Preset Status + Reset Action
            if (!appliedPresetLabel.isNullOrBlank() && onClearPreset != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.segmentedTrackColor,
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = uiStr(R.string.prism_preset_bound_label, appliedPresetLabel),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.TextButton(onClick = onClearPreset) {
                            Text(
                                text = uiStr(R.string.prism_preset_reset_btn),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // 5. Scrollable Preset List (auto-matched preset is pinned & expanded in place at index 0)
            if (displayPresets.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiStr(R.string.prism_preset_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayPresets, key = { it.id }) { preset ->
                        val expanded = expandedPresetId == preset.id
                        val resolved = remember(preset, effectiveTier, installedCatalogRevision) {
                            PrismGamePresets.resolveForSoc(preset, selectedSocTier, detectedTier, context = context)
                        }
                        val isInstallingThis = activeInstallPresetId == preset.id
                        val isThisBestMatch = bestMatch?.preset?.id == preset.id
                        PresetItemCard(
                            preset = preset,
                            resolved = resolved,
                            expanded = expanded,
                            isAutoMatched = isThisBestMatch,
                            matchBannerText = if (isThisBestMatch) {
                                if (bestMatch?.reason == MatchReason.ENGINE_CATEGORY) {
                                    val label = bestMatch.detectedEngineLabel?.trim().orEmpty()
                                    if (label.isNotEmpty()) {
                                        uiStr(R.string.prism_preset_engine_match_banner, label)
                                    } else {
                                        uiStr(R.string.prism_preset_engine_match_banner_generic)
                                    }
                                } else {
                                    uiStr(R.string.prism_preset_match_banner)
                                }
                            } else null,
                            isZh = isZh,
                            tokens = tokens,
                            installBusy = activeInstallPresetId != null,
                            installProgress = if (isInstallingThis) activeInstallProgress else null,
                            onToggleExpand = {
                                expandedPresetId = if (expanded) null else preset.id
                            },
                            onOpenRuntimePacks = onOpenRuntimePacks,
                            onQuickInstallAndApply = { startQuickInstall(preset, resolved) },
                            onInstallProprietaryDriver = { spec -> startProprietaryDriverInstall(preset, spec) },
                            onApply = {
                                onApplyPreset(selectedTargetId, preset, selectedSocTier, resolved)
                            }
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun PresetCategoryPill(
    label: String,
    selected: Boolean,
    tokens: PrismVisualTokens,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg = when {
        selected && tokens.isProTitanium -> tokens.iconBadgeActiveBg
        selected -> accent.copy(alpha = 0.14f)
        tokens.isProTitanium -> tokens.segmentedTrackColor
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val fg = when {
        selected && tokens.isProTitanium -> tokens.iconBadgeActiveFg
        selected -> accent
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = when {
        selected && tokens.isProTitanium -> null
        selected -> BorderStroke(0.75.dp, accent.copy(alpha = 0.45f))
        else -> BorderStroke(0.5.dp, tokens.cardBorderColor)
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        border = border
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun PresetItemCard(
    preset: PrismGamePreset,
    resolved: ResolvedPreset,
    expanded: Boolean,
    isAutoMatched: Boolean,
    matchBannerText: String? = null,
    isZh: Boolean,
    tokens: PrismVisualTokens,
    installBusy: Boolean,
    installProgress: InstallProgress?,
    onToggleExpand: () -> Unit,
    onOpenRuntimePacks: ((List<String>) -> Unit)? = null,
    onQuickInstallAndApply: () -> Unit,
    onInstallProprietaryDriver: (DriverSpec) -> Unit,
    onApply: () -> Unit
) {
    val context = LocalContext.current
    val controlsLabel = remember(resolved) { resolved.recommendedControlsLabel() }
    val expertSummary = remember(resolved) { resolved.expertSummaryLabel() }
    val frictionNote = remember(resolved, isZh) { resolved.knownFrictionNote(isZh) }
    val installPlan = remember(resolved) { PrismComponentQuickInstaller.buildPlanForResolved(resolved) }
    val propDriverSpec = remember(resolved.hardwareProfile.gpuFamily, preset.preferProprietaryDriverFallback) {
        val fam = resolved.hardwareProfile.gpuFamily
        val showFallback = preset.preferProprietaryDriverFallback ||
            fam == GpuFamily.ADRENO_83X ||
            fam == GpuFamily.ADRENO_7XX_FLAGSHIP
        if (showFallback) PrismComponentQuickInstaller.findProprietaryFallbackDriver(fam) else null
    }
    val runtimePackTitles = remember(preset.recommendedRuntimePackIds) {
        WindowsComponents.bundleTitles(context, preset.recommendedRuntimePackIds)
    }
    val cardShape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .then(
                if (isAutoMatched) Modifier.prismSpectralBorder(cardShape, width = 1.25.dp, alpha = 0.9f)
                else Modifier
            ),
        shape = cardShape,
        color = when {
            isAutoMatched && tokens.isProTitanium -> MaterialTheme.colorScheme.surfaceVariant.copy(
                alpha = if (expanded) 0.92f else 0.84f
            )
            isAutoMatched -> MaterialTheme.colorScheme.primaryContainer.copy(
                alpha = if (expanded) 0.42f else 0.50f
            )
            expanded -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.86f else 0.62f)
            tokens.isProTitanium -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isLight) 0.55f else 0.68f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = if (isAutoMatched) {
            null
        } else {
            BorderStroke(
                if (expanded) 0.85.dp else 0.5.dp,
                if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isProTitanium) 0.32f else 0.45f)
                else tokens.cardBorderColor
            )
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (isAutoMatched) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = matchBannerText ?: uiStr(R.string.prism_preset_match_banner),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = preset.titleCn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        EvidenceTierPill(resolved.evidenceTier, tokens)
                    }
                    if (!preset.titleEn.equals(preset.titleCn, ignoreCase = true)) {
                        Text(
                            text = preset.titleEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }

            // Compact spec pills
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PresetSpecTag(resolved.dxSummaryLabel(), tokens)
                PresetSpecTag(formatFps(resolved.fpsLimit), tokens)
                PresetSpecTag(
                    controlsLabel.ifBlank { controlShortLabel(preset.controlStyle) },
                    tokens
                )
                PresetSpecTag(resolved.payload.emulator, tokens)
                if (frictionNote.isNotBlank()) {
                    PresetAlertTag(uiStr(R.string.prism_preset_friction_label))
                }
                if (preset.isUnity) PresetSpecTag("Unity", tokens)
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)

                    // Honest Known Launch Friction Warning (shown prominently above spec table)
                    if (frictionNote.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = uiStr(R.string.prism_preset_friction_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = frictionNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Key-Value preview table (with effective vs optimal component status + dynamic VRAM/CPU)
                    val rows = buildList {
                        add(uiStr(R.string.prism_config_row_res) to resolved.payload.screenSize.replace("x", "×"))
                        add(uiStr(R.string.prism_config_row_render) to "X++ · ${resolved.payload.renderer}")

                        val driverStatus = formatComponentStatus(
                            selected = resolved.driverResolution.selectedVersion,
                            optimalInstalled = resolved.driverResolution.isOptimalInstalled,
                            missingHint = resolved.driverResolution.preferredVersion
                        )
                        add(uiStr(R.string.prism_config_row_driver) to driverStatus)

                        val dxStatus = buildString {
                            append(resolved.dxSummaryLabel())
                            val dxRes = resolved.dxvkResolution
                            val vkRes = resolved.vkd3dResolution
                            val missingOpt = when {
                                dxRes != null && !dxRes.isOptimalInstalled && dxRes.missingDownloadHint.isNotBlank() ->
                                    dxRes.missingDownloadHint
                                vkRes != null && !vkRes.isOptimalInstalled && vkRes.missingDownloadHint.isNotBlank() ->
                                    "VKD3D ${vkRes.missingDownloadHint}"
                                else -> ""
                            }
                            if (missingOpt.isNotEmpty()) {
                                append(" · ")
                                append(uiStr(R.string.prism_preset_comp_fallback, missingOpt))
                            } else if ((dxRes != null && dxRes.supportsAsync) || (vkRes != null && vkRes.isOptimalInstalled && vkRes.selectedVersion != "None")) {
                                append(" · ")
                                append(uiStr(R.string.prism_preset_comp_optimal))
                            }
                        }
                        add(uiStr(R.string.prism_config_row_dx) to dxStatus)
                        add(uiStr(R.string.prism_config_row_emu) to resolved.payload.emulator)
                        if (resolved.resolvedMaxDeviceMemoryMb > 0) {
                            add(uiStr(R.string.prism_preset_row_vram) to "${resolved.resolvedMaxDeviceMemoryMb} MB")
                        }
                        val cpuDisplay = if (resolved.resolvedCpuList.isNotBlank()) {
                            "CPU ${resolved.resolvedCpuList}"
                        } else {
                            uiStr(R.string.prism_preset_cpu_all)
                        }
                        add(uiStr(R.string.prism_preset_row_cpu) to cpuDisplay)
                        add(uiStr(R.string.prism_preset_row_fps) to formatFps(resolved.fpsLimit))
                        add(uiStr(R.string.prism_preset_row_control) to controlFullLabel(preset.controlStyle))
                        if (controlsLabel.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_controls_profile) to controlsLabel)
                        }
                        if (expertSummary.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_expert) to expertSummary)
                        }
                        if (preset.locale.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_locale) to preset.locale)
                        }
                        if (preset.ffmpegSoftVideo) {
                            add(uiStr(R.string.prism_preset_row_video) to "FFmpeg (CPU)")
                        }
                        val flags = resolved.flagsSummaryLabel()
                        if (flags.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_flags) to flags)
                        }
                        val runtimesDisplay = when {
                            runtimePackTitles.isNotEmpty() -> runtimePackTitles.joinToString(" / ")
                            preset.recommendedRuntimes.isNotEmpty() -> preset.recommendedRuntimes.joinToString(" / ")
                            else -> ""
                        }
                        if (runtimesDisplay.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_runtimes) to runtimesDisplay)
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                    ) {
                        Column {
                            rows.forEachIndexed { idx, (label, value) ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 0.5.dp,
                                        color = tokens.dividerColor
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Compatibility tip & SoC note
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = if (tokens.isProTitanium) MaterialTheme.colorScheme.surface
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        border = BorderStroke(
                            0.5.dp,
                            if (tokens.isProTitanium) tokens.cardBorderColor
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = uiStr(R.string.prism_preset_tip_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = preset.tipCn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (preset.recommendedRemoteComponentNote.isNotBlank()) {
                                Text(
                                    text = "${uiStr(R.string.prism_preset_row_remote_opt)}: ${preset.recommendedRemoteComponentNote}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = resolved.socAdaptationNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 1-Click Optimal Remote Component / Driver Download & Apply
                    if (!installPlan.isEmpty()) {
                        val targetSummary = installPlan.summaryLabels().joinToString(" · ")
                        val btnText = when {
                            installProgress != null && installProgress.fetchingCatalog ->
                                uiStr(R.string.prism_preset_quick_install_fetching)
                            installProgress != null ->
                                uiStr(R.string.prism_preset_quick_installing, installProgress.itemLabel, installProgress.percent)
                            else ->
                                uiStr(R.string.prism_preset_quick_install_btn, targetSummary)
                        }
                        Surface(
                            onClick = { if (!installBusy) onQuickInstallAndApply() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (installProgress != null) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        Icons.Outlined.CloudDownload,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = btnText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Optional Qualcomm Proprietary Fallback Driver Button (for A830 / A750 / flagged games)
                    if (propDriverSpec != null) {
                        Surface(
                            onClick = { if (!installBusy) onInstallProprietaryDriver(propDriverSpec) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = tokens.segmentedTrackColor,
                            border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = uiStr(R.string.prism_preset_prop_driver_btn, propDriverSpec.displayName),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (onOpenRuntimePacks != null && preset.recommendedRuntimePackIds.isNotEmpty()) {
                        Surface(
                            onClick = { onOpenRuntimePacks(preset.recommendedRuntimePackIds) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = uiStr(R.string.prism_preset_install_runtimes_btn),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Text(
                        text = uiStr(R.string.prism_preset_safe_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val applyShape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(12.dp)
                    Surface(
                        onClick = { if (!installBusy) onApply() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .then(
                                if (tokens.isProTitanium) Modifier.prismSpectralBorder(applyShape, width = 1.dp, alpha = 0.88f)
                                else Modifier
                            ),
                        shape = applyShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = uiStr(R.string.prism_preset_apply_btn),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EvidenceTierPill(tier: EvidenceTier, tokens: PrismVisualTokens) {
    val isVerified = tier == EvidenceTier.VERIFIED_COMMUNITY
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = if (isVerified) accent.copy(alpha = 0.12f) else tokens.segmentedTrackColor,
        border = BorderStroke(
            0.5.dp,
            if (isVerified) accent.copy(alpha = 0.35f) else tokens.cardBorderColor
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (isVerified) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = uiStr(
                    if (isVerified) R.string.prism_preset_evidence_verified
                    else R.string.prism_preset_evidence_baseline
                ),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = if (isVerified) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PresetAlertTag(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.error,
            maxLines = 1
        )
    }
}

private fun formatComponentStatus(
    selected: String,
    optimalInstalled: Boolean,
    missingHint: String
): String = when {
    optimalInstalled -> "$selected · ${uiStr(R.string.prism_preset_comp_optimal)}"
    missingHint.isNotBlank() -> "$selected · ${uiStr(R.string.prism_preset_comp_fallback, missingHint)}"
    else -> selected
}

private fun gpuFamilyLabel(family: GpuFamily): String = when (family) {
    GpuFamily.ADRENO_85X -> "Adreno 85x"
    GpuFamily.ADRENO_84X -> "Adreno 84x"
    GpuFamily.ADRENO_83X -> "Adreno 83x"
    GpuFamily.ADRENO_825 -> "Adreno 825"
    GpuFamily.ADRENO_810_812 -> "Adreno 810/812"
    GpuFamily.ADRENO_740_SAMSUNG_ONEUI -> "Adreno 740 (OneUI)"
    GpuFamily.ADRENO_7XX_FLAGSHIP -> "Adreno 7xx"
    GpuFamily.ADRENO_710_720_732 -> "Adreno 710/720/732"
    GpuFamily.ADRENO_6XX -> "Adreno 6xx"
    GpuFamily.XCLIPSE_RDNA -> "Xclipse RDNA"
    GpuFamily.MALI_IMMORTALIS -> "Mali / Immortalis"
    GpuFamily.GENERIC_LOW_END -> "Generic GPU"
}

@Composable
private fun PresetSpecTag(text: String, tokens: PrismVisualTokens) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

private fun categoryLabel(category: PresetCategory): String = when (category) {
    PresetCategory.INDIE_LIGHT -> uiStr(R.string.prism_preset_cat_indie)
    PresetCategory.GALGAME_VN -> uiStr(R.string.prism_preset_cat_galgame)
    PresetCategory.RETRO_STRATEGY -> uiStr(R.string.prism_preset_cat_retro)
    PresetCategory.POPULAR_3D_STEAM -> uiStr(R.string.prism_preset_cat_3d)
}

private fun socTierShortLabel(tier: SocTier): String = when (tier) {
    SocTier.SNAPDRAGON_TURNIP -> uiStr(R.string.prism_preset_soc_turnip)
    SocTier.SNAPDRAGON_8_ELITE -> uiStr(R.string.prism_preset_soc_8elite)
    SocTier.XCLIPSE_RDNA -> uiStr(R.string.prism_preset_soc_xclipse)
    SocTier.MALI_DIMENSITY -> uiStr(R.string.prism_preset_soc_mali)
    SocTier.GENERIC_LOW_END, SocTier.AUTO -> uiStr(R.string.prism_preset_soc_generic)
}

private fun controlShortLabel(style: ControlStyle): String = when (style) {
    ControlStyle.DIRECT_TOUCH -> uiStr(R.string.prism_touch_mode_direct)
    ControlStyle.GAMEPAD -> uiStr(R.string.prism_preset_ctrl_gamepad)
    ControlStyle.RELATIVE_MOUSE -> uiStr(R.string.prism_touch_mode_relative)
}

private fun controlFullLabel(style: ControlStyle): String = when (style) {
    ControlStyle.DIRECT_TOUCH -> uiStr(R.string.prism_preset_ctrl_touch)
    ControlStyle.GAMEPAD -> uiStr(R.string.prism_preset_ctrl_gamepad)
    ControlStyle.RELATIVE_MOUSE -> uiStr(R.string.prism_preset_ctrl_relative)
}

/**
 * Orders the filtered preset list for display in [PrismPresetCatalogDialog]:
 * - When [bestMatch] is present and [query] is blank, pins the matched preset at index 0
 *   whenever [selectedCategory] is null or matches [bestMatch.preset.category], deduplicating
 *   it from the remainder of [filtered] so Compose LazyColumn keys remain unique.
 * - Does not hijack unrelated category tabs or non-blank search results.
 */
internal fun orderCatalogForDisplay(
    filtered: List<PrismGamePreset>,
    bestMatch: PresetMatch?,
    query: String?,
    selectedCategory: PresetCategory?,
    showEngineBaselines: Boolean = false
): List<PrismGamePreset> {
    val matchFitsTab = when {
        bestMatch == null -> false
        showEngineBaselines -> bestMatch.reason == MatchReason.ENGINE_CATEGORY ||
            filtered.any { it.id == bestMatch.preset.id }
        selectedCategory != null && bestMatch.reason == MatchReason.ENGINE_CATEGORY -> false
        else -> selectedCategory == null || bestMatch.preset.category == selectedCategory
    }
    val shouldPin = matchFitsTab && query.isNullOrBlank()

    if (!shouldPin) {
        return filtered.distinctBy { it.id }
    }

    val target = bestMatch!!.preset
    val pinned = filtered.firstOrNull { it.id == target.id } ?: target
    val result = ArrayList<PrismGamePreset>(filtered.size + 1)
    result.add(pinned)
    val seen = HashSet<String>(filtered.size + 1)
    seen.add(pinned.id)
    for (item in filtered) {
        if (seen.add(item.id)) {
            result.add(item)
        }
    }
    return result
}

private fun formatFps(fps: Int): String =
    if (fps <= 0) uiStr(R.string.prism_preset_fps_unlimited) else "$fps FPS"
