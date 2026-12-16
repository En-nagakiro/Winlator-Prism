package com.winlator.cmod.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.ui.PrismAtelierWordmark
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.prismSpectralBrush
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinlatorTechnicalStyle
import com.winlator.cmod.ui.theme.WinlatorThemeManager
import com.winlator.cmod.ui.theme.WinlatorThemeType
import com.winlator.cmod.ui.theme.winlatorThemePreview
import com.winlator.cmod.ui.uiStr

internal val FlagshipThemes = listOf(
    WinlatorThemeType.AUTO,
    WinlatorThemeType.TITANIUM_LIGHT,
    WinlatorThemeType.TITANIUM_DARK
)

internal val ExtraThemes = listOf(
    WinlatorThemeType.WHITE,
    WinlatorThemeType.BLACK,
    WinlatorThemeType.AMOLED,
    WinlatorThemeType.BLUE,
    WinlatorThemeType.RED,
    WinlatorThemeType.PURPLE
)

@Composable
internal fun OnboardingThemeScreen(
    gpuStatus: OnboardingGpuStatus? = null,
    onBack: (() -> Unit)? = null,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    val current = WinlatorThemeManager.currentTheme()
    val tokens = LocalPrismVisualTokens.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    var moreExpanded by rememberSaveable {
        mutableStateOf(current in ExtraThemes)
    }

    val containerModifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding()
        .navigationBarsPadding()
        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

    if (landscape) {
        Row(
            modifier = containerModifier
                .padding(horizontal = 32.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(0.92f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OnboardingStepStrip(currentStep = 1, totalSteps = 4)
                PrismOnboardingBrandCrestCard()
                if (gpuStatus != null) {
                    OnboardingGpuStatusBanner(status = gpuStatus)
                } else {
                    OnboardingGpuProbingBanner()
                }
            }

            Column(
                modifier = Modifier
                    .weight(1.08f)
                    .widthIn(max = 580.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ThemeSectionHeading()
                FlagshipThemeGrid(
                    selected = current,
                    onSelect = { WinlatorThemeManager.setTheme(context, it) }
                )
                ExtraThemesDisclosure(
                    expanded = moreExpanded,
                    selected = current,
                    onToggle = { moreExpanded = !moreExpanded },
                    onSelect = { WinlatorThemeManager.setTheme(context, it) }
                )
                Spacer(Modifier.height(2.dp))
                ThemePrimaryCtaBar(onBack = onBack, onContinue = onContinue)
            }
        }
        return
    }

    Column(
        modifier = containerModifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OnboardingStepStrip(currentStep = 1, totalSteps = 4)
            PrismOnboardingBrandCrestCard()
            if (gpuStatus != null) {
                OnboardingGpuStatusBanner(status = gpuStatus)
            } else {
                OnboardingGpuProbingBanner()
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeSectionHeading()
                FlagshipThemeGrid(
                    selected = current,
                    onSelect = { WinlatorThemeManager.setTheme(context, it) }
                )
                ExtraThemesDisclosure(
                    expanded = moreExpanded,
                    selected = current,
                    onToggle = { moreExpanded = !moreExpanded },
                    onSelect = { WinlatorThemeManager.setTheme(context, it) }
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
        ) {
            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    ThemePrimaryCtaBar(onBack = onBack, onContinue = onContinue)
                }
            }
        }
    }
}

@Composable
private fun ThemeSectionHeading() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = uiStr(R.string.ui_choose_your_theme),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = uiStr(R.string.ui_pick_the_look_you_prefer_you_can_change_it_later_in_settings),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun OnboardingStepStrip(
    currentStep: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (step in 1..totalSteps) {
                val active = step <= currentStep
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else tokens.segmentedTrackColor
                        )
                )
            }
        }
        Text(
            text = uiStr(R.string.prism_onboarding_step_label, currentStep, totalSteps),
            style = WinlatorTechnicalStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
    }
}

