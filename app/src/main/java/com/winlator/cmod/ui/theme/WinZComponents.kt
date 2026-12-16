package com.winlator.cmod.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

// Motion and component geometry adapted from teldommm/WinLite. Ludashi's six palettes
// remain the source of every control colour; no fixed WinLite blue is introduced.
@Composable fun controlAccentColor(): Color = MaterialTheme.colorScheme.primary
@Composable fun destructiveColor(): Color = MaterialTheme.colorScheme.error
@Composable fun hairlineColor(): Color = MaterialTheme.colorScheme.outlineVariant
@Composable fun dividerColor(): Color = LocalPrismVisualTokens.current.dividerColor
@Composable fun sidebarCardFillColor(): Color = MaterialTheme.colorScheme.surfaceVariant
@Composable fun sidebarRailHighlightColor(): Color = MaterialTheme.colorScheme.primaryContainer
@Composable fun accentSwitchColors(): SwitchColors {
    val tokens = LocalPrismVisualTokens.current
    return SwitchDefaults.colors(
        checkedThumbColor = tokens.switchCheckedThumb,
        checkedTrackColor = tokens.switchCheckedTrack,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = tokens.switchUncheckedThumb,
        uncheckedTrackColor = tokens.switchUncheckedTrack,
        uncheckedBorderColor = tokens.cardBorderColor
    )
}
@Composable fun WinZOverlayTheme(content: @Composable () -> Unit) {
    com.winlator.cmod.ui.UiStrings.install(androidx.compose.ui.platform.LocalContext.current)
    val theme = WinlatorThemeManager.currentTheme()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val colors = winlatorColorScheme(theme, systemDark)
    val tokens = prismVisualTokens(theme, systemDark)
    val (rawDensity, adaptedDensity) = rememberPrismAdaptiveDensityPair()
    CompositionLocalProvider(
        LocalPrismVisualTokens provides tokens,
        LocalPrismRawDensity provides rawDensity,
        LocalDensity provides adaptedDensity
    ) {
        MaterialTheme(colorScheme = colors, typography = WinlatorTypography, shapes = WinlatorShapes, content = content)
    }
}
object WinZShapes {
    val ExtraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    val Small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    val Medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val Large = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    val ExtraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
}
val DialogScrimColor = Color.Black.copy(alpha = 0.48f)
@Composable fun isCompactDialogHeight() = LocalConfiguration.current.screenHeightDp < 480
@Composable fun ThemedDialog(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest) { ThemedDialogSurface(modifier, content) }
}
@Composable fun ThemedDialogSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val reducedMotion = rememberReducedMotion()
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) { entered = true }
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = WinZMotion.enter(WinZMotion.DurationM),
        label = "dialogAlpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.95f,
        animationSpec = WinZMotion.springSmooth(),
        label = "dialogScale"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 18f,
        animationSpec = WinZMotion.springSmooth(),
        label = "dialogOffsetY"
    )
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier
            .widthIn(max = if (isCompactDialogHeight()) 560.dp else 420.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                translationY = offsetY
            },
        shape = WinZShapes.Large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable fun ThemedDialogTitle(text: String, leading: (@Composable () -> Unit)? = null) {
    if (text.isBlank() && leading == null) return
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        leading?.invoke()
        if (leading != null) Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = dividerColor())
}
@Composable fun ColumnScope.ThemedDialogScrollBody(modifier: Modifier = Modifier, verticalArrangement: Arrangement.Vertical = Arrangement.Top, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = verticalArrangement, content = content)
}

fun androidx.compose.ui.text.TextStyle.tabularNumbers() = copy(fontFeatureSettings = "tnum")
