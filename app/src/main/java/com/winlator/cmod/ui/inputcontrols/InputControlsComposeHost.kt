package com.winlator.cmod.ui.inputcontrols

import android.content.Context
import android.view.View
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.ui.AtelierGroupCard
import com.winlator.cmod.ui.AtelierHairlineDivider
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierSectionEyebrow
import com.winlator.cmod.ui.AtelierSilkSegmentedPills
import com.winlator.cmod.ui.AtelierSlider
import com.winlator.cmod.ui.AtelierSwitch
import com.winlator.cmod.ui.PrismAtelierStudioHeader
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.tabularNumbers
import com.winlator.cmod.ui.uiStr
import kotlin.math.roundToInt

@Immutable
data class InputProfileItem(val id: Int, val name: String)

@Immutable
data class InputControllerItem(
    val index: Int,
    val name: String,
    val bindings: Int,
    val connected: Boolean
)

@Immutable
data class InputControlsModel(
    val profiles: List<InputProfileItem>,
    val selectedProfileId: Int,
    val opacityPercent: Int,
    val controllers: List<InputControllerItem>,
    val controlsStyle: Int = 0,
    val idleFadeEnabled: Boolean = true,
    val slideAcrossEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true
)

@Stable
interface InputControlsCallbacks {
    fun onProfileSelected(profileId: Int)
    fun onOpacityChanged(percent: Int)
    fun onControlsStyleChanged(style: Int)
    fun onIdleFadeChanged(enabled: Boolean)
    fun onSlideAcrossChanged(enabled: Boolean)
    fun onHapticsChanged(enabled: Boolean)
    fun onAddProfile()
    fun onEditProfile()
    fun onDuplicateProfile()
    fun onRemoveProfile()
    fun onImportProfile()
    fun onExportProfile()
    fun onOpenEditor()
    fun onOpenController(index: Int)
    fun onRemoveController(index: Int)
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
    val selectedName = model.profiles.firstOrNull { it.id == model.selectedProfileId }?.name
        ?: uiStr(R.string.ui_select_profile)
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val activity = LocalContext.current as? MainActivity
    val editOnlyMode = activity?.isEditInputControlsMode() == true

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PrismAtelierStudioHeader(
            activity = activity,
            selectedDestination = R.id.main_menu_input_controls,
            backTitle = if (editOnlyMode) uiStr(R.string.input_controls) else null,
            onBack = if (editOnlyMode) { { activity?.onBackPressed() } } else null
        )

        if (landscape) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_profile)) }
                    item { ProfileGroupCard(model, selectedName, callbacks) }
                    item { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_visuals)) }
                    item { VisualsAndHapticsGroupCard(model, callbacks) }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item { AtelierSectionEyebrow(uiStr(R.string.ui_external_controllers)) }
                    item { ExternalControllersGroupCard(model.controllers, callbacks) }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item("profile-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_profile)) }
                item("profile-group") { ProfileGroupCard(model, selectedName, callbacks) }
                item("visuals-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.prism_controls_section_visuals)) }
                item("visuals-group") { VisualsAndHapticsGroupCard(model, callbacks) }
                item("controllers-eyebrow") { AtelierSectionEyebrow(uiStr(R.string.ui_external_controllers)) }
                item("controllers-group") { ExternalControllersGroupCard(model.controllers, callbacks) }
            }
        }
    }
}