@Composable
internal fun PrismOnboardingBrandCrestCard(modifier: Modifier = Modifier) {
    val tokens = LocalPrismVisualTokens.current
    val horizonBrush = if (tokens.isProTitanium) {
        prismSpectralBrush(tokens, alpha = 0.90f)
    } else {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        PrismAtelierWordmark(onArtwork = false, showIcon = true)
        Text(
            text = uiStr(R.string.prism_onboarding_pro_hello),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .clip(CircleShape)
                .background(horizonBrush)
        )
        Text(
            text = uiStr(R.string.prism_onboarding_pro_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FlagshipThemeGrid(
    selected: WinlatorThemeType,
    onSelect: (WinlatorThemeType) -> Unit
) {
    val primaryTheme = FlagshipThemes.firstOrNull()
    val pairedThemes = FlagshipThemes.drop(1)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (primaryTheme != null) {
            FlagshipWideThemeCard(
                theme = primaryTheme,
                selected = primaryTheme == selected,
                onClick = { onSelect(primaryTheme) }
            )
        }
        pairedThemes.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { theme ->
                    ThemeSwatchCard(
                        theme = theme,
                        selected = theme == selected,
                        onClick = { onSelect(theme) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FlagshipWideThemeCard(
    theme: WinlatorThemeType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preview = winlatorThemePreview(theme)
    val tokens = LocalPrismVisualTokens.current
    val interactionSource = remember(theme) { MutableInteractionSource() }
    val cardColor = when {
        selected && tokens.isProTitanium -> MaterialTheme.colorScheme.surface
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isLight) 0.11f else 0.14f)
        else -> MaterialTheme.colorScheme.surface
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .atelierPressScale(interactionSource, pressedScale = 0.985f)
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 18.dp),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = BorderStroke(
            if (selected) 1.5.dp else tokens.cardBorderWidth,
            if (selected) MaterialTheme.colorScheme.primary else tokens.cardBorderColor
        ),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ThemeMiniPreviewChip(preview = preview, widthDp = 46, heightDp = 30)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = theme.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected && !tokens.isProTitanium) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = theme.description,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                SelectedCheckBadge(sizeDp = 22)
            }
        }
    }
}

@Composable
private fun ThemeSwatchCard(
    theme: WinlatorThemeType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preview = winlatorThemePreview(theme)
    val tokens = LocalPrismVisualTokens.current
    val interactionSource = remember(theme) { MutableInteractionSource() }
    val cardColor = when {
        selected && tokens.isProTitanium -> MaterialTheme.colorScheme.surface
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isLight) 0.11f else 0.14f)
        else -> MaterialTheme.colorScheme.surface
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .atelierPressScale(interactionSource, pressedScale = 0.975f)
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = BorderStroke(
            if (selected) 1.5.dp else tokens.cardBorderWidth,
            if (selected) MaterialTheme.colorScheme.primary else tokens.cardBorderColor
        ),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ThemeMiniPreviewChip(preview = preview, widthDp = 46, heightDp = 28)
                if (selected) {
                    SelectedCheckBadge(sizeDp = 22)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = theme.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected && !tokens.isProTitanium) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = theme.description,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ThemeMiniPreviewChip(
    preview: com.winlator.cmod.ui.theme.ThemePreviewColors,
    widthDp: Int,
    heightDp: Int
) {
    Surface(
        modifier = Modifier.size(width = widthDp.dp, height = heightDp.dp),
        shape = RoundedCornerShape(8.dp),
        color = preview.background,
        border = BorderStroke(0.75.dp, preview.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(width = (heightDp * 0.6f).dp, height = (heightDp * 0.6f).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(preview.surface)
            )
            Box(
                modifier = Modifier
                    .size((heightDp * 0.4f).dp)
                    .clip(CircleShape)
                    .background(preview.accent)
            )
        }
    }
}

@Composable
private fun SelectedCheckBadge(sizeDp: Int) {
    Surface(
        modifier = Modifier.size(sizeDp.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size((sizeDp * 0.62f).dp)
            )
        }
    }
}

@Composable
private fun ExtraThemesDisclosure(
    expanded: Boolean,
    selected: WinlatorThemeType,
    onToggle: () -> Unit,
    onSelect: (WinlatorThemeType) -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Surface(
                onClick = onToggle,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = uiStr(R.string.prism_onboarding_theme_more),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ExtraThemes.forEach { t ->
                            val swatch = winlatorThemePreview(t)
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(swatch.accent)
                                    .border(0.5.dp, swatch.outline, CircleShape)
                            )
                        }
                    }
                    val arrowAngle by animateFloatAsState(
                        targetValue = if (expanded) 180f else 0f,
                        animationSpec = WinZMotion.springSnappy(),
                        label = "extraThemesArrow"
                    )
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowAngle }
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = WinZMotion.expandSpring(),
                exit = WinZMotion.shrinkSpring()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExtraThemes.chunked(3).forEach { rowThemes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowThemes.forEach { theme ->
                                ExtraThemeSwatchTile(
                                    theme = theme,
                                    selected = theme == selected,
                                    onClick = { onSelect(theme) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowThemes.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraThemeSwatchTile(
    theme: WinlatorThemeType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preview = winlatorThemePreview(theme)
    val tokens = LocalPrismVisualTokens.current
    val interactionSource = remember(theme) { MutableInteractionSource() }
    val bgColor = when {
        selected && tokens.isProTitanium -> MaterialTheme.colorScheme.surface
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isLight) 0.11f else 0.15f)
        tokens.isProTitanium -> tokens.segmentedTrackColor
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .atelierPressScale(interactionSource, pressedScale = 0.975f),
        shape = RoundedCornerShape(13.dp),
        color = bgColor,
        border = BorderStroke(
            if (selected) 1.5.dp else tokens.cardBorderWidth,
            if (selected) MaterialTheme.colorScheme.primary else tokens.cardBorderColor
        ),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ThemeMiniPreviewChip(preview = preview, widthDp = 34, heightDp = 22)
                if (selected) {
                    SelectedCheckBadge(sizeDp = 18)
                }
            }
            Text(
                text = theme.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected && !tokens.isProTitanium) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ThemePrimaryCtaBar(
    onBack: (() -> Unit)?,
    onContinue: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val ctaInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier
                    .weight(0.65f)
                    .height(50.dp),
                shape = CircleShape,
                border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
            ) {
                Text(uiStr(R.string.ui_back), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Surface(
            onClick = onContinue,
            interactionSource = ctaInteraction,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .atelierPressScale(ctaInteraction, pressedScale = 0.975f)
                .then(
                    if (tokens.isProTitanium) {
                        Modifier.prismSpectralBorder(shape = CircleShape, width = 1.dp, alpha = 0.92f)
                    } else {
                        Modifier
                    }
                ),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = uiStr(R.string._continue),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Spacer(Modifier.width(7.dp))
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
