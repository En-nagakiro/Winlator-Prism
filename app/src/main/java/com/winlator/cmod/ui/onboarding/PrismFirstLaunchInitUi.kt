package com.winlator.cmod.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.winlator.cmod.ui.theme.performPrismTick
import com.winlator.cmod.ui.theme.rememberReducedMotion
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.delay

internal fun resolveInitPhaseStringRes(coreReady: Boolean, progress: Int): Int = when {
    coreReady || progress >= 100 -> R.string.prism_init_phase_ready
    progress >= 75 -> R.string.prism_init_phase_runtime
    else -> R.string.prism_init_phase_system
}

/**
 * Optical Prism caustic orbital ring used during first-launch initialization and ImageFS unpack.
 * Renders cleanly at 90/120/144Hz via GPU Canvas with zero layout thrash, and degrades cleanly
 * when reduced motion is enabled.
 */
@Composable
fun PrismOrbitalProgressRing(
    progressFraction: Float,
    ready: Boolean,
    modifier: Modifier = Modifier,
    ringSize: Dp = 112.dp,
    strokeWidth: Dp = 3.5.dp,
    centerContent: @Composable () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val reducedMotion = rememberReducedMotion()
    val clamped = progressFraction.coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = if (ready) 1f else clamped,
        animationSpec = WinZMotion.springProgress(),
        label = "prismOrbitalProgress"
    )
    val settleScale by animateFloatAsState(
        targetValue = if (ready) 1.03f else 1f,
        animationSpec = WinZMotion.springSnappy(),
        label = "prismOrbitalSettle"
    )

    val orbitAngle: Float
    val ambientPulse: Float
    if (reducedMotion || ready) {
        orbitAngle = 0f
        ambientPulse = 0.55f
    } else {
        val infinite = rememberInfiniteTransition(label = "prismOrbitalLoop")
        orbitAngle = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "prismOrbitAngle"
        ).value
        ambientPulse = infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = WinZMotion.AppleStandardEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "prismOrbitPulse"
        ).value
    }

    val trackColor = tokens.segmentedTrackColor.copy(alpha = if (tokens.isLight) 0.9f else 0.75f)
    val spectralColors = if (tokens.isProTitanium) {
        tokens.prismSpectralColors
    } else {
        val primary = MaterialTheme.colorScheme.primary
        listOf(primary.copy(alpha = 0.95f), primary.copy(alpha = 0.45f), primary.copy(alpha = 0.95f))
    }
    val readyColor = tokens.statusGreen

    Box(
        modifier = modifier
            .size(ringSize)
            .graphicsLayer {
                scaleX = settleScale
                scaleY = settleScale
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx * 1.5f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(size.width / 2f, size.height / 2f)

            // Subtle breathing optical caustic aura
            val auraColors = if (ready) {
                listOf(readyColor.copy(alpha = 0.16f), Color.Transparent)
            } else {
                listOf(
                    spectralColors.first().copy(alpha = 0.16f * ambientPulse),
                    spectralColors.last().copy(alpha = 0.08f * ambientPulse),
                    Color.Transparent
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = auraColors,
                    center = center,
                    radius = size.minDimension * 0.56f
                ),
                radius = size.minDimension * 0.56f,
                center = center
            )

            // Recessed hairline track
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Soft rotating specular glint while unpacking
            if (!ready && !reducedMotion) {
                rotate(degrees = orbitAngle, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.18f to spectralColors.first().copy(alpha = 0.42f),
                            0.32f to Color.Transparent,
                            1.0f to Color.Transparent
                        ),
                        startAngle = -90f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx * 0.85f, cap = StrokeCap.Round)
                    )
                }
            }

            // Primary progress arc (spectral refraction while working, crisp Apple green on ready)
            val sweep = (smoothProgress * 360f).coerceAtLeast(if (ready) 360f else 18f)
            if (ready) {
                drawArc(
                    color = readyColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            } else {
                val progressBrush = Brush.sweepGradient(
                    colors = spectralColors + spectralColors.first()
                )
                drawArc(
                    brush = progressBrush,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        centerContent()
    }
}

/**
 * First-launch Apple-style optical initialization curtain shown once on initial entry to Onboarding.
 * Displays live core extraction progress smoothly without blocking the user from starting setup.
 */
@Composable
internal fun PrismFirstLaunchInitScreen(
    ready: State<Boolean>,
    progress: State<Int>,
    onContinue: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp

    var stageEmblem by remember { mutableStateOf(reducedMotion) }
    var stageTitle by remember { mutableStateOf(reducedMotion) }
    var stageProgress by remember { mutableStateOf(reducedMotion) }
    var stageAction by remember { mutableStateOf(reducedMotion) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            stageEmblem = true
            stageTitle = true
            stageProgress = true
            stageAction = true
        } else {
            stageEmblem = true
            delay(180L)
            stageTitle = true
            delay(220L)
            stageProgress = true
            delay(360L)
            stageAction = true
        }
    }

    val coreReady = ready.value
    val rawProgress = if (coreReady) 100 else progress.value.coerceIn(0, 99)
    val smoothFraction by animateFloatAsState(
        targetValue = rawProgress / 100f,
        animationSpec = WinZMotion.springProgress(),
        label = "initBarFraction"
    )
    val emblemAlpha by animateFloatAsState(
        targetValue = if (stageEmblem) 1f else 0f,
        animationSpec = WinZMotion.enter(380),
        label = "initEmblemAlpha"
    )
    val emblemScale by animateFloatAsState(
        targetValue = if (stageEmblem) 1f else 0.84f,
        animationSpec = WinZMotion.springSmooth(),
        label = "initEmblemScale"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (stageTitle) 1f else 0f,
        animationSpec = WinZMotion.enter(340),
        label = "initTitleAlpha"
    )
    val titleOffsetY by animateFloatAsState(
        targetValue = if (stageTitle) 0f else 24f,
        animationSpec = WinZMotion.springSmooth(),
        label = "initTitleOffsetY"
    )
    val hairlineScaleX by animateFloatAsState(
        targetValue = if (stageTitle) 1f else 0f,
        animationSpec = WinZMotion.springSpatial(),
        label = "initHairlineScaleX"
    )

    val phaseRes = resolveInitPhaseStringRes(coreReady, rawProgress)
    val horizonBrush = if (tokens.isProTitanium) {
        prismSpectralBrush(tokens, alpha = 0.90f)
    } else {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 28.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        val contentColumn: @Composable () -> Unit = {
            Column(
                modifier = Modifier.widthIn(max = 440.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (landscape) 14.dp else 20.dp)
            ) {
                PrismOrbitalProgressRing(
                    progressFraction = smoothFraction,
                    ready = coreReady,
                    ringSize = if (landscape) 104.dp else 124.dp,
                    strokeWidth = 3.5.dp,
                    modifier = Modifier.graphicsLayer {
                        alpha = emblemAlpha
                        scaleX = emblemScale
                        scaleY = emblemScale
                    }
                ) {
                    val iconSize = if (landscape) 62.dp else 72.dp
                    val iconShape = RoundedCornerShape(if (landscape) 17.dp else 20.dp)
                    Box(contentAlignment = Alignment.BottomEnd) {
                        Image(
                            painter = painterResource(R.drawable.winlator_launcher_full),
                            contentDescription = "Winlator Prism",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(iconSize)
                                .clip(iconShape)
                                .border(0.75.dp, tokens.cardBorderColor, iconShape)
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = coreReady,
                            enter = scaleIn(WinZMotion.springSnappy()) + fadeIn(WinZMotion.enter(180)),
                            exit = scaleOut() + fadeOut()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = tokens.statusGreen,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.background),
                                modifier = Modifier.size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer {
                        alpha = titleAlpha
                        translationY = titleOffsetY
                    }
                ) {
                    PrismAtelierWordmark(onArtwork = false, showIcon = false)
                    Text(
                        text = uiStr(R.string.prism_onboarding_pro_hello),
                        style = if (landscape) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(1.5.dp)
                            .graphicsLayer { scaleX = hairlineScaleX }
                            .clip(CircleShape)
                            .background(horizonBrush)
                    )
                    Text(
                        text = uiStr(R.string.prism_onboarding_pro_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AnimatedVisibility(
                    visible = stageProgress,
                    enter = fadeIn(WinZMotion.enter(280)) + slideInVertically(WinZMotion.springOffset()) { it / 5 }
                ) {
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AnimatedContent(
                                    targetState = phaseRes,
                                    transitionSpec = {
                                        fadeIn(WinZMotion.enter(200)).togetherWith(fadeOut(WinZMotion.exit(140)))
                                    },
                                    label = "initPhaseLabel",
                                    modifier = Modifier.weight(1f)
                                ) { labelRes ->
                                    Text(
                                        text = uiStr(labelRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (coreReady) tokens.statusGreen else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "$rawProgress%",
                                    style = WinlatorTechnicalStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (coreReady) tokens.statusGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(tokens.segmentedTrackColor)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(smoothFraction.coerceIn(0.03f, 1f))
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(
                                            brush = if (coreReady) {
                                                Brush.horizontalGradient(listOf(tokens.statusGreen, tokens.statusGreen))
                                            } else if (tokens.isProTitanium) {
                                                prismSpectralBrush(tokens, alpha = 0.95f)
                                            } else {
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                                    )
                                                )
                                            }
                                        )
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = stageAction,
                    enter = fadeIn(WinZMotion.enter(280)) + slideInVertically(WinZMotion.springOffset()) { it / 4 }
                ) {
                    val ctaInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            view.performPrismTick()
                            onContinue()
                        },
                        interactionSource = ctaInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .atelierPressScale(ctaInteraction, pressedScale = 0.97f)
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
                                text = uiStr(R.string.prism_init_continue),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(7.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        contentColumn()
    }
}
