package com.winlator.cmod.ui.theme

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Unified Apple-inspired fluid motion tokens for Winlator Prism.
 *
 * Uses critically-damped / subtly-damped spring physics (damping 0.86-0.96) paired with an
 * ease-out deceleration curve so animations stay crisp and responsive on 90/120/144Hz displays
 * without rubbery bounce. Respects Android's global "Remove animations" setting.
 */
object WinZMotion {
    // Durations, in milliseconds (used for opacity/color fades & reduced-motion fallbacks).
    const val DurationXS = 100
    const val DurationS = 150
    const val DurationM = 210
    const val DurationL = 300
    const val DurationXL = 400
    const val DurationScrim = 200

    /** Classic Apple quintic ease-out curve: fast response, long silky deceleration tail. */
    val AppleDecelerateEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Subtle ease-in-out curve for smooth crossfades and ambient lighting sweeps. */
    val AppleStandardEasing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

    private fun <T> spec(durationMillis: Int, delayMillis: Int): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, AppleDecelerateEasing)

    fun <T> enter(durationMillis: Int = DurationM, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        spec(durationMillis, delayMillis)

    fun <T> exit(durationMillis: Int = DurationS, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        spec(durationMillis, delayMillis)

    fun <T> standard(durationMillis: Int = DurationM, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        spec(durationMillis, delayMillis)

    /** Snappy tactile spring for press-scale, switch thumbs, icon rotations, segmented thumbs. */
    fun <T> springSnappy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.88f,
        stiffness = 480f,
        visibilityThreshold = visibilityThreshold
    )

    /** Smooth physical spring for dialog/sheet settling and card expansions. */
    fun <T> springSmooth(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.92f,
        stiffness = 340f,
        visibilityThreshold = visibilityThreshold
    )

    /** Critically-smooth spatial spring for sliding tab capsules and page transitions (zero bounce). */
    fun <T> springSpatial(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.96f,
        stiffness = 380f,
        visibilityThreshold = visibilityThreshold
    )

    /** Smooth non-bouncy progress tracking spring for initialization & download indicators. */
    fun springProgress(): SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 220f
    )

    /** Size spring for `animateContentSize` and expandable accordions. */
    fun springSize(): SpringSpec<IntSize> = spring(
        dampingRatio = 0.94f,
        stiffness = 380f
    )

    /** Offset spring for slide-in/slide-out transitions. */
    fun springOffset(): SpringSpec<IntOffset> = spring(
        dampingRatio = 0.94f,
        stiffness = 380f
    )

    fun dialogScrimEnter(): EnterTransition = fadeIn(standard(DurationScrim))
    fun dialogScrimExit(): ExitTransition = fadeOut(exit(DurationS))

    fun dialogCardEnter(initialScale: Float = 0.94f): EnterTransition =
        fadeIn(enter(DurationM)) +
            scaleIn(animationSpec = springSmooth(), initialScale = initialScale) +
            slideInVertically(animationSpec = springOffset()) { it / 18 }

    fun dialogCardExit(targetScale: Float = 0.96f): ExitTransition =
        fadeOut(exit(DurationS)) +
            scaleOut(animationSpec = exit(DurationS), targetScale = targetScale) +
            slideOutVertically(animationSpec = exit(DurationS)) { it / 24 }

    fun expandSpring(): EnterTransition =
        fadeIn(enter(DurationM)) +
            expandVertically(animationSpec = springSize(), expandFrom = Alignment.Top)

    fun shrinkSpring(): ExitTransition =
        fadeOut(exit(DurationS)) +
            shrinkVertically(animationSpec = springSize(), shrinkTowards = Alignment.Top)

    @JvmStatic
    fun isReducedMotionEnabled(context: Context?): Boolean {
        if (context == null) return false
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) <= 0.01f
        }.getOrDefault(false)
    }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { WinZMotion.isReducedMotionEnabled(context) }
}

/**
 * Subtle iOS-like tactile tick for segmented tabs, switches, and key interactions.
 */
fun View?.performPrismTick() {
    if (this == null) return
    runCatching {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
