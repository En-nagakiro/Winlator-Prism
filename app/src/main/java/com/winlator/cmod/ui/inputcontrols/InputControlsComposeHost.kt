package com.winlator.cmod.ui.inputcontrols

import android.content.Context
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.inputcontrols.PrismControlsConfig
import com.winlator.cmod.ui.AtelierActionButton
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
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.tabularNumbers
import com.winlator.cmod.ui.uiStr
import kotlin.math.roundToInt

@Immutable
data class InputProfileItem @JvmOverloads constructor(
    val id: Int,
    val name: String,
    val elementCount: Int = 0
)

@Immutable
data class InputControllerItem @JvmOverloads constructor(
    val index: Int,
    val name: String,
    val bindings: Int,
    val connected: Boolean,
    val blocked: Boolean = false
)

@Immutable
data class InputControlsModel @JvmOverloads constructor(
    val profiles: List<InputProfileItem>,
    val selectedProfileId: Int,
    val opacityPercent: Int,
    val controllers: List<InputControllerItem>,
    val controlsStyle: Int = 0,
    val idleFadeEnabled: Boolean = true,
    val slideAcrossEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val touchAssistPillEnabled: Boolean = true,
    val touchLongPressRightClickEnabled: Boolean = true,
    val touchRippleEnabled: Boolean = true,
    val cursorSpeedPercent: Int = 100,
    val cursorLockEnabled: Boolean = true
)

@Stable
interface InputControlsCallbacks {
    fun onProfileSelected(profileId: Int)
    fun onOpacityChanged(percent: Int)
    fun onControlsStyleChanged(style: Int)
    fun onIdleFadeChanged(enabled: Boolean)
    fun onSlideAcrossChanged(enabled: Boolean)
    fun onHapticsChanged(enabled: Boolean)
    fun onTouchAssistPillChanged(enabled: Boolean)
    fun onTouchLongPressRightClickChanged(enabled: Boolean)
    fun onTouchRippleChanged(enabled: Boolean)
    fun onCursorSpeedChanged(percent: Int)
    fun onCursorLockChanged(enabled: Boolean)
    fun onAddProfile()
    fun onEditProfile()
    fun onDuplicateProfile()
    fun onRemoveProfile()
    fun onImportProfile()
    fun onImportLocalProfile()
    fun onDownloadOnlineProfiles()
    fun onExportProfile()
    fun onOpenEditor()
    fun onOpenController(index: Int)
    fun onToggleControllerBlocked(index: Int)
    fun onRemoveController(index: Int)
}

internal fun effectivePreviewAlpha(
    opacityPercent: Int,
    idleFadeEnabled: Boolean,
    simulateIdle: Boolean
): Float {
    val base = (opacityPercent.coerceIn(0, 100) / 100f).coerceAtLeast(0.08f)
    val multiplier = if (idleFadeEnabled && simulateIdle) PrismControlsConfig.IDLE_FADE_MIN_MULTIPLIER else 1f
    return (base * multiplier).coerceIn(0.06f, 1f)
}

object InputControlsComposeHost {
    @JvmStatic
    fun create(context: Context, model: InputControlsModel, callbacks: InputControlsCallbacks): ComposeView {
        val modelState = mutableStateOf(model)
        return ComposeView(context).apply {
            tag = modelState
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { WinZTheme { InputControlsScreen(modelState.value, callbacks) } }
        }
    }

    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun update(view: View?, model: InputControlsModel) {
        (view?.tag as? MutableState<InputControlsModel>)?.value = model
    }
}

