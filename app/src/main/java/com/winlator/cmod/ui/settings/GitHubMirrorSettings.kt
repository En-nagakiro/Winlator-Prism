package com.winlator.cmod.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.core.GitHubMirrorManager
import com.winlator.cmod.ui.theme.WinlatorThemeManager
import com.winlator.cmod.ui.theme.WinlatorThemeType
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GitHubMirrorPreference() {
    var enabled by remember { mutableStateOf(GitHubMirrorManager.isEnabled()) }
    var mode by remember { mutableStateOf(GitHubMirrorManager.getMode()) }
    var customPrefix by remember { mutableStateOf(GitHubMirrorManager.getCustomPrefix()) }
    var activeLabel by remember { mutableStateOf(GitHubMirrorManager.activeNodeLabel()) }
    var showDialog by remember { mutableStateOf(false) }

    val subtitle = when {
        !enabled -> uiStr(R.string.prism_mirror_summary_off)
        mode == GitHubMirrorManager.MODE_CUSTOM -> uiStr(R.string.prism_mirror_summary_custom, activeLabel)
        else -> uiStr(R.string.prism_mirror_summary_auto, activeLabel)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showDialog = true }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Bolt,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                uiStr(R.string.prism_mirror_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = enabled,
            onCheckedChange = { checked ->
                enabled = checked
                GitHubMirrorManager.setEnabled(checked)
            },
        )
    }

    if (showDialog) {
        GitHubMirrorConfigDialog(
            initialEnabled = enabled,
            initialMode = mode,
            initialCustom = customPrefix,
            onDismiss = { showDialog = false },
            onSaved = { newEnabled, newMode, newCustom ->
                enabled = newEnabled
                mode = newMode
                customPrefix = newCustom
                GitHubMirrorManager.setEnabled(newEnabled)
                GitHubMirrorManager.setMode(newMode)
                GitHubMirrorManager.setCustomPrefix(newCustom)
                activeLabel = GitHubMirrorManager.activeNodeLabel()
                showDialog = false
            },
        )
    }
}

@Composable
private fun GitHubMirrorConfigDialog(
    initialEnabled: Boolean,
    initialMode: String,
    initialCustom: String,
    onDismiss: () -> Unit,
    onSaved: (Boolean, String, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val isLight = WinlatorThemeManager.currentTheme() == WinlatorThemeType.WHITE
    val okColor = if (isLight) Color(0xFF15803D) else Color(0xFF4ADE80)
    val failColor = if (isLight) Color(0xFFDC2626) else Color(0xFFF87171)
    val accentColor = if (isLight) Color(0xFF1D6CE0) else Color(0xFF38BDF8)

    var enabled by remember { mutableStateOf(initialEnabled) }
    var mode by remember { mutableStateOf(initialMode) }
    var customPrefix by remember { mutableStateOf(initialCustom) }
    var probing by remember { mutableStateOf(false) }
    var probeResults by remember { mutableStateOf<List<GitHubMirrorManager.ProbeResult>>(emptyList()) }
    var probeBanner by remember { mutableStateOf<String?>(null) }

    val directLabel = uiStr(R.string.prism_mirror_direct_label)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(uiStr(R.string.prism_mirror_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        uiStr(R.string.prism_mirror_enable),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Text(
                    uiStr(R.string.prism_mirror_enable_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider()

                Text(
                    uiStr(R.string.prism_mirror_node_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                )

                // Smart Auto
                MirrorRadioRow(
                    selected = mode == GitHubMirrorManager.MODE_AUTO,
                    title = uiStr(R.string.prism_mirror_mode_auto),
                    subtitle = uiStr(R.string.prism_mirror_mode_auto_desc),
                    okColor = okColor,
                    failColor = failColor,
                    enabled = enabled,
                    onClick = { mode = GitHubMirrorManager.MODE_AUTO },
                )

                // Built-in verified nodes
                for (node in GitHubMirrorManager.BUILTIN_NODES) {
                    val res = probeResults.firstOrNull { it.id == node.id }
                    MirrorRadioRow(
                        selected = mode == node.id,
                        title = node.label,
                        subtitle = node.prefix,
                        badge = res?.let {
                            if (it.ok) uiStr(R.string.prism_mirror_ok_ms, it.latencyMs)
                            else uiStr(R.string.prism_mirror_fail)
                        },
                        badgeOk = res?.ok,
                        okColor = okColor,
                        failColor = failColor,
                        enabled = enabled,
                        onClick = { mode = node.id },
                    )
                }

                // Custom proxy prefix
                val customRes = probeResults.firstOrNull { it.id == GitHubMirrorManager.MODE_CUSTOM }
                MirrorRadioRow(
                    selected = mode == GitHubMirrorManager.MODE_CUSTOM,
                    title = uiStr(R.string.prism_mirror_mode_custom),
                    subtitle = uiStr(R.string.prism_mirror_custom_hint),
                    badge = customRes?.let {
                        if (it.ok) uiStr(R.string.prism_mirror_ok_ms, it.latencyMs)
                        else uiStr(R.string.prism_mirror_fail)
                    },
                    badgeOk = customRes?.ok,
                    okColor = okColor,
                    failColor = failColor,
                    enabled = enabled,
                    onClick = { mode = GitHubMirrorManager.MODE_CUSTOM },
                )

                if (mode == GitHubMirrorManager.MODE_CUSTOM) {
                    OutlinedTextField(
                        value = customPrefix,
                        onValueChange = { customPrefix = it },
                        label = { Text(uiStr(R.string.prism_mirror_custom_label)) },
                        placeholder = { Text(uiStr(R.string.prism_mirror_custom_hint)) },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Direct GitHub latency row if probed
                probeResults.firstOrNull { it.id == "direct" }?.let { directRes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            directLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (directRes.ok) uiStr(R.string.prism_mirror_ok_ms, directRes.latencyMs)
                            else uiStr(R.string.prism_mirror_fail),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (directRes.ok) okColor else failColor,
                        )
                    }
                }

                // One-click speedtest button
                FilledTonalButton(
                    onClick = {
                        if (probing) return@FilledTonalButton
                        probing = true
                        probeBanner = null
                        GitHubMirrorManager.setCustomPrefix(customPrefix)
                        scope.launch {
                            val list = withContext(Dispatchers.IO) {
                                GitHubMirrorManager.probeAllNodes(directLabel)
                            }
                            probeResults = list
                            val fastest = list.filter { it.ok }.minByOrNull { it.latencyMs }
                            if (fastest != null) {
                                probeBanner = uiStr(
                                    R.string.prism_mirror_fastest_applied,
                                    fastest.label,
                                    fastest.latencyMs,
                                )
                            }
                            probing = false
                        }
                    },
                    enabled = !probing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (probing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(uiStr(R.string.prism_mirror_testing))
                    } else {
                        Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(uiStr(R.string.prism_mirror_speedtest))
                    }
                }

                probeBanner?.let { banner ->
                    Text(
                        banner,
                        style = MaterialTheme.typography.bodySmall,
                        color = accentColor,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaved(enabled, mode, customPrefix) }) {
                Text(uiStr(R.string.prism_mirror_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(uiStr(R.string.cancel))
            }
        },
    )
}

@Composable
private fun MirrorRadioRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeOk: Boolean? = null,
    okColor: Color,
    failColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = if (enabled) onClick else null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (badge != null) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (badgeOk == true) okColor else failColor,
            )
        }
    }
}
