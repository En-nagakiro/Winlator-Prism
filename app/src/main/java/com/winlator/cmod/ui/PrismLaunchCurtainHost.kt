package com.winlator.cmod.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.winlator.cmod.R
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.theme.technicalMonospace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object PrismLaunchStages {
    const val STAGE_PREPARE_ENV = 0
    const val STAGE_LOAD_DRIVER = 1
    const val STAGE_START_WINDOW = 2
    const val STAGE_WINDOW_SLOW_THRESHOLD_MS = 25_000L

    @JvmStatic
    fun clamp(stage: Int): Int = stage.coerceIn(STAGE_PREPARE_ENV, STAGE_START_WINDOW)

    @JvmStatic
    fun progressFraction(stage: Int): Float = when (clamp(stage)) {
        STAGE_PREPARE_ENV -> 0.33f
        STAGE_LOAD_DRIVER -> 0.67f
        else -> 0.94f
    }

    @JvmStatic
    fun labelRes(stage: Int): Int = labelRes(stage, isGameLaunch = true)

    @JvmStatic
    fun labelRes(stage: Int, isGameLaunch: Boolean): Int = when (clamp(stage)) {
        STAGE_PREPARE_ENV -> R.string.prism_launch_stage_env
        STAGE_LOAD_DRIVER -> R.string.prism_launch_stage_driver
        else -> if (isGameLaunch) R.string.prism_launch_stage_window else R.string.prism_launch_stage_desktop
    }

    @JvmStatic
    fun slowTitleRes(isGameLaunch: Boolean): Int =
        if (isGameLaunch) R.string.prism_launch_slow_title else R.string.prism_launch_slow_title_container

    @JvmStatic
    fun isSlowWindowLaunch(stage: Int, elapsedInStageMs: Long): Boolean =
        clamp(stage) == STAGE_START_WINDOW && elapsedInStageMs >= STAGE_WINDOW_SLOW_THRESHOLD_MS

    @JvmStatic
    fun buildDiagnosticSummary(
        displayServer: String?,
        renderer: String?,
        graphicsDriver: String?,
        rendererDriverId: String?
    ): String {
        val parts = ArrayList<String>(4)
        displayServer?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        renderer?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        graphicsDriver?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        val rDriver = rendererDriverId?.trim().orEmpty()
        if (rDriver.isNotEmpty() && !rDriver.equals("system", ignoreCase = true)) {
            parts.add("Renderer: $rDriver")
        }
        return parts.joinToString(" · ")
    }
}

@Stable
class PrismLaunchCurtainController @JvmOverloads constructor(
    initialTitle: String,
    initialStage: Int = PrismLaunchStages.STAGE_PREPARE_ENV,
    initialArtwork: Bitmap? = null,
    val canCancel: Boolean = true,
    initialDiagnosticSummary: String = "",
    initialNonSystemRendererDriver: Boolean = false,
    val isGameLaunch: Boolean = true
) {
    internal val title = mutableStateOf(initialTitle)
    internal val stage = mutableIntStateOf(PrismLaunchStages.clamp(initialStage))
    internal val artwork = mutableStateOf(initialArtwork)
    internal val diagnosticSummary = mutableStateOf(initialDiagnosticSummary)
    internal val nonSystemRendererDriver = mutableStateOf(initialNonSystemRendererDriver)
    internal val wineProcessActive = mutableStateOf<Boolean?>(null)

    fun setStage(nextStage: Int) {
        val clamped = PrismLaunchStages.clamp(nextStage)
        if (clamped > stage.intValue) {
            stage.intValue = clamped
        }
    }

    fun setArtwork(bitmap: Bitmap?) {
        artwork.value = bitmap
    }

    fun setDiagnosticContext(summary: String?, nonSystemRenderer: Boolean) {
        diagnosticSummary.value = summary.orEmpty()
        nonSystemRendererDriver.value = nonSystemRenderer
    }
}

object PrismLaunchCurtainHost {
    /**
     * Binds host Activity Lifecycle/ViewModel/SavedState owners onto the Dialog's DecorView
     * and root container so Compose's WindowRecomposer always resolves ViewTreeLifecycleOwner
     * even when hosted inside a plain android.app.Dialog whose contentChild is a FrameLayout.
     */
    @JvmStatic
    fun bindDialogOwners(activity: Activity, dialog: android.app.Dialog?, rootView: android.view.View?): Boolean {
        val lifecycleOwner = activity as? LifecycleOwner ?: return false
        val savedStateOwner = activity as? SavedStateRegistryOwner ?: return false
        val viewModelOwner = activity as? ViewModelStoreOwner
        val targets = listOfNotNull(dialog?.window?.decorView, rootView)
        for (target in targets) {
            target.setViewTreeLifecycleOwner(lifecycleOwner)
            if (viewModelOwner != null) target.setViewTreeViewModelStoreOwner(viewModelOwner)
            target.setViewTreeSavedStateRegistryOwner(savedStateOwner)
        }
        return true
    }

