package com.winlator.cmod.ui.container

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.PrismFrameRateSelector
import com.winlator.cmod.ui.settings.PrismSegmentSelector
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingDriverChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingWineRuntimeChoice
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.uiStr

@Composable
internal fun PrismContainerPrimaryBodyV2(
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    screenEntries: List<String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit,
    installDriver: (DriverOption) -> Unit,
    onOpenExpert: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Base runtime environment
        SettingsCard {
            SettingText(uiStr(R.string.name), s.name) { s.name = it }
            SettingsDivider()
            SettingWineRuntimeChoice(
                uiStr(R.string.ui_wine_proton),
                s.runtime,
                runtimes,
                installing,
                installWine,
                hint = uiStr(R.string.prism_hint_container_runtime)
            ) { s.runtime = it }
        }

        // 2. Default display, driver & frame rate
        SettingsCard {
            var customScreenSelected by remember {
                mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
            }
            val shownScreen = if (customScreenSelected) "Custom"
            else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
            SettingChoice(uiStr(R.string.screen_size), shownScreen, screenEntries) {
                if (it.equals("Custom", true)) {
                    customScreenSelected = true
                } else {
                    customScreenSelected = false
                    s.screen = normalizeResolution(it)
                }
            }
            if (shownScreen == "Custom") {
                SettingsDivider()
                SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { s.screen = it }
            }
            catalog?.let { c ->
                SettingsDivider()
                SettingDriverChoice(
                    uiStr(R.string.ui_driver_version),
                    s.driverVersion,
                    c.drivers,
                    installing,
                    installDriver,
                    hint = uiStr(R.string.prism_hint_container_driver)
                ) {
                    s.driverVersion = it
                    s.graphics("version", it)
                }
            }
            SettingsDivider()
            PrismFrameRateSelector(
                currentFrameRate = s.frameRate,
                hint = uiStr(R.string.prism_hint_frame_rate_cap)
            ) { picked ->
                s.frameRate = picked
                s.wrapperValue("framerate", picked)
            }
        }

        // 3. Default touch & locale
        SettingsCard {
            SettingToggle(
                uiStr(R.string.prism_touch_direct_toggle),
                s.simulatedTouch,
                hint = uiStr(R.string.prism_hint_container_touch)
            ) { s.simulatedTouch = it }
            SettingsDivider()
            val quickLocales = listOf(
                "zh_CN.UTF-8" to uiStr(R.string.prism_locale_zh_cn),
                "ja_JP.UTF-8" to uiStr(R.string.prism_locale_ja_jp),
                "zh_TW.UTF-8" to uiStr(R.string.prism_locale_zh_tw)
            )
            PrismSegmentSelector(
                title = uiStr(R.string.prism_locale_quick_title),
                options = quickLocales,
                selected = quickLocales.firstOrNull { it.first.equals(s.locale, ignoreCase = true) }?.first ?: "",
                hint = uiStr(R.string.prism_hint_game_locale)
            ) { s.locale = it }
        }

        // 4. Windows runtimes & fixes
        SettingsCard {
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.editing,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
        }

        // 5. Expert advanced settings drill-down
        SettingsCard {
            Surface(onClick = onOpenExpert, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            uiStr(R.string.prism_expert_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            uiStr(R.string.prism_expert_container_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}
