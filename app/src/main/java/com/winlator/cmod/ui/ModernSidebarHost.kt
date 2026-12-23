package com.winlator.cmod.ui

import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.Spinner
import android.widget.TextView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.winlator.cmod.R
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot
import com.winlator.cmod.ui.report.computeFpsScale
import com.winlator.cmod.ui.theme.IngameSidebarThemeLayout
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.PrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.theme.performPrismTick
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.widget.WinlatorHUD
import com.winlator.cmod.widget.SeekBar as LegacySlider
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Unified floating smoked-acrylic in-game cockpit sidebar.
// The native binding tree stays attached (GONE) so backend listeners remain authoritative.
class ModernSidebarController internal constructor(internal val activity: XServerDisplayActivity, private val root: ViewGroup) {
    internal var selected by mutableIntStateOf(R.id.LLSubInput)
    internal var revision by mutableIntStateOf(0)
    internal var paused by mutableStateOf(false)
    internal var opened by mutableStateOf(false)
    internal var liveTelemetry by mutableStateOf(PrismLiveTelemetrySnapshot())
    internal val advancedExpanded = mutableStateMapOf<Int, Boolean>()
    internal val panelRoots = listOf(R.id.LLSubInput, R.id.LLSubGraphics, R.id.LLSubScreen, R.id.LLSubFPS, R.id.LLSubTaskManager)
        .associateWith { activity.findViewById<View>(it) }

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
    fun onOpened(isPaused: Boolean) {
        opened = true
        paused = isPaused
        liveTelemetry = activity.sidebarLiveTelemetrySnapshot
        select(selected)
    }

    internal fun pause() { activity.findViewById<View>(R.id.BTItemPause)?.performClick(); paused = !paused }
    internal fun exit() { activity.findViewById<View>(R.id.BTItemExit)?.performClick() }
}

object ModernSidebarHost {
    @JvmStatic
    fun attach(activity: XServerDisplayActivity): ModernSidebarController? {
        val root = activity.findViewById<ViewGroup>(R.id.IngameSidebarRoot) ?: return null
        // Unlock true floating island: clear BOTH opaque XML container backgrounds & rectangular drawer shadow!
        activity.findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.DrawerLayout)?.apply {
            setDrawerElevation(0f)
            setScrimColor(0x5A000000)
        }
        activity.findViewById<View>(R.id.SidebarScrollView)?.apply {
            background = null
            setBackgroundColor(AndroidColor.TRANSPARENT)
        }
        applyAdaptiveDrawerWidth(activity)
        if (root is IngameSidebarThemeLayout) {
            root.enableFloatingTransparentSurface()
        } else {
            root.background = null
            root.setBackgroundColor(AndroidColor.TRANSPARENT)
        }

        val controller = ModernSidebarController(activity, root)
        // Hide the complete old presentation while keeping its IDs & listeners authoritative.
        for (i in 0 until root.childCount) root.getChildAt(i).visibility = View.GONE
        val host = ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { WinZOverlayTheme { Sidebar(controller) } }
        }
        root.addView(host, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return controller
    }

    @JvmStatic
    fun applyAdaptiveDrawerWidth(activity: XServerDisplayActivity) {
        val drawerPane = activity.findViewById<View>(R.id.SidebarScrollView) ?: return
        val cfg = activity.resources.configuration
        val widthDp = PrismEdgeLayout.sidebarDrawerWidthDp(cfg.screenWidthDp)
        val widthPx = (widthDp * activity.resources.displayMetrics.density).roundToInt()
        val lp = drawerPane.layoutParams
        if (lp != null && lp.width != widthPx) {
            lp.width = widthPx
            drawerPane.layoutParams = lp
        }
    }
}

internal enum class SidebarHeaderMode {
    FULL_COCKPIT,
    SLIM_TELEMETRY,
    NONE
}

internal fun resolveSidebarHeaderMode(panelId: Int): SidebarHeaderMode = when (panelId) {
    R.id.LLSubInput -> SidebarHeaderMode.FULL_COCKPIT
    R.id.LLSubGraphics,
    R.id.LLSubScreen,
    R.id.LLSubFPS -> SidebarHeaderMode.SLIM_TELEMETRY
    R.id.LLSubTaskManager -> SidebarHeaderMode.NONE
    else -> SidebarHeaderMode.NONE
}

internal const val CAMERA_SENSITIVITY_MIN = 0.3f
internal const val CAMERA_SENSITIVITY_MAX = 2.5f
internal const val CAMERA_SENSITIVITY_DEFAULT = 1.0f

internal fun normalizeCameraSensitivity(raw: Float): Float {
    if (!raw.isFinite()) return CAMERA_SENSITIVITY_DEFAULT
    val clamped = raw.coerceIn(CAMERA_SENSITIVITY_MIN, CAMERA_SENSITIVITY_MAX)
    return ((clamped * 10f).roundToInt() / 10f).coerceIn(CAMERA_SENSITIVITY_MIN, CAMERA_SENSITIVITY_MAX)
}

internal fun formatCameraSensitivity(value: Float): String {
    val normalized = normalizeCameraSensitivity(value)
    return String.format(Locale.US, "%.1f×", normalized)
}

internal fun isDefaultCameraSensitivity(value: Float): Boolean =
    abs(normalizeCameraSensitivity(value) - CAMERA_SENSITIVITY_DEFAULT) < 0.01f

internal fun formatCockpitFpsHeadline(snapshot: PrismLiveTelemetrySnapshot): String {
    val fps = if (snapshot.fgActive) snapshot.currentOutputFps else max(snapshot.currentOutputFps, snapshot.currentNativeFps)
    return if (fps >= 1.5f) "${fps.roundToInt()} FPS" else "-- FPS"
}

internal fun formatCockpitPowerTemp(snapshot: PrismLiveTelemetrySnapshot): String {
    val power = if (snapshot.powerW > 0.2f) String.format(Locale.US, "%.1f W", snapshot.powerW) else "-- W"
    val temp = if (snapshot.tempC > 15f) "${snapshot.tempC.roundToInt()}°C" else "--°C"
    return "$power · $temp"
}

