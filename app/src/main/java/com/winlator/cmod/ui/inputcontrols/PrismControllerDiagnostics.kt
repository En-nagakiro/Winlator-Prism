package com.winlator.cmod.ui.inputcontrols

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.InputDevice
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.winlator.cmod.R
import com.winlator.cmod.inputcontrols.ExternalController
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.uiStr

enum class ControllerHealthLevel {
    READY,
    WARNING,
    NO_CONTROLLER
}

enum class ControllerIssueKind {
    NONE,
    GLOBAL_XINPUT_DISABLED,
    TARGET_XINPUT_DISABLED,
    ACCESSIBILITY_CONFLICT,
    NO_DEVICE
}

data class ControllerHealthSnapshot(
    val level: ControllerHealthLevel,
    val issue: ControllerIssueKind,
    val connectedNames: List<String>,
    val accessibilityLabels: List<String>
)

object PrismControllerDiagnostics {
    @JvmStatic
    fun evaluate(
        connectedNames: List<String>,
        accessibilityLabels: List<String>,
        globalXinputDisabled: Boolean,
        targetXinputDisabled: Boolean
    ): ControllerHealthSnapshot {
        val cleanDevices = connectedNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleanA11y = accessibilityLabels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return when {
            globalXinputDisabled -> ControllerHealthSnapshot(
                level = ControllerHealthLevel.WARNING,
                issue = ControllerIssueKind.GLOBAL_XINPUT_DISABLED,
                connectedNames = cleanDevices,
                accessibilityLabels = cleanA11y
            )

            targetXinputDisabled -> ControllerHealthSnapshot(
                level = ControllerHealthLevel.WARNING,
                issue = ControllerIssueKind.TARGET_XINPUT_DISABLED,
                connectedNames = cleanDevices,
                accessibilityLabels = cleanA11y
            )

            cleanA11y.isNotEmpty() -> ControllerHealthSnapshot(
                level = ControllerHealthLevel.WARNING,
                issue = ControllerIssueKind.ACCESSIBILITY_CONFLICT,
                connectedNames = cleanDevices,
                accessibilityLabels = cleanA11y
            )

            cleanDevices.isEmpty() -> ControllerHealthSnapshot(
                level = ControllerHealthLevel.NO_CONTROLLER,
                issue = ControllerIssueKind.NO_DEVICE,
                connectedNames = emptyList(),
                accessibilityLabels = emptyList()
            )

            else -> ControllerHealthSnapshot(
                level = ControllerHealthLevel.READY,
                issue = ControllerIssueKind.NONE,
                connectedNames = cleanDevices,
                accessibilityLabels = emptyList()
            )
        }
    }

    @JvmStatic
    fun probe(context: Context, targetXinputDisabled: Boolean = false): ControllerHealthSnapshot {
        val connectedNames = ArrayList<String>()
        runCatching {
            for (deviceId in InputDevice.getDeviceIds()) {
                val device = InputDevice.getDevice(deviceId) ?: continue
                if (ExternalController.isGameController(device)) {
                    val name = device.name?.trim().orEmpty()
                    if (name.isNotEmpty()) connectedNames.add(name)
                }
            }
        }

        val accessibilityLabels = ArrayList<String>()
        runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val pm = context.packageManager
            val services = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
            for (info in services) {
                val label = runCatching {
                    info.resolveInfo?.loadLabel(pm)?.toString()?.trim()
                }.getOrNull().orEmpty().ifEmpty {
                    info.id?.substringBefore('/')?.trim().orEmpty()
                }
                if (label.isNotEmpty()) accessibilityLabels.add(label)
            }
        }

        val globalXinputDisabled = runCatching {
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean("xinput_toggle", false)
        }.getOrDefault(false)

        return evaluate(
            connectedNames = connectedNames,
            accessibilityLabels = accessibilityLabels,
            globalXinputDisabled = globalXinputDisabled,
            targetXinputDisabled = targetXinputDisabled
        )
    }
}

