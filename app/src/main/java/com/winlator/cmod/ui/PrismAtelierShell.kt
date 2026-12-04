package com.winlator.cmod.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R

private data class PrismNavDestination(
    val menuId: Int,
    val labelRes: Int,
    val icon: ImageVector
)

private val PrismDestinations = listOf(
    PrismNavDestination(R.id.main_menu_shortcuts, R.string.prism_nav_library_short, Icons.Outlined.GridView),
    PrismNavDestination(R.id.main_menu_containers, R.string.prism_nav_containers_short, Icons.Outlined.Dns),
    PrismNavDestination(R.id.main_menu_input_controls, R.string.prism_nav_controls_short, Icons.Outlined.SportsEsports),
    PrismNavDestination(R.id.main_menu_settings, R.string.prism_nav_settings_short, Icons.Outlined.Tune)
)

/**
 * Bespoke Atelier brand crest:
 * - Real smoked-crystal Prism launcher icon in a hairline-rimmed 28dp squircle
 * - Architectural hairline geometric vector wordmark ("prism") with signature Champagne diamond dot
 * - Delicate hairline-pill edition signature ("v5" / "Lite")
 */
@Composable
fun PrismAtelierWordmark(
    modifier: Modifier = Modifier,
    onArtwork: Boolean = false
) {
    val inkColor = if (onArtwork) Color(0xFFF6F3EC) else MaterialTheme.colorScheme.onBackground
    val accentColor = if (onArtwork) Color(0xFFD4BA8B) else MaterialTheme.colorScheme.primary
    val badgeBg = accentColor.copy(alpha = if (onArtwork) 0.18f else 0.11f)
    val badgeRing = accentColor.copy(alpha = if (onArtwork) 0.45f else 0.34f)
    val editionLabel = if (BuildConfig.IS_LITE) "Lite" else "2.0"

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.winlator_launcher_full),
            contentDescription = "Winlator Prism",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(0.65.dp, badgeRing, RoundedCornerShape(8.dp))
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            ArchitecturalPrismWordmarkVector(
                inkColor = inkColor,
                accentColor = accentColor,
                modifier = Modifier.size(width = 66.dp, height = 19.dp)
            )
            Surface(
                shape = CircleShape,
                color = badgeBg,
                border = BorderStroke(0.65.dp, badgeRing)
            ) {
                Text(
                    text = editionLabel,
                    color = accentColor,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                )
            }
        }
    }
}

/**
 * Resolution-independent architectural hairline vector lettering for "prism" (132x36 coordinate box).
 * Matches the user-approved minimalist slender geometric curves with a Champagne diamond dot above 'i'.
 */