internal fun formatCockpitSlimPowerTemp(snapshot: PrismLiveTelemetrySnapshot): String {
    val power = if (snapshot.powerW > 0.2f) String.format(Locale.US, "%.1fW", snapshot.powerW) else "--W"
    val temp = if (snapshot.tempC > 15f) "${snapshot.tempC.roundToInt()}°C" else "--°C"
    return "$power · $temp"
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
    // Poll live 15–18s telemetry at 1Hz ONLY while drawer is open — zero overhead when closed!
    // Also detect external mutations to authoritative legacy switches so quick tiles stay 100% synced.
    LaunchedEffect(state.opened) {
        if (!state.opened) return@LaunchedEffect
        var lastSyncSig = -1
        while (isActive && state.opened) {
            state.liveTelemetry = state.activity.sidebarLiveTelemetrySnapshot
            val swFg = state.activity.findViewById<CompoundButton>(R.id.SWEnableFrameGen)
            val swHud = state.activity.findViewById<CompoundButton>(R.id.SWHudMaster)
            val isLsfgEngine = state.activity.sidebarFrameGenerationEngine.equals("lsfg", ignoreCase = true)
            val sig = (if (swFg?.isChecked == true) 1 else 0) or
                ((if (swFg?.isEnabled == true) 1 else 0) shl 1) or
                ((if (swHud?.isChecked == true) 1 else 0) shl 2) or
                ((if (swHud?.isEnabled == true) 1 else 0) shl 3) or
                (state.activity.sidebarPointerMode shl 4) or
                ((if (isLsfgEngine) 1 else 0) shl 8)
            if (lastSyncSig != -1 && sig != lastSyncSig) {
                state.revision++
            }
            lastSyncSig = sig
            delay(1000L)
        }
    }

    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val floatingAcrylic = tokens.sidebarAcrylicBg
    val floatingBorder = tokens.sidebarBorderColor

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 8.dp, top = 10.dp, end = 10.dp, bottom = 10.dp)
            .pointerInput(Unit) { }
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 24.dp),
        shape = RoundedCornerShape(24.dp),
        color = floatingAcrylic,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (tokens.isProTitanium) 0.5.dp else 0.75.dp, floatingBorder),
        shadowElevation = if (isLight) 10.dp else 6.dp,
        tonalElevation = 0.dp
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compactDrawer = maxWidth < 290.dp
            val railWidth = if (compactDrawer) 48.dp else 56.dp
            Row(Modifier.fillMaxSize()) {
            // Left vertical navigation rail
            BoxWithConstraints(Modifier.width(railWidth).fillMaxHeight()) {
                val minCell = if (maxHeight < 340.dp) 30.dp else 35.dp
                val cellSize = minOf(if (compactDrawer) 38.dp else 42.dp, (maxHeight - 45.dp) / 7).coerceAtLeast(minCell)
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = if (compactDrawer) 4.dp else 5.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (maxHeight < 340.dp) 2.dp else 4.dp)
                ) {
                    sections.forEach { section ->
                        RailButton(state.selected == section.id, { state.select(section.id) }, cellSize, tokens) {
                            Icon(painterResource(section.icon), stringResource(section.label), Modifier.size(21.dp))
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = tokens.dividerColor)
                    RailButton(false, state::pause, cellSize, tokens) {
                        Icon(
                            if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            stringResource(if (state.paused) R.string.ui_resume else R.string.ui_pause)
                        )
                    }
                    RailButton(false, state::exit, cellSize, tokens) {
                        Icon(Icons.Outlined.PowerSettingsNew, stringResource(R.string.ui_exit), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            VerticalDivider(thickness = 0.5.dp, color = tokens.dividerColor)

            // Right content cockpit pane
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = state.selected,
                    transitionSpec = {
                        (fadeIn(WinZMotion.enter(190)) + slideInVertically(WinZMotion.springOffset()) { it / 28 })
                            .togetherWith(fadeOut(WinZMotion.exit(120)))
                    },
                    label = "sidebarPanelSwitch"
                ) { panel ->
                val section = sections.firstOrNull { it.id == panel } ?: sections[3]
                val source = state.panelRoots[panel]
                Column(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (panel == R.id.LLSubTaskManager) Modifier
                            else Modifier.verticalScroll(rememberScrollState())
                        )
                        .padding(if (panel == R.id.LLSubFPS) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    val revision = state.revision
                    if (panel == R.id.LLSubTaskManager && source != null) {
                        TaskManagerPanel(source, true)
                    } else {
                        // Adaptive header: full telemetry + 2x2 quick tiles on the first default Input tab,
                        // sleek ~38dp live telemetry strip on Rendering / Screen / Performance tabs.
                        when (resolveSidebarHeaderMode(panel)) {
                            SidebarHeaderMode.FULL_COCKPIT -> {
                                CockpitTelemetryCard(
                                    snapshot = state.liveTelemetry,
                                    tokens = tokens
                                )
                                CockpitQuickToggleRow(
                                    state = state,
                                    tokens = tokens
                                )
                            }
                            SidebarHeaderMode.SLIM_TELEMETRY -> {
                                CockpitSlimTelemetryBar(
                                    snapshot = state.liveTelemetry,
                                    tokens = tokens
                                )
                            }
                            SidebarHeaderMode.NONE -> Unit
                        }

                        Text(
                            text = stringResource(section.label),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        if (panel == R.id.LLSubGraphics) {
                            RuntimeStatusCard(state.activity.sidebarRuntimeStatusRows, tokens)
                            if (state.activity.isShortcutSession) {
                                OutlinedButton(
                                    onClick = { state.activity.triggerSidebarCrashRescue() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(13.dp),
                                    border = BorderStroke(0.6.dp, tokens.cardBorderColor),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = cockpitCardFill(tokens),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Text(uiStr(R.string.prism_sidebar_rescue_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (panel == R.id.LLSubScreen) FullscreenModeSelector(state, tokens)
                        if (panel == R.id.LLSubInput) {
                            InputSidebarPanel(state, tokens)
                        }
                        if (panel == R.id.LLSubFPS) {
                            HudSidebarPanel(state, tokens)
                        } else if (panel == R.id.LLSubGraphics && source is ViewGroup) {
                            GraphicsSidebarPanel(state, tokens)
                        } else if (source is ViewGroup && panel != R.id.LLSubInput) {
                            LegacyFields(
                                group = source,
                                revision = revision,
                                active = true,
                                refresh = state::refresh,
                                heading = stringResource(section.label),
                                sidebar = null,
                                panelId = panel,
                                filterMode = 0,
                                tokens = tokens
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
private fun cockpitCardFill(tokens: PrismVisualTokens): Color = when {
    tokens.isProTitanium && tokens.isLight -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    tokens.isProTitanium -> tokens.sidebarTileIdleBg.copy(alpha = 0.78f)
    tokens.isLight -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f)
}

/**
 * Ultra-compact ~38dp live telemetry strip shown on Rendering / Screen / Performance tabs:
 * live status dot + FPS readout (+ compact WFG multiplier if active) + inline 15s mini sparkline + Watts/Temp.
 */
@Composable
private fun CockpitSlimTelemetryBar(
    snapshot: PrismLiveTelemetrySnapshot,
    tokens: PrismVisualTokens
) {
    val accent = MaterialTheme.colorScheme.primary
    val spectralMid = tokens.prismSpectralColors.getOrElse(1) { accent }
    val headlineColor = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface else accent
    val liveDotColor = when {
        !snapshot.hasSamples -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        tokens.isProTitanium -> tokens.statusGreen
        else -> accent
    }
    val spectralBrush = remember(tokens) { prismSpectralBrush(tokens, alpha = 0.94f) }
    val subtleLine = tokens.dividerColor

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 12.dp),
        shape = RoundedCornerShape(12.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(
            if (tokens.isProTitanium) 0.5.dp else 0.6.dp,
            if (tokens.isProTitanium) tokens.cardBorderColor else accent.copy(alpha = if (tokens.isLight) 0.24f else 0.30f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(liveDotColor, CircleShape)
            )
            Text(
                text = formatCockpitFpsHeadline(snapshot),
                style = MaterialTheme.typography.labelMedium.technicalMonospace().copy(
                    fontSize = 12.sp,
                    letterSpacing = (-0.3).sp
                ),
                fontWeight = FontWeight.Bold,
                color = headlineColor,
                maxLines = 1
            )
            if (snapshot.fgActive) {
                Surface(
                    shape = CircleShape,
                    color = if (tokens.isProTitanium) tokens.sidebarTileActiveBg else accent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${snapshot.fgMultiplier}×",
                        style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 8.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = if (tokens.isProTitanium) tokens.sidebarTileActiveFg else accent,
                        modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp),
                        maxLines = 1
                    )
                }
            }

            // Inline mini 15s FPS sparkline
            val samples = snapshot.recentOutputFps
            val peak = max(60f, samples.maxOrNull() ?: 60f)
            val (maxY, _, _) = computeFpsScale(peak)
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(18.dp)
            ) {
                val w = size.width
                val h = size.height
                if (w <= 2f || h <= 2f) return@Canvas
                if (samples.isEmpty()) {
                    val midY = h * 0.55f
                    drawLine(
                        color = subtleLine,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                    )
                    return@Canvas
                }
                if (samples.size == 1) {
                    val y = (h - (samples[0].coerceIn(0f, maxY) / maxY) * h).coerceIn(1.5f, h - 1.5f)
                    if (tokens.isProTitanium) {
                        drawLine(spectralBrush, Offset(0f, y), Offset(w, y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    } else {
                        drawLine(accent, Offset(0f, y), Offset(w, y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    }
                    drawCircle(liveDotColor, radius = 2.dp.toPx(), center = Offset(w - 1.5.dp.toPx(), y))
                    return@Canvas
                }
                val linePath = Path()
                val areaPath = Path()
                var lastX = 0f
                var lastY = h
                samples.forEachIndexed { i, v ->
                    val x = (i.toFloat() / (samples.size - 1)) * w
                    val y = (h - (v.coerceIn(0f, maxY) / maxY) * h).coerceIn(1.5f, h - 1.5f)
                    if (i == 0) {
                        linePath.moveTo(x, y)
                        areaPath.moveTo(x, h)
                        areaPath.lineTo(x, y)
                    } else {
                        val prevX = ((i - 1).toFloat() / (samples.size - 1)) * w
                        val prevY = (h - (samples[i - 1].coerceIn(0f, maxY) / maxY) * h).coerceIn(1.5f, h - 1.5f)
                        val midX = (prevX + x) * 0.5f
                        linePath.cubicTo(midX, prevY, midX, y, x, y)
                        areaPath.cubicTo(midX, prevY, midX, y, x, y)
                    }
                    lastX = x
                    lastY = y
                }
                areaPath.lineTo(w, h)
                areaPath.close()

                val fillTop = if (tokens.isProTitanium) spectralMid.copy(alpha = 0.20f) else accent.copy(alpha = 0.22f)
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(listOf(fillTop, Color.Transparent), startY = 0f, endY = h)
                )
                if (tokens.isProTitanium) {
                    drawPath(
                        path = linePath,
                        brush = spectralBrush,
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                } else {
                    drawPath(
                        path = linePath,
                        color = accent,
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawCircle(liveDotColor, radius = 2.dp.toPx(), center = Offset(lastX, lastY))
            }

            Text(
                text = formatCockpitSlimPowerTemp(snapshot),
                style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * Live 15-second telemetry card with dashed 30/60 reference lines, live FPS/WFG readout,
 * Prism spectral sparkline stroke in Pro Titanium mode, and Watts/Temp readout.
 */
@Composable
private fun CockpitTelemetryCard(
    snapshot: PrismLiveTelemetrySnapshot,
    tokens: PrismVisualTokens
) {
    val accent = MaterialTheme.colorScheme.primary
    val subtleGrid = tokens.dividerColor
    val cardBg = cockpitCardFill(tokens)
    val spectralMid = tokens.prismSpectralColors.getOrElse(1) { accent }
    val headlineColor = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface else accent

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(
            if (tokens.isProTitanium) 0.5.dp else 0.65.dp,
            if (tokens.isProTitanium) tokens.cardBorderColor else accent.copy(alpha = if (tokens.isLight) 0.28f else 0.34f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Header: Live FPS + 15s label (+ WFG pill) on left, Watts · °C on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = formatCockpitFpsHeadline(snapshot),
                        style = MaterialTheme.typography.titleMedium.technicalMonospace().copy(
                            fontSize = 18.sp,
                            letterSpacing = (-0.5).sp
                        ),
                        fontWeight = FontWeight.Bold,
                        color = headlineColor,
                        maxLines = 1
                    )
                    Text(
                        text = uiStr(R.string.prism_sidebar_fps_15s),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (snapshot.fgActive) {
                        val badgeModifier = if (tokens.isProTitanium) {
                            Modifier.prismSpectralBorder(CircleShape, width = 0.85.dp, alpha = 0.85f)
                        } else {
                            Modifier
                        }
                        Surface(
                            modifier = badgeModifier,
                            shape = CircleShape,
                            color = if (tokens.isProTitanium) tokens.sidebarTileActiveBg else accent.copy(alpha = 0.18f),
                            border = if (tokens.isProTitanium) null else BorderStroke(0.5.dp, accent.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${snapshot.fgEngine} ${snapshot.fgMultiplier}×",
                                style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 9.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = if (tokens.isProTitanium) tokens.sidebarTileActiveFg else accent,
                                modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = formatCockpitPowerTemp(snapshot),
                    style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            // Live 15s FPS Sparkline Curve
            val samples = snapshot.recentOutputFps
            val peak = max(60f, samples.maxOrNull() ?: 60f)
            val (maxY, refTop, refMid) = computeFpsScale(peak)
            val spectralBrush = remember(tokens) { prismSpectralBrush(tokens, alpha = 0.96f) }
            val dotCoreColor = if (tokens.isProTitanium) MaterialTheme.colorScheme.primary else accent
            val dotHaloColor = if (tokens.isProTitanium) spectralMid.copy(alpha = 0.36f) else accent.copy(alpha = 0.30f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.width(24.dp).fillMaxHeight().padding(vertical = 1.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = refTop.toString(),
                            style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 8.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1
                        )
                        Text(
                            text = refMid.toString(),
                            style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 8.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1
                        )
                    }

                    Canvas(Modifier.weight(1f).fillMaxHeight()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 1f || h <= 1f) return@Canvas

                        val yTop = (h - (refTop / maxY) * h).coerceIn(1f, h - 1f)
                        val yMid = (h - (refMid / maxY) * h).coerceIn(1f, h - 1f)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                        drawLine(subtleGrid, Offset(0f, yTop), Offset(w, yTop), strokeWidth = 0.8.dp.toPx(), pathEffect = dash)
                        drawLine(subtleGrid, Offset(0f, yMid), Offset(w, yMid), strokeWidth = 0.8.dp.toPx(), pathEffect = dash)

                        if (samples.isEmpty()) return@Canvas

                        if (samples.size == 1) {
                            val y = (h - (samples[0].coerceIn(0f, maxY) / maxY) * h).coerceIn(2f, h - 2f)
                            if (tokens.isProTitanium) {
                                drawLine(spectralBrush, Offset(0f, y), Offset(w, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                            } else {
                                drawLine(accent, Offset(0f, y), Offset(w, y), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                            }
                            drawCircle(dotHaloColor, radius = 5.2.dp.toPx(), center = Offset(w - 2.dp.toPx(), y))
                            drawCircle(dotCoreColor, radius = 2.6.dp.toPx(), center = Offset(w - 2.dp.toPx(), y))
                            return@Canvas
                        }

                        val linePath = Path()
                        val areaPath = Path()
                        var lastX = 0f
                        var lastY = h
                        samples.forEachIndexed { i, v ->
                            val x = (i.toFloat() / (samples.size - 1)) * w
                            val y = (h - (v.coerceIn(0f, maxY) / maxY) * h).coerceIn(2f, h - 2f)
                            if (i == 0) {
                                linePath.moveTo(x, y)
                                areaPath.moveTo(x, h)
                                areaPath.lineTo(x, y)
                            } else {
                                val prevX = ((i - 1).toFloat() / (samples.size - 1)) * w
                                val prevY = (h - (samples[i - 1].coerceIn(0f, maxY) / maxY) * h).coerceIn(2f, h - 2f)
                                val midX = (prevX + x) * 0.5f
                                linePath.cubicTo(midX, prevY, midX, y, x, y)
                                areaPath.cubicTo(midX, prevY, midX, y, x, y)
                            }
                            lastX = x
                            lastY = y
                        }
                        areaPath.lineTo(w, h)
                        areaPath.close()

                        val areaTopColor = if (tokens.isProTitanium) {
                            spectralMid.copy(alpha = if (tokens.isLight) 0.22f else 0.24f)
                        } else {
                            accent.copy(alpha = 0.26f)
                        }
                        drawPath(
                            path = areaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(areaTopColor, Color.Transparent),
                                startY = 0f,
                                endY = h
                            )
                        )
                        if (tokens.isProTitanium) {
                            drawPath(
                                path = linePath,
                                brush = spectralBrush,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else {
                            drawPath(
                                path = linePath,
                                color = accent,
                                style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        drawCircle(dotHaloColor, radius = 5.2.dp.toPx(), center = Offset(lastX, lastY))
                        drawCircle(dotCoreColor, radius = 2.6.dp.toPx(), center = Offset(lastX, lastY))
                    }
                }

                if (!snapshot.hasSamples) {
                    Text(
                        text = uiStr(R.string.prism_cockpit_waiting),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

/**
 * 2x2 Pro Control Center quick-toggle tiles delegating directly to the authoritative legacy widgets:
 * 1. WFG Frame Gen (SWEnableFrameGen)
 * 2. Direct Touch (sidebarPointerMode)
 * 3. Perf HUD (SWHudMaster)
 * 4. Keyboard (BTSubKeyboard -> fallback Pause)
 */
@Composable
private fun CockpitQuickToggleRow(
    state: ModernSidebarController,
    tokens: PrismVisualTokens
) {
    @Suppress("UNUSED_VARIABLE") val snap = state.revision
    val llFg = state.activity.findViewById<View>(R.id.LLFrameGenOptions)
    val swFg = state.activity.findViewById<CompoundButton>(R.id.SWEnableFrameGen)
    val fgEnabled = swFg != null && (llFg == null || llFg.visibility == View.VISIBLE) && swFg.isEnabled
    val fgActive = fgEnabled && swFg?.isChecked == true
    val fgLabelRes = resolveFrameGenTileLabelRes(state.activity.sidebarFrameGenerationEngine)

    val directTouchActive = state.activity.sidebarPointerMode == com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH

    val swHud = state.activity.findViewById<CompoundButton>(R.id.SWHudMaster)
    val hudAvailable = swHud != null && swHud.isEnabled
    val hudActive = hudAvailable && swHud?.isChecked == true

    val btKbd = state.activity.findViewById<View>(R.id.BTSubKeyboard)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            CockpitQuickTile(
                icon = Icons.Outlined.AutoAwesome,
                label = uiStr(fgLabelRes),
                active = fgActive,
                enabled = fgEnabled,
                showStatusDot = true,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            ) {
                swFg?.let {
                    it.isChecked = !it.isChecked
                    state.refresh()
                }
            }
            CockpitQuickTile(
                icon = Icons.Outlined.TouchApp,
                label = uiStr(R.string.prism_cockpit_tile_touch),
                active = directTouchActive,
                enabled = true,
                showStatusDot = true,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            ) {
                val next = if (directTouchActive) {
                    com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_TOUCHPAD
                } else {
                    com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH
                }
                state.activity.setSidebarPointerMode(next)
                state.refresh()
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            CockpitQuickTile(
                icon = Icons.Outlined.Speed,
                label = uiStr(R.string.prism_cockpit_tile_hud),
                active = hudActive,
                enabled = hudAvailable,
                showStatusDot = true,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            ) {
                swHud?.let {
                    it.isChecked = !it.isChecked
                    state.refresh()
                }
            }
            CockpitQuickTile(
                icon = if (btKbd != null) Icons.Outlined.Keyboard else if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                label = if (btKbd != null) uiStr(R.string.prism_cockpit_tile_kbd)
                else uiStr(if (state.paused) R.string.prism_cockpit_tile_resume else R.string.prism_cockpit_tile_pause),
                active = btKbd == null && state.paused,
                enabled = true,
                showStatusDot = btKbd == null,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            ) {
                if (btKbd != null) {
                    btKbd.performClick()
                } else {
                    state.pause()
                }
                state.refresh()
            }
        }
    }
}

@Composable
private fun CockpitQuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    showStatusDot: Boolean,
    tokens: PrismVisualTokens,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val idleBg = if (tokens.isProTitanium && tokens.isLight) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    } else {
        tokens.sidebarTileIdleBg.copy(alpha = 0.88f)
    }
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> tokens.sidebarTileIdleBg.copy(alpha = 0.42f)
            active -> tokens.sidebarTileActiveBg
            else -> idleBg
        },
        animationSpec = WinZMotion.standard(160),
        label = "cockpitTileBg"
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
            active -> tokens.sidebarTileActiveFg
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
        },
        animationSpec = WinZMotion.standard(160),
        label = "cockpitTileFg"
    )
    val tileShape = RoundedCornerShape(16.dp)
    val border = when {
        active && tokens.isProTitanium -> null
        active -> BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.50f))
        !enabled -> BorderStroke(0.5.dp, tokens.cardBorderColor.copy(alpha = 0.45f))
        else -> BorderStroke(0.5.dp, tokens.cardBorderColor)
    }
    val dotColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
        active && tokens.isProTitanium -> tokens.statusGreen
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(54.dp),
        shape = tileShape,
        color = bg,
        border = border,
        shadowElevation = if (active && tokens.isProTitanium && !tokens.isLight) 3.dp else 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                if (showStatusDot) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(dotColor, CircleShape)
                    )
                }
            }
            Text(
                text = label,
                color = fg,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RailButton(
    selected: Boolean,
    click: () -> Unit,
    cellSize: Dp,
    tokens: PrismVisualTokens,
    icon: @Composable () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val fill by animateColorAsState(
        targetValue = when {
            selected && tokens.isProTitanium -> tokens.sidebarTileActiveBg
            selected -> accent.copy(alpha = if (tokens.isLight) 0.18f else 0.22f)
            else -> Color.Transparent
        },
        animationSpec = WinZMotion.standard(150),
        label = "railSelection"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected && tokens.isProTitanium -> tokens.sidebarTileActiveFg
            selected -> accent
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f)
        },
        animationSpec = WinZMotion.standard(150),
        label = "railContent"
    )
    val ring = if (selected && !tokens.isProTitanium) {
        BorderStroke(0.75.dp, accent.copy(alpha = 0.45f))
    } else {
        null
    }
    val interactionSource = remember { MutableInteractionSource() }
    val view = LocalView.current
    Surface(
        onClick = {
            if (!selected) view.performPrismTick()
            click()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .size(cellSize)
            .atelierPressScale(interactionSource, pressedScale = 0.91f),
        shape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(13.dp),
        color = fill,
        border = ring,
        contentColor = contentColor
    ) {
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
private fun PrismSidebarAdvancedToggle(label: String, expanded: Boolean, tokens: PrismVisualTokens, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (expanded) "▴" else "▾", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LegacyFields(
    group: ViewGroup,
    revision: Int,
    active: Boolean,
    refresh: () -> Unit,
    heading: String,
    sidebar: ModernSidebarController? = null,
    panelId: Int = 0,
    filterMode: Int = 0,
    tokens: PrismVisualTokens = LocalPrismVisualTokens.current
) {
    @Suppress("UNUSED_VARIABLE") val snapshot = revision
    for (i in 0 until group.childCount) {
        val view = group.getChildAt(i)
        if (view.visibility != View.VISIBLE) continue
        if (view is TextView && view.id == View.NO_ID &&
            listOf(heading, uiStr(R.string.ui_rendering), uiStr(R.string.ui_display_and_effects), uiStr(R.string.sidebar_controls), "HUD")
                .any { view.text.toString().trim().equals(it, ignoreCase = true) }) continue
        if (view.id == R.id.BTItemToggleFullscreen || view.id == R.id.BTItemSoftStretch || view.id == R.id.SWRelativeMouse || view.id == R.id.BTSaveGraphicsPreset) continue
        if (view.id == R.id.SPInputControlsProfile) continue
        val isMixedContainer = view is ViewGroup && view.tag != "winz-hud-options-v2" && view.id != R.id.LLSubReshade && view.tag !is FpsLimiterControl && view !is FpsLimiterControl && !view.hasOnClickListeners() && !isSidebarAdvancedView(panelId, view)
        if (filterMode == 1 && isSidebarAdvancedView(panelId, view)) continue
        if (filterMode == 2 && !isMixedContainer && !isSidebarAdvancedView(panelId, view)) continue
        when {
            view.tag == "winz-hud-options-v2" && view is ViewGroup -> HudCheckboxGrid(view, revision, refresh, tokens)
            view.id == R.id.LLSubReshade && view is ViewGroup -> ReshadeSidebarCard(view, revision, refresh, tokens)
            view.tag is FpsLimiterControl || view is FpsLimiterControl -> {
                val fpsView = (view.tag as? FpsLimiterControl) ?: (view as FpsLimiterControl)
                SidebarCard(tokens) {
                    NativeBlock(fpsView, active, Modifier.fillMaxWidth())
                }
            }
            view is CompoundButton -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cockpitCardFill(tokens),
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(view.text.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        AtelierSwitch(
                            checked = view.isChecked,
                            onCheckedChange = { view.isChecked = it; refresh() },
                            enabled = view.isEnabled
                        )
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
                            OutlinedButton(
                                onClick = { expanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                enabled = view.isEnabled,
                                border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = cockpitCardFill(tokens),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                Text(
                                    options.getOrElse(view.selectedItemPosition) { options.first() },
                                    Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DropdownMenu(expanded, { expanded = false }, containerColor = MaterialTheme.colorScheme.surface) {
                                options.forEachIndexed { index, text ->
                                    DropdownMenuItem(text = { Text(text) }, onClick = {
                                        expanded = false
                                        if (index != view.selectedItemPosition) {
                                            view.setSelection(index, false)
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
                                Icon(Icons.Outlined.Settings, uiStr(R.string.controls_editor), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            view is LegacySlider -> {
                var value by remember(view, revision) { mutableFloatStateOf(view.value) }
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = cockpitCardFill(tokens),
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                ) {
                    AtelierSlider(
                        value = value.coerceIn(view.minValue, view.maxValue),
                        onValueChange = {
                            value = it
                            view.value = it
                            view.onValueChangeListener?.onValueChangeListener(view, view.value, false)
                        },
                        onValueChangeFinished = {
                            view.onValueChangeListener?.onValueChangeListener(view, view.value, true)
                            refresh()
                        },
                        valueRange = view.minValue..view.maxValue,
                        enabled = view.isEnabled,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                    )
                }
            }
            view is android.widget.SeekBar -> {
                var value by remember(view, revision) { mutableFloatStateOf(view.progress.toFloat()) }
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = cockpitCardFill(tokens),
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                ) {
                    AtelierSlider(
                        value = value,
                        onValueChange = { value = it; view.progress = it.toInt() },
                        onValueChangeFinished = refresh,
                        valueRange = 0f..view.max.toFloat().coerceAtLeast(1f),
                        enabled = view.isEnabled,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                    )
                }
            }
            view.hasOnClickListeners() -> {
                val label = labelOf(view)
                if (label.isNotBlank()) {
                    OutlinedButton(
                        onClick = { view.performClick(); refresh() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        enabled = view.isEnabled,
                        border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = cockpitCardFill(tokens),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            view is TextView -> if (view.text.isNotBlank()) {
                Text(view.text.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            view is ViewGroup -> LegacyFields(
                view, revision, active, refresh, heading, sidebar, panelId,
                if (isSidebarAdvancedView(panelId, view)) 0 else filterMode,
                tokens
            )
        }
    }
}

internal fun resolveFrameGenTileLabelRes(engine: String?): Int =
    if (engine.equals("lsfg", ignoreCase = true)) R.string.prism_cockpit_tile_fg_lsfg
    else R.string.prism_cockpit_tile_fg

@Composable
private fun GraphicsSidebarPanel(state: ModernSidebarController, tokens: PrismVisualTokens) {
    val revision = state.revision
    val activity = state.activity

    val llFrameGen = activity.findViewById<View>(R.id.LLFrameGenOptions)
    val swFrameGen = activity.findViewById<CompoundButton>(R.id.SWEnableFrameGen)
    val llFrameGenSettings = activity.findViewById<View>(R.id.LLFrameGenSettings)
    val spFrameGenMode = activity.findViewById<Spinner>(R.id.SPFrameGenMode)
    val llFrameGenMultiplier = activity.findViewById<View>(R.id.LLFrameGenMultiplierSettings)
    val spFrameGenMultiplier = activity.findViewById<Spinner>(R.id.SPFrameGenMultiplier)
    val spFrameGenQuality = activity.findViewById<Spinner>(R.id.SPFrameGenQuality)
    if (llFrameGen != null && llFrameGen.visibility == View.VISIBLE && swFrameGen != null) {
        SidebarCard(tokens) {
            PrismSidebarInlineToggle(
                label = swFrameGen.text?.toString()?.takeIf { it.isNotBlank() }
                    ?: uiStr(R.string.prism_sidebar_wfg_frame_generation),
                checked = swFrameGen.isChecked
            ) { checked ->
                swFrameGen.isChecked = checked
                state.refresh()
            }
            if (swFrameGen.isChecked && llFrameGenSettings?.visibility == View.VISIBLE) {
                if (spFrameGenMode != null && spFrameGenMode.visibility == View.VISIBLE) {
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                    SidebarSelectorRow(
                        label = uiStr(R.string.sidebar_generation_mode),
                        spinner = spFrameGenMode,
                        enabled = spFrameGenMode.isEnabled,
                        refresh = state::refresh
                    )
                }
                if (llFrameGenMultiplier?.visibility == View.VISIBLE &&
                    spFrameGenMultiplier != null && spFrameGenMultiplier.visibility == View.VISIBLE
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                    SidebarSelectorRow(
                        label = uiStr(R.string.ui_multiplier),
                        spinner = spFrameGenMultiplier,
                        enabled = spFrameGenMultiplier.isEnabled,
                        refresh = state::refresh
                    )
                }
                if (spFrameGenQuality != null && spFrameGenQuality.visibility == View.VISIBLE) {
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                    SidebarSelectorRow(
                        label = uiStr(R.string.sidebar_quality_preset),
                        spinner = spFrameGenQuality,
                        enabled = spFrameGenQuality.isEnabled,
                        refresh = state::refresh
                    )
                }
            }
        }
    }

    val llStandard = activity.findViewById<View>(R.id.LLStandardOptions)
    val llReshade = activity.findViewById<ViewGroup>(R.id.LLSubReshade)
    val standardVisible = llStandard?.visibility == View.VISIBLE
    val reshadeVisible = llReshade?.visibility == View.VISIBLE
    if (standardVisible || reshadeVisible) {
        val expanded = state.advancedExpanded[R.id.LLSubGraphics] == true
        PrismSidebarAdvancedToggle(
            label = uiStr(if (expanded) R.string.prism_sidebar_more_collapse else R.string.prism_sidebar_more_expand),
            expanded = expanded,
            tokens = tokens
        ) { state.advancedExpanded[R.id.LLSubGraphics] = !expanded }

        if (expanded) {
            if (standardVisible) {
                val swFsr = activity.findViewById<CompoundButton>(R.id.SWEnableFSR)
                val rowUpscaler = activity.findViewById<View>(R.id.LLUpscalerModeRow)
                val spUpscaler = activity.findViewById<Spinner>(R.id.SPUpscalerMode)
                val sbSharpness = activity.findViewById<LegacySlider>(R.id.SBSharpness)
                val rowPostFx = activity.findViewById<View>(R.id.LLPostFXOptions)
                val spPostFx = activity.findViewById<Spinner>(R.id.SPPostFXMode)

                val toggleVisible = swFsr != null && swFsr.visibility == View.VISIBLE
                val upscalerVisible = rowUpscaler?.visibility == View.VISIBLE &&
                    spUpscaler != null && spUpscaler.visibility == View.VISIBLE
                val sharpnessVisible = sbSharpness != null && sbSharpness.visibility == View.VISIBLE
                val postFxVisible = rowPostFx?.visibility == View.VISIBLE &&
                    spPostFx != null && spPostFx.visibility == View.VISIBLE

                SidebarCard(tokens) {
                    if (toggleVisible && swFsr != null) {
                        PrismSidebarInlineToggle(
                            label = swFsr.text?.toString().orEmpty(),
                            checked = swFsr.isChecked
                        ) { checked ->
                            swFsr.isChecked = checked
                            state.refresh()
                        }
                    }
                    if (upscalerVisible && spUpscaler != null) {
                        if (toggleVisible) HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                        SidebarSelectorRow(
                            label = uiStr(R.string.sidebar_upscaler_mode),
                            spinner = spUpscaler,
                            enabled = spUpscaler.isEnabled,
                            refresh = state::refresh
                        )
                    }
                    if (sharpnessVisible && sbSharpness != null) {
                        if (toggleVisible || upscalerVisible) {
                            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                        }
                        GraphicsSharpnessRow(
                            slider = sbSharpness,
                            revision = revision,
                            refresh = state::refresh
                        )
                    }
                    if (postFxVisible && spPostFx != null) {
                        if (toggleVisible || upscalerVisible || sharpnessVisible) {
                            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                        }
                        SidebarSelectorRow(
                            label = uiStr(R.string.sidebar_post_effect),
                            spinner = spPostFx,
                            enabled = spPostFx.isEnabled,
                            refresh = state::refresh
                        )
                    }
                }
            }
            if (reshadeVisible && llReshade != null) {
                ReshadeSidebarCard(llReshade, revision, state::refresh, tokens)
            }
        }
    }
}

@Composable
private fun SidebarCard(tokens: PrismVisualTokens, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SidebarSelectorRow(
    label: String,
    spinner: Spinner?,
    enabled: Boolean,
    refresh: () -> Unit
) {
    if (spinner == null) return
    val adapter = spinner.adapter ?: return
    if (adapter.count <= 0) return
    val options = (0 until adapter.count).map { adapter.getItem(it).toString() }
    val selectedIndex = spinner.selectedItemPosition.coerceIn(0, options.lastIndex)
    var expanded by remember(spinner) { mutableStateOf(false) }
    val tokens = LocalPrismVisualTokens.current
    val interactive = enabled && spinner.isEnabled && adapter.count > 1

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        Box(Modifier.weight(1.05f)) {
            Surface(
                onClick = { expanded = true },
                enabled = interactive,
                shape = RoundedCornerShape(10.dp),
                color = tokens.segmentedTrackColor,
                border = BorderStroke(0.5.dp, tokens.cardBorderColor)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = options.getOrElse(selectedIndex) { options.first() },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                options.forEachIndexed { index, text ->
                    DropdownMenuItem(text = { Text(text) }, onClick = {
                        expanded = false
                        if (index != spinner.selectedItemPosition) {
                            spinner.setSelection(index, false)
                            spinner.onItemSelectedListener?.onItemSelected(
                                spinner, null, index, adapter.getItemId(index)
                            )
                            refresh()
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun GraphicsSharpnessRow(
    slider: LegacySlider,
    revision: Int,
    refresh: () -> Unit
) {
    var value by remember(slider, revision) { mutableFloatStateOf(slider.value) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = uiStr(R.string.ui_sharpness),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "${value.roundToInt()}%",
                style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = value.coerceIn(slider.minValue, slider.maxValue),
            onValueChange = {
                value = it
                slider.value = it
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, false)
            },
            onValueChangeFinished = {
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, true)
                refresh()
            },
            valueRange = slider.minValue..slider.maxValue,
            enabled = slider.isEnabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ReshadeSidebarCard(
    group: ViewGroup,
    revision: Int,
    refresh: () -> Unit,
    tokens: PrismVisualTokens
) {
    @Suppress("UNUSED_VARIABLE") val snap = revision
    val spinner = group.findViewById<Spinner>(R.id.SPReshadeEffect) ?: return
    val adapter = spinner.adapter ?: return
    if (adapter.count <= 0) return
    val strengthBar = group.findViewById<android.widget.SeekBar>(R.id.SBReshadeStrength)

    SidebarCard(tokens) {
        SidebarSelectorRow(
            label = "ReShade",
            spinner = spinner,
            enabled = spinner.isEnabled,
            refresh = refresh
        )
        if (spinner.selectedItemPosition > 0 && strengthBar != null && strengthBar.visibility == View.VISIBLE) {
            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
            ReshadeStrengthRow(strengthBar, revision, refresh)
        }
    }
}

@Composable
private fun ReshadeStrengthRow(
    strengthBar: android.widget.SeekBar,
    revision: Int,
    refresh: () -> Unit
) {
    val maxValue = strengthBar.max.toFloat().coerceAtLeast(1f)
    var strength by remember(strengthBar, revision) {
        mutableFloatStateOf(strengthBar.progress.toFloat().coerceIn(0f, maxValue))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = uiStr(R.string.sidebar_strength),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "${strength.roundToInt()}%",
                style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = strength.coerceIn(0f, maxValue),
            onValueChange = {
                strength = it
                strengthBar.progress = it.roundToInt()
            },
            onValueChangeFinished = refresh,
            valueRange = 0f..maxValue,
            enabled = strengthBar.isEnabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FullscreenModeSelector(state: ModernSidebarController, tokens: PrismVisualTokens) {
    val mode = remember(state.revision) { state.activity.sidebarDisplayMode }
    val entries = listOf(
        0 to uiStr(R.string.sidebar_fit),
        1 to uiStr(R.string.sidebar_stretch),
        2 to uiStr(R.string.sidebar_soft_stretch)
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(uiStr(R.string.ui_display_mode), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = tokens.segmentedTrackColor,
                border = BorderStroke(0.5.dp, tokens.cardBorderColor)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    entries.forEach { (selectedMode, label) ->
                        val selected = mode == selectedMode
                        val enabled = selectedMode != 2 || state.activity.isSidebarSoftStretchSupported
                        Surface(
                            onClick = { state.activity.setSidebarDisplayMode(selectedMode); state.refresh() },
                            enabled = enabled,
                            modifier = Modifier.weight(1f).height(32.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) tokens.segmentedThumbColor else Color.Transparent,
                            border = if (selected) BorderStroke(0.5.dp, tokens.segmentedThumbBorder) else null,
                            shadowElevation = if (selected && tokens.isLight) 1.5.dp else 0.dp
                        ) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
                                        selected -> tokens.segmentedActiveText
                                        else -> tokens.segmentedIdleText
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InputPointerCard(state: ModernSidebarController, tokens: PrismVisualTokens) {
    // Subscribe to sidebar refreshes: native switches are toggled in place through
    // CompoundButton listeners, so without reading revision Compose can skip this card
    // and leave the switch thumb showing its stale state until the user changes tabs.
    @Suppress("UNUSED_VARIABLE") val revision = state.revision
    var sensitivity by remember {
        mutableFloatStateOf(normalizeCameraSensitivity(state.activity.getControlsCameraSensitivity()))
    }
    LaunchedEffect(state.opened, state.selected) {
        if (state.opened && state.selected == R.id.LLSubInput) {
            sensitivity = normalizeCameraSensitivity(state.activity.getControlsCameraSensitivity())
        }
    }
    val isDefault = isDefaultCameraSensitivity(sensitivity)
    val swHideCursor = state.activity.findViewById<CompoundButton>(R.id.SWHideCursor)
    val swDisableMouse = state.activity.findViewById<CompoundButton>(R.id.SWDisableMouse)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = uiStr(R.string.prism_input_pointer_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = uiStr(R.string.sidebar_camera_sensitivity),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isDefault) {
                        Surface(
                            onClick = {
                                sensitivity = CAMERA_SENSITIVITY_DEFAULT
                                state.activity.setControlsCameraSensitivity(CAMERA_SENSITIVITY_DEFAULT)
                            },
                            shape = CircleShape,
                            color = tokens.segmentedTrackColor,
                            border = BorderStroke(0.5.dp, tokens.cardBorderColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = uiStr(R.string.sidebar_camera_sensitivity_reset),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = uiStr(R.string.sidebar_camera_sensitivity_reset),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = formatCameraSensitivity(sensitivity),
                        style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDefault) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
            AtelierSlider(
                value = sensitivity,
                onValueChange = { raw ->
                    val snapped = normalizeCameraSensitivity(raw)
                    if (snapped != sensitivity) {
                        sensitivity = snapped
                        state.activity.setControlsCameraSensitivity(snapped)
                    }
                },
                valueRange = CAMERA_SENSITIVITY_MIN..CAMERA_SENSITIVITY_MAX,
                steps = 21,
                modifier = Modifier.fillMaxWidth()
            )
            if (swHideCursor != null) {
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                PrismSidebarInlineToggle(
                    label = swHideCursor.text?.toString().orEmpty(),
                    checked = swHideCursor.isChecked
                ) {
                    swHideCursor.isChecked = it
                    state.refresh()
                }
            }
            if (swDisableMouse != null) {
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                PrismSidebarInlineToggle(
                    label = swDisableMouse.text?.toString().orEmpty(),
                    checked = swDisableMouse.isChecked
                ) {
                    swDisableMouse.isChecked = it
                    state.refresh()
                }
            }
        }
    }
}

@Composable
private fun InputSidebarPanel(state: ModernSidebarController, tokens: PrismVisualTokens) {
    InputProfileCard(state, tokens)
    PrismPointerModeCard(state, tokens)
    InputAppearanceCard(state, tokens)
    InputPointerCard(state, tokens)

    val sessionXinputDisabled = remember(state.revision) {
        val shortcut = state.activity.shortcut
        val container = state.activity.container
        val raw = shortcut?.getExtra("disableXinput")
            ?: container?.getExtra("disableXinput")
        "1" == raw
    }
    com.winlator.cmod.ui.inputcontrols.PrismControllerHealthCard(
        xinputDisabledInTarget = sessionXinputDisabled,
        compact = true,
        onReenableGlobalXinput = { state.refresh() }
    )

    val btVibration = state.activity.findViewById<View>(R.id.BTSubVibration)
    if (btVibration != null && btVibration.visibility == View.VISIBLE) {
        val expanded = state.advancedExpanded[R.id.LLSubInput] == true
        PrismSidebarAdvancedToggle(
            label = uiStr(if (expanded) R.string.prism_sidebar_more_collapse else R.string.prism_sidebar_more_expand),
            expanded = expanded,
            tokens = tokens
        ) { state.advancedExpanded[R.id.LLSubInput] = !expanded }
        if (expanded) {
            OutlinedButton(
                onClick = { btVibration.performClick(); state.refresh() },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = cockpitCardFill(tokens),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Text(
                    labelOf(btVibration).ifBlank { uiStr(R.string.vibration) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun InputProfileCard(state: ModernSidebarController, tokens: PrismVisualTokens) {
    val revision = state.revision
    val spinner = state.activity.findViewById<Spinner>(R.id.SPInputControlsProfile)
    val edit = state.activity.findViewById<View>(R.id.BTInputControlsSettings)
    val quickEdit = state.activity.findViewById<View>(R.id.BTQuickEditControls)
    val adapter = spinner?.adapter
    val options = remember(spinner, revision) {
        if (adapter == null || adapter.count <= 0) emptyList()
        else (0 until adapter.count).map { adapter.getItem(it).toString() }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                uiStr(R.string.ui_controls_profile),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (spinner != null && options.isNotEmpty()) {
                var expanded by remember(spinner) { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { expanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            enabled = spinner.isEnabled,
                            border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = cockpitCardFill(tokens),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Text(
                                options.getOrElse(spinner.selectedItemPosition) { options.first() },
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            options.forEachIndexed { index, text ->
                                DropdownMenuItem(text = { Text(text) }, onClick = {
                                    expanded = false
                                    if (index != spinner.selectedItemPosition) {
                                        spinner.setSelection(index, false)
                                        spinner.onItemSelectedListener?.onItemSelected(
                                            spinner, null, index, adapter?.getItemId(index) ?: index.toLong()
                                        )
                                        state.refresh()
                                    }
                                })
                            }
                        }
                    }
                    IconButton(
                        enabled = edit?.isEnabled == true,
                        onClick = { edit?.performClick(); state.refresh() }
                    ) {
                        Icon(
                            Icons.Outlined.Settings,
                            contentDescription = uiStr(R.string.controls_editor),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            if (quickEdit != null) {
                OutlinedButton(
                    onClick = { quickEdit.performClick(); state.refresh() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = cockpitCardFill(tokens),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text(
                        uiStr(R.string.prism_live_edit_button),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun InputAppearanceCard(state: ModernSidebarController, tokens: PrismVisualTokens) {
    val revision = state.revision
    val spStyle = state.activity.findViewById<Spinner>(R.id.SPControlsStyle)
    val sbOpacity = state.activity.findViewById<LegacySlider>(R.id.SBControlsOpacity)
    val switches = listOfNotNull(
        state.activity.findViewById<CompoundButton>(R.id.SWShowTouchscreenControls),
        state.activity.findViewById<CompoundButton>(R.id.SWControlsIdleFade),
        state.activity.findViewById<CompoundButton>(R.id.SWControlsSlideAcross),
        state.activity.findViewById<CompoundButton>(R.id.SWEnableTouchscreenTimeout),
        state.activity.findViewById<CompoundButton>(R.id.SWEnableTouchscreenHaptics)
    ).filter { it.visibility == View.VISIBLE }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                uiStr(R.string.prism_sb_appearance),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (spStyle != null) {
                Text(
                    uiStr(R.string.prism_controls_style_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val styles = listOf(
                    0 to uiStr(R.string.prism_controls_style_glass),
                    1 to uiStr(R.string.prism_controls_style_minimal),
                    2 to uiStr(R.string.prism_controls_style_classic)
                )
                val selected = spStyle.selectedItemPosition.coerceIn(0, 2)
                AtelierSilkSegmentedPills(
                    options = styles,
                    selected = selected,
                    onSelect = { index ->
                        if (spStyle.selectedItemPosition != index) {
                            spStyle.setSelection(index, false)
                            spStyle.onItemSelectedListener?.onItemSelected(
                                spStyle, null, index, spStyle.adapter?.getItemId(index) ?: index.toLong()
                            )
                        }
                        state.refresh()
                    }
                )
            }
            if (sbOpacity != null) {
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                LegacySidebarSliderRow(
                    label = uiStr(R.string.sidebar_touch_controls_opacity),
                    slider = sbOpacity,
                    revision = revision,
                    refresh = state::refresh
                ) { "${it.roundToInt()}%" }
            }
            switches.forEach { sw ->
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                PrismSidebarInlineToggle(
                    label = sw.text?.toString().orEmpty(),
                    checked = sw.isChecked
                ) {
                    sw.isChecked = it
                    state.refresh()
                }
            }
        }
    }
}

@Composable
private fun LegacySidebarSliderRow(
    label: String,
    slider: LegacySlider,
    revision: Int,
    refresh: () -> Unit,
    formatter: (Float) -> String
) {
    var value by remember(slider, revision) { mutableFloatStateOf(slider.value) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                formatter(value),
                style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = value.coerceIn(slider.minValue, slider.maxValue),
            onValueChange = {
                value = it
                slider.value = it
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, false)
            },
            onValueChangeFinished = {
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, true)
                refresh()
            },
            valueRange = slider.minValue..slider.maxValue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HudSidebarPanel(state: ModernSidebarController, tokens: PrismVisualTokens) {
    val revision = state.revision
    val swHud = state.activity.findViewById<CompoundButton>(R.id.SWHudMaster)
    val spStyle = state.activity.findViewById<Spinner>(R.id.SPHudStyle)
    val sbScale = state.activity.findViewById<LegacySlider>(R.id.SBHudScale)
    val sbAlpha = state.activity.findViewById<LegacySlider>(R.id.SBHudAlpha)
    val btReport = state.activity.findViewById<View>(R.id.BTPerformanceReport)
    val btReset = state.activity.findViewById<View>(R.id.BTResetHud)
    val btLogs = state.activity.findViewById<View>(R.id.BTItemLogs)
    val hudOn = swHud?.isChecked == true
    val styleIndex = (spStyle?.selectedItemPosition ?: 1).coerceIn(0, 1)
    val modern = styleIndex == 1
    var theme by remember(revision) { mutableStateOf(WinlatorHUD.getThemePreference(state.activity)) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PrismSidebarInlineToggle(
                label = uiStr(R.string.sidebar_enable_hud),
                checked = hudOn
            ) {
                swHud?.isChecked = it
                state.refresh()
            }
            if (hudOn) {
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                Text(
                    uiStr(R.string.sidebar_style),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                AtelierSilkSegmentedPills(
                    options = listOf(
                        0 to uiStr(R.string.ui_classic),
                        1 to uiStr(R.string.ui_modern)
                    ),
                    selected = styleIndex,
                    onSelect = { index ->
                        if (spStyle != null && spStyle.selectedItemPosition != index) {
                            spStyle.setSelection(index, false)
                            spStyle.onItemSelectedListener?.onItemSelected(
                                spStyle, null, index, spStyle.adapter?.getItemId(index) ?: index.toLong()
                            )
                        }
                        state.refresh()
                    }
                )
            }
        }
    }

    if (hudOn && modern) {
        val expanded = state.advancedExpanded[R.id.LLSubFPS] == true
        PrismSidebarAdvancedToggle(
            label = uiStr(if (expanded) R.string.prism_sidebar_more_collapse else R.string.prism_sidebar_more_expand),
            expanded = expanded,
            tokens = tokens
        ) { state.advancedExpanded[R.id.LLSubFPS] = !expanded }

        if (expanded) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cockpitCardFill(tokens),
                border = BorderStroke(0.5.dp, tokens.cardBorderColor)
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        uiStr(R.string.prism_sb_appearance),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        uiStr(R.string.prism_hud_theme_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AtelierSilkSegmentedPills(
                        options = listOf(
                            WinlatorHUD.THEME_TITANIUM_DARK to uiStr(R.string.prism_theme_titanium_dark_name),
                            WinlatorHUD.THEME_TITANIUM_LIGHT to uiStr(R.string.prism_theme_titanium_light_name)
                        ),
                        selected = theme,
                        onSelect = { value ->
                            WinlatorHUD.setThemePreference(state.activity, value)
                            theme = value
                            state.refresh()
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                    HudLegacySliderRow(
                        label = uiStr(R.string.sidebar_hud_size),
                        slider = sbScale,
                        revision = revision,
                        refresh = state::refresh,
                        isScale = true
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                    HudLegacySliderRow(
                        label = uiStr(R.string.sidebar_hud_opacity),
                        slider = sbAlpha,
                        revision = revision,
                        refresh = state::refresh,
                        isScale = false
                    )
                }
            }

            val metricsGroup = remember(revision) {
                state.activity.findViewById<ViewGroup>(R.id.LLModernHudOptions)
                    ?.findViewWithTag<ViewGroup>("winz-hud-options-v2")
            }
            if (metricsGroup != null) {
                HudCheckboxGrid(
                    group = metricsGroup,
                    revision = revision,
                    refresh = state::refresh,
                    tokens = tokens,
                    title = uiStr(R.string.sidebar_hud_metrics)
                )
            }
        }
    }

    val actions = remember(revision, hudOn) {
        listOfNotNull(
            btReport?.takeIf { it.visibility == View.VISIBLE }?.let { labelOf(it).ifBlank { uiStr(R.string.prism_report_btn) } to it },
            btReset?.takeIf { it.visibility == View.VISIBLE }?.let { labelOf(it).ifBlank { uiStr(R.string.sidebar_reset_hud) } to it },
            btLogs?.takeIf { it.visibility == View.VISIBLE }?.let { labelOf(it).ifBlank { "Logs" } to it }
        )
    }
    if (actions.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            actions.forEach { (label, target) ->
                OutlinedButton(
                    onClick = { target.performClick(); state.refresh() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(0.5.dp, tokens.cardBorderColor),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = cockpitCardFill(tokens),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HudLegacySliderRow(
    label: String,
    slider: LegacySlider?,
    revision: Int,
    refresh: () -> Unit,
    isScale: Boolean
) {
    if (slider == null) return
    var value by remember(slider, revision) { mutableFloatStateOf(slider.value) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            val display = if (isScale) {
                String.format(Locale.US, "%.2f×", 1f + (value - 50f) / 50f)
            } else {
                "${value.roundToInt()}%"
            }
            Text(
                display,
                style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSlider(
            value = value.coerceIn(slider.minValue, slider.maxValue),
            onValueChange = {
                value = it
                slider.value = it
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, false)
            },
            onValueChangeFinished = {
                slider.onValueChangeListener?.onValueChangeListener(slider, slider.value, true)
                refresh()
            },
            valueRange = slider.minValue..slider.maxValue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PrismPointerModeCard(state: ModernSidebarController, tokens: PrismVisualTokens) {
    @Suppress("UNUSED_VARIABLE") val snap = state.revision
    val mode = state.activity.sidebarPointerMode
    val entries = listOf(
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH to uiStr(R.string.prism_touch_mode_direct),
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_TOUCHPAD to uiStr(R.string.prism_touch_mode_trackpad),
        com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_RELATIVE_MOUSE to uiStr(R.string.prism_touch_mode_relative)
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(uiStr(R.string.prism_touch_mode_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            AtelierSilkSegmentedPills(
                options = entries,
                selected = mode,
                onSelect = { modeId ->
                    state.activity.setSidebarPointerMode(modeId)
                    state.refresh()
                }
            )
            if (mode == com.winlator.cmod.inputcontrols.PrismTouchConfig.MODE_DIRECT_TOUCH) {
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
                PrismSidebarInlineToggle(
                    label = uiStr(R.string.prism_touch_assist_pill),
                    checked = state.activity.isTouchAssistPillEnabled
                ) { state.activity.setTouchAssistPillEnabled(it); state.refresh() }
                PrismSidebarInlineToggle(
                    label = uiStr(R.string.prism_touch_right_click_mode),
                    checked = state.activity.isDirectRightClickMode
                ) { state.activity.setDirectRightClickMode(it); state.refresh() }
                PrismSidebarInlineToggle(
                    label = uiStr(R.string.prism_touch_long_press_rclick),
                    checked = state.activity.isTouchLongPressRightClickEnabled
                ) { state.activity.setTouchLongPressRightClickEnabled(it); state.refresh() }
                PrismSidebarInlineToggle(
                    label = uiStr(R.string.prism_touch_visual_ripple),
                    checked = state.activity.isTouchVisualRippleEnabled
                ) { state.activity.setTouchVisualRippleEnabled(it); state.refresh() }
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
        Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            AtelierSwitch(
                checked = checked,
                onCheckedChange = onChange,
                modifier = Modifier.graphicsLayer { scaleX = .76f; scaleY = .76f }
            )
        }
    }
}

@Composable
private fun RuntimeStatusCard(rows: Array<out Array<out String>>, tokens: PrismVisualTokens) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cockpitCardFill(tokens),
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(uiStr(R.string.ui_runtime_status), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row[0], Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(
                        row[1],
                        Modifier.weight(1.6f),
                        style = MaterialTheme.typography.bodySmall.technicalMonospace(),
                        color = when (row[2]) {
                            "active" -> tokens.statusGreen
                            "warning" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HudCheckboxGrid(group: ViewGroup, revision: Int, refresh: () -> Unit, tokens: PrismVisualTokens, title: String? = null) {
    @Suppress("UNUSED_VARIABLE") val snapshot = revision
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cockpitCardFill(tokens),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (!title.isNullOrBlank()) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 4.dp)
                )
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
            }
            for (i in 0 until group.childCount) {
                val row = group.getChildAt(i)
                if (row is android.widget.Switch) {
                    HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 6.dp), thickness = 0.5.dp, color = tokens.dividerColor)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .toggleable(row.isChecked, role = Role.Switch, onValueChange = {
                                row.isChecked = it; refresh()
                            }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            row.text.toString(),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                            AtelierSwitch(
                                checked = row.isChecked,
                                onCheckedChange = { row.isChecked = it; refresh() },
                                modifier = Modifier.graphicsLayer { scaleX = .76f; scaleY = .76f }
                            )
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
    Row(
        modifier
            .heightIn(min = 44.dp)
            .toggleable(
                checked,
                enabled = field.isEnabled,
                role = Role.Checkbox,
                onValueChange = { field.isChecked = it; refresh() }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Checkbox(
            checked,
            null,
            Modifier.size(20.dp),
            enabled = field.isEnabled,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Text(
            field.text.toString(),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            softWrap = field.text.contains(' '),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