@Composable
private fun ProfileGroupCard(
    model: InputControlsModel,
    selectedName: String,
    callbacks: InputControlsCallbacks
) {
    var expanded by remember { mutableStateOf(false) }

    AtelierGroupCard {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierIconBadge(icon = Icons.Outlined.SportsEsports)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = selectedName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = uiStr(R.string.prism_controls_profile_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(0.84f)
            ) {
                DropdownMenuItem(
                    text = { Text(uiStr(R.string.ui_select_profile)) },
                    onClick = { expanded = false; callbacks.onProfileSelected(0) }
                )
                model.profiles.forEach { profile ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                profile.name,
                                fontWeight = if (profile.id == model.selectedProfileId) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (profile.id == model.selectedProfileId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        onClick = { expanded = false; callbacks.onProfileSelected(profile.id) }
                    )
                }
            }
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        // Harmonized inline profile actions (replaces cluttered bordered circles & OutlinedButtons)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            InlineProfileAction(Icons.Outlined.Add, uiStr(R.string.prism_controls_act_new), false, Modifier.weight(1f), callbacks::onAddProfile)
            InlineProfileAction(Icons.Outlined.Edit, uiStr(R.string.prism_controls_act_rename), false, Modifier.weight(1f), callbacks::onEditProfile)
            InlineProfileAction(Icons.Outlined.ContentCopy, uiStr(R.string.prism_controls_act_copy), false, Modifier.weight(1f), callbacks::onDuplicateProfile)
            InlineProfileAction(Icons.Outlined.FileDownload, uiStr(R.string.prism_controls_act_import), false, Modifier.weight(1f), callbacks::onImportProfile)
            InlineProfileAction(Icons.Outlined.FileUpload, uiStr(R.string.prism_controls_act_export), false, Modifier.weight(1f), callbacks::onExportProfile)
            InlineProfileAction(Icons.Outlined.DeleteOutline, uiStr(R.string.prism_controls_act_delete), true, Modifier.weight(1f), callbacks::onRemoveProfile)
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        // Refined Champagne Atelier primary button
        Box(Modifier.fillMaxWidth().padding(12.dp)) {
            Surface(
                onClick = callbacks::onOpenEditor,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        uiStr(R.string.controls_editor),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineProfileAction(
    icon: ImageVector,
    label: String,
    destructive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val iconColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val textColor = if (destructive) MaterialTheme.colorScheme.error.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = iconColor, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VisualsAndHapticsGroupCard(
    model: InputControlsModel,
    callbacks: InputControlsCallbacks
) {
    val styles = listOf(
        0 to uiStr(R.string.prism_controls_style_glass),
        1 to uiStr(R.string.prism_controls_style_minimal),
        2 to uiStr(R.string.prism_controls_style_classic)
    )
    var opacity by remember(model.opacityPercent) { mutableFloatStateOf(model.opacityPercent.toFloat()) }

    AtelierGroupCard {
        // Skin selector reusing Floating Silk Pills finish
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    uiStr(R.string.prism_controls_style_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    styles.firstOrNull { it.first == model.controlsStyle }?.second.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(10.dp))
            AtelierSilkSegmentedPills(
                options = styles,
                selected = model.controlsStyle,
                onSelect = callbacks::onControlsStyleChanged
            )
        }

        AtelierHairlineDivider(insetStart = 16.dp)

        // Opacity Slider
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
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
            subtitle = uiStr(R.string.prism_controls_idle_fade_desc),
            checked = model.idleFadeEnabled,
            onCheckedChange = callbacks::onIdleFadeChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_controls_slide_across),
            subtitle = uiStr(R.string.prism_controls_slide_across_desc),
            checked = model.slideAcrossEnabled,
            onCheckedChange = callbacks::onSlideAcrossChanged
        )
        AtelierHairlineDivider(insetStart = 16.dp)
        AtelierControlToggleRow(
            title = uiStr(R.string.prism_controls_haptics_title),
            subtitle = uiStr(R.string.prism_controls_haptics_desc),
            checked = model.hapticsEnabled,
            onCheckedChange = callbacks::onHapticsChanged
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AtelierSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ExternalControllersGroupCard(
    controllers: List<InputControllerItem>,
    callbacks: InputControlsCallbacks
) {
    AtelierGroupCard {
        if (controllers.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierIconBadge(icon = Icons.Outlined.Gamepad, active = false)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        uiStr(R.string.ui_no_controllers_connected),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        uiStr(R.string.prism_controls_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            controllers.forEachIndexed { idx, controller ->
                if (idx > 0) AtelierHairlineDivider(insetStart = 65.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { callbacks.onOpenController(controller.index) }
                        .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AtelierIconBadge(icon = Icons.Outlined.Gamepad, active = controller.connected)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            controller.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            uiStr(R.string.ui_1_s_bindings, controller.bindings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (controller.bindings > 0) {
                        IconButton(onClick = { callbacks.onRemoveController(controller.index) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = uiStr(R.string.ui_remove_controller),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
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
