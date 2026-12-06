package com.winlator.cmod.ui.report

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.winlator.cmod.R
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.theme.WinlatorThemeManager
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private data class ReportComposePalette(
    val bg: Color,
    val surface: Color,
    val hairline: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentRing: Color,
    val accentArea: Color,
    val baseline: Color,
    val onAccent: Color,
    val isDark: Boolean
)

private fun PrismReportPalette.toCompose(): ReportComposePalette = ReportComposePalette(
    bg = Color(bg),
    surface = Color(surface),
    hairline = Color(hairline),
    ink = Color(ink),
    muted = Color(muted),
    faint = Color(faint),
    accent = Color(accent),
    accentSoft = Color(accentSoft),
    accentRing = Color(accentRing),
    accentArea = Color(accentArea),
    baseline = Color(baseline),
    onAccent = Color(onAccent),
    isDark = isDark
)

object PrismReportDialogHost {
    /**
     * Opens the interactive dual-theme Performance Report dialog from any Activity (including Java XServerDisplayActivity).
     */
    @JvmStatic
    fun show(
        context: Context,
        report: PrismReportSnapshot,
        screenshot: Bitmap?,
        onDismiss: Runnable? = null
    ) {
        val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val composeView = ComposeView(context).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            (context as? LifecycleOwner)?.let { setViewTreeLifecycleOwner(it) }
            (context as? ViewModelStoreOwner)?.let { setViewTreeViewModelStoreOwner(it) }
            (context as? SavedStateRegistryOwner)?.let { setViewTreeSavedStateRegistryOwner(it) }
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        PrismReportDialogSurface(
                            report = report,
                            screenshot = screenshot,
                            onDismiss = {
                                dialog.dismiss()
                                onDismiss?.run()
                            }
                        )
                    }
                }
            }
        }
        dialog.window?.decorView?.let { decor ->
            (context as? LifecycleOwner)?.let { decor.setViewTreeLifecycleOwner(it) }
            (context as? ViewModelStoreOwner)?.let { decor.setViewTreeViewModelStoreOwner(it) }
            (context as? SavedStateRegistryOwner)?.let { decor.setViewTreeSavedStateRegistryOwner(it) }
        }
        dialog.setContentView(composeView)
        dialog.setOnCancelListener { onDismiss?.run() }
        dialog.show()
        dialog.window?.apply {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            androidx.core.view.WindowInsetsControllerCompat(this, decorView).apply {
                hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }
}

@Composable
fun PrismPerformanceReportDialog(
    report: PrismReportSnapshot,
    screenshot: Bitmap?,
    onDismiss: () -> Unit
) {
    ComposeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        PrismReportDialogSurface(report = report, screenshot = screenshot, onDismiss = onDismiss)
    }
}

