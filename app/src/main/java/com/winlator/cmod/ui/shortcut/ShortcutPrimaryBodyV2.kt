package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.settings.PrismFrameRateSelector
import com.winlator.cmod.ui.settings.PrismSegmentSelector
import com.winlator.cmod.ui.settings.SettingChoice
import com.winlator.cmod.ui.settings.SettingMappedChoice
import com.winlator.cmod.ui.settings.SettingText
import com.winlator.cmod.ui.settings.SettingToggle
import com.winlator.cmod.ui.settings.SettingsCard
import com.winlator.cmod.ui.settings.SettingsDivider
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.uiStr

@Composable
internal fun PrismShortcutPrimaryBodyV2(
    s: ShortcutEditorStateV2,
    screenEntries: List<String>,
    profiles: Map<String, String>,
    context: Context,
    onOpenPresets: () -> Unit,
    onOpenExpert: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Name & Input Controls
        SettingsCard {
            SettingText(uiStr(R.string.name), s.name) { s.name = it }
            SettingsDivider()
            val currentMode = when {
                s.simulatedTouch -> 1
                s.relativeMouse -> 2
                else -> 0
            }
            val pointerModes = listOf(
                1 to uiStr(R.string.prism_touch_mode_direct),
                0 to uiStr(R.string.prism_touch_mode_trackpad),
                2 to uiStr(R.string.prism_touch_mode_relative)
            )
            PrismSegmentSelector(
                title = uiStr(R.string.prism_touch_mode_title),
                options = pointerModes,
                selected = currentMode,
                hint = uiStr(R.string.prism_hint_game_pointer)
            ) { id ->
                s.simulatedTouch = id == 1
                s.relativeMouse = id == 2
                s.extra("simTouchScreen", if (id == 1) "1" else "0")
                s.extra("enableRelativeMouse", if (id == 2) "1" else "0")
            }
            SettingsDivider()
            SettingMappedChoice(
                uiStr(R.string.ui_controls_profile),
                s.controlsProfile,
                profiles,
                hint = uiStr(R.string.prism_hint_game_controls)
            ) {
                s.selectControlsProfile(it)
            }
        }

        // 2. Display & Performance
        SettingsCard {
            var customScreenSelected by remember(s) {
                mutableStateOf(screenEntries.none { normalizeResolution(it).equals(s.screen, true) })
            }
            val screenChoice = if (customScreenSelected) "Custom"
            else screenEntries.firstOrNull { normalizeResolution(it).equals(s.screen, true) } ?: "Custom"
            SettingChoice(uiStr(R.string.screen_size), screenChoice, screenEntries) {
                if (it.equals("Custom", true)) {
                    customScreenSelected = true
                } else {
                    customScreenSelected = false
                    s.screen = normalizeResolution(it)
                    s.extra("screenSize", s.screen)
                }
            }
            if (screenChoice == "Custom") {
                SettingsDivider()
                SettingText(uiStr(R.string.ui_custom_resolution), s.screen) { value ->
                    s.screen = value
                    if (Regex("\\d{2,5}x\\d{2,5}").matches(value.trim())) s.extra("screenSize", normalizeResolution(value))
                }
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.ui_fullscreen_stretched),
                s.fullscreen,
                hint = uiStr(R.string.prism_hint_game_stretch)
            ) {
                s.fullscreen = it; s.extra("fullscreenStretched", if (it) "1" else "0")
            }
            SettingsDivider()
            PrismFrameRateSelector(
                currentFrameRate = s.frameRate,
                hint = uiStr(R.string.prism_hint_frame_rate_cap)
            ) { picked ->
                s.updateFrameRate(picked)
            }
            if (s.renderer == "Vulkan") {
                SettingsDivider()
                SettingToggle(
                    uiStr(R.string.prism_lite_framegen_title),
                    s.frameGenEnabled,
                    hint = uiStr(R.string.prism_hint_game_framegen)
                ) { enabled ->
                    s.frameGenEnabled = enabled
                    s.extra("frameGen", if (enabled) "1" else "0")
                    if (enabled) {
                        s.frameGenEngine = "wfg"
                        s.extra("frameGenEngine", "wfg")
                        if (s.frameGenMultiplier < 2) {
                            s.frameGenMultiplier = 2
                            s.extra("frameGenMultiplier", "2")
                        }
                    }
                }
            }
            SettingsDivider()
            val hudEntries = listOf("Off", "Modern")
            val currentHud = if (s.winlatorHudMode == 0) "Off" else "Modern"
            SettingChoice(
                uiStr(R.string.ui_winlator_hud),
                currentHud,
                hudEntries,
                hint = uiStr(R.string.prism_adv_hint_hud)
            ) {
                s.winlatorHudMode = if (it == "Off") 0 else 2
                s.extra("hudMode", s.winlatorHudMode.toString())
            }
        }

        // 3. Compatibility & Troubleshooting
        SettingsCard {
            Surface(
                onClick = onOpenPresets,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.winlator.cmod.ui.AtelierIconBadge(
                        icon = Icons.Outlined.AutoAwesome,
                        active = true
                    )
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = uiStr(R.string.prism_shortcut_preset_entry_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = uiStr(R.string.prism_shortcut_preset_entry_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            SettingsDivider()
            PrismQuickLocaleBar(
                currentLocale = if (s.lcAllFollowsContainer) "" else s.lcAll.ifBlank { "__default__" },
                includeFollowContainer = true,
                hint = uiStr(R.string.prism_hint_game_locale)
            ) { picked ->
                if (picked.isBlank()) s.selectFollowContainerLocale()
                else s.selectExplicitLocale(picked)
            }
            val steamAppId = s.shortcut.getExtra("steamAppId").toIntOrNull()
            if (steamAppId != null && steamAppId > 0) {
                SettingsDivider()
                val storeDefaultLabel = uiStr(R.string.ui_store_default)
                var steamLangChoice by remember(steamAppId) {
                    mutableStateOf(
                        if (com.winlator.cmod.steam.SteamInstallOptions.hasGameLanguage(context, steamAppId)) {
                            com.winlator.cmod.steam.SteamInstallOptions.language(context, steamAppId)
                        } else storeDefaultLabel
                    )
                }
                val steamLangOptions = remember(storeDefaultLabel) {
                    listOf(storeDefaultLabel) + com.winlator.cmod.steam.SteamSettings.ALL_LANGUAGES
                }
                SettingChoice(
                    uiStr(R.string.ui_steam_language),
                    steamLangChoice,
                    steamLangOptions
                ) { picked ->
                    if (!com.winlator.cmod.steam.SteamSession.downloading && !com.winlator.cmod.steam.SteamSession.gameActive) {
                        val value = if (picked == storeDefaultLabel) "" else picked
                        com.winlator.cmod.steam.SteamInstallOptions.setLanguage(context, steamAppId, value)
                        steamLangChoice = if (value.isEmpty()) storeDefaultLabel else value
                    }
                }
            }
            SettingsDivider()
            val isWineD3d = s.wrapper.equals("wined3d", ignoreCase = true)
            PrismSegmentSelector(
                title = uiStr(R.string.prism_compat_dx_mode_title),
                options = listOf(
                    "dxvk" to uiStr(R.string.prism_compat_dx_dxvk),
                    "wined3d" to uiStr(R.string.prism_compat_dx_wined3d)
                ),
                selected = if (isWineD3d) "wined3d" else "dxvk",
                hint = uiStr(R.string.prism_hint_game_dx)
            ) { picked ->
                s.wrapper = picked
                s.extra("dxwrapper", picked)
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_soft_video_title),
                s.softwareDecoding,
                hint = uiStr(R.string.prism_hint_game_video)
            ) { enabled ->
                s.softwareDecoding = enabled
                s.extra("softwareDecoding", if (enabled) "1" else "0")
                if (enabled) {
                    s.builtinDecoder = "ffmpeg"
                    s.extra("builtinDecoder", "ffmpeg")
                }
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_auto_proxy_dlls),
                s.autoProxyDlls,
                hint = uiStr(R.string.prism_hint_game_proxy)
            ) {
                s.autoProxyDlls = it
                s.extra("autoProxyDlls", if (it) "1" else "0")
            }
            SettingsDivider()
            SettingToggle(
                uiStr(R.string.prism_compat_hide_vm_title),
                s.hideVmFingerprint,
                hint = uiStr(R.string.prism_hint_game_hide_vm)
            ) {
                s.updateHideVmFingerprint(it)
            }
            SettingsDivider()
            com.winlator.cmod.components.WindowsComponentsEntry(
                container = s.container,
                hint = uiStr(R.string.prism_hint_runtimes_entry)
            )
        }

        // 4. Game Saves
        ShortcutGameSavesCard(s, context)

        // 5. Expert Advanced Settings Drill-Down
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
                            uiStr(R.string.prism_expert_game_sub),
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

@Composable
internal fun PrismQuickLocaleBar(
    currentLocale: String,
    includeFollowContainer: Boolean = false,
    hint: String? = null,
    onSelect: (String) -> Unit
) {
    val quickLocales = buildList {
        if (includeFollowContainer) add("" to uiStr(R.string.prism_locale_follow))
        add("zh_CN.UTF-8" to uiStr(R.string.prism_locale_zh_cn))
        add("ja_JP.UTF-8" to uiStr(R.string.prism_locale_ja_jp))
        add("zh_TW.UTF-8" to uiStr(R.string.prism_locale_zh_tw))
    }
    val selectedCode = if (currentLocale.isBlank() && includeFollowContainer) ""
    else quickLocales.firstOrNull { it.first.isNotEmpty() && it.first.equals(currentLocale, ignoreCase = true) }?.first ?: "__other__"
    PrismSegmentSelector(
        title = uiStr(R.string.prism_locale_quick_title),
        options = quickLocales,
        selected = selectedCode,
        hint = hint,
        onSelect = onSelect
    )
}
