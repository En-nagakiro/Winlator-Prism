package com.winlator.cmod.ui

import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.Spinner
import android.widget.TextView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.winlator.cmod.R
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.ui.theme.*
import com.winlator.cmod.widget.SeekBar as LegacySlider

// WinLite's unified rail/panel presentation, adapted to Ludashi's existing rendering,
// HUD and input bindings. The native binding tree stays attached but hidden, so backend
// listeners and their autosave/renderer-specific visibility remain authoritative.
// Runtime diagnostics use a bounded background probe; renderer bindings stay authoritative.
class ModernSidebarController internal constructor(internal val activity: XServerDisplayActivity, private val root: ViewGroup) {
    internal var selected by mutableIntStateOf(R.id.LLSubInput)
    internal var revision by mutableIntStateOf(0)
    internal var paused by mutableStateOf(false)
    internal var opened by mutableStateOf(false)
    internal val advancedExpanded = mutableStateMapOf<Int, Boolean>()
    internal val panelRoots = listOf(R.id.LLSubInput, R.id.LLSubGraphics, R.id.LLSubScreen, R.id.LLSubFPS, R.id.LLSubTaskManager)
        .associateWith { activity.findViewById<View>(it) }
    // Coalesce control updates into one UI snapshot after the legacy widgets
    // have applied their dependent visibility/selection changes.
    private var refreshPosted = false
    internal fun refresh() {
        if (refreshPosted) return
        refreshPosted = true
        root.post {
            refreshPosted = false
            revision++
        }
    }
    internal fun select(panel: Int) {
        selected = panel
        val button = when (panel) {
            R.id.LLSubGraphics -> R.id.BTItemGraphics
            R.id.LLSubScreen -> R.id.BTItemScreen
            R.id.LLSubInput -> R.id.BTItemInput
            R.id.LLSubTaskManager -> R.id.BTItemTaskManager
            else -> R.id.BTItemFPS
        }
        activity.findViewById<View>(button)?.performClick()
        if (opened && panel == R.id.LLSubGraphics) activity.requestSidebarRuntimeStatus()
        else activity.cancelSidebarRuntimeStatus()
        refresh()
    }
    fun onRuntimeStatusChanged() { revision++ }
    fun onLocaleChanged() { revision++ }
    fun onClosed() { opened = false; activity.cancelSidebarRuntimeStatus() }
    fun onOpened(isPaused: Boolean) { opened = true; paused = isPaused; select(selected) }
    internal fun pause() { activity.findViewById<View>(R.id.BTItemPause)?.performClick(); paused = !paused }
    internal fun exit() { activity.findViewById<View>(R.id.BTItemExit)?.performClick() }
}

object ModernSidebarHost {
    @JvmStatic fun attach(activity: XServerDisplayActivity): ModernSidebarController? {
        val root = activity.findViewById<ViewGroup>(R.id.IngameSidebarRoot) ?: return null
        val controller = ModernSidebarController(activity, root)
        // Hide the complete old presentation, rather than toggling individual descendants.
        // All its IDs/listeners remain available to the Activity and binding helpers.
        for (i in 0 until root.childCount) root.getChildAt(i).visibility = View.GONE
        val host = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { WinZOverlayTheme { Sidebar(controller) } }
        }
        root.addView(host, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return controller
    }
}

private data class Section(val id: Int, val icon: Int, val label: Int)
private val sections = listOf(
    Section(R.id.LLSubInput, R.drawable.icon_mouse, R.string.ui_input),
    Section(R.id.LLSubGraphics, R.drawable.ic_sidebar_gpu, R.string.ui_rendering),
    Section(R.id.LLSubScreen, R.drawable.ic_sidebar_effects, R.string.ui_screen),
    Section(R.id.LLSubFPS, R.drawable.ic_sidebar_performance, R.string.ui_hud),
    Section(R.id.LLSubTaskManager, R.drawable.ic_sidebar_task_manager, R.string.ui_task_manager)
)

