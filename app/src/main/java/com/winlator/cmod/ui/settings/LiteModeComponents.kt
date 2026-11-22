package com.winlator.cmod.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.ui.uiStr

internal enum class LitePerfProfile {
    BALANCED,
    PERFORMANCE,
    COMPATIBILITY
}

internal fun detectLiteProfile(fexPreset: String, boxPreset: String, arm64: Boolean): LitePerfProfile {
    val active = if (arm64) fexPreset else boxPreset
    return when {
        active.equals(FEXCorePreset.PERFORMANCE, true) || active.equals(FEXCorePreset.EXTREME, true) ||
            active.equals(Box64Preset.PERFORMANCE, true) -> LitePerfProfile.PERFORMANCE
        active.equals(FEXCorePreset.COMPATIBILITY, true) || active.equals(FEXCorePreset.STABILITY, true) ||
            active.equals(Box64Preset.COMPATIBILITY, true) || active.equals(Box64Preset.STABILITY, true) -> LitePerfProfile.COMPATIBILITY
        else -> LitePerfProfile.BALANCED
    }
}

@Composable
internal fun LitePerformanceProfileCard(
    selected: LitePerfProfile,
    onSelect: (LitePerfProfile) -> Unit
) {
    val options = listOf(
        Triple(LitePerfProfile.BALANCED, R.string.prism_lite_mode_balanced, R.string.prism_lite_mode_balanced_desc),
        Triple(LitePerfProfile.PERFORMANCE, R.string.prism_lite_mode_performance, R.string.prism_lite_mode_performance_desc),
        Triple(LitePerfProfile.COMPATIBILITY, R.string.prism_lite_mode_compat, R.string.prism_lite_mode_compat_desc),
    )
    SettingsCard {
        Text(
            uiStr(R.string.prism_lite_mode_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)
        )
        options.forEachIndexed { idx, (profile, titleRes, descRes) ->
            if (idx > 0) SettingsDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(profile) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = selected == profile, onClick = { onSelect(profile) })
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        uiStr(titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (selected == profile) FontWeight.SemiBold else FontWeight.Medium
                    )
                    Text(
                        uiStr(descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
