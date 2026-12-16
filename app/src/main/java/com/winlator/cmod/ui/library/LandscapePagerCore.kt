package com.winlator.cmod.ui.library

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.os.BatteryManager
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.drawerlayout.widget.DrawerLayout
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.inputcontrols.ExternalController
import com.winlator.cmod.ui.KeepLandscapeChromeHidden
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal sealed interface ConsoleGamepadAction {
    data class SelectIndex(val index: Int) : ConsoleGamepadAction
    data object LaunchSelected : ConsoleGamepadAction
    data object OpenDetails : ConsoleGamepadAction
    data class SwitchMainTab(val menuId: Int) : ConsoleGamepadAction
}

private val ConsoleMainTabs = intArrayOf(
    R.id.main_menu_shortcuts,
    R.id.main_menu_containers,
    R.id.main_menu_input_controls,
    R.id.main_menu_settings
)

internal fun resolveConsoleGamepadAction(
    keyCode: Int,
    currentIndex: Int,
    itemCount: Int,
    currentDestination: Int = R.id.main_menu_shortcuts
): ConsoleGamepadAction? {
    if (itemCount <= 0) return null
    val clamped = currentIndex.coerceIn(0, itemCount - 1)
    return when (keyCode) {
        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
            if (clamped > 0) ConsoleGamepadAction.SelectIndex(clamped - 1) else null
        }
        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (clamped < itemCount - 1) ConsoleGamepadAction.SelectIndex(clamped + 1) else null
        }
        AndroidKeyEvent.KEYCODE_BUTTON_A,
        AndroidKeyEvent.KEYCODE_ENTER,
        AndroidKeyEvent.KEYCODE_DPAD_CENTER -> ConsoleGamepadAction.LaunchSelected
        AndroidKeyEvent.KEYCODE_BUTTON_X -> ConsoleGamepadAction.OpenDetails
        AndroidKeyEvent.KEYCODE_BUTTON_L1 -> {
            val idx = ConsoleMainTabs.indexOf(currentDestination).takeIf { it >= 0 } ?: 0
            val next = ConsoleMainTabs[(idx - 1 + ConsoleMainTabs.size) % ConsoleMainTabs.size]
            ConsoleGamepadAction.SwitchMainTab(next)
        }
        AndroidKeyEvent.KEYCODE_BUTTON_R1 -> {
            val idx = ConsoleMainTabs.indexOf(currentDestination).takeIf { it >= 0 } ?: 0
            val next = ConsoleMainTabs[(idx + 1) % ConsoleMainTabs.size]
            ConsoleGamepadAction.SwitchMainTab(next)
        }
        else -> null
    }
}