@Composable
private fun Sidebar(state: ModernSidebarController) {
    Surface(Modifier.fillMaxSize().padding(start = 6.dp, top = 10.dp, end = 10.dp, bottom = 10.dp).pointerInput(Unit) { },
        shape = WinZShapes.ExtraLarge, color = MaterialTheme.colorScheme.surface, border = BorderStroke(0.5.dp, hairlineColor()), shadowElevation = 8.dp) {
        Row(Modifier.fillMaxSize()) {
            // Two independent tap buttons are always reachable; on short screens the rail scrolls.
            BoxWithConstraints(Modifier.width(58.dp).fillMaxHeight()) {
            val cellSize = minOf(44.dp, (maxHeight - 45.dp) / 7).coerceAtLeast(36.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 5.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sections.forEach { section ->
                    RailButton(state.selected == section.id, { state.select(section.id) }, cellSize) {
                        Icon(painterResource(section.icon), stringResource(section.label), Modifier.size(23.dp))
                    }
                }
                if (com.winlator.cmod.steam.SteamSocial.enabled(state.activity)) RailButton(state.selected == -310, { state.selected = -310 }, cellSize) {
                    Icon(Icons.Outlined.People, stringResource(R.string.steam_friends))
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = dividerColor())
                RailButton(false, state::pause, cellSize) {
                    Icon(if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, stringResource(if (state.paused) R.string.ui_resume else R.string.ui_pause))
                }
                RailButton(false, state::exit, cellSize) { Icon(Icons.Outlined.PowerSettingsNew, stringResource(R.string.ui_exit), tint = MaterialTheme.colorScheme.error) }
            }
            }
            VerticalDivider(color = dividerColor())
            // Compose only the selected panel. Previously all five panels were
            // laid out simultaneously behind transparent graphics layers, even
            // though the legacy sidebar rendered just one visible ViewGroup.
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val panel = state.selected
                val section = sections.firstOrNull { it.id == panel } ?: sections[3]
                val source = state.panelRoots[panel]
                Column(
                    Modifier.fillMaxSize()
                        .then(if (panel == R.id.LLSubTaskManager || panel == -310) Modifier
                              else Modifier.verticalScroll(rememberScrollState()))
                        .padding(if (panel == R.id.LLSubFPS) 10.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val revision = state.revision
                    if (panel == -310) { if (state.opened) com.winlator.cmod.steam.SteamFriendsScreen() } else if (panel == R.id.LLSubTaskManager && source != null) {
                        TaskManagerPanel(source, true)
                    } else {
                        Text(stringResource(section.label),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold)
                        if (panel == R.id.LLSubGraphics) {
                            RuntimeStatusCard(state.activity.sidebarRuntimeStatusRows)
                            if (state.activity.isShortcutSession) {
                                OutlinedButton(
                                    onClick = { state.activity.triggerSidebarCrashRescue() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = WinZShapes.Medium
                                ) {
                                    Text(uiStr(R.string.prism_sidebar_rescue_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (panel == R.id.LLSubScreen) FullscreenModeSelector(state)
                        if (panel == R.id.LLSubInput) PrismPointerModeCard(state)
                        if (source is ViewGroup) {
                            val hasAdvancedDrawer = panel == R.id.LLSubInput || panel == R.id.LLSubGraphics || panel == R.id.LLSubFPS
                            LegacyFields(
                                group = source,
                                revision = revision,
                                active = true,
                                refresh = state::refresh,
                                heading = stringResource(section.label),
                                sidebar = if (panel == R.id.LLSubInput) state else null,
                                panelId = panel,
                                filterMode = if (hasAdvancedDrawer) 1 else 0
                            )
                            if (hasAdvancedDrawer) {
                                val expanded = state.advancedExpanded[panel] == true
                                PrismSidebarAdvancedToggle(
                                    label = uiStr(if (expanded) R.string.prism_sidebar_more_collapse else R.string.prism_sidebar_more_expand),
                                    expanded = expanded
                                ) { state.advancedExpanded[panel] = !expanded }
                                if (expanded) {
                                    if (panel == R.id.LLSubInput && state.activity.sidebarPointerMode == com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH) {
                                        Surface(shape = WinZShapes.Medium, color = MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(0.5.dp, hairlineColor())) {
                                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                PrismSidebarInlineToggle(
                                                    label = uiStr(R.string.prism_touch_long_press_rclick),
                                                    checked = state.activity.isTouchLongPressRightClickEnabled
                                                ) { state.activity.setTouchLongPressRightClickEnabled(it); state.refresh() }
                                                PrismSidebarInlineToggle(
                                                    label = uiStr(R.string.prism_touch_visual_ripple),
                                                    checked = state.activity.isTouchVisualRippleEnabled
                                                ) { state.activity.setTouchVisualRippleEnabled(it); state.refresh() }
                                            }
                                        }
                                    }
                                    LegacyFields(
                                        group = source,
                                        revision = revision,
                                        active = true,
                                        refresh = state::refresh,
                                        heading = stringResource(section.label),
                                        sidebar = if (panel == R.id.LLSubInput) state else null,
                                        panelId = panel,
                                        filterMode = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailButton(selected: Boolean, click: () -> Unit, cellSize: androidx.compose.ui.unit.Dp, icon: @Composable () -> Unit) {
    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, WinZMotion.standard(150), label = "railSelection")
    Surface(click, Modifier.size(cellSize), shape = WinZShapes.Medium,
        color = fill,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) {
        Box(contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
internal fun TaskManagerPanel(view: View, active: Boolean) {
    NativeBlock(view, active, Modifier.fillMaxSize())
}

@Composable
private fun NativeBlock(view: View, active: Boolean, modifier: Modifier = Modifier.fillMaxWidth()) {
    AndroidView(factory = {
        (view.parent as? ViewGroup)?.let { parent ->
            val index = parent.indexOfChild(view)
            val marker = View(view.context).apply { tag = view }
            parent.removeView(view)
            parent.addView(marker, index, ViewGroup.LayoutParams(0, 0))
        }
        view.visibility = View.VISIBLE
        view
    }, update = {
        it.importantForAccessibility = if (active) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        (it as? ViewGroup)?.descendantFocusability = if (active) ViewGroup.FOCUS_AFTER_DESCENDANTS else ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if (!active) it.clearFocus()
    }, modifier = modifier)
}

private fun labelOf(view: View): String {
    if (view is TextView && view.text.isNotBlank()) return view.text.toString()
    if (view is ViewGroup) for (i in 0 until view.childCount) {
        val text = labelOf(view.getChildAt(i))
        if (text.isNotBlank()) return text
    }
    return view.contentDescription?.toString().orEmpty()
}

private fun containsAnyId(view: View, ids: Set<Int>): Boolean {
    if (view.id != View.NO_ID && view.id in ids) return true
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            if (containsAnyId(view.getChildAt(i), ids)) return true
        }
    }
    return false
}

private val SIDEBAR_INPUT_ADVANCED_IDS = setOf(
    R.id.SPControlsStyle, R.id.SBControlsOpacity,
    R.id.SWShowTouchscreenControls, R.id.SWControlsIdleFade,
    R.id.SWControlsSlideAcross, R.id.SWEnableTouchscreenTimeout,
    R.id.SWEnableTouchscreenHaptics, R.id.SWHideCursor,
    R.id.SWDisableMouse, R.id.BTSubVibration
)

private val SIDEBAR_GRAPHICS_ADVANCED_IDS = setOf(
    R.id.LLStandardOptions, R.id.SWEnableFSR, R.id.SPUpscalerMode, R.id.SBSharpness,
    R.id.LLPostFXOptions, R.id.SPPostFXMode, R.id.SPColorMode,
    R.id.LLSubReshade, R.id.SPReshadeEffect, R.id.SBReshadeStrength, R.id.BTSaveGraphicsPreset
)

private val SIDEBAR_HUD_ADVANCED_IDS = setOf(
    R.id.LLHudStyleRow, R.id.SPHudStyle, R.id.LLModernHudOptions,
    R.id.SBHudScale, R.id.SBHudAlpha
)

private fun isSidebarAdvancedView(panelId: Int, view: View): Boolean {
    val ids = when (panelId) {
        R.id.LLSubInput -> SIDEBAR_INPUT_ADVANCED_IDS
        R.id.LLSubGraphics -> SIDEBAR_GRAPHICS_ADVANCED_IDS
        R.id.LLSubFPS -> SIDEBAR_HUD_ADVANCED_IDS
        else -> return false
    }
    if (view.id != View.NO_ID && view.id in ids) return true
    if (view is ViewGroup) {
        // Container holding ONLY advanced items (e.g. LLSidebarInputControls holds both primary spinner & advanced switches,
        // so recurse into mixed containers and classify individual leaves/cards instead).
        if (view.id == R.id.LLSidebarInputControls) return false
        if (panelId == R.id.LLSubInput && containsAnyId(view, setOf(R.id.SPInputControlsProfile, R.id.BTQuickEditControls, R.id.BTSubKeyboard))) return false
        if (panelId == R.id.LLSubGraphics && containsAnyId(view, setOf(R.id.SPNativeFPS, R.id.LLFrameGenOptions, R.id.SWEnableFrameGen))) return false
        if (panelId == R.id.LLSubFPS && containsAnyId(view, setOf(R.id.SWHudMaster, R.id.BTPerformanceReport, R.id.BTResetHud, R.id.BTItemLogs))) return false
        if (containsAnyId(view, ids)) return true
    }
    if (view is TextView && view.id == View.NO_ID) {
        val t = view.text?.toString()?.trim().orEmpty()
        if (panelId == R.id.LLSubGraphics && (t.contains("画质") || t.contains("增强") || t.contains("ReShade", true) || t.contains("Preset", true) || t.contains("预设") || t.contains("Enhancement", true) || t.contains("Appearance", true))) return true
        if (panelId == R.id.LLSubFPS && (t.contains("外观") || t.contains("Appearance", true) || t.contains("缩放") || t.contains("透明"))) return true
    }
    return false
}

@Composable
private fun PrismSidebarAdvancedToggle(label: String, expanded: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = WinZShapes.Medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(0.5.dp, hairlineColor()),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (expanded) "▴" else "▾", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LegacyFields(group: ViewGroup, revision: Int, active: Boolean, refresh: () -> Unit, heading: String,
                         sidebar: ModernSidebarController? = null, panelId: Int = 0, filterMode: Int = 0) {
    // Accessing revision re-reads the existing bindings after an action, without reinitializing
    // the controls or triggering their listeners during composition.
    @Suppress("UNUSED_VARIABLE") val snapshot = revision
    for (i in 0 until group.childCount) {
        val view = group.getChildAt(i)
        if (view.visibility != View.VISIBLE) continue
        if (view is TextView && view.id == View.NO_ID &&
            listOf(heading, uiStr(R.string.ui_rendering), uiStr(R.string.ui_display_and_effects), uiStr(R.string.sidebar_controls), "HUD")
                .any { view.text.toString().trim().equals(it, ignoreCase = true) }) continue
        if (view.id == R.id.BTItemToggleFullscreen || view.id == R.id.BTItemSoftStretch || view.id == R.id.SWRelativeMouse) continue
        // Display modes and pointer modes are represented by unified segmented selectors.
        val isMixedContainer = view is ViewGroup && view.tag != "winz-hud-options-v2" && view.tag !is FpsLimiterControl && view !is FpsLimiterControl && !view.hasOnClickListeners() && !isSidebarAdvancedView(panelId, view)
        if (filterMode == 1 && isSidebarAdvancedView(panelId, view)) continue
        if (filterMode == 2 && !isMixedContainer && !isSidebarAdvancedView(panelId, view)) continue
        when {
            view.tag == "winz-hud-options-v2" && view is ViewGroup -> HudCheckboxGrid(view, revision, refresh)
            view.tag is FpsLimiterControl -> NativeBlock(view.tag as View, active)
            view is FpsLimiterControl -> NativeBlock(view, active)
            view is CompoundButton -> {
                Surface(shape = WinZShapes.Medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(view.text.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(view.isChecked, { view.isChecked = it; refresh() }, enabled = view.isEnabled)
                    }
                }
            }
            view is Spinner -> {
                val adapter = view.adapter
                if (adapter != null && adapter.count > 0) {
                    var expanded by remember(view) { mutableStateOf(false) }
                    val options = (0 until adapter.count).map { adapter.getItem(it).toString() }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton({ expanded = true }, Modifier.fillMaxWidth(), shape = WinZShapes.Small, enabled = view.isEnabled) {
                                Text(options.getOrElse(view.selectedItemPosition) { options.first() }, Modifier.weight(1f))
                                Icon(Icons.Outlined.KeyboardArrowDown, null)
                            }
                            DropdownMenu(expanded, { expanded = false }) {
                                options.forEachIndexed { index, text ->
                                    DropdownMenuItem(text = { Text(text) }, onClick = {
                                        expanded = false
                                        if (index != view.selectedItemPosition) {
                                            view.setSelection(index, false)
                                            // A hidden Spinner never lays itself out, so dispatch its real binding
                                            // explicitly. The binding remains responsible for saving and applying.
                                            view.onItemSelectedListener?.onItemSelected(view, null, index, adapter.getItemId(index))
                                            refresh()
                                        }
                                    })
                                }
                            }
                        }
                        if (view.id == R.id.SPInputControlsProfile) {
                            val edit = sidebar?.activity?.findViewById<View>(R.id.BTInputControlsSettings)
                            IconButton(enabled = edit?.isEnabled == true, onClick = { edit?.performClick(); refresh() }) {
                                Icon(Icons.Outlined.Settings, uiStr(R.string.controls_editor))
                            }
                        }
                    }
                }
            }
            view is LegacySlider -> {
                var value by remember(view, revision) { mutableFloatStateOf(view.value) }
                Slider(value.coerceIn(view.minValue, view.maxValue), {
                    value = it; view.value = it
                    view.onValueChangeListener?.onValueChangeListener(view, view.value, false)
                }, onValueChangeFinished = {
                    view.onValueChangeListener?.onValueChangeListener(view, view.value, true); refresh()
                }, valueRange = view.minValue..view.maxValue, enabled = view.isEnabled)
            }
            view is android.widget.SeekBar -> {
                var value by remember(view, revision) { mutableFloatStateOf(view.progress.toFloat()) }
                Slider(value, { value = it; view.progress = it.toInt() }, onValueChangeFinished = refresh,
                    valueRange = 0f..view.max.toFloat().coerceAtLeast(1f), enabled = view.isEnabled)
            }
            view.hasOnClickListeners() -> {
                val label = labelOf(view)
                if (label.isNotBlank()) OutlinedButton({ view.performClick(); refresh() }, Modifier.fillMaxWidth(), shape = WinZShapes.Medium, enabled = view.isEnabled) { Text(label) }
            }
            view is TextView -> if (view.text.isNotBlank()) Text(view.text.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            view is ViewGroup -> LegacyFields(view, revision, active, refresh, heading, sidebar, panelId, if (isSidebarAdvancedView(panelId, view)) 0 else filterMode)
        }
    }
}

// Keep all display modes in one selector; native X++ currently supports Fit and Stretch.
@Composable
private fun FullscreenModeSelector(state: ModernSidebarController) {
    val mode = remember(state.revision) { state.activity.sidebarDisplayMode }
    val entries = listOf(
        0 to uiStr(R.string.sidebar_fit),
        1 to uiStr(R.string.sidebar_stretch),
        2 to uiStr(R.string.sidebar_soft_stretch)
    )
    Surface(
        shape = WinZShapes.Medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, hairlineColor())
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(uiStr(R.string.ui_display_mode), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                entries.forEach { (selectedMode, label) ->
                    val selected = mode == selectedMode
                    val enabled = selectedMode != 2 || state.activity.isSidebarSoftStretchSupported
                    Surface(
                        onClick = { state.activity.setSidebarDisplayMode(selectedMode); state.refresh() },
                        enabled = enabled,
                        modifier = Modifier.weight(1f).height(34.dp),
                        shape = WinZShapes.Small,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            if (selected) 1.dp else 0.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else hairlineColor()
                        )
                    ) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = when {
                                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    selected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrismPointerModeCard(state: ModernSidebarController) {
    @Suppress("UNUSED_VARIABLE") val snap = state.revision
    val mode = state.activity.sidebarPointerMode
    val entries = listOf(
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH to uiStr(R.string.prism_touch_mode_direct),
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_TOUCHPAD to uiStr(R.string.prism_touch_mode_trackpad),
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_RELATIVE_MOUSE to uiStr(R.string.prism_touch_mode_relative)
    )
    Surface(shape = WinZShapes.Medium, color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, hairlineColor())) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(uiStr(R.string.prism_touch_mode_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                entries.forEach { (modeId, label) ->
                    val selected = mode == modeId
                    Surface(
                        onClick = { state.activity.setSidebarPointerMode(modeId); state.refresh() },
                        modifier = Modifier.weight(1f).height(34.dp),
                        shape = WinZShapes.Small,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            if (selected) 1.dp else 0.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else hairlineColor()
                        )
                    ) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            if (mode == com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH) {
                HorizontalDivider(color = dividerColor())
                PrismSidebarInlineToggle(
                    label = uiStr(R.string.prism_touch_assist_pill),
                    checked = state.activity.isTouchAssistPillEnabled
                ) { state.activity.setTouchAssistPillEnabled(it); state.refresh() }
                Text(
                    uiStr(R.string.prism_touch_gesture_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun PrismSidebarInlineToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 38.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Box(Modifier.width(42.dp), contentAlignment = Alignment.Center) {
            Switch(checked, null, Modifier.graphicsLayer { scaleX = .75f; scaleY = .75f })
        }
    }
}

@Composable
private fun RuntimeStatusCard(rows: Array<out Array<out String>>) {
    Surface(shape = WinZShapes.Medium, color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, hairlineColor())) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(uiStr(R.string.ui_runtime_status), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row[0], Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(row[1], Modifier.weight(1.6f), style = MaterialTheme.typography.bodySmall,
                        color = when (row[2]) {
                            "active" -> Color(0xFF81C995)
                            "warning" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        })
                }
            }
        }
    }
}

/** Compact metric grid: the full cell is the tap target, not an oversized checkbox. */
@Composable
private fun HudCheckboxGrid(group: ViewGroup, revision: Int, refresh: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val snapshot = revision
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            for (i in 0 until group.childCount) {
                val row = group.getChildAt(i)
                if (row is android.widget.Switch) {
                    HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 6.dp), color = dividerColor())
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .toggleable(row.isChecked, role = Role.Switch, onValueChange = {
                            row.isChecked = it; refresh()
                        }), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.text.toString(), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        // Scale only the track; the enclosing row remains an easy tap target.
                        Box(Modifier.width(42.dp), contentAlignment = Alignment.Center) {
                            Switch(row.isChecked, null, Modifier.graphicsLayer { scaleX = .75f; scaleY = .75f })
                        }
                    }
                } else {
                    val fields = if (row is ViewGroup)
                        (0 until row.childCount).map { row.getChildAt(it) }
                    else listOf(row)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fields.filterIsInstance<android.widget.CheckBox>().forEach { field ->
                            HudMetricCell(field, field.isChecked, Modifier.weight(1f), refresh)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudMetricCell(field: android.widget.CheckBox, checked: Boolean, modifier: Modifier, refresh: () -> Unit) {
    Row(modifier.heightIn(min = 44.dp)
        .toggleable(checked, enabled = field.isEnabled, role = Role.Checkbox,
            onValueChange = { field.isChecked = it; refresh() }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Checkbox(checked, null, Modifier.size(20.dp), enabled = field.isEnabled,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.onSurface,
                checkmarkColor = MaterialTheme.colorScheme.surface,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant))
        Text(field.text.toString(), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            softWrap = field.text.contains(' '), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