@Composable
fun PrismControllerHealthCard(
    xinputDisabledInTarget: Boolean = false,
    compact: Boolean = false,
    hideWhenNoDevice: Boolean = false,
    onReenableGlobalXinput: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val tokens = LocalPrismVisualTokens.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val snapshot = remember(context, xinputDisabledInTarget, refreshTick) {
        PrismControllerDiagnostics.probe(context, targetXinputDisabled = xinputDisabledInTarget)
    }
    if (hideWhenNoDevice && snapshot.level == ControllerHealthLevel.NO_CONTROLLER) return

    val amber = Color(0xFFFF9F0A)
    val dotColor = when (snapshot.level) {
        ControllerHealthLevel.READY -> tokens.statusGreen
        ControllerHealthLevel.WARNING -> amber
        ControllerHealthLevel.NO_CONTROLLER -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
    val cardColor = when (snapshot.level) {
        ControllerHealthLevel.WARNING -> amber.copy(alpha = if (tokens.isLight) 0.09f else 0.14f)
        ControllerHealthLevel.READY -> tokens.statusGreen.copy(alpha = if (tokens.isLight) 0.08f else 0.11f)
        ControllerHealthLevel.NO_CONTROLLER -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.44f else 0.34f)
    }
    val borderColor = when (snapshot.level) {
        ControllerHealthLevel.WARNING -> amber.copy(alpha = 0.42f)
        ControllerHealthLevel.READY -> tokens.statusGreen.copy(alpha = 0.34f)
        ControllerHealthLevel.NO_CONTROLLER -> tokens.cardBorderColor
    }

    val titleText = when (snapshot.issue) {
        ControllerIssueKind.GLOBAL_XINPUT_DISABLED -> uiStr(R.string.prism_ctrl_diag_global_xinput_off_title)
        ControllerIssueKind.TARGET_XINPUT_DISABLED -> uiStr(R.string.prism_ctrl_diag_target_xinput_off_title)
        ControllerIssueKind.ACCESSIBILITY_CONFLICT -> uiStr(R.string.prism_ctrl_diag_a11y_title)
        ControllerIssueKind.NO_DEVICE -> uiStr(R.string.prism_ctrl_diag_none_title)
        ControllerIssueKind.NONE -> uiStr(
            R.string.prism_ctrl_diag_ready_title,
            snapshot.connectedNames.firstOrNull().orEmpty()
        )
    }

    val detailText = when (snapshot.issue) {
        ControllerIssueKind.GLOBAL_XINPUT_DISABLED -> uiStr(R.string.prism_ctrl_diag_global_xinput_off_body)
        ControllerIssueKind.TARGET_XINPUT_DISABLED -> uiStr(R.string.prism_ctrl_diag_target_xinput_off_body)
        ControllerIssueKind.ACCESSIBILITY_CONFLICT -> uiStr(
            R.string.prism_ctrl_diag_a11y_body,
            snapshot.accessibilityLabels.take(2).joinToString(" / ")
        )
        ControllerIssueKind.NO_DEVICE -> uiStr(R.string.prism_ctrl_diag_none_body)
        ControllerIssueKind.NONE -> uiStr(R.string.prism_ctrl_diag_ready_body)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (compact) 14.dp else 16.dp),
        color = cardColor,
        border = BorderStroke(if (compact) 0.5.dp else tokens.cardBorderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 9.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Icon(
                    imageVector = Icons.Outlined.SportsEsports,
                    contentDescription = null,
                    tint = if (snapshot.level == ControllerHealthLevel.NO_CONTROLLER) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        dotColor
                    },
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = titleText,
                    style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { refreshTick++ },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = uiStr(R.string.prism_ctrl_diag_recheck),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = detailText,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (snapshot.issue == ControllerIssueKind.GLOBAL_XINPUT_DISABLED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            PreferenceManager.getDefaultSharedPreferences(context)
                                .edit()
                                .putBoolean("xinput_toggle", false)
                                .apply()
                            onReenableGlobalXinput?.invoke()
                            refreshTick++
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = uiStr(R.string.prism_ctrl_diag_restore_xinput),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