@Composable
private fun PrismReportDialogSurface(
    report: PrismReportSnapshot,
    screenshot: Bitmap?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val appIsLight = WinlatorThemeManager.isLightTheme()

    var showFrameGen by remember(report) { mutableStateOf(report.hasFrameGen) }
    var reportTheme by remember(report) {
        mutableStateOf(if (appIsLight) PrismReportTheme.PURE_WHITE else PrismReportTheme.CHARCOAL_GOLD)
    }
    var busy by remember { mutableStateOf(false) }

    val pal = remember(reportTheme) { PrismReportPosterRenderer.paletteFor(reportTheme).toCompose() }
    val backdropInteraction = remember { MutableInteractionSource() }
    val contentInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = if (landscape) 28.dp else 16.dp, vertical = if (landscape) 12.dp else 18.dp),
        contentAlignment = Alignment.Center
    ) {
        if (landscape) {
            Row(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clickable(interactionSource = contentInteraction, indication = null, onClick = {}),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    StyleBReportCard(
                        report = report,
                        screenshot = screenshot,
                        showFrameGen = showFrameGen,
                        pal = pal,
                        onToggleFrameGen = { if (report.hasFrameGen) showFrameGen = !showFrameGen }
                    )
                }
                Column(
                    modifier = Modifier.width(206.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ReportThemeSwitcher(
                        selected = reportTheme,
                        pal = pal,
                        onSelect = { reportTheme = it }
                    )
                    ReportActionsColumn(
                        report = report,
                        screenshot = screenshot,
                        showFrameGen = showFrameGen,
                        reportTheme = reportTheme,
                        pal = pal,
                        busy = busy,
                        onBusyChange = { busy = it },
                        onDismiss = onDismiss,
                        scope = scope,
                        context = context
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 396.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clickable(interactionSource = contentInteraction, indication = null, onClick = {}),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ReportThemeSwitcher(
                    selected = reportTheme,
                    pal = pal,
                    onSelect = { reportTheme = it }
                )
                StyleBReportCard(
                    report = report,
                    screenshot = screenshot,
                    showFrameGen = showFrameGen,
                    pal = pal,
                    onToggleFrameGen = { if (report.hasFrameGen) showFrameGen = !showFrameGen }
                )
                ReportActionsRow(
                    report = report,
                    screenshot = screenshot,
                    showFrameGen = showFrameGen,
                    reportTheme = reportTheme,
                    pal = pal,
                    busy = busy,
                    onBusyChange = { busy = it },
                    onDismiss = onDismiss,
                    scope = scope,
                    context = context
                )
            }
        }
    }
}

@Composable
private fun ReportThemeSwitcher(
    selected: PrismReportTheme,
    pal: ReportComposePalette,
    onSelect: (PrismReportTheme) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = pal.bg,
        border = BorderStroke(0.75.dp, pal.hairline),
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple(PrismReportTheme.PURE_WHITE, Icons.Outlined.LightMode, uiStr(R.string.prism_report_theme_white)),
                Triple(PrismReportTheme.CHARCOAL_GOLD, Icons.Outlined.DarkMode, uiStr(R.string.prism_report_theme_charcoal))
            ).forEach { (theme, icon, label) ->
                val active = selected == theme
                val pillColor by animateColorAsState(
                    targetValue = if (active) pal.accentSoft else Color.Transparent,
                    animationSpec = tween(180),
                    label = "reportThemePill"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (active) pal.accentRing else Color.Transparent,
                    animationSpec = tween(180),
                    label = "reportThemeRing"
                )
                Surface(
                    onClick = { onSelect(theme) },
                    modifier = Modifier.weight(1f).height(34.dp),
                    shape = CircleShape,
                    color = pillColor,
                    border = if (active) BorderStroke(0.75.dp, borderColor) else null
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (active) pal.accent else pal.muted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) pal.accent else pal.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleBReportCard(
    report: PrismReportSnapshot,
    screenshot: Bitmap?,
    showFrameGen: Boolean,
    pal: ReportComposePalette,
    onToggleFrameGen: () -> Unit
) {
    val context = LocalContext.current
    val fgEffective = showFrameGen && report.hasFrameGen
    val dateStr = remember(report.timestampMs) {
        SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(report.timestampMs))
    }
    val durStr = remember(report.durationSec) {
        PrismReportPosterRenderer.formatDuration(context, report.durationSec)
    }

    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        color = pal.bg,
        border = BorderStroke(0.75.dp, pal.hairline),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            // 1. Clean Masthead
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PureHairlinePrismWordmark(
                    inkColor = pal.ink,
                    accentColor = pal.accent,
                    modifier = Modifier.size(width = 58.dp, height = 16.dp)
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "PERFORMANCE REPORT",
                        fontSize = 9.sp,
                        letterSpacing = 1.6.sp,
                        color = pal.muted,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "$dateStr · $durStr",
                        fontSize = 10.sp,
                        color = pal.faint,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }

            // 2. Framed Live Screenshot
            Surface(
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, pal.hairline),
                color = Color(0xFF191714)
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (screenshot != null && !screenshot.isRecycled) {
                        Image(
                            bitmap = screenshot.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF191714), Color(0xFF2A251D), Color(0xFF12110E))
                                )
                            )
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0x8A0D0C0A)))
                        )
                    )
                    Text(
                        text = "${report.screenSize} · $durStr",
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 10.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            // 3. Title + Tappable WFG / Native Toggle Pill + Hardware Line
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = report.gameTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = pal.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    val badgeLabel = when {
                        fgEffective -> "${report.frameGenEngine} ${report.frameGenMultiplier}x"
                        report.hasFrameGen -> uiStr(R.string.prism_report_native_mode)
                        else -> "Vulkan"
                    }
                    Surface(
                        onClick = onToggleFrameGen,
                        enabled = report.hasFrameGen,
                        shape = CircleShape,
                        color = pal.accentSoft,
                        border = BorderStroke(0.75.dp, pal.accentRing)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = pal.accent
                            )
                            if (report.hasFrameGen) {
                                Icon(
                                    imageVector = Icons.Outlined.SwapHoriz,
                                    contentDescription = uiStr(R.string.prism_report_tap_switch_hint),
                                    tint = pal.accent,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
                val hwLine = buildString {
                    append(report.deviceModel)
                    if (report.gpuName.isNotBlank()) append(" · ").append(report.gpuName)
                }
                Text(
                    text = hwLine,
                    fontSize = 11.sp,
                    color = pal.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 4. Clean FPS Curve Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = pal.surface,
                border = BorderStroke(0.75.dp, pal.hairline)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiStr(R.string.prism_report_curve_label),
                            fontSize = 10.5.sp,
                            color = pal.muted
                        )
                        Text(
                            text = if (fgEffective) {
                                uiStr(
                                    R.string.prism_report_native_baseline,
                                    report.avgNativeFps.roundToInt(),
                                    report.frameGenEngine,
                                    report.frameGenMultiplier
                                )
                            } else {
                                uiStr(R.string.prism_report_native_mode)
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = pal.accent,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    PureFpsCurveCanvas(
                        report = report,
                        showFrameGen = fgEffective,
                        pal = pal,
                        modifier = Modifier.fillMaxWidth().height(84.dp)
                    )
                }
            }

            // 5. 4-Column Tabular Metrics Bar
            val displayAvg = if (fgEffective) report.avgOutputFps else report.avgNativeFps
            val displayLow1 = if (fgEffective) report.onePctLowOutput else report.onePctLowNative
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = pal.surface,
                border = BorderStroke(0.75.dp, pal.hairline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricCell(
                        label = uiStr(R.string.prism_report_avg_fps),
                        value = if (displayAvg > 0.5f) String.format(Locale.US, "%.1f", displayAvg) else "--",
                        labelColor = pal.muted,
                        valueColor = pal.accent,
                        modifier = Modifier.weight(1f)
                    )
                    MetricVertDivider(pal.hairline)
                    MetricCell(
                        label = uiStr(R.string.prism_report_one_pct_low),
                        value = if (displayLow1 > 0.5f) String.format(Locale.US, "%.0f", displayLow1) else "--",
                        labelColor = pal.muted,
                        valueColor = pal.ink,
                        modifier = Modifier.weight(1f)
                    )
                    MetricVertDivider(pal.hairline)
                    MetricCell(
                        label = uiStr(R.string.prism_report_avg_power),
                        value = if (report.avgPowerW > 0.2f) String.format(Locale.US, "%.1f W", report.avgPowerW) else "--",
                        labelColor = pal.muted,
                        valueColor = pal.ink,
                        modifier = Modifier.weight(1f)
                    )
                    MetricVertDivider(pal.hairline)
                    MetricCell(
                        label = uiStr(R.string.prism_report_peak_temp),
                        value = if (report.peakTempC > 15f) String.format(Locale.US, "%.1f°C", report.peakTempC) else "--",
                        labelColor = pal.muted,
                        valueColor = pal.ink,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 6. Clean Minimalist Footer (No QR)
            HorizontalDivider(thickness = 0.75.dp, color = pal.hairline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = PrismReportPosterRenderer.editionTitleText(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = pal.ink
                    )
                    Text(
                        text = report.backendLine,
                        fontSize = 10.sp,
                        color = pal.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = PrismReportPosterRenderer.editionBadgeText(),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = pal.accent,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.5.sp, color = labelColor, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun MetricVertDivider(color: Color) {
    Box(Modifier.width(0.75.dp).height(26.dp).background(color))
}

@Composable
private fun PureFpsCurveCanvas(
    report: PrismReportSnapshot,
    showFrameGen: Boolean,
    pal: ReportComposePalette,
    modifier: Modifier = Modifier
) {
    val samples = report.points
    val primaryVals = remember(samples, showFrameGen) {
        samples.map { if (showFrameGen) it.outputFps else it.nativeFps }
    }
    val peak = primaryVals.maxOrNull() ?: 60f
    val (maxY, refTop, refMid) = computeFpsScale(peak)

    Column(modifier = modifier) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.width(34.dp).fillMaxSize().padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(refTop.toString(), fontSize = 8.5.sp, color = pal.faint, maxLines = 1, style = TextStyle(fontFeatureSettings = "tnum"))
                    Text(refMid.toString(), fontSize = 8.5.sp, color = pal.faint, maxLines = 1, style = TextStyle(fontFeatureSettings = "tnum"))
                    Spacer(Modifier.height(1.dp))
                }
                Canvas(Modifier.weight(1f).fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val yTop = h - (refTop / maxY) * h
                    val yMid = h - (refMid / maxY) * h
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    drawLine(pal.hairline, Offset(0f, yTop), Offset(w, yTop), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                    drawLine(pal.hairline, Offset(0f, yMid), Offset(w, yMid), strokeWidth = 1.dp.toPx(), pathEffect = dash)

                    if (samples.size < 2) {
                        val y = h - (min(maxY, if (showFrameGen) report.avgOutputFps else report.avgNativeFps) / maxY) * h
                        drawLine(pal.accent, Offset(0f, y), Offset(w, y), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        return@Canvas
                    }

                    val linePath = Path()
                    val areaPath = Path()
                    primaryVals.forEachIndexed { idx, v ->
                        val x = (idx.toFloat() / (primaryVals.size - 1)) * w
                        val y = h - (v.coerceIn(0f, maxY) / maxY) * h
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            areaPath.moveTo(x, h)
                            areaPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            areaPath.lineTo(x, y)
                        }
                    }
                    areaPath.lineTo(w, h)
                    areaPath.close()
                    drawPath(areaPath, pal.accentArea)

                    if (showFrameGen) {
                        val basePath = Path()
                        samples.forEachIndexed { idx, pt ->
                            val x = (idx.toFloat() / (samples.size - 1)) * w
                            val y = h - (pt.nativeFps.coerceIn(0f, maxY) / maxY) * h
                            if (idx == 0) basePath.moveTo(x, y) else basePath.lineTo(x, y)
                        }
                        drawPath(
                            basePath,
                            pal.baseline.copy(alpha = 0.72f),
                            style = Stroke(width = 1.1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f))
                        )
                    }

                    drawPath(
                        linePath,
                        pal.accent,
                        style = Stroke(width = 1.85.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("00:00", fontSize = 8.5.sp, color = pal.faint, style = TextStyle(fontFeatureSettings = "tnum"))
            Text(PrismReportPosterRenderer.formatClock(report.durationSec / 2), fontSize = 8.5.sp, color = pal.faint, style = TextStyle(fontFeatureSettings = "tnum"))
            Text(PrismReportPosterRenderer.formatClock(report.durationSec), fontSize = 8.5.sp, color = pal.faint, style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun PureHairlinePrismWordmark(
    inkColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 132f
        val sy = size.height / 36f
        val stroke = Stroke(width = 2.05f * ((sx + sy) * 0.5f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val letters = Path().apply {
            moveTo(8f * sx, 31.5f * sy); lineTo(8f * sx, 12f * sy)
            moveTo(8f * sx, 18f * sy)
            cubicTo(8f * sx, 12.4f * sy, 13f * sx, 10.4f * sy, 18f * sx, 10.4f * sy)
            cubicTo(23.6f * sx, 10.4f * sy, 27.6f * sx, 14f * sy, 27.6f * sx, 19.5f * sy)
            cubicTo(27.6f * sx, 25f * sy, 23.6f * sx, 28.2f * sy, 18f * sx, 28.2f * sy)
            cubicTo(13f * sx, 28.2f * sy, 8f * sx, 25.5f * sy, 8f * sx, 20f * sy)
            moveTo(39f * sx, 28.2f * sy); lineTo(39f * sx, 11.4f * sy)
            moveTo(39f * sx, 17.6f * sy)
            cubicTo(40.6f * sx, 12.8f * sy, 44.6f * sx, 10.8f * sy, 49.6f * sx, 11.2f * sy)
            moveTo(60f * sx, 28.2f * sy); lineTo(60f * sx, 12f * sy)
            moveTo(84f * sx, 14.2f * sy)
            cubicTo(82.4f * sx, 11.5f * sy, 79f * sx, 10.4f * sy, 75.5f * sx, 10.8f * sy)
            cubicTo(71.4f * sx, 11.2f * sy, 69.5f * sx, 13.5f * sy, 70f * sx, 15.9f * sy)
            cubicTo(70.5f * sx, 18.2f * sy, 74f * sx, 18.8f * sy, 77.8f * sx, 19.4f * sy)
            cubicTo(82f * sx, 20f * sy, 85f * sx, 21.5f * sy, 84.8f * sx, 24.4f * sy)
            cubicTo(84.5f * sx, 27.3f * sy, 81f * sx, 28.6f * sy, 76.5f * sx, 28.4f * sy)
            cubicTo(72.8f * sx, 28.2f * sy, 70.2f * sx, 26.8f * sy, 69.2f * sx, 24.8f * sy)
            moveTo(96f * sx, 28.2f * sy); lineTo(96f * sx, 11.4f * sy)
            moveTo(96f * sx, 17f * sy)
            cubicTo(97.5f * sx, 12.4f * sy, 101f * sx, 10.8f * sy, 104.5f * sx, 10.8f * sy)
            cubicTo(108.5f * sx, 10.8f * sy, 110.8f * sx, 13.2f * sy, 111f * sx, 17.5f * sy)
            lineTo(111f * sx, 28.2f * sy)
            moveTo(111f * sx, 17f * sy)
            cubicTo(112.5f * sx, 12.4f * sy, 116f * sx, 10.8f * sy, 119.5f * sx, 10.8f * sy)
            cubicTo(123.5f * sx, 10.8f * sy, 126f * sx, 13.2f * sy, 126f * sx, 17.5f * sy)
            lineTo(126f * sx, 28.2f * sy)
        }
        drawPath(letters, inkColor, style = stroke)
        val diamond = Path().apply {
            moveTo(60f * sx, 3.8f * sy)
            lineTo(62.8f * sx, 6.7f * sy)
            lineTo(60f * sx, 9.6f * sy)
            lineTo(57.2f * sx, 6.7f * sy)
            close()
        }
        drawPath(diamond, accentColor)
    }
}

@Composable
private fun ReportActionsRow(
    report: PrismReportSnapshot,
    screenshot: Bitmap?,
    showFrameGen: Boolean,
    reportTheme: PrismReportTheme,
    pal: ReportComposePalette,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = pal.bg,
        border = BorderStroke(0.75.dp, pal.hairline),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ReportPillButton(
                label = uiStr(R.string.prism_report_save),
                icon = Icons.Outlined.Download,
                primary = true,
                enabled = !busy,
                pal = pal,
                modifier = Modifier.weight(1.1f)
            ) {
                onBusyChange(true)
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        val bmp = PrismReportPosterRenderer.renderStyleB(context, report, screenshot, showFrameGen, reportTheme)
                        val uri = PrismReportExporter.saveToGallery(context, bmp, report.gameTitle)
                        bmp.recycle()
                        uri != null
                    }
                    onBusyChange(false)
                    Toast.makeText(
                        context,
                        uiStr(if (saved) R.string.prism_report_saved_toast else R.string.prism_report_save_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            ReportPillButton(
                label = uiStr(R.string.prism_report_share),
                icon = Icons.Outlined.Share,
                primary = false,
                enabled = !busy,
                pal = pal,
                modifier = Modifier.weight(1f)
            ) {
                onBusyChange(true)
                scope.launch {
                    val uri = withContext(Dispatchers.IO) {
                        val bmp = PrismReportPosterRenderer.renderStyleB(context, report, screenshot, showFrameGen, reportTheme)
                        try {
                            PrismReportExporter.prepareShareUri(context, bmp)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    onBusyChange(false)
                    if (uri != null) {
                        PrismReportExporter.launchShareIntent(context, uri, report.gameTitle)
                    }
                }
            }
            if (report.configCode.isNotBlank()) {
                ReportPillButton(
                    label = uiStr(R.string.prism_config_copy),
                    icon = Icons.Outlined.ContentCopy,
                    primary = false,
                    enabled = !busy,
                    pal = pal,
                    modifier = Modifier.weight(1f)
                ) {
                    PrismConfigCode.copyToClipboard(context, report.configCode)
                    Toast.makeText(context, uiStr(R.string.prism_config_copied), Toast.LENGTH_SHORT).show()
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Outlined.Close, uiStr(R.string.ui_close), tint = pal.muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ReportActionsColumn(
    report: PrismReportSnapshot,
    screenshot: Bitmap?,
    showFrameGen: Boolean,
    reportTheme: PrismReportTheme,
    pal: ReportComposePalette,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = pal.bg,
        border = BorderStroke(0.75.dp, pal.hairline),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (report.hasFrameGen) {
                Text(
                    text = uiStr(R.string.prism_report_tap_switch_hint),
                    fontSize = 10.5.sp,
                    color = pal.muted,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            ReportPillButton(
                label = uiStr(R.string.prism_report_save),
                icon = Icons.Outlined.Download,
                primary = true,
                enabled = !busy,
                pal = pal,
                modifier = Modifier.fillMaxWidth()
            ) {
                onBusyChange(true)
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        val bmp = PrismReportPosterRenderer.renderStyleB(context, report, screenshot, showFrameGen, reportTheme)
                        val uri = PrismReportExporter.saveToGallery(context, bmp, report.gameTitle)
                        bmp.recycle()
                        uri != null
                    }
                    onBusyChange(false)
                    Toast.makeText(
                        context,
                        uiStr(if (saved) R.string.prism_report_saved_toast else R.string.prism_report_save_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            ReportPillButton(
                label = uiStr(R.string.prism_report_share),
                icon = Icons.Outlined.Share,
                primary = false,
                enabled = !busy,
                pal = pal,
                modifier = Modifier.fillMaxWidth()
            ) {
                onBusyChange(true)
                scope.launch {
                    val uri = withContext(Dispatchers.IO) {
                        val bmp = PrismReportPosterRenderer.renderStyleB(context, report, screenshot, showFrameGen, reportTheme)
                        try {
                            PrismReportExporter.prepareShareUri(context, bmp)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    onBusyChange(false)
                    if (uri != null) {
                        PrismReportExporter.launchShareIntent(context, uri, report.gameTitle)
                    }
                }
            }
            if (report.configCode.isNotBlank()) {
                ReportPillButton(
                    label = uiStr(R.string.prism_config_copy),
                    icon = Icons.Outlined.ContentCopy,
                    primary = false,
                    enabled = !busy,
                    pal = pal,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PrismConfigCode.copyToClipboard(context, report.configCode)
                    Toast.makeText(context, uiStr(R.string.prism_config_copied), Toast.LENGTH_SHORT).show()
                }
            }
            ReportPillButton(
                label = uiStr(R.string.ui_close),
                icon = Icons.Outlined.Close,
                primary = false,
                enabled = true,
                pal = pal,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun ReportPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean,
    enabled: Boolean,
    pal: ReportComposePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(11.dp),
        color = if (primary) pal.accent else pal.surface,
        contentColor = if (primary) pal.onAccent else pal.ink,
        border = if (primary) null else BorderStroke(0.75.dp, pal.hairline)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
