package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.ui.settings.AudioDriverOptions
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingHintCaption
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.localeDisplayValue
import com.winlator.cmod.ui.settings.normalizeLocaleValue
import com.winlator.cmod.ui.uiStr

@Suppress("LongParameterList")
@Composable
internal fun ShortcutEnvironmentCard(
    s: ShortcutEditorStateV2,
    containers: List<Container>,
    environmentLabel: (Container) -> String,
    changeContainer: (Int) -> Unit,
    createContainer: () -> Unit,
    enterContainer: () -> Unit
) {
    SettingsCard {
        val currentLabel = environmentLabel(s.container)
        if (containers.size > 1) {
            val labels = containers.associate { it.id to environmentLabel(it) }
            SettingChoice(
                uiStr(R.string.ui_environment),
                currentLabel,
                labels.values.toList(),
                hint = uiStr(R.string.prism_adv_hint_environment)
            ) { selected ->
                labels.entries.firstOrNull { it.value == selected }?.key?.let(changeContainer)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(uiStr(R.string.ui_environment), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(currentLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    SettingHintCaption(uiStr(R.string.prism_adv_hint_environment))
                }
                IconButton(onClick = createContainer) { Icon(Icons.Outlined.Add, uiStr(R.string.ui_create_container)) }
            }
        }
        SettingsDivider()
        Button(onClick = enterContainer, modifier = Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Outlined.PlayArrow, null)
            Spacer(Modifier.size(7.dp))
            Text(uiStr(R.string.ui_enter_container))
        }
    }
}

@Composable
internal fun ShortcutGeneralSectionV2(
    s: ShortcutEditorStateV2,
    audioEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard {
            AudioDriverOptions(
                s.audio,
                audioEntries,
                value = { s.audioOptions[it].orEmpty() },
                inherited = { s.shortcut.container.getExtra(it) },
                hint = uiStr(R.string.prism_adv_hint_audio),
                onDriverChanged = {
                    s.audio = it
                    s.extra("audioDriver", it)
                },
                onOptionsConfirmed = s::setAudioOptions
            )
        }
        SettingsCard {
            SettingToggle(
                uiStr(R.string.ui_dxvk_hud),
                s.dxvkHud,
                hint = uiStr(R.string.prism_adv_hint_dxvk_hud)
            ) { s.updateDxvkHud(it) }
        }
        SettingsCard {
            val locale = localeDisplayValue(s.lcAll)
            SettingChoice(uiStr(R.string.ui_locale_lc_all), locale, localeEntries) {
                s.selectExplicitLocale(normalizeLocaleValue(it))
            }
            SettingsDivider()
            val sound = s.midiSoundFont.ifBlank { "Disabled" }
            SettingChoice(
                uiStr(R.string.midi_sound_font),
                sound,
                soundFonts,
                hint = uiStr(R.string.prism_adv_hint_midi)
            ) {
                s.midiSoundFont = if (it == "Disabled") "" else it; s.extra("midiSoundFont", s.midiSoundFont)
            }
        }
    }
}