@Composable
private fun InputControlsScreen(model: InputControlsModel, callbacks: InputControlsCallbacks) {
    val selectedProfile = model.profiles.firstOrNull { it.id == model.selectedProfileId }
    val configuration = LocalConfiguration.current
    val landscape = com.winlator.cmod.ui.PrismEdgeLayout.useTwoPaneLayout(
        configuration.screenWidthDp,
        configuration.screenHeightDp
    )
    val activity = LocalContext.current as? MainActivity
    val editOnlyMode = activity?.isEditInputControlsMode() == true
    val connectedCount = remember(model.controllers) { model.controllers.count { it.connected && !it.blocked } }
    val blockedCount = remember(model.controllers) { model.controllers.count { it.blocked } }
    var showBlocked by remember { mutableStateOf(false) }

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    val backTitle = if (editOnlyMode) uiStr(R.string.input_controls) else null
    val onBackAction: (() -> Unit)? = if (editOnlyMode) { { activity?.onBackPressed() } } else null
    val headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        ImportMenuActionButton(
            onImportLocal = callbacks::onImportLocalProfile,
            onDownloadOnline = callbacks::onDownloadOnlineProfiles
        )
        AtelierActionButton(
            icon = Icons.Outlined.Add,
            contentDescription = uiStr(R.string.prism_controls_act_new),
            accented = true,
            onClick = callbacks::onAddProfile
        )
    }

    val hostedByShell = BindPrismShellHeader(
        activity = activity,
        destination = R.id.main_menu_input_controls,
        backTitle = backTitle,
        onBack = onBackAction,
        actions = headerActions
    )

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!hostedByShell) {
            PrismAtelierStudioHeader(
                activity = activity,
                selectedDestination = R.id.main_menu_input_controls,
                backTitle = backTitle,
                onBack = onBackAction,
                actions = headerActions
            )
        } else {
            PrismShellHeaderSpacer(activity)
        }

        if (landscape) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item("profile-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_profile)) }
                    item("profile-group") { ProfileGroupCard(model, selectedProfile, callbacks) }
                    item("visuals-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_visuals)) }
                    item("visuals-group") { VisualsAndHapticsGroupCard(model, callbacks) }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item("touch-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_ctrl_section_touch)) }
                    item("touch-group") { DirectTouchGroupCard(model, callbacks) }
                    item("pointer-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_ctrl_section_pointer)) }
                    item("pointer-group") { PointerGroupCard(model, callbacks) }
                    item("controllers-eyebrow") {
                        AtelierSectionEyebrow(
                            title = uiStr(R.string.ui_external_controllers),
                            trailing = if (connectedCount > 0) "${uiStr(R.string.prism_ctrl_connected_badge)} $connectedCount" else null
                        )
                    }
                    item("controllers-health") {
                        PrismControllerHealthCard(hideWhenNoDevice = true)
                    }
                    item("controllers-group") {
                        ExternalControllersGroupCard(
                            controllers = model.controllers,
                            showBlocked = showBlocked,
                            hasBlocked = blockedCount > 0,
                            onShowBlockedChange = { showBlocked = it },
                            callbacks = callbacks
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item("profile-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_profile)) }
                item("profile-group") { ProfileGroupCard(model, selectedProfile, callbacks) }
                item("visuals-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_visuals)) }
                item("visuals-group") { VisualsAndHapticsGroupCard(model, callbacks) }
                item("touch-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_ctrl_section_touch)) }
                item("touch-group") { DirectTouchGroupCard(model, callbacks) }
                item("pointer-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_ctrl_section_pointer)) }
                item("pointer-group") { PointerGroupCard(model, callbacks) }
                item("controllers-eyebrow") {
                    AtelierSectionEyebrow(
                        title = uiStr(R.string.ui_external_controllers),
                        trailing = if (connectedCount > 0) "${uiStr(R.string.prism_ctrl_connected_badge)} $connectedCount" else null
                    )
                }
                item("controllers-health") {
                    PrismControllerHealthCard(hideWhenNoDevice = true)
                }
                item("controllers-group") {
                    ExternalControllersGroupCard(
                        controllers = model.controllers,
                        showBlocked = showBlocked,
                        hasBlocked = blockedCount > 0,
                        onShowBlockedChange = { showBlocked = it },
                        callbacks = callbacks
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportMenuActionButton(
    onImportLocal: () -> Unit,
    onDownloadOnline: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AtelierActionButton(
            icon = Icons.Outlined.FileDownload,
            contentDescription = uiStr(R.string.prism_controls_act_import),
            onClick = { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                text = { Text(uiStr(R.string.prism_ctrl_import_local)) },
                onClick = {
                    expanded = false
                    onImportLocal()
                }
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                text = { Text(uiStr(R.string.prism_ctrl_import_online)) },
                onClick = {
                    expanded = false
                    onDownloadOnline()
                }
            )
        }
    }
}

@Composable
private fun ProfileGroupCard(
    model: InputControlsModel,
    selectedProfile: InputProfileItem?,
    callbacks: InputControlsCallbacks
) {
    var pickerOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    val hasProfile = selectedProfile != null
    val tokens = LocalPrismVisualTokens.current

    AtelierGroupCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = model.profiles.isNotEmpty()) { pickerOpen = true }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AtelierIconBadge(icon = Icons.Outlined.SportsEsports, active = hasProfile)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = selectedProfile?.name ?: uiStr(R.string.ui_select_profile),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedProfile != null) {
                                "${uiStr(R.string.prism_ctrl_element_count, selectedProfile.elementCount)} · ${uiStr(R.string.prism_controls_profile_hint)}"
                            } else {
                                uiStr(R.string.prism_ctrl_no_profile_sub)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (model.profiles.isNotEmpty()) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = pickerOpen,
                    onDismissRequest = { pickerOpen = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(0.78f)
                ) {
                    model.profiles.forEach { profile ->
                        val active = profile.id == model.selectedProfileId
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        profile.name,
                                        modifier = Modifier.weight(1f),
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        uiStr(R.string.prism_ctrl_element_count, profile.elementCount),
                                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingIcon = if (active) {
                                {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                pickerOpen = false
                                callbacks.onProfileSelected(profile.id)
                            }
                        )
                    }
                }
            }

            if (hasProfile) {
                Box {
                    IconButton(onClick = { overflowOpen = true }) {
                        Icon(
                            Icons.Outlined.MoreHoriz,
                            contentDescription = uiStr(R.string.prism_more_actions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = overflowOpen,
                        onDismissRequest = { overflowOpen = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                            text = { Text(uiStr(R.string.prism_controls_act_rename)) },
                            onClick = { overflowOpen = false; callbacks.onEditProfile() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                            text = { Text(uiStr(R.string.prism_controls_act_copy)) },
                            onClick = { overflowOpen = false; callbacks.onDuplicateProfile() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.FileUpload, null, modifier = Modifier.size(18.dp)) },
                            text = { Text(uiStr(R.string.prism_controls_act_export)) },
                            onClick = { overflowOpen = false; callbacks.onExportProfile() }
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            text = { Text(uiStr(R.string.prism_controls_act_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = { overflowOpen = false; callbacks.onRemoveProfile() }
                        )
                    }
                }
            }
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        // Primary CTA: Open visual layout editor
        Box(Modifier.fillMaxWidth().padding(12.dp)) {
            Surface(
                onClick = callbacks::onOpenEditor,
                enabled = hasProfile,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(14.dp),
                color = if (hasProfile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (hasProfile) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        uiStr(R.string.prism_ctrl_edit_layout),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun VisualsAndHapticsGroupCard(
    model: InputControlsModel,
    callbacks: InputControlsCallbacks
) {
    val styles = listOf(
        PrismControlsConfig.STYLE_PRISM_GLASS to uiStr(R.string.prism_controls_style_glass),
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE to uiStr(R.string.prism_controls_style_minimal),
        PrismControlsConfig.STYLE_CLASSIC to uiStr(R.string.prism_controls_style_classic)
    )
    var opacity by remember(model.opacityPercent) { mutableFloatStateOf(model.opacityPercent.toFloat()) }
    var simulateIdle by remember(model.idleFadeEnabled) { mutableStateOf(false) }

    AtelierGroupCard {
        // Live visual preview stage reacting instantaneously to skin, opacity, and idle-fade
        VirtualControlsLivePreview(
            style = model.controlsStyle,
            opacityPercent = opacity.roundToInt(),
            idleFadeEnabled = model.idleFadeEnabled,
            simulateIdle = simulateIdle,
            onToggleIdleSimulation = { if (model.idleFadeEnabled) simulateIdle = !simulateIdle },
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp)
        )

        AtelierHairlineDivider(insetStart = 16.dp)

        // Skin selector reusing Floating Silk Pills
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp)) {
            Text(
                uiStr(R.string.prism_controls_style_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            AtelierSilkSegmentedPills(
                options = styles,
                selected = model.controlsStyle,
                onSelect = callbacks::onControlsStyleChanged
            )
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        // Opacity Slider
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    uiStr(R.string.overlay_opacity),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "${opacity.roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            AtelierSlider(
                value = opacity,
                onValueChange = { opacity = (it / 5f).roundToInt() * 5f },
                onValueChangeFinished = { callbacks.onOpacityChanged(opacity.roundToInt()) },
                modifier = Modifier.fillMaxWidth(),
                valueRange = 0f..100f,
                steps = 19
            )
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        AtelierControlToggleRow(
            title = uiStr(R.string.prism_controls_idle_fade),
            subtitle = uiStr(R.string.prism_ctrl_idle_fade_short),
            checked = model.idleFadeEnabled,
            onCheckedChange = callbacks::onIdleFadeChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_controls_slide_across),
            subtitle = uiStr(R.string.prism_ctrl_slide_short),
            checked = model.slideAcrossEnabled,
            onCheckedChange = callbacks::onSlideAcrossChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_controls_haptics_title),
            subtitle = uiStr(R.string.prism_ctrl_haptics_short),
            checked = model.hapticsEnabled,
            onCheckedChange = callbacks::onHapticsChanged
        )
    }
}

@Composable
private fun VirtualControlsLivePreview(
    style: Int,
    opacityPercent: Int,
    idleFadeEnabled: Boolean,
    simulateIdle: Boolean,
    onToggleIdleSimulation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val accentOnDark = if (tokens.isProTitanium || tokens.isLight) {
        Color(0xFFF5F5F7)
    } else {
        MaterialTheme.colorScheme.primary
    }
    val glassStrokeTint = if (tokens.isProTitanium) Color(0xFFF5F5F7) else accentOnDark

    val targetAlpha = effectivePreviewAlpha(opacityPercent, idleFadeEnabled, simulateIdle)
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(260),
        label = "controlsPreviewAlpha"
    )
    val idleChipBg by animateColorAsState(
        targetValue = when {
            idleFadeEnabled && simulateIdle && tokens.isProTitanium -> Color(0xFFF5F5F7)
            idleFadeEnabled && simulateIdle -> accentOnDark.copy(alpha = 0.24f)
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(200),
        label = "idleChipBg"
    )
    val stageBorder = if (tokens.isProTitanium) {
        Color.White.copy(alpha = 0.12f)
    } else {
        accentOnDark.copy(alpha = 0.24f)
    }
    val stageSheen = if (tokens.isProTitanium) {
        Color.White.copy(alpha = 0.06f)
    } else {
        accentOnDark.copy(alpha = 0.14f)
    }

    val stageShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(stageShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF18181C), Color(0xFF0A0A0C))
                )
            )
            .border(0.65.dp, stageBorder, stageShape)
    ) {
        // Subtle ambient radial sheen across the dark preview stage
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(stageSheen, Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.72f),
                    radius = maxOf(size.width * 0.56f, size.height * 0.9f)
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Top HUD bar inside preview (stacked above clusters so large font scales never overlap)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${uiStr(R.string.prism_ctrl_preview_label)} · $opacityPercent%",
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = Color(0xFFF5F5F7).copy(alpha = 0.72f),
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (idleFadeEnabled) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = onToggleIdleSimulation,
                        shape = CircleShape,
                        color = idleChipBg,
                        border = BorderStroke(
                            0.6.dp,
                            when {
                                simulateIdle && tokens.isProTitanium -> Color.Transparent
                                simulateIdle -> accentOnDark.copy(alpha = 0.6f)
                                else -> Color.White.copy(alpha = 0.18f)
                            }
                        )
                    ) {
                        Text(
                            text = uiStr(R.string.prism_ctrl_preview_idle_tag),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = when {
                                simulateIdle && tokens.isProTitanium -> Color(0xFF000000)
                                simulateIdle -> accentOnDark
                                else -> Color(0xFFF5F5F7).copy(alpha = 0.78f)
                            },
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Mini controller clusters: Left = L1 + D-Pad, Right = R1 + ABXY
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewShoulderPill("L1", style, animatedAlpha, glassStrokeTint)
                    PreviewDPad(style, animatedAlpha, glassStrokeTint)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewShoulderPill("R1", style, animatedAlpha, glassStrokeTint)
                    PreviewAbxyCluster(style, animatedAlpha, glassStrokeTint)
                }
            }
        }
    }
}

@Composable
private fun PreviewShoulderPill(label: String, style: Int, alpha: Float, glassStrokeTint: Color) {
    val fill = when (style) {
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color.White.copy(alpha = alpha * 0.08f)
        PrismControlsConfig.STYLE_CLASSIC -> Color(0xFF222226).copy(alpha = alpha * 0.52f)
        else -> Color.White.copy(alpha = alpha * 0.22f)
    }
    val strokeColor = when (style) {
        PrismControlsConfig.STYLE_CLASSIC -> Color.White.copy(alpha = alpha * 0.9f)
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color(0xFFF5F5F7).copy(alpha = alpha * 0.85f)
        else -> glassStrokeTint.copy(alpha = alpha * 0.68f)
    }
    val strokeWidth = if (style == PrismControlsConfig.STYLE_CLASSIC) 1.4.dp else 0.85.dp

    Box(
        modifier = Modifier
            .width(44.dp)
            .height(19.dp)
            .clip(CircleShape)
            .background(fill)
            .border(strokeWidth, strokeColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 8.5.sp,
            lineHeight = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            color = Color.White.copy(alpha = alpha.coerceIn(0.15f, 1f))
        )
    }
}

@Composable
private fun PreviewDPad(style: Int, alpha: Float, glassStrokeTint: Color) {
    val fill = when (style) {
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color.White.copy(alpha = alpha * 0.07f)
        PrismControlsConfig.STYLE_CLASSIC -> Color(0xFF222226).copy(alpha = alpha * 0.56f)
        else -> Color.White.copy(alpha = alpha * 0.22f)
    }
    val stroke = when (style) {
        PrismControlsConfig.STYLE_CLASSIC -> Color.White.copy(alpha = alpha * 0.88f)
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color(0xFFF5F5F7).copy(alpha = alpha * 0.82f)
        else -> glassStrokeTint.copy(alpha = alpha * 0.65f)
    }
    val strokeDp = if (style == PrismControlsConfig.STYLE_CLASSIC) 1.4.dp else 0.9.dp

    Canvas(Modifier.size(58.dp)) {
        val strokePx = strokeDp.toPx()
        val inset = strokePx / 2f + 0.5f
        val left = inset
        val top = inset
        val right = size.width - inset
        val bottom = size.height - inset
        val span = right - left
        val arm = span * 0.34f
        val a1 = left + (span - arm) / 2f
        val a2 = a1 + arm
        val b1 = top + (span - arm) / 2f
        val b2 = b1 + arm

        // Unified 12-vertex cross silhouette: crisp outer contour with no internal crossing lines
        val cross = Path().apply {
            moveTo(a1, top)
            lineTo(a2, top)
            lineTo(a2, b1)
            lineTo(right, b1)
            lineTo(right, b2)
            lineTo(a2, b2)
            lineTo(a2, bottom)
            lineTo(a1, bottom)
            lineTo(a1, b2)
            lineTo(left, b2)
            lineTo(left, b1)
            lineTo(a1, b1)
            close()
        }
        drawPath(path = cross, color = fill)
        drawPath(
            path = cross,
            color = stroke,
            style = Stroke(width = strokePx, join = StrokeJoin.Round)
        )
        drawCircle(
            color = stroke.copy(alpha = alpha * 0.45f),
            radius = span * 0.07f,
            center = center
        )
    }
}

@Composable
private fun PreviewAbxyCluster(style: Int, alpha: Float, glassStrokeTint: Color) {
    val btnSize: Dp = 21.dp
    Box(Modifier.size(62.dp)) {
        PreviewRoundButton("Y", style, alpha, btnSize, glassStrokeTint, Modifier.align(Alignment.TopCenter))
        PreviewRoundButton("X", style, alpha, btnSize, glassStrokeTint, Modifier.align(Alignment.CenterStart))
        PreviewRoundButton("B", style, alpha, btnSize, glassStrokeTint, Modifier.align(Alignment.CenterEnd))
        PreviewRoundButton("A", style, alpha, btnSize, glassStrokeTint, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun PreviewRoundButton(
    label: String,
    style: Int,
    alpha: Float,
    size: Dp,
    glassStrokeTint: Color,
    modifier: Modifier = Modifier
) {
    val fill = when (style) {
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color.White.copy(alpha = alpha * 0.07f)
        PrismControlsConfig.STYLE_CLASSIC -> Color(0xFF222226).copy(alpha = alpha * 0.56f)
        else -> Color.White.copy(alpha = alpha * 0.24f)
    }
    val strokeColor = when (style) {
        PrismControlsConfig.STYLE_CLASSIC -> Color.White.copy(alpha = alpha * 0.92f)
        PrismControlsConfig.STYLE_MINIMAL_OUTLINE -> Color(0xFFF5F5F7).copy(alpha = alpha * 0.85f)
        else -> glassStrokeTint.copy(alpha = alpha * 0.72f)
    }
    val strokeWidth = if (style == PrismControlsConfig.STYLE_CLASSIC) 1.5.dp else 0.9.dp

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .border(strokeWidth, strokeColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            color = Color.White.copy(alpha = alpha.coerceIn(0.18f, 1f))
        )
    }
}

@Composable
private fun DirectTouchGroupCard(
    model: InputControlsModel,
    callbacks: InputControlsCallbacks
) {
    AtelierGroupCard {
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_touch_assist_pill),
            subtitle = uiStr(R.string.prism_ctrl_touch_pill_sub),
            checked = model.touchAssistPillEnabled,
            onCheckedChange = callbacks::onTouchAssistPillChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_touch_long_press_rclick),
            subtitle = uiStr(R.string.prism_ctrl_touch_rclick_sub),
            checked = model.touchLongPressRightClickEnabled,
            onCheckedChange = callbacks::onTouchLongPressRightClickChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_touch_visual_ripple),
            subtitle = uiStr(R.string.prism_ctrl_touch_ripple_sub),
            checked = model.touchRippleEnabled,
            onCheckedChange = callbacks::onTouchRippleChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Outlined.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = uiStr(R.string.prism_touch_gesture_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PointerGroupCard(
    model: InputControlsModel,
    callbacks: InputControlsCallbacks
) {
    AtelierGroupCard {
        PointerSpeedRow(
            value = model.cursorSpeedPercent,
            onChanged = callbacks::onCursorSpeedChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.ui_capture_external_pointer),
            subtitle = uiStr(R.string.prism_set_hint_cursor_lock),
            checked = model.cursorLockEnabled,
            onCheckedChange = callbacks::onCursorLockChanged
        )
    }
}

@Composable
private fun PointerSpeedRow(value: Int, onChanged: (Int) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.coerceIn(10, 200).toFloat()) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = uiStr(R.string.ui_cursor_speed),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${draft.roundToInt()}%",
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
private fun AtelierControlToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.86f)
            )
        }
        AtelierSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ExternalControllersGroupCard(
    controllers: List<InputControllerItem>,
    showBlocked: Boolean,
    hasBlocked: Boolean,
    onShowBlockedChange: (Boolean) -> Unit,
    callbacks: InputControlsCallbacks
) {
    val tokens = LocalPrismVisualTokens.current
    val visible = remember(controllers, showBlocked) {
        controllers.filter { showBlocked || !it.blocked }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (hasBlocked || showBlocked) {
            FilterChip(
                selected = showBlocked,
                onClick = { onShowBlockedChange(!showBlocked) },
                label = { Text(uiStr(R.string.prism_ctrl_show_blocked)) }
            )
        }
        AtelierGroupCard {
            if (visible.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AtelierIconBadge(icon = Icons.Outlined.Gamepad, active = false)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            uiStr(R.string.ui_no_controllers_connected),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            uiStr(R.string.prism_controls_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                visible.forEachIndexed { idx, controller ->
                    if (idx > 0) AtelierHairlineDivider(insetStart = 65.dp)
                    var menuOpen by remember(controller.index, controller.name) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !controller.blocked) { callbacks.onOpenController(controller.index) }
                            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AtelierIconBadge(icon = Icons.Outlined.Gamepad, active = controller.connected && !controller.blocked)
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    controller.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        controller.blocked -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                                        controller.connected && tokens.isProTitanium -> MaterialTheme.colorScheme.surfaceVariant
                                        controller.connected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    border = when {
                                        controller.connected && !controller.blocked && tokens.isProTitanium ->
                                            BorderStroke(0.5.dp, tokens.cardBorderColor)
                                        controller.connected && !controller.blocked ->
                                            BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                        else -> null
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (controller.connected && !controller.blocked && tokens.isProTitanium) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(tokens.statusGreen)
                                            )
                                        }
                                        Text(
                                            text = uiStr(
                                                when {
                                                    controller.blocked -> R.string.prism_ctrl_blocked_badge
                                                    controller.connected -> R.string.prism_ctrl_connected_badge
                                                    else -> R.string.prism_ctrl_saved_badge
                                                }
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = when {
                                                controller.blocked -> MaterialTheme.colorScheme.onErrorContainer
                                                controller.connected && tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
                                                controller.connected -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                            Text(
                                if (controller.blocked) uiStr(R.string.prism_ctrl_blocked_sub)
                                else uiStr(R.string.ui_1_s_bindings, controller.bindings),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    Icons.Outlined.MoreVert,
                                    contentDescription = uiStr(R.string.prism_ctrl_device_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            if (controller.blocked) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    text = {
                                        Text(
                                            uiStr(
                                                if (controller.blocked) R.string.prism_ctrl_unblock_device
                                                else R.string.prism_ctrl_block_device
                                            )
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        callbacks.onToggleControllerBlocked(controller.index)
                                    }
                                )
                                if (controller.bindings > 0) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = {
                                            Text(
                                                uiStr(R.string.ui_remove_controller),
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            callbacks.onRemoveController(controller.index)
                                        }
                                    )
                                }
                            }
                        }
                        if (!controller.blocked) {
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
    }
}
