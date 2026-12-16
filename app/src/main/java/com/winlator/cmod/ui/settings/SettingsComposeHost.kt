package com.winlator.cmod.ui.settings

import com.winlator.cmod.ui.uiStr
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.core.ProcessHelper
import com.winlator.cmod.ui.AtelierGroupCard
import com.winlator.cmod.ui.AtelierHairlineDivider
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierSectionEyebrow
import com.winlator.cmod.ui.AtelierSilkSegmentedPills
import com.winlator.cmod.ui.AtelierSlider
import com.winlator.cmod.ui.AtelierSwitch
import com.winlator.cmod.ui.BindPrismShellHeader
import com.winlator.cmod.ui.PrismAtelierStudioHeader
import com.winlator.cmod.ui.PrismShellHeaderSpacer
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.onboarding.OnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.detectOnboardingGpuStatus
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.WinlatorTechnicalStyle
import com.winlator.cmod.ui.theme.WinlatorThemePreferenceRow
import com.winlator.cmod.ui.theme.tabularNumbers
import com.winlator.cmod.ui.theme.technicalMonospace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Immutable
data class SettingChoice(val id: String, val name: String)

@Immutable
data class SettingsModel(
    val box64Presets: List<SettingChoice>,
    val selectedBox64Preset: String,
    val fexPresets: List<SettingChoice>,
    val selectedFexPreset: String,
    val soundFonts: List<SettingChoice>,
    val winlatorPath: String,
    val shortcutPath: String,
    val cursorSpeedPercent: Int,
    val cursorLock: Boolean,
    val xInput: Boolean,
    val useDri3: Boolean,
    val highRefreshRate: Boolean,
    val fileProvider: Boolean,
    val openInBrowser: Boolean,
    val shareClipboard: Boolean,
    val pauseWine: Boolean,
    val removeLoadingBar: Boolean,
    val gameSavesAllShortcuts: Boolean,
    val autoDownloadGameArtwork: Boolean,
    val wineDebug: Boolean,
    val wineDebugChannels: String,
    val winlatorLogs: Boolean,
    val box64Logs: Boolean,
    val contentsUrl: String,
    val wineDebugOptions: List<String>
)

@Stable
interface SettingsCallbacks {
    fun onOpenComponents()
    fun onBox64PresetSelected(id: String)
    fun onFexPresetSelected(id: String)
    fun onInstallSoundFont()
    fun onRemoveSoundFont(name: String)
    fun onChooseWinlatorPath()
    fun onChooseShortcutPath()
    fun onBooleanChanged(key: String, value: Boolean)
    fun onCursorSpeedChanged(percent: Int)
    fun onContentsUrlChanged(value: String)
    fun onWineDebugChannelsChanged(value: String)
    fun onReinstallImageFs()
    fun onPresetAction(kind: String, id: String, action: String)
}

