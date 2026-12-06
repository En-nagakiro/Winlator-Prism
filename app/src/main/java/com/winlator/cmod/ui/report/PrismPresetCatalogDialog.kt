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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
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
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PrismPresetCatalogHost {
    /**
     * Opens the Editorial "一键抄作业" Preset Catalog dialog for a specific Shortcut,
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
        val matches = PrismGamePresets.matchPresetsForShortcut(shortcut, catalog)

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
    onApplyPreset: (targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit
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
            onApplyPreset = onApplyPreset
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
    onApplyPreset: (targetId: Int, preset: PrismGamePreset, socTier: SocTier, resolved: ResolvedPreset) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var catalog by remember { mutableStateOf(PrismGamePresets.getCatalog(context)) }
    val detectedTier = remember { PrismGamePresets.detectDeviceSocTier(context) }
    val detectedGpuLabel = remember { PrismGamePresets.getDetectedGpuLabel(context) }

    var selectedSocTier by remember { mutableStateOf(SocTier.AUTO) }
    var socMenuOpen by remember { mutableStateOf(false) }

    var selectedTargetId by remember(targets, initialTargetId) {
        mutableStateOf(initialTargetId ?: targets.firstOrNull()?.id ?: 0)
    }
    var targetDropdownOpen by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<PresetCategory?>(null) }
    var expandedPresetId by remember(matchedPresets) {
        mutableStateOf(matchedPresets.firstOrNull()?.preset?.id)
    }
    var refreshing by remember { mutableStateOf(false) }

    val effectiveTier = if (selectedSocTier == SocTier.AUTO) detectedTier else selectedSocTier
    val filtered = remember(catalog, query, selectedCategory) {
        PrismGamePresets.searchCatalog(query, selectedCategory, catalog)
    }
    val bestMatch = matchedPresets.firstOrNull()
    val bestMatchResolved = remember(bestMatch, selectedSocTier, detectedTier) {
        bestMatch?.let { PrismGamePresets.resolveForSoc(it.preset, selectedSocTier, detectedTier) }
    }

    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp.coerceAtLeast(360.dp)
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.55f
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
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 22.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Editorial Masthead
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = uiStr(R.string.prism_preset_dialog_eyebrow),
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp,
                        color = MaterialTheme.colorScheme.primary,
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
                                    val res = withContext(Dispatchers.IO) {
                                        PrismGamePresets.refreshRemoteCatalog(context)
                                    }
                                    catalog = PrismGamePresets.getCatalog(context)
                                    refreshing = false
                                    Toast.makeText(
                                        context,
                                        if (res.ok) uiStr(R.string.prism_preset_refresh_ok, res.mergedCount)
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
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f))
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
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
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
                    text = uiStr(R.string.prism_preset_count_badge, filtered.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Optional target container dropdown (when opened from Containers screen with multiple containers)
            if (targets.size > 1 && initialTargetId == null) {
                val selectedName = targets.firstOrNull { it.id == selectedTargetId }?.name.orEmpty()
                Box {
                    Surface(
                        onClick = { targetDropdownOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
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
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null }
                )
                PresetCategory.entries.forEach { cat ->
                    PresetCategoryPill(
                        label = categoryLabel(cat),
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat }
                    )
                }
            }

            // 5. Auto-Matched Game Banner (when opened from a specific game card)
            if (bestMatch != null && bestMatchResolved != null && query.isBlank()) {
                Surface(
                    onClick = { expandedPresetId = bestMatch.preset.id },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                    text = uiStr(R.string.prism_preset_match_banner),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = bestMatch.preset.titleCn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${bestMatchResolved.dxSummaryLabel()} · ${bestMatchResolved.payload.emulator} · ${formatFps(bestMatchResolved.fpsLimit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            onClick = {
                                onApplyPreset(selectedTargetId, bestMatch.preset, selectedSocTier, bestMatchResolved)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Text(
                                text = uiStr(R.string.prism_preset_apply_btn),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // 6. Scrollable Preset List
            if (filtered.isEmpty()) {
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
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { preset ->
                        val expanded = expandedPresetId == preset.id
                        val resolved = remember(preset, effectiveTier) {
                            PrismGamePresets.resolveForSoc(preset, selectedSocTier, detectedTier)
                        }
                        PresetItemCard(
                            preset = preset,
                            resolved = resolved,
                            expanded = expanded,
                            isAutoMatched = bestMatch?.preset?.id == preset.id,
                            onToggleExpand = {
                                expandedPresetId = if (expanded) null else preset.id
                            },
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
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            0.75.dp,
            if (selected) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PresetItemCard(
    preset: PrismGamePreset,
    resolved: ResolvedPreset,
    expanded: Boolean,
    isAutoMatched: Boolean,
    onToggleExpand: () -> Unit,
    onApply: () -> Unit
) {
    Surface(
        onClick = onToggleExpand,
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = if (expanded)
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
        else
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            if (expanded || isAutoMatched) 0.9.dp else 0.5.dp,
            if (expanded || isAutoMatched) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = preset.titleCn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                PresetSpecTag(resolved.dxSummaryLabel())
                PresetSpecTag(formatFps(resolved.fpsLimit))
                PresetSpecTag(controlShortLabel(preset.controlStyle))
                PresetSpecTag(resolved.payload.emulator)
                if (preset.isUnity) PresetSpecTag("Unity")
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                    // Key-Value preview table
                    val rows = buildList {
                        add(uiStr(R.string.prism_config_row_res) to resolved.payload.screenSize.replace("x", "×"))
                        val displayLabel = if (resolved.payload.displayServer == "java") "X11" else "X++"
                        add(uiStr(R.string.prism_config_row_render) to "$displayLabel · ${resolved.payload.renderer}")
                        add(uiStr(R.string.prism_config_row_driver) to "Wrapper (${resolved.driverVersion})")
                        add(uiStr(R.string.prism_config_row_dx) to resolved.dxSummaryLabel())
                        add(uiStr(R.string.prism_config_row_emu) to resolved.payload.emulator)
                        add(uiStr(R.string.prism_preset_row_fps) to formatFps(resolved.fpsLimit))
                        add(uiStr(R.string.prism_preset_row_control) to controlFullLabel(preset.controlStyle))
                        if (preset.locale.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_locale) to preset.locale)
                        }
                        if (preset.ffmpegSoftVideo) {
                            add(uiStr(R.string.prism_preset_row_video) to "FFmpeg (软解防黑屏)")
                        }
                        val flags = resolved.flagsSummaryLabel()
                        if (flags.isNotBlank()) {
                            add(uiStr(R.string.prism_preset_row_flags) to flags)
                        }
                        if (preset.recommendedRuntimes.isNotEmpty()) {
                            add(uiStr(R.string.prism_preset_row_runtimes) to preset.recommendedRuntimes.joinToString(" / "))
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column {
                            rows.forEachIndexed { idx, (label, value) ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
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
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Chinese tip & SoC note
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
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
                            Text(
                                text = resolved.socAdaptationNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = uiStr(R.string.prism_preset_safe_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        onClick = onApply,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(12.dp),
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
private fun PresetSpecTag(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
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

private fun formatFps(fps: Int): String =
    if (fps <= 0) uiStr(R.string.prism_preset_fps_unlimited) else "$fps FPS"
