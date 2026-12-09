package com.winlator.cmod.ui.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr

data class PrismImportTarget(val id: Int, val name: String)

private val ImportBlue = Color(0xFF2563EB)

@Composable
fun PrismConfigImportDialog(
    targets: List<PrismImportTarget>,
    initialTargetId: Int? = null,
    targetSubtitle: String? = null,
    onDismiss: () -> Unit,
    onApply: (targetId: Int, payload: PrismConfigPayload) -> Unit,
    onOpenPresetCatalog: (() -> Unit)? = null,
    allowAutoPresetMatch: Boolean = false
) {
    val context = LocalContext.current
    val presetCount = remember(context) { PrismGamePresets.getCatalog(context).size }
    var rawText by remember { mutableStateOf("") }
    var clipboardToken by remember { mutableStateOf<String?>(null) }
    var selectedTargetId by remember(targets, initialTargetId) {
        mutableStateOf(initialTargetId ?: targets.firstOrNull()?.id ?: 0)
    }
    var targetDropdownOpen by remember { mutableStateOf(false) }
    var showInlinePresetCatalog by remember { mutableStateOf(false) }

    if (showInlinePresetCatalog) {
        val matched = remember(targetSubtitle, allowAutoPresetMatch) {
            if (!allowAutoPresetMatch || targetSubtitle.isNullOrBlank()) emptyList()
            else PrismGamePresets.matchPresets(targetSubtitle, null, null, PrismGamePresets.getCatalog(context))
                .filter { it.score >= 800 }
        }
        PrismPresetCatalogDialog(
            targetSubtitle = targetSubtitle,
            targets = targets,
            initialTargetId = initialTargetId,
            matchedPresets = matched,
            onDismiss = { showInlinePresetCatalog = false },
            onApplyPreset = { targetId, preset, socTier, _ ->
                showInlinePresetCatalog = false
                val resolved = PrismGamePresets.applyPresetToContainerById(context, targetId, preset, socTier)
                onApply(targetId, resolved.payload)
            },
            onApplyWithOptimalDriver = { targetId, preset, socTier, freshResolved ->
                showInlinePresetCatalog = false
                val isWineD3d = freshResolved.payload.dxwrapper.equals("wined3d", ignoreCase = true)
                val resolved = PrismGamePresets.applyPresetToContainerById(
                    context = context,
                    containerId = targetId,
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
                onApply(targetId, resolved.payload)
            }
        )
        return
    }

    LaunchedEffect(Unit) {
        val clip = PrismConfigCode.readClipboardToken(context)
        clipboardToken = clip
        if (!clip.isNullOrBlank() && rawText.isBlank()) {
            rawText = clip
        }
    }

    val parsed = remember(rawText) { PrismConfigCode.decode(rawText) }
    val showError = rawText.isNotBlank() && parsed == null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "PRISM CONFIG CODE",
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = uiStr(R.string.prism_config_import),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!targetSubtitle.isNullOrBlank()) {
                        Text(
                            text = targetSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // One-Tap Game Preset Catalog entry right next to PRISM1: config-code import
                Surface(
                    onClick = {
                        if (onOpenPresetCatalog != null) {
                            onOpenPresetCatalog()
                        } else {
                            showInlinePresetCatalog = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = uiStr(R.string.prism_preset_dialog_entry_btn),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = uiStr(R.string.prism_preset_dialog_entry_sub, presetCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (!clipboardToken.isNullOrBlank() && rawText != clipboardToken) {
                    Surface(
                        onClick = { rawText = clipboardToken.orEmpty() },
                        shape = CircleShape,
                        color = ImportBlue.copy(alpha = 0.10f),
                        border = BorderStroke(0.75.dp, ImportBlue.copy(alpha = 0.30f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.ContentPaste, null, tint = ImportBlue, modifier = Modifier.size(14.dp))
                            Text(
                                uiStr(R.string.prism_config_paste_clipboard),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = ImportBlue
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = { Text(uiStr(R.string.prism_config_paste_hint), fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(12.dp)
                )

                if (showError) {
                    Text(
                        text = uiStr(R.string.prism_config_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (parsed != null) {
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
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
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

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column {
                            parsed.summaryRows().forEachIndexed { idx, (label, value) ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        value,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = uiStr(R.string.prism_config_safe_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(uiStr(R.string.cancel), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                    Surface(
                        onClick = {
                            if (parsed != null) {
                                onApply(selectedTargetId, parsed)
                            }
                        },
                        enabled = parsed != null && (targets.isNotEmpty() || initialTargetId != null),
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (parsed != null) ImportBlue else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (parsed != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(uiStr(R.string.prism_config_apply), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