object SettingsComposeHost {
    @JvmStatic
    fun create(context: Context, model: SettingsModel, callbacks: SettingsCallbacks): ComposeView {
        val modelState = mutableStateOf(model)
        return ComposeView(context).apply {
            tag = modelState
            setBackgroundColor(Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { WinZTheme { SettingsScreen(modelState.value, callbacks) } }
        }
    }

    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun update(view: View?, model: SettingsModel) {
        (view?.tag as? MutableState<SettingsModel>)?.value = model
    }
}

@Composable
private fun SettingsScreen(model: SettingsModel, callbacks: SettingsCallbacks) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.data?.getStringExtra("storage_action") == "containers") activity?.navigateToMainDestination(R.id.main_menu_containers)
    }
    var advancedExpanded by remember { mutableStateOf(false) }
    val expertMode = rememberExpertModeEnabled()

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    val hostedByShell = BindPrismShellHeader(
        activity = activity,
        destination = R.id.main_menu_settings
    )
    val gpuStatus by produceState<OnboardingGpuStatus?>(initialValue = null, key1 = context) {
        value = withContext(Dispatchers.IO) { detectOnboardingGpuStatus(context) }
    }
    val subreaperActive = remember {
        runCatching { ProcessHelper.isSubreaperAvailable() }.getOrDefault(false)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!hostedByShell) {
            PrismAtelierStudioHeader(activity, R.id.main_menu_settings)
        } else {
            PrismShellHeaderSpacer(activity)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item("hardware-plate") {
                DeviceHardwareStatusPlate(
                    gpuStatus = gpuStatus,
                    subreaperActive = subreaperActive,
                    showLabsShortcut = expertMode,
                    onOpenComponents = callbacks::onOpenComponents,
                    onOpenLabs = { context.startActivity(Intent(context, WinlatorLabsActivity::class.java)) }
                )
            }

            item("appearance-title") { SectionTitle(uiStr(R.string.ui_appearance)) }
            item("appearance-group") {
                GroupCard {
                    WinlatorThemePreferenceRow()
                    InsetGroupDivider()
                    AppLanguagePreference()
                    InsetGroupDivider()
                    DefaultStartPagePreference()
                    InsetGroupDivider()
                    GroupedNavRow(Icons.Outlined.Storefront, uiStr(R.string.steam_ui_stores), null) {
                        context.startActivity(Intent(context, com.winlator.cmod.steam.StoresActivity::class.java))
                    }
                    InsetGroupDivider()
                    GitHubMirrorPreference()
                }
            }

            item("environment-title") { SectionTitle(uiStr(R.string.ui_environments)) }
            item("environment-group") {
                GroupCard {
                    GroupedNavRow(
                        icon = Icons.Outlined.Apps,
                        title = uiStr(R.string.ui_components),
                        subtitle = null,
                        onClick = callbacks::onOpenComponents
                    )
                    InsetGroupDivider()
                    GroupedNavRow(Icons.Outlined.FolderOpen, uiStr(R.string.ui_file_manager), null) {
                        activity?.navigateToMainDestination(R.id.main_menu_file_manager)
                    }
                    InsetGroupDivider()
                    GroupedNavRow(Icons.Outlined.Storage, uiStr(R.string.storage_title), null) {
                        storage.launch(Intent(context, com.winlator.cmod.storage.StorageActivity::class.java))
                    }
                }
            }

            item("experience-title") { SectionTitle(uiStr(R.string.prism_settings_experience)) }
            item("experience-group") {
                GroupCard {
                    ToggleRow(
                        uiStr(R.string.ui_download_game_artwork_automatically),
                        model.autoDownloadGameArtwork,
                        null
                    ) { callbacks.onBooleanChanged("auto_download_game_artwork", it) }
                    GroupDivider()
                    ToggleRow(
                        uiStr(R.string.ui_game_saves_for_all_shortcuts),
                        model.gameSavesAllShortcuts,
                        null
                    ) { callbacks.onBooleanChanged("game_saves_all_shortcuts", it) }
                    GroupDivider()
                    CursorSpeedRow(model.cursorSpeedPercent, callbacks::onCursorSpeedChanged)
                    GroupDivider()
                    ToggleRow(
                        uiStr(R.string.ui_capture_external_pointer),
                        model.cursorLock,
                        null
                    ) {
                        callbacks.onBooleanChanged("cursor_lock", it)
                    }
                }
            }

            item("advanced-toggle-title") { SectionTitle(uiStr(R.string.prism_advanced_section_title)) }
            item("advanced-toggle") {
                val chevronAngle by animateFloatAsState(
                    targetValue = if (advancedExpanded) 180f else 0f,
                    animationSpec = WinZMotion.springSnappy(),
                    label = "settingsAdvancedChevron"
                )
                GroupCard {
                    GroupedNavRow(
                        icon = Icons.Outlined.Memory,
                        title = uiStr(if (advancedExpanded) R.string.prism_settings_advanced_collapse else R.string.prism_settings_advanced_expand),
                        subtitle = if (advancedExpanded) null else uiStr(R.string.prism_settings_advanced_sub),
                        trailingIcon = Icons.Outlined.KeyboardArrowDown,
                        trailingRotation = chevronAngle
                    ) { advancedExpanded = !advancedExpanded }
                }
            }

            item("advanced-body") {
                AnimatedVisibility(
                    visible = advancedExpanded,
                    enter = WinZMotion.expandSpring(),
                    exit = WinZMotion.shrinkSpring()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionTitle(uiStr(R.string.ui_presets))
                        GroupCard {
                            PresetChoiceRow(
                                icon = Icons.Outlined.Memory,
                                title = stringResource(R.string.box64_preset),
                                choices = model.box64Presets,
                                selectedId = model.selectedBox64Preset,
                                kind = "box64",
                                onSelected = callbacks::onBox64PresetSelected,
                                onAction = callbacks::onPresetAction
                            )
                            GroupDivider()
                            PresetChoiceRow(
                                icon = Icons.Outlined.Speed,
                                title = stringResource(R.string.fexcore_preset),
                                choices = model.fexPresets,
                                selectedId = model.selectedFexPreset,
                                kind = "fexcore",
                                onSelected = callbacks::onFexPresetSelected,
                                onAction = callbacks::onPresetAction
                            )
                        }

                        SectionTitle(uiStr(R.string.ui_path_settings))
                        GroupCard {
                            GroupedNavRow(Icons.Outlined.Storage, uiStr(R.string.ui_winlator_path), model.winlatorPath, onClick = callbacks::onChooseWinlatorPath)
                            InsetGroupDivider()
                            GroupedNavRow(Icons.Outlined.FolderOpen, uiStr(R.string.ui_shortcut_export_path), model.shortcutPath, onClick = callbacks::onChooseShortcutPath)
                        }

                        SectionTitle(stringResource(R.string.xserver))
                        GroupCard {
                            ToggleRow(uiStr(R.string.ui_animated_artwork), com.winlator.cmod.ui.library.rememberArtworkMotionEnabled()) {
                                callbacks.onBooleanChanged("animated_artwork", it)
                            }
                            GroupDivider()
                            ToggleRow(
                                uiStr(R.string.prism_expert_mode_title),
                                expertMode,
                                uiStr(R.string.prism_expert_mode_hint)
                            ) { PrismExpertMode.setEnabled(context, it) }
                        }

                        SectionTitle(stringResource(R.string.logs))
                        GroupCard {
                            ToggleRow(stringResource(R.string.enable_winlator_logs), model.winlatorLogs) { callbacks.onBooleanChanged("enable_winlator_logs", it) }
                            if (expertMode) {
                                GroupDivider()
                                ToggleRow(stringResource(R.string.enable_wine_debug), model.wineDebug) { callbacks.onBooleanChanged("enable_wine_debug", it) }
                                if (model.wineDebug) {
                                    GroupDivider()
                                    WineDebugChannelsRow(
                                        selectedValue = model.wineDebugChannels,
                                        options = model.wineDebugOptions,
                                        onSave = callbacks::onWineDebugChannelsChanged
                                    )
                                }
                                GroupDivider()
                                ToggleRow(stringResource(R.string.enable_box64_logs), model.box64Logs) { callbacks.onBooleanChanged("enable_box64_logs", it) }
                            }
                        }

                        SectionTitle(stringResource(R.string.experimental))
                        GroupCard {
                            ToggleRow(stringResource(R.string.open_with_android_browser), model.openInBrowser) { callbacks.onBooleanChanged("open_with_android_browser", it) }
                            GroupDivider()
                            ToggleRow(
                                stringResource(R.string.share_android_clipboard),
                                model.shareClipboard,
                                uiStr(R.string.prism_set_hint_clipboard)
                            ) { callbacks.onBooleanChanged("share_android_clipboard", it) }
                            GroupDivider()
                            ToggleRow(
                                stringResource(R.string.pause_resume_wine),
                                model.pauseWine,
                                null
                            ) { callbacks.onBooleanChanged("pause_resume_wine", it) }
                            GroupDivider()
                            ToggleRow(
                                stringResource(R.string.high_refresh_rate),
                                model.highRefreshRate,
                                null
                            ) { callbacks.onBooleanChanged("high_refresh_rate_mode", it) }
                        }
                        if (expertMode) {
                            EditableValueCard(uiStr(R.string.ui_downloadable_contents_url), model.contentsUrl, callbacks::onContentsUrlChanged)
                        }

                        SectionTitle(stringResource(R.string.imagefs))
                        GroupCard {
                            GroupedNavRow(Icons.Outlined.Refresh, stringResource(R.string.reinstall_imagefs), null, onClick = callbacks::onReinstallImageFs)
                            if (expertMode) {
                                InsetGroupDivider()
                                GroupedNavRow(Icons.Outlined.Memory, uiStr(R.string.ui_labs), null) {
                                    context.startActivity(Intent(context, WinlatorLabsActivity::class.java))
                                }
                            }
                        }
                    }
                }
            }

            item("about-title") { SectionTitle(uiStr(R.string.ui_about)) }
            item("about-group") {
                GroupCard {
                    GroupedNavRow(Icons.AutoMirrored.Outlined.HelpOutline, uiStr(R.string.prism_support_notice_entry_title), null) {
                        activity?.let { com.winlator.cmod.ui.PrismSupportNoticeDialog.show(it, fromSettings = true) }
                    }
                    InsetGroupDivider()
                    GroupedNavRow(Icons.Outlined.Refresh, uiStr(R.string.ui_app_updates), null) {
                        activity?.let { com.winlator.cmod.ui.PrismAboutDialog.openReleasesPage(it) }
                    }
                    InsetGroupDivider()
                    GroupedNavRow(Icons.Outlined.Info, uiStr(R.string.about), null) { activity?.showAboutDialog() }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceHardwareStatusPlate(
    gpuStatus: OnboardingGpuStatus?,
    subreaperActive: Boolean,
    showLabsShortcut: Boolean,
    onOpenComponents: () -> Unit,
    onOpenLabs: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val socLabel = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().trim()
                .takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        } else {
            null
        }
    }
    val subreaperChipText = uiStr(
        R.string.prism_about_subreaper_chip,
        uiStr(
            if (subreaperActive) R.string.prism_report_subreaper_clean
            else R.string.prism_subreaper_inactive
        )
    )

    val plateInteraction = remember { MutableInteractionSource() }
    AtelierGroupCard(
        modifier = Modifier.atelierPressScale(plateInteraction, pressedScale = 0.985f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = plateInteraction, indication = null, onClick = onOpenComponents)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierIconBadge(
                    icon = Icons.Outlined.Memory,
                    active = true,
                    size = 40.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = uiStr(R.string.prism_settings_hw_eyebrow).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.9.sp),
                        color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = gpuStatus?.renderer ?: uiStr(R.string.prism_settings_hw_probing),
                        style = MaterialTheme.typography.titleSmall.technicalMonospace(),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showLabsShortcut) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = onOpenLabs,
                        shape = CircleShape,
                        color = if (tokens.isProTitanium) tokens.segmentedTrackColor
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Science,
                                contentDescription = null,
                                tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = uiStr(R.string.prism_settings_hw_labs),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            AtelierHairlineDivider(insetStart = 0.dp, insetEnd = 0.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (socLabel != null) {
                        HardwareStatusPill(
                            text = socLabel,
                            accent = false,
                            positiveDot = false
                        )
                    }
                    HardwareStatusPill(
                        text = when {
                            gpuStatus == null -> uiStr(R.string.prism_settings_hw_probing)
                            gpuStatus.turnipSupported -> uiStr(R.string.prism_settings_hw_turnip, gpuStatus.driverVersion)
                            else -> uiStr(R.string.prism_settings_hw_system)
                        },
                        accent = gpuStatus?.turnipSupported == true,
                        positiveDot = gpuStatus?.turnipSupported == true
                    )
                    HardwareStatusPill(
                        text = subreaperChipText,
                        accent = subreaperActive,
                        positiveDot = subreaperActive
                    )
                }
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = uiStr(R.string.prism_settings_hw_components),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HardwareStatusPill(
    text: String,
    accent: Boolean,
    positiveDot: Boolean = false
) {
    val tokens = LocalPrismVisualTokens.current
    val bg = when {
        tokens.isProTitanium -> tokens.segmentedTrackColor
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val borderColor = when {
        tokens.isProTitanium -> tokens.cardBorderColor
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val textColor = when {
        tokens.isProTitanium && accent -> MaterialTheme.colorScheme.onSurface
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurfaceVariant
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(tokens.cardBorderWidth, borderColor),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (positiveDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tokens.statusGreen)
                )
            }
            Text(
                text = text,
                style = WinlatorTechnicalStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    AtelierSectionEyebrow(text)
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    AtelierGroupCard { content() }
}

@Composable
private fun GroupDivider() {
    AtelierHairlineDivider(insetStart = 16.dp, insetEnd = 16.dp)
}

@Composable
private fun InsetGroupDivider() {
    AtelierHairlineDivider(insetStart = 65.dp, insetEnd = 16.dp)
}

@Composable
private fun GroupedNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    trailingIcon: ImageVector = Icons.Outlined.ChevronRight,
    emphasizedIcon: Boolean = false,
    trailingRotation: Float = 0f,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .atelierPressScale(interactionSource, pressedScale = 0.985f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmallIcon(icon, emphasized = emphasizedIcon)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            trailingIcon,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.graphicsLayer { rotationZ = trailingRotation }
        )
    }
}

@Composable
private fun NavigationRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    AtelierGroupCard {
        GroupedNavRow(icon, title, subtitle, onClick = onClick)
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, emphasized: Boolean = false) {
    val tokens = LocalPrismVisualTokens.current
    AtelierIconBadge(
        icon = icon,
        active = if (tokens.isProTitanium) emphasized else true
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onChecked: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChecked(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AtelierSwitch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun CursorSpeedRow(value: Int, onChanged: (Int) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.coerceIn(10, 200).toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(uiStr(R.string.ui_cursor_speed), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(
                "${draft.roundToInt()}%",
                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChanged(draft.roundToInt()) },
            valueRange = 10f..200f
        )
    }
}

@Composable
private fun PresetChoiceRow(
    icon: ImageVector,
    title: String,
    choices: List<SettingChoice>,
    selectedId: String,
    kind: String,
    onSelected: (String) -> Unit,
    onAction: (String, String, String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }
    val selected = choices.firstOrNull { it.id == selectedId } ?: choices.firstOrNull()
    val inlineSegmented = choices.size in 2..3 && choices.all { it.name.length <= 10 }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = { if (!inlineSegmented) expanded = !expanded },
                enabled = !inlineSegmented,
                modifier = Modifier.weight(1f),
                color = androidx.compose.ui.graphics.Color.Transparent
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallIcon(icon)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Text(selected?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!inlineSegmented) {
                        Icon(
                            if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { actionsOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, uiStr(R.string.ui_preset_actions), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(
                    expanded = actionsOpen,
                    onDismissRequest = { actionsOpen = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    DropdownMenuItem(
                        text = { Text(uiStr(R.string.ui_create_new)) },
                        leadingIcon = { Icon(Icons.Outlined.Add, null) },
                        onClick = {
                            actionsOpen = false
                            onAction(kind, "", "add")
                        }
                    )
                    if (selectedId.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(uiStr(R.string.ui_clone)) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                            onClick = {
                                actionsOpen = false
                                onAction(kind, selectedId, "duplicate")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(uiStr(R.string.edit)) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = {
                                actionsOpen = false
                                onAction(kind, selectedId, "edit")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(uiStr(R.string.ui_delete)) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                            onClick = {
                                actionsOpen = false
                                onAction(kind, selectedId, "remove")
                            }
                        )
                    }
                }
            }
        }

        if (inlineSegmented) {
            AtelierSilkSegmentedPills(
                options = choices.map { it.id to it.name },
                selected = selectedId,
                onSelect = onSelected,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            )
        } else if (expanded) {
            AtelierHairlineDivider(insetStart = 16.dp, insetEnd = 16.dp)
            choices.forEach { choice ->
                val isSelected = choice.id == selectedId
                Surface(
                    onClick = {
                        onSelected(choice.id)
                        expanded = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = androidx.compose.ui.graphics.Color.Transparent
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 65.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            choice.name,
                            modifier = Modifier.weight(1f),
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WineDebugChannelsRow(
    selectedValue: String,
    options: List<String>,
    onSave: (String) -> Unit
) {
    var dialogOpen by remember { mutableStateOf(false) }
    val selectedChannels = remember(selectedValue) {
        selectedValue.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
    val summary = when {
        selectedChannels.isEmpty() -> uiStr(R.string.ui_no_channels_selected)
        selectedChannels.size <= 3 -> selectedChannels.joinToString(", ")
        else -> selectedChannels.take(3).joinToString(", ") + " +${selectedChannels.size - 3}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { dialogOpen = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(uiStr(R.string.ui_wine_debug_channels), style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (dialogOpen) {
        WineDebugChannelsDialog(
            selectedValue = selectedValue,
            options = options,
            onDismiss = { dialogOpen = false },
            onApply = {
                dialogOpen = false
                onSave(it)
            }
        )
    }
}

@Composable
private fun WineDebugChannelsDialog(
    selectedValue: String,
    options: List<String>,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val selectedAtOpen = remember(selectedValue) {
        selectedValue.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
    val allOptions = remember(options, selectedValue) { (selectedAtOpen + options).distinct() }
    var selected by remember(selectedValue) { mutableStateOf(selectedAtOpen.toSet()) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(allOptions, query) {
        if (query.isBlank()) allOptions else allOptions.filter { it.contains(query.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(uiStr(R.string.ui_wine_debug_channels)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(uiStr(R.string.ui_search_channels)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(filtered, key = { it }) { channel ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = selected.toMutableSet().apply {
                                        if (!add(channel)) remove(channel)
                                    }
                                }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = channel in selected,
                                onCheckedChange = { checked ->
                                    selected = selected.toMutableSet().apply {
                                        if (checked) add(channel) else remove(channel)
                                    }
                                }
                            )
                            Text(channel, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(allOptions.filter { it in selected }.joinToString(",")) }) {
                Text(uiStr(R.string.ui_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(uiStr(R.string.cancel)) } }
    )
}

@Composable
private fun SoundFontCard(choices: List<SettingChoice>, onInstall: () -> Unit, onRemove: (String) -> Unit) {
    GroupCard {
        choices.forEachIndexed { index, choice ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallIcon(Icons.Outlined.MusicNote)
                Spacer(Modifier.width(12.dp))
                Text(choice.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { onRemove(choice.name) }) { Icon(Icons.Outlined.DeleteOutline, null) }
            }
            if (index != choices.lastIndex) InsetGroupDivider()
        }
        Button(
            onClick = onInstall,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(14.dp)
        ) {
            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(uiStr(R.string.ui_install_soundfont))
        }
    }
}

@Composable
private fun EditableValueCard(label: String, initial: String, onSave: (String) -> Unit) {
    GroupCard { EditableInlineValue(label, initial, onSave) }
}

@Composable
private fun EditableInlineValue(label: String, initial: String, onSave: (String) -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(label) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Button(
            onClick = { onSave(value) },
            shape = CircleShape,
            modifier = Modifier.align(Alignment.End)
        ) { Text(uiStr(R.string.save)) }
    }
}