    /**
     * Builds a Lifecycle-bound Compose Launch Curtain View for [PreloaderDialog].
     * Returns null safely if [activity] does not implement LifecycleOwner + SavedStateRegistryOwner,
     * allowing [PreloaderDialog] to fall back cleanly to its XML view without crashing.
     */
    @JvmStatic
    @JvmOverloads
    fun createView(
        activity: Activity,
        controller: PrismLaunchCurtainController,
        onCancel: Runnable?,
        dialog: android.app.Dialog? = null,
        rootView: android.view.View? = null,
        wineAliveProbe: java.util.concurrent.Callable<Boolean>? = null
    ): ComposeView? {
        val lifecycleOwner = activity as? LifecycleOwner ?: return null
        val savedStateOwner = activity as? SavedStateRegistryOwner ?: return null
        val viewModelOwner = activity as? ViewModelStoreOwner
        bindDialogOwners(activity, dialog, rootView)

        return ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewTreeLifecycleOwner(lifecycleOwner)
            if (viewModelOwner != null) setViewTreeViewModelStoreOwner(viewModelOwner)
            setViewTreeSavedStateRegistryOwner(savedStateOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        PrismLaunchCurtainScreen(
                            controller = controller,
                            onCancel = onCancel,
                            wineAliveProbe = wineAliveProbe
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrismLaunchCurtainScreen(
    controller: PrismLaunchCurtainController,
    onCancel: Runnable?,
    wineAliveProbe: java.util.concurrent.Callable<Boolean>?
) {
    val currentStage = controller.stage.intValue
    val title = controller.title.value
    val artwork = controller.artwork.value
    val diagnosticSummary = controller.diagnosticSummary.value
    val nonSystemRendererDriver = controller.nonSystemRendererDriver.value
    val wineProcessActive = controller.wineProcessActive.value
    var showSlowHint by remember { mutableStateOf(false) }

    LaunchedEffect(currentStage) {
        if (currentStage != PrismLaunchStages.STAGE_START_WINDOW) {
            showSlowHint = false
            controller.wineProcessActive.value = null
            return@LaunchedEffect
        }
        delay(PrismLaunchStages.STAGE_WINDOW_SLOW_THRESHOLD_MS)
        showSlowHint = true
        while (true) {
            if (wineAliveProbe != null) {
                val alive = withContext(Dispatchers.IO) {
                    runCatching { wineAliveProbe.call() }.getOrNull()
                }
                controller.wineProcessActive.value = alive
            }
            delay(4_000L)
        }
    }
    val targetProgress = PrismLaunchStages.progressFraction(currentStage)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "launchStageProgress"
    )

    val pulseTransition = rememberInfiniteTransition(label = "launchPulse")
    val auraAlpha by pulseTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "crestAuraAlpha"
    )
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "stageDotAlpha"
    )

    val tokens = LocalPrismVisualTokens.current
    val isPro = tokens.isProTitanium
    val curtainBg = if (isPro) Color(0xFF000000) else if (!tokens.isLight) tokens.heroScrimBase else Color.Black
    val surfaceGlass = if (isPro) Color(0xD90E0E10) else Color(0xCC141416)
    val legacyAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val primaryInk = Color(0xFFF5F5F7)
    val mutedInk = Color(0xFFA1A1A6)
    val dimInk = Color(0xFF6E6E73)
    val crestShape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(curtainBg)
    ) {
        if (artwork != null && !artwork.isRecycled) {
            Image(
                bitmap = artwork.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.24f)
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            curtainBg.copy(alpha = 0.84f),
                            curtainBg.copy(alpha = 0.72f),
                            curtainBg.copy(alpha = 0.96f)
                        )
                    )
                )
            )
        }

        // Subtle centered optical glow behind the Prism crest
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(
                        if (isPro) Color.White.copy(alpha = auraAlpha * 0.14f)
                        else legacyAccent.copy(alpha = auraAlpha * 0.42f),
                        Color.Transparent
                    )
                )
            )
        )

        val narrowWidth = LocalConfiguration.current.screenWidthDp < 420
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (narrowWidth) 16.dp else 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Prism crest with optical refraction rim
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .then(
                            if (isPro) {
                                Modifier.background(prismSpectralBrush(tokens, alpha = auraAlpha * 0.48f))
                            } else {
                                Modifier.background(legacyAccent.copy(alpha = auraAlpha * 0.35f))
                            }
                        )
                )
                Image(
                    painter = painterResource(R.drawable.winlator_launcher_full),
                    contentDescription = "Winlator Prism",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(66.dp)
                        .clip(crestShape)
                        .then(
                            if (isPro) {
                                Modifier.prismSpectralBorder(crestShape, width = 1.dp, alpha = 0.88f)
                            } else {
                                Modifier.border(1.dp, legacyAccent.copy(alpha = 0.56f), crestShape)
                            }
                        )
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = uiStr(R.string.prism_launch_eyebrow),
                    color = if (isPro) mutedInk else legacyAccent.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                    letterSpacing = 1.6.sp
                )
                Text(
                    text = title,
                    color = primaryInk,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (isPro) FontWeight.Bold else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Real 3-stage progress pill indicator (driven strictly by real checkpoints)
            val stages = listOf(
                PrismLaunchStages.STAGE_PREPARE_ENV,
                PrismLaunchStages.STAGE_LOAD_DRIVER,
                PrismLaunchStages.STAGE_START_WINDOW
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .atelierTopSpecular(
                        isLight = false,
                        cornerInsetDp = 18.dp,
                        specularColor = if (isPro) Color.White.copy(alpha = 0.14f) else null
                    ),
                shape = RoundedCornerShape(18.dp),
                color = surfaceGlass,
                border = BorderStroke(
                    0.65.dp,
                    if (isPro) Color.White.copy(alpha = 0.12f) else legacyAccent.copy(alpha = 0.28f)
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        stages.forEach { st ->
                            val completed = st < currentStage
                            val active = st == currentStage
                            val pillBg by animateColorAsState(
                                targetValue = when {
                                    isPro && active -> Color.White.copy(alpha = 0.11f)
                                    isPro && completed -> Color.White.copy(alpha = 0.05f)
                                    active -> legacyAccent.copy(alpha = 0.20f)
                                    completed -> legacyAccent.copy(alpha = 0.11f)
                                    else -> Color.White.copy(alpha = 0.03f)
                                },
                                animationSpec = tween(220),
                                label = "stagePillBg"
                            )
                            val pillBorder by animateColorAsState(
                                targetValue = when {
                                    isPro && active -> Color.White.copy(alpha = 0.28f)
                                    isPro && completed -> Color.White.copy(alpha = 0.14f)
                                    active -> legacyAccent.copy(alpha = 0.65f)
                                    completed -> legacyAccent.copy(alpha = 0.34f)
                                    else -> Color.White.copy(alpha = 0.09f)
                                },
                                animationSpec = tween(220),
                                label = "stagePillBorder"
                            )
                            val textColor by animateColorAsState(
                                targetValue = when {
                                    active -> primaryInk
                                    isPro && completed -> Color(0xFFD1D1D6)
                                    completed -> legacyAccent
                                    else -> dimInk
                                },
                                animationSpec = tween(220),
                                label = "stagePillText"
                            )

                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = pillBg,
                                border = BorderStroke(0.75.dp, pillBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = if (narrowWidth) 5.dp else 8.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.height(12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (completed) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                tint = if (isPro) tokens.statusGreen else legacyAccent,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        when {
                                                            active && isPro -> primaryInk.copy(alpha = dotAlpha)
                                                            active -> legacyAccent.copy(alpha = dotAlpha)
                                                            else -> Color(0xFF48484E)
                                                        }
                                                    )
                                            )
                                        }
                                    }
                                    Text(
                                        text = uiStr(PrismLaunchStages.labelRes(st, controller.isGameLaunch)),
                                        color = textColor,
                                        fontSize = if (narrowWidth) 10.sp else 10.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Smooth hairline progress beam driven strictly by stage fraction
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedProgress)
                                .clip(CircleShape)
                                .background(
                                    if (isPro) {
                                        prismSpectralBrush(tokens, alpha = 1f)
                                    } else {
                                        Brush.horizontalGradient(
                                            listOf(legacyAccent.copy(alpha = 0.72f), legacyAccent)
                                        )
                                    }
                                )
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showSlowHint, enter = fadeIn(tween(260))) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceGlass,
                    border = BorderStroke(
                        0.75.dp,
                        if (wineProcessActive == false || nonSystemRendererDriver) Color(0x88FF9F0A)
                        else Color.White.copy(alpha = 0.14f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (wineProcessActive == false) {
                                uiStr(R.string.prism_launch_slow_wine_exited)
                            } else {
                                uiStr(PrismLaunchStages.slowTitleRes(controller.isGameLaunch))
                            },
                            color = if (wineProcessActive == false || nonSystemRendererDriver) Color(0xFFFFD60A) else primaryInk,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (diagnosticSummary.isNotBlank()) {
                            Text(
                                text = diagnosticSummary,
                                color = mutedInk,
                                style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (nonSystemRendererDriver) {
                                uiStr(R.string.prism_launch_slow_tip_renderer)
                            } else {
                                uiStr(R.string.prism_launch_slow_tip_general)
                            },
                            color = mutedInk,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            // Bottom clean Cancel button kept in vertical flow so short landscape / slow hints never overlap
            if (controller.canCancel && onCancel != null) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = { onCancel.run() },
                    shape = CircleShape,
                    color = Color(0xB8141416),
                    contentColor = Color(0xFFE5E5EA),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.Close, null, Modifier.size(15.dp))
                        Text(
                            text = uiStr(R.string.prism_launch_cancel),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            }
        }
    }
}
