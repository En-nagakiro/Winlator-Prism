package com.winlator.cmod.ui.container

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.core.ImageUtils
import com.winlator.cmod.core.WineThemeManager
import com.winlator.cmod.ui.settings.AudioDriverOptions
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingWineRuntimeChoice
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.settings.envPut
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.localeDisplayValue
import com.winlator.cmod.ui.settings.normalizeLocaleValue
import com.winlator.cmod.ui.settings.rememberExpertModeEnabled
import com.winlator.cmod.ui.uiStr

@Suppress("LongParameterList")
@Composable
internal fun ContainerGeneralSectionV2(
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    audioEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit
) {
    val context = LocalContext.current
    val expertMode = rememberExpertModeEnabled()
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                val bitmap = ImageUtils.getBitmapFromUri(context, uri, 1280) ?: error(uiStr(R.string.ui_unable_to_decode_image))
                val target = WineThemeManager.getUserWallpaperFile(context)
                target.parentFile?.mkdirs()
                if (!ImageUtils.save(bitmap, target, Bitmap.CompressFormat.PNG, 100)) error(uiStr(R.string.ui_unable_to_save_image))
                val stamp = target.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                s.desktopBackground = "Image"
                s.wallpaperStamp = stamp
            }.onFailure {
                Toast.makeText(context, uiStr(R.string.ui_unable_to_set_wallpaper_image), Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        SettingsCard {
            AudioDriverOptions(
                s.audio,
                audioEntries,
                value = { s.audioOptions[it].orEmpty() },
                hint = uiStr(R.string.prism_adv_hint_audio),
                onDriverChanged = { s.audio = it },
                onOptionsConfirmed = { s.audioOptions.putAll(it) }
            )
            SettingsDivider()
            val hudEntries = listOf("Off", "Classic", "Modern")
            SettingChoice(
                uiStr(R.string.ui_winlator_hud),
                hudEntries.getOrElse(s.hudMode) { "Off" },
                hudEntries,
                hint = uiStr(R.string.prism_adv_hint_hud)
            ) {
                s.hudMode = hudEntries.indexOf(it).coerceAtLeast(0)
            }
        }
        SettingsCard {
            SettingToggle(
                uiStr(R.string.ui_dxvk_hud),
                !envValue(s.envVars, "DXVK_HUD").isNullOrBlank(),
                hint = uiStr(R.string.prism_adv_hint_dxvk_hud)
            ) {
                s.setEnvironment(envPut(s.envVars, "DXVK_HUD", if (it) "fps,devinfo,gpuload,version" else null))
            }
        }
        SettingsCard {
            SettingChoice(
                uiStr(R.string.ui_locale_lc_all),
                localeDisplayValue(s.locale),
                localeEntries,
                hint = uiStr(R.string.prism_hint_game_locale)
            ) {
                s.locale = normalizeLocaleValue(it)
            }
            SettingsDivider()
            SettingChoice(
                uiStr(R.string.midi_sound_font),
                s.soundFont.ifBlank { "Disabled" },
                soundFonts,
                hint = uiStr(R.string.prism_adv_hint_midi)
            ) {
                s.soundFont = if (it == "Disabled") "" else it
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.ui_fullscreen_stretched),
                s.fullscreen,
                hint = uiStr(R.string.prism_hint_game_stretch)
            ) { s.fullscreen = it }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_touch_direct_toggle),
                s.simulatedTouch,
                hint = uiStr(R.string.prism_hint_container_touch)
            ) { s.simulatedTouch = it }
        }
        SettingsCard {
            SettingChoice(uiStr(R.string.ui_desktop_theme), s.desktopTheme, listOf("Dark", "Light")) { s.desktopTheme = it }
            SettingsDivider()
            SettingChoice(uiStr(R.string.ui_desktop_background), s.desktopBackground, listOf("Image", "Solid Color")) { s.desktopBackground = it }
            if (s.desktopBackground == "Image") {
                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            uiStr(R.string.ui_wallpaper_image),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (s.wallpaperStamp > 0L) uiStr(R.string.ui_custom_image) else uiStr(R.string.ui_default_wallpaper),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    TextButton(onClick = { wallpaperPicker.launch("image/*") }) {
                        Text(if (s.wallpaperStamp > 0L) uiStr(R.string.ui_change) else uiStr(R.string.ui_choose))
                    }
                }
            }
            if (expertMode) {
                SettingsDivider()
                SettingChoice(
                    uiStr(R.string.mouse_warp_override),
                    s.mouseWarp,
                    listOf("disable", "enable", "force"),
                    hint = uiStr(R.string.prism_adv_hint_mouse_warp)
                ) { s.mouseWarp = it }
            }
        }
    }
}