@Composable
private fun ArchitecturalPrismWordmarkVector(
    inkColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 132f
        val sy = size.height / 36f
        val stroke = Stroke(
            width = 2.05f * ((sx + sy) * 0.5f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        val letters = Path().apply {
            // p
            moveTo(8f * sx, 31.5f * sy)
            lineTo(8f * sx, 12f * sy)
            moveTo(8f * sx, 18f * sy)
            cubicTo(8f * sx, 12.4f * sy, 13f * sx, 10.4f * sy, 18f * sx, 10.4f * sy)
            cubicTo(23.6f * sx, 10.4f * sy, 27.6f * sx, 14f * sy, 27.6f * sx, 19.5f * sy)
            cubicTo(27.6f * sx, 25f * sy, 23.6f * sx, 28.2f * sy, 18f * sx, 28.2f * sy)
            cubicTo(13f * sx, 28.2f * sy, 8f * sx, 25.5f * sy, 8f * sx, 20f * sy)

            // r
            moveTo(39f * sx, 28.2f * sy)
            lineTo(39f * sx, 11.4f * sy)
            moveTo(39f * sx, 17.6f * sy)
            cubicTo(40.6f * sx, 12.8f * sy, 44.6f * sx, 10.8f * sy, 49.6f * sx, 11.2f * sy)

            // i stem
            moveTo(60f * sx, 28.2f * sy)
            lineTo(60f * sx, 12f * sy)

            // s
            moveTo(84f * sx, 14.2f * sy)
            cubicTo(82.4f * sx, 11.5f * sy, 79f * sx, 10.4f * sy, 75.5f * sx, 10.8f * sy)
            cubicTo(71.4f * sx, 11.2f * sy, 69.5f * sx, 13.5f * sy, 70f * sx, 15.9f * sy)
            cubicTo(70.5f * sx, 18.2f * sy, 74f * sx, 18.8f * sy, 77.8f * sx, 19.4f * sy)
            cubicTo(82f * sx, 20f * sy, 85f * sx, 21.5f * sy, 84.8f * sx, 24.4f * sy)
            cubicTo(84.5f * sx, 27.3f * sy, 81f * sx, 28.6f * sy, 76.5f * sx, 28.4f * sy)
            cubicTo(72.8f * sx, 28.2f * sy, 70.2f * sx, 26.8f * sy, 69.2f * sx, 24.8f * sy)

            // m
            moveTo(96f * sx, 28.2f * sy)
            lineTo(96f * sx, 11.4f * sy)
            moveTo(96f * sx, 17f * sy)
            cubicTo(97.5f * sx, 12.4f * sy, 101f * sx, 10.8f * sy, 104.5f * sx, 10.8f * sy)
            cubicTo(108.5f * sx, 10.8f * sy, 110.8f * sx, 13.2f * sy, 111f * sx, 17.5f * sy)
            lineTo(111f * sx, 28.2f * sy)
            moveTo(111f * sx, 17f * sy)
            cubicTo(112.5f * sx, 12.4f * sy, 116f * sx, 10.8f * sy, 119.5f * sx, 10.8f * sy)
            cubicTo(123.5f * sx, 10.8f * sy, 126f * sx, 13.2f * sy, 126f * sx, 17.5f * sy)
            lineTo(126f * sx, 28.2f * sy)
        }
        drawPath(path = letters, color = inkColor, style = stroke)

        // Signature Champagne diamond prism dot over 'i'
        val diamond = Path().apply {
            moveTo(60f * sx, 3.8f * sy)
            lineTo(62.8f * sx, 6.7f * sy)
            lineTo(60f * sx, 9.6f * sy)
            lineTo(57.2f * sx, 6.7f * sy)
            close()
        }
        drawPath(path = diamond, color = accentColor)
    }
}

/**
 * Floating Silk Pills top navigation cluster (微光胶囊) — zero outer container box,
 * luminous tactile pill on active tab with Champagne hairline ring and gentle ambient lift.
 */
@Composable
fun PrismFloatingSilkTabs(
    selectedDestination: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onArtwork: Boolean = false
) {
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.55f
    val activeFill = when {
        onArtwork -> Color(0xFF141310).copy(alpha = 0.72f)
        isLight -> MaterialTheme.colorScheme.surface
        else -> Color(0xFF25231E)
    }
    val activeAccent = if (onArtwork) Color(0xFFD4BA8B) else MaterialTheme.colorScheme.primary
    val activeRing = activeAccent.copy(alpha = if (onArtwork) 0.52f else if (isLight) 0.34f else 0.38f)
    val activeText = if (onArtwork) Color(0xFFF6F3EC) else MaterialTheme.colorScheme.onBackground
    val idleText = if (onArtwork) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val narrowPortrait = !compact && screenWidthDp < 420

    Row(
        modifier = modifier,
        horizontalArrangement = if (narrowPortrait) Arrangement.SpaceBetween else Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PrismDestinations.forEach { dest ->
            val selected = dest.menuId == selectedDestination
            val pillBg by animateColorAsState(
                targetValue = if (selected) activeFill else Color.Transparent,
                animationSpec = tween(210),
                label = "silkPillBg"
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) activeRing else Color.Transparent,
                animationSpec = tween(210),
                label = "silkPillBorder"
            )
            val iconColor by animateColorAsState(
                targetValue = if (selected) activeAccent else idleText,
                animationSpec = tween(200),
                label = "silkPillIcon"
            )
            val labelColor by animateColorAsState(
                targetValue = if (selected) activeText else idleText,
                animationSpec = tween(200),
                label = "silkPillText"
            )

            Surface(
                onClick = { if (!selected) onSelect(dest.menuId) },
                modifier = if (compact || narrowPortrait) Modifier else Modifier.weight(1f),
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(0.75.dp, borderColor),
                shadowElevation = if (selected && isLight && !onArtwork) 2.dp else 0.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = when {
                            compact -> 13.dp
                            narrowPortrait -> 7.dp
                            else -> 6.dp
                        },
                        vertical = if (compact || narrowPortrait) 7.dp else 8.dp
                    ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = dest.icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(if (narrowPortrait) 14.dp else 15.dp)
                    )
                    Spacer(Modifier.width(if (narrowPortrait) 3.dp else 5.dp))
                    Text(
                        text = uiStr(dest.labelRes),
                        color = labelColor,
                        fontSize = if (narrowPortrait) 11.5.sp else 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Scheme B Zero-Bottom-Bar Pure Gallery Studio Header.
 * Automatically renders a 2-tier editorial header in Portrait and a single unified architectural bar in Landscape.
 */
@Composable
fun PrismAtelierStudioHeader(
    activity: MainActivity?,
    selectedDestination: Int,
    modifier: Modifier = Modifier,
    onArtwork: Boolean = false,
    backTitle: String? = null,
    onBack: (() -> Unit)? = null,
    subHeader: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val navigate: (Int) -> Unit = { destId -> activity?.navigateToMainDestination(destId) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        if (backTitle != null && onBack != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierActionButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = uiStr(R.string.ui_back),
                    onArtwork = onArtwork,
                    onClick = onBack
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = backTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (onArtwork) Color.White else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
            if (!onArtwork) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f))
            }
            return@Column
        }

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrismAtelierWordmark(onArtwork = onArtwork)
                Spacer(Modifier.weight(1f))
                PrismFloatingSilkTabs(
                    selectedDestination = selectedDestination,
                    onSelect = navigate,
                    compact = true,
                    onArtwork = onArtwork
                )
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
            if (subHeader != null) {
                subHeader()
            }
            if (!onArtwork) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        } else {
            // Portrait Tier 1: Real Prism Icon + Architectural Hairline Wordmark + Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrismAtelierWordmark(onArtwork = onArtwork)
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
            if (subHeader != null) {
                subHeader()
            }
            // Portrait Tier 2: Floating Silk Pills Tab Cluster
            PrismFloatingSilkTabs(
                selectedDestination = selectedDestination,
                onSelect = navigate,
                compact = false,
                onArtwork = onArtwork,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            )
            if (!onArtwork) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
fun AtelierActionButton(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    onArtwork: Boolean = false,
    onClick: () -> Unit
) {
    val accent = if (onArtwork) Color(0xFFD4BA8B) else MaterialTheme.colorScheme.primary
    val bg = when {
        accented && onArtwork -> Color(0xFF141310).copy(alpha = 0.68f)
        accented -> MaterialTheme.colorScheme.surface
        else -> Color.Transparent
    }
    val border = if (accented) BorderStroke(0.75.dp, accent.copy(alpha = 0.36f)) else null
    val tint = when {
        accented -> accent
        onArtwork -> Color(0xFFF6F3EC).copy(alpha = 0.86f)
        else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.80f)
    }

    Surface(
        onClick = onClick,
        modifier = modifier.size(36.dp),
        shape = CircleShape,
        color = bg,
        border = border,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
fun AtelierOrientationMenuButton(
    activity: MainActivity?,
    onArtwork: Boolean = false,
    onImportShortcut: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val state = remember(activity, revision) {
        Triple(
            activity?.isOrientationLocked ?: false,
            activity?.isVerticalModeEnabled ?: false,
            activity?.isHorizontalModeEnabled ?: false
        )
    }
    val tint = if (onArtwork) Color(0xFFF6F3EC).copy(alpha = 0.86f)
    else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.80f)

    Box {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = Color.Transparent
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_orientation),
                    contentDescription = uiStr(R.string.ui_lock_screen_orientation),
                    tint = tint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            if (onImportShortcut != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.FileDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    text = { Text(uiStr(R.string.ui_preset_import_shortcut)) },
                    onClick = {
                        expanded = false
                        onImportShortcut()
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            DropdownMenuItem(
                text = { Text(uiStr(R.string.ui_lock_screen_orientation)) },
                trailingIcon = {
                    AtelierSwitch(checked = state.first, onCheckedChange = {
                        activity?.toggleOrientationLock()
                        revision++
                    })
                },
                onClick = {
                    activity?.toggleOrientationLock()
                    revision++
                }
            )
            DropdownMenuItem(
                text = { Text(uiStr(R.string.ui_vertical_mode)) },
                trailingIcon = {
                    AtelierSwitch(checked = state.second, onCheckedChange = {
                        activity?.toggleVerticalMode()
                        revision++
                    })
                },
                onClick = {
                    activity?.toggleVerticalMode()
                    revision++
                }
            )
            DropdownMenuItem(
                text = { Text(uiStr(R.string.ui_horizontal_mode)) },
                trailingIcon = {
                    AtelierSwitch(checked = state.third, onCheckedChange = {
                        activity?.toggleHorizontalMode()
                        revision++
                    })
                },
                onClick = {
                    activity?.toggleHorizontalMode()
                    revision++
                }
            )
        }
    }
}

// ============================================================================
// Unified Atelier Design System Primitives (Shared across all 4 Panels!)
// ============================================================================

@Composable
fun AtelierSectionEyebrow(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
fun AtelierGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun AtelierHairlineDivider(
    modifier: Modifier = Modifier,
    insetStart: Dp = 16.dp,
    insetEnd: Dp = 16.dp
) {
    HorizontalDivider(
        modifier = modifier.padding(start = insetStart, end = insetEnd),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    )
}

@Composable
fun AtelierIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    size: Dp = 36.dp
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg = if (active) accent.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surfaceVariant
    val border = if (active) accent.copy(alpha = 0.24f) else MaterialTheme.colorScheme.outlineVariant
    val tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(0.5.dp, border),
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
fun AtelierSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = MaterialTheme.colorScheme.surface,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
        )
    )
}

@Composable
fun AtelierSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent
        )
    )
}