/**
 * Wide Pro Stage for Landscape Library:
 * - Full-bleed background with smooth Crossfade(tween(360)) + dominant-color ambient glow + neutral scrim
 * - Top frosted status strip (live clock, battery %, connected physical gamepad pill)
 * - Center-stage title, tabular monospace environment/FPS pills, monochrome Launch CTA + Details & Presets pills
 * - Wide bottom horizontal cover ribbon supporting both touch flicking & full physical gamepad navigation
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LandscapePagerCore(
    items: List<LibraryItem>,
    selectedShortcutPath: MutableState<String?>,
    callbacks: LibraryCallbacks,
    header: @Composable () -> Unit,
    footerActions: @Composable (LibraryItem) -> Unit
) {
    if (items.isEmpty()) return

    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity = context as? MainActivity
    val prefs = remember(appContext) {
        appContext.getSharedPreferences("library_compose_state", Context.MODE_PRIVATE)
    }

    var activeIndex by remember(items.map { it.id }) {
        val found = items.indexOfFirst { it.shortcutPath == selectedShortcutPath.value }
        mutableIntStateOf(if (found >= 0) found else 0)
    }
    val safeIndex = activeIndex.coerceIn(items.indices)
    val item = items[safeIndex]
    val ribbonState = rememberLazyListState(initialFirstVisibleItemIndex = safeIndex)
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pendingFocusIndex by remember { mutableIntStateOf(-1) }

    KeepLandscapeChromeHidden(activity)

    DisposableEffect(activity) {
        val drawer = activity?.findViewById<DrawerLayout>(R.id.DrawerLayout)
        drawer?.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        onDispose {
            drawer?.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        }
    }

    fun selectIndex(nextIndex: Int, moveFocus: Boolean = false) {
        val clamped = nextIndex.coerceIn(items.indices)
        activeIndex = clamped
        if (moveFocus) pendingFocusIndex = clamped
        val chosen = items[clamped]
        selectedShortcutPath.value = chosen.shortcutPath
        prefs.edit().putString("selected_shortcut_path", chosen.shortcutPath).apply()
    }

    LaunchedEffect(selectedShortcutPath.value, items.size) {
        val target = items.indexOfFirst { it.shortcutPath == selectedShortcutPath.value }
        if (target >= 0 && target != activeIndex) {
            activeIndex = target
        }
    }

    // Live clock + battery % + physical gamepad status strip
    val statusState = rememberConsoleSystemStatus(appContext)

    LaunchedEffect(safeIndex, pendingFocusIndex) {
        if (safeIndex in items.indices) {
            ribbonState.animateScrollToItem(safeIndex)
            if (pendingFocusIndex == safeIndex) {
                val requester = cardFocusRequesters[items[safeIndex].id]
                if (requester != null) {
                    runCatching { requester.requestFocus() }
                }
                pendingFocusIndex = -1
            }
        }
    }

    // Acquire initial focus on the active ribbon card when a physical gamepad is connected
    // so cold-start D-pad/A/X/L1/R1 navigation works immediately without hijacking touch mode.
    LaunchedEffect(statusState.gamepadConnected, items.isNotEmpty()) {
        if (statusState.gamepadConnected && items.isNotEmpty()) {
            val targetId = items[safeIndex].id
            cardFocusRequesters[targetId]?.let { requester ->
                runCatching { requester.requestFocus() }
            }
        }
    }

    LaunchedEffect(item.id) {
        // Trigger both cover and banner checks once per item so legacy SteamGridDB artwork
        // upgrades cleanly to official Steam covers and 1920x620/3840x1240 hero backdrops.
        callbacks.onArtworkNeeded(item.shortcutPath, "cover")
        callbacks.onArtworkNeeded(item.shortcutPath, "banner")
    }

    val posterPath = libraryPosterPath(item, preferBanner = true)
    val posterBmp = rememberLibraryPosterBitmap(posterPath, fullResolution = true)
    val iconBmp = rememberLibraryIconBitmap(item.iconPath, item.fallbackIcon)
    val dominantAccent = rememberDominantAccent(
        cacheKeySeed = "console:${item.id}:${posterPath ?: item.iconPath.orEmpty()}",
        bitmap = posterBmp ?: iconBmp
    )
    val tokens = LocalPrismVisualTokens.current
    val stageBase = if (!tokens.isLight) tokens.heroScrimBase else Color.Black
    val stageInk = Color(0xFFF5F5F7)
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val isLocal = !item.shortcutPath.startsWith("steam://")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(stageBase)
    ) {
        // 1. Full-bleed smooth Crossfade background (eliminates hard page cuts!)
        Crossfade(
            targetState = item,
            animationSpec = tween(360),
            label = "landscapeConsoleBackdrop"
        ) { target ->
            LibraryArtworkOrCartridge(
                item = target,
                preferBanner = true,
                fullResolution = true,
                forceDarkCartridge = true,
                showCartridgeText = false,
                applyKenBurns = true,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2. Dominant color ambient glow + neutral Pro Titanium scrim
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to stageBase.copy(alpha = 0.86f),
                        0.46f to stageBase.copy(alpha = 0.54f),
                        1.0f to dominantAccent.copy(alpha = if (tokens.isProTitanium) 0.16f else 0.22f)
                    )
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to stageBase.copy(alpha = 0.56f),
                        0.30f to Color.Transparent,
                        0.68f to stageBase.copy(alpha = 0.72f),
                        1.0f to stageBase.copy(alpha = 0.94f)
                    )
                )
            )
        )

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val ultraCompactHeight = maxHeight < 365.dp
            val compactHeight = maxHeight < 410.dp
            val narrowStage = maxWidth < 560.dp
            val ribbonCardWidth = when {
                ultraCompactHeight -> 72.dp
                compactHeight -> 82.dp
                else -> 98.dp
            }
            val ribbonCardHeight = when {
                ultraCompactHeight -> 98.dp
                compactHeight -> 114.dp
                else -> 138.dp
            }

            Column(Modifier.fillMaxSize()) {
                // Header + Filter row coordinated with PrismPersistentHeader (onArtwork = true)
                header()

                // Center-Stage Hero Information & Actions + Top-Right Status Strip
                // Gamepad key routing sits below header() so inline search TextField keeps Enter/arrows.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val action = resolveConsoleGamepadAction(
                                keyCode = keyEvent.nativeKeyEvent.keyCode,
                                currentIndex = safeIndex,
                                itemCount = items.size,
                                currentDestination = R.id.main_menu_shortcuts
                            ) ?: return@onPreviewKeyEvent false
                            when (action) {
                                is ConsoleGamepadAction.SelectIndex -> {
                                    selectIndex(action.index, moveFocus = true)
                                    true
                                }
                                ConsoleGamepadAction.LaunchSelected -> {
                                    callbacks.onRun(item.shortcutPath)
                                    true
                                }
                                ConsoleGamepadAction.OpenDetails -> {
                                    callbacks.onOpen(item.shortcutPath)
                                    true
                                }
                                is ConsoleGamepadAction.SwitchMainTab -> {
                                    activity?.navigateToMainDestination(action.menuId)
                                    true
                                }
                            }
                        }
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = if (narrowStage) 14.dp else 24.dp)
                ) {
                    ConsoleStatusStrip(
                        status = statusState,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 2.dp)
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val titleEndPad = when {
                            narrowStage -> if (statusState.gamepadConnected) 132.dp else 92.dp
                            statusState.gamepadConnected -> 208.dp
                            else -> 124.dp
                        }
                        Text(
                            text = item.name,
                            color = stageInk,
                            style = if (compactHeight) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (compactHeight) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = titleEndPad)
                        )

                        Spacer(Modifier.height(if (ultraCompactHeight) 4.dp else 7.dp))

                        // Environment / hardware / FPS monospace pills
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.lastAvgFps > 0) {
                                ConsoleSpecPill(
                                    text = uiStr(R.string.prism_lib_avg_fps_badge, item.lastAvgFps),
                                    accented = true,
                                    icon = Icons.Outlined.Speed
                                )
                            }
                            if (item.containerName.isNotBlank()) {
                                ConsoleSpecPill(text = item.containerName)
                            }
                            val compactRes = formatCompactScreenSize(item.screenSize)
                            if (compactRes.isNotBlank()) {
                                ConsoleSpecPill(text = compactRes)
                            }
                            if (item.frameGenBadge.isNotBlank()) {
                                ConsoleSpecPill(text = item.frameGenBadge, accented = true)
                            }
                            if (item.controlBadge.isNotBlank()) {
                                ConsoleSpecPill(text = resolveControlBadgeLabel(item.controlBadge))
                            }
                        }

                        Spacer(Modifier.height(if (ultraCompactHeight) 7.dp else if (compactHeight) 10.dp else 14.dp))

                        // High-contrast monochrome Launch CTA pill + frosted titanium Details & Presets pills
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val launchInteraction = remember { MutableInteractionSource() }
                            val ctaBg = when {
                                tokens.isProTitanium -> Color(0xFFF5F5F7)
                                !tokens.isLight -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.primaryContainer
                            }
                            val ctaFg = when {
                                tokens.isProTitanium -> Color(0xFF000000)
                                !tokens.isLight -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            Surface(
                                onClick = { callbacks.onRun(item.shortcutPath) },
                                interactionSource = launchInteraction,
                                modifier = Modifier
                                    .height(42.dp)
                                    .atelierPressScale(launchInteraction, 0.96f)
                                    .then(
                                        if (tokens.isProTitanium) {
                                            Modifier.prismSpectralBorder(
                                                shape = CircleShape,
                                                width = 1.dp,
                                                alpha = 0.95f
                                            )
                                        } else {
                                            Modifier
                                        }
                                    ),
                                shape = CircleShape,
                                color = ctaBg,
                                contentColor = ctaFg
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp))
                                    Text(
                                        text = uiStr(R.string.prism_lib_launch_now),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            ConsoleFrostedButton(
                                icon = Icons.Outlined.Tune,
                                label = uiStr(if (isLocal) R.string.prism_lib_quick_details else R.string.ui_view_details),
                                onClick = { callbacks.onOpen(item.shortcutPath) }
                            )

                            if (isLocal) {
                                ConsoleFrostedButton(
                                    icon = Icons.Outlined.AutoAwesome,
                                    label = uiStr(R.string.prism_lib_quick_presets),
                                    accented = true,
                                    onClick = {
                                        callbacks.onAction(
                                            item.shortcutPath,
                                            com.winlator.cmod.ui.report.PrismGamePresets.ACTION_OPEN_PRESETS
                                        )
                                    }
                                )
                            }

                            footerActions(item)
                        }
                    }
                }

                // Wide Bottom Horizontal Cover Ribbon (Touch Flicking + Full Gamepad Navigation)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (compactHeight) 8.dp else 14.dp)
                ) {
                    LazyRow(
                        state = ribbonState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        itemsIndexed(items, key = { _, candidate -> "ribbon:${candidate.id}" }) { idx, candidate ->
                            LaunchedEffect(candidate.id) {
                                callbacks.onArtworkNeeded(candidate.shortcutPath, "cover")
                            }
                            val cardRequester = remember(candidate.id) {
                                cardFocusRequesters.getOrPut(candidate.id) { FocusRequester() }
                            }
                            ConsoleCoverRibbonCard(
                                item = candidate,
                                selected = idx == safeIndex,
                                cardWidth = ribbonCardWidth,
                                cardHeight = ribbonCardHeight,
                                focusRequester = cardRequester,
                                onFocusSelected = { if (idx != safeIndex) selectIndex(idx) },
                                onTap = {
                                    if (idx == safeIndex) callbacks.onOpen(candidate.shortcutPath)
                                    else selectIndex(idx)
                                }
                            )
                        }
                    }

                    if (statusState.gamepadConnected) {
                        Text(
                            text = uiStr(R.string.prism_lib_gamepad_hint),
                            color = if (tokens.isProTitanium) stageInk.copy(alpha = 0.58f) else legacyStageAccent.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 24.dp, top = 5.dp)
                        )
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun ConsoleCoverRibbonCard(
    item: LibraryItem,
    selected: Boolean,
    cardWidth: androidx.compose.ui.unit.Dp,
    cardHeight: androidx.compose.ui.unit.Dp,
    focusRequester: FocusRequester,
    onFocusSelected: () -> Unit,
    onTap: () -> Unit
) {
    // Single focus node per card via clickable(interactionSource) + collectIsFocusedAsState()
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val interactionSource = remember(item.id) { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(14.dp)

    val breathingAlpha = if (isFocused) {
        val transition = rememberInfiniteTransition(label = "gamepadFocusPulse")
        transition.animateFloat(
            initialValue = 0.68f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "focusRingAlpha"
        ).value
    } else {
        if (selected) 0.92f else 0.22f
    }

    val scale by animateFloatAsState(
        targetValue = when {
            isFocused -> 1.04f
            selected -> 1.0f
            else -> 0.91f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "ribbonScale"
    )
    val liftDp by animateDpAsState(
        targetValue = when {
            isFocused -> (-4).dp
            selected -> (-2).dp
            else -> 0.dp
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "ribbonLift"
    )
    val active = selected || isFocused
    val useSpectralRim = tokens.isProTitanium && active
    val surfaceBorder = when {
        useSpectralRim -> null
        active -> BorderStroke(if (isFocused) 1.8.dp else 1.5.dp, legacyStageAccent.copy(alpha = breathingAlpha))
        else -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
    }

    Surface(
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftDp.toPx()
            }
            .then(
                if (useSpectralRim) {
                    Modifier.prismSpectralBorder(
                        shape = cardShape,
                        width = if (isFocused) 1.25.dp else 1.dp,
                        alpha = breathingAlpha
                    )
                } else {
                    Modifier
                }
            )
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                if (state.isFocused) onFocusSelected()
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap
            ),
        shape = cardShape,
        color = Color(0xFF141416),
        border = surfaceBorder,
        shadowElevation = if (isFocused) 10.dp else if (selected) 6.dp else 0.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            LibraryArtworkOrCartridge(
                item = item,
                preferBanner = false,
                fullResolution = false,
                forceDarkCartridge = true,
                showCartridgeText = false,
                modifier = Modifier.fillMaxSize()
            )
            if (!active) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))
                    )
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                Text(
                    text = item.name,
                    color = Color(0xFFF5F5F7),
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ConsoleSpecPill(
    text: String,
    accented: Boolean = false,
    icon: ImageVector? = null
) {
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val bg = when {
        tokens.isProTitanium && accented -> Color(0xCC222226)
        tokens.isProTitanium -> Color(0xA6141416)
        accented -> legacyStageAccent.copy(alpha = 0.22f)
        else -> Color(0xA6141416)
    }
    val border = when {
        tokens.isProTitanium -> Color.White.copy(alpha = if (accented) 0.24f else 0.12f)
        accented -> legacyStageAccent.copy(alpha = 0.48f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val fg = when {
        tokens.isProTitanium && accented -> Color(0xFFF5F5F7)
        tokens.isProTitanium -> Color(0xFFD1D1D6)
        accented -> legacyStageAccent
        else -> Color(0xFFF5F5F7).copy(alpha = 0.88f)
    }
    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.65.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.5.sp),
                fontWeight = if (accented) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ConsoleFrostedButton(
    icon: ImageVector,
    label: String,
    accented: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val interaction = remember { MutableInteractionSource() }
    val bg = if (tokens.isProTitanium && accented) Color(0xBF222226) else Color(0xA6141416)
    val borderColor = when {
        tokens.isProTitanium -> Color.White.copy(alpha = if (accented) 0.24f else 0.12f)
        accented -> legacyStageAccent.copy(alpha = 0.48f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val iconTint = if (tokens.isProTitanium) Color(0xFFF5F5F7)
    else if (accented) legacyStageAccent else Color(0xFFF5F5F7)

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .height(42.dp)
            .atelierPressScale(interaction, 0.96f),
        shape = CircleShape,
        color = bg,
        contentColor = Color(0xFFF5F5F7),
        border = BorderStroke(0.75.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                icon,
                null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class ConsoleSystemStatus(
    val clockText: String,
    val batteryPct: Int,
    val gamepadConnected: Boolean
)

@Composable
private fun rememberConsoleSystemStatus(context: Context): ConsoleSystemStatus {
    var clock by remember { mutableStateOf(formatConsoleClock()) }
    var battery by remember { mutableIntStateOf(readBatteryPercent(context)) }
    var gamepadConnected by remember { mutableStateOf(detectConnectedGamepad()) }

    LaunchedEffect(Unit) {
        while (true) {
            clock = formatConsoleClock()
            battery = readBatteryPercent(context)
            delay(30_000L)
        }
    }

    DisposableEffect(context) {
        val inputManager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                gamepadConnected = detectConnectedGamepad()
            }
            override fun onInputDeviceRemoved(deviceId: Int) {
                gamepadConnected = detectConnectedGamepad()
            }
            override fun onInputDeviceChanged(deviceId: Int) {
                gamepadConnected = detectConnectedGamepad()
            }
        }
        runCatching { inputManager?.registerInputDeviceListener(listener, null) }
        onDispose {
            runCatching { inputManager?.unregisterInputDeviceListener(listener) }
        }
    }

    return ConsoleSystemStatus(clock, battery, gamepadConnected)
}

@Composable
private fun ConsoleStatusStrip(
    status: ConsoleSystemStatus,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (status.gamepadConnected) {
            Surface(
                shape = CircleShape,
                color = if (tokens.isProTitanium) Color(0xA6141416) else legacyStageAccent.copy(alpha = 0.22f),
                border = BorderStroke(
                    0.65.dp,
                    if (tokens.isProTitanium) Color.White.copy(alpha = 0.16f) else legacyStageAccent.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (tokens.isProTitanium) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(tokens.statusGreen)
                        )
                    }
                    Icon(
                        Icons.Outlined.SportsEsports,
                        contentDescription = null,
                        tint = if (tokens.isProTitanium) Color(0xFFF5F5F7) else legacyStageAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = uiStr(R.string.prism_lib_gamepad_connected),
                        color = Color(0xFFF5F5F7),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = Color(0xA6141416),
            border = BorderStroke(0.65.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = status.clockText,
                    color = Color(0xFFF5F5F7),
                    style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.5.sp)
                )
                if (status.batteryPct in 0..100) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(
                            Icons.Outlined.BatteryStd,
                            contentDescription = null,
                            tint = if (tokens.isProTitanium) Color(0xFFD1D1D6) else legacyStageAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${status.batteryPct}%",
                            color = Color(0xFFD1D1D6),
                            style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.5.sp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatConsoleClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun readBatteryPercent(context: Context): Int = runCatching {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
}.getOrDefault(-1)

private fun detectConnectedGamepad(): Boolean = runCatching {
    ExternalController.getControllers().isNotEmpty()
}.getOrDefault(false)