/**
 * Floating Silk Pill Segmented Control — shares the exact luminous capsule feel of the top navigation cluster.
 */
@Composable
fun <T> AtelierSilkSegmentedPills(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.55f
    val activeFill = if (isLight) MaterialTheme.colorScheme.surface else Color(0xFF25231E)
    val activeRing = MaterialTheme.colorScheme.primary.copy(alpha = if (isLight) 0.34f else 0.40f)
    val hasLongLabel = options.any { it.second.length >= 13 }
    val compact = options.size >= 4 || hasLongLabel

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        options.forEach { (id, label) ->
            val isSelected = id == selected
            val bg by animateColorAsState(
                targetValue = if (isSelected) activeFill else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                animationSpec = tween(200),
                label = "segBg"
            )
            val border by animateColorAsState(
                targetValue = if (isSelected) activeRing else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                animationSpec = tween(200),
                label = "segBorder"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(180),
                label = "segText"
            )

            Surface(
                onClick = { onSelect(id) },
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp),
                shape = CircleShape,
                color = bg,
                border = BorderStroke(0.75.dp, border),
                shadowElevation = if (isSelected && isLight) 1.5.dp else 0.dp,
                tonalElevation = 0.dp
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = if (compact) 3.dp else 6.dp)
                ) {
                    Text(
                        text = label,
                        style = when {
                            hasLongLabel -> MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, letterSpacing = 0.sp)
                            compact -> MaterialTheme.typography.labelMedium
                            else -> MaterialTheme.typography.labelLarge
                        },
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
