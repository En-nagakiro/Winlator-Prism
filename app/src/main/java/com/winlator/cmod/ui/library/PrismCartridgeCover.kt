package com.winlator.cmod.ui.library

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.prismSpectralBrush
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal fun libraryUserArtworkPath(item: LibraryItem): String? =
    item.iconPath?.takeIf { it.endsWith(".user.png", ignoreCase = true) }

internal fun libraryPosterPath(item: LibraryItem, preferBanner: Boolean): String? =
    if (preferBanner) libraryUserArtworkPath(item) ?: item.bannerPath ?: item.coverPath
    else libraryUserArtworkPath(item) ?: item.coverPath ?: item.bannerPath

internal fun hasRealPosterArtwork(item: LibraryItem): Boolean =
    libraryUserArtworkPath(item) != null || item.coverPath != null || item.bannerPath != null

internal fun isHighResPosterBitmap(bitmap: Bitmap?): Boolean =
    bitmap != null && !bitmap.isRecycled &&
        maxOf(bitmap.width, bitmap.height) >= 160 &&
        minOf(bitmap.width, bitmap.height) >= 96

internal enum class CartridgeIconTone {
    NORMAL,
    DARK_MONOCHROME_SILHOUETTE,
    LIGHT_MONOCHROME_SILHOUETTE
}

/**
 * Lightweight strided pixel classifier for cartridge icon badges so dark monochrome
 * transparent silhouettes (e.g. default fallback icons) remain crisp on dark titanium badges
 * and white silhouettes remain crisp on light badges without altering colorful game icons.
 */
internal fun classifyCartridgeIconTone(bitmap: Bitmap?): CartridgeIconTone {
    if (bitmap == null || bitmap.isRecycled) return CartridgeIconTone.NORMAL
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return CartridgeIconTone.NORMAL
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
        return CartridgeIconTone.NORMAL
    }
    return runCatching {
        val stepX = maxOf(1, w / 16)
        val stepY = maxOf(1, h / 16)
        var transparentCount = 0
        var opaqueCount = 0
        var chromaticCount = 0
        var brightCount = 0
        var darkCount = 0
        var lumSum = 0f
        var chromaSum = 0f

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val argb = bitmap.getPixel(x, y)
                val a = (argb ushr 24) and 0xFF
                if (a < 48) {
                    transparentCount++
                } else {
                    opaqueCount++
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    val maxC = maxOf(r, maxOf(g, b))
                    val minC = minOf(r, minOf(g, b))
                    val chroma = (maxC - minC) / 255f
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    lumSum += lum
                    chromaSum += chroma
                    if (chroma >= 0.18f) chromaticCount++
                    if (lum >= 0.55f) brightCount++
                    if (lum <= 0.45f) darkCount++
                }
                x += stepX
            }
            y += stepY
        }

        if (opaqueCount == 0) return@runCatching CartridgeIconTone.NORMAL
        val total = opaqueCount + transparentCount
        val hasTransparency = transparentCount * 100 >= total * 5
        if (!hasTransparency) return@runCatching CartridgeIconTone.NORMAL

        val avgLum = lumSum / opaqueCount
        val avgChroma = chromaSum / opaqueCount
        val isLowSaturation = avgChroma < 0.14f && chromaticCount * 10 <= opaqueCount
        if (!isLowSaturation) return@runCatching CartridgeIconTone.NORMAL

        when {
            avgLum < 0.34f && brightCount * 100 < opaqueCount * 12 ->
                CartridgeIconTone.DARK_MONOCHROME_SILHOUETTE
            avgLum > 0.78f && darkCount * 100 < opaqueCount * 12 ->
                CartridgeIconTone.LIGHT_MONOCHROME_SILHOUETTE
            else -> CartridgeIconTone.NORMAL
        }
    }.getOrDefault(CartridgeIconTone.NORMAL)
}

/**
 * Ambient glow alpha strictly clamped to keep Archival Ivory crisp (0.08–0.11)
 * while giving Dark Charcoal / AMOLED a rich cinema aura (0.20–0.25).
 */
internal fun ambientGlowAlpha(isLightTheme: Boolean): Float = if (isLightTheme) 0.095f else 0.22f

internal fun formatCompactScreenSize(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return ""
    val lower = clean.lowercase()
    return when (lower) {
        "1280x720" -> "720p"
        "1920x1080" -> "1080p"
        "1600x900" -> "900p"
        "960x544" -> "544p"
        "854x480" -> "480p"
        "800x600" -> "600p"
        "1024x768" -> "768p"
        "2560x1440" -> "1440p"
        else -> clean.replace("x", "×", ignoreCase = true)
    }
}

@Composable
internal fun resolveControlBadgeLabel(controlBadge: String): String = when (controlBadge) {
    "direct_touch" -> uiStr(R.string.prism_lib_control_direct)
    "relative_mouse" -> uiStr(R.string.prism_lib_control_relative)
    "touchpad" -> uiStr(R.string.prism_lib_control_touchpad)
    else -> controlBadge
}

internal fun buildLibraryMicroTag(item: LibraryItem): String {
    val parts = ArrayList<String>(3)
    val res = formatCompactScreenSize(item.screenSize)
    if (!item.renderer.isNullOrBlank()) parts.add(item.renderer)
    if (res.isNotBlank()) parts.add(res)
    if (item.frameGenBadge.isNotBlank()) parts.add(item.frameGenBadge)
    return if (parts.isNotEmpty()) parts.joinToString(" · ") else item.containerName
}

@Composable
internal fun rememberLibraryPosterBitmap(
    path: String?,
    fullResolution: Boolean
): Bitmap? {
    val artworkRevision = LibraryImageCache.revision
    val cacheKey = remember(path, artworkRevision, fullResolution) {
        if (fullResolution) LibraryImageCache.keyFor(path) else LibraryImageCache.thumbnailKeyFor(path)
    }
    val bitmap by produceState<Bitmap?>(LibraryImageCache.peek(cacheKey), cacheKey, path, fullResolution) {
        value = if (path == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                if (!File(path).isFile) null
                else if (fullResolution) LibraryImageCache.load(path)
                else LibraryImageCache.loadThumbnail(path)
            }
        }
    }
    return bitmap
}

@Composable
internal fun rememberLibraryIconBitmap(
    iconPath: String?,
    fallbackIcon: Bitmap?
): Bitmap? {
    val artworkRevision = LibraryImageCache.revision
    val cacheKey = remember(iconPath, artworkRevision) { LibraryImageCache.thumbnailKeyFor(iconPath) }
    val bitmap by produceState<Bitmap?>(LibraryImageCache.peek(cacheKey) ?: fallbackIcon, cacheKey, fallbackIcon) {
        value = withContext(Dispatchers.IO) {
            iconPath?.let(LibraryImageCache::loadThumbnail) ?: fallbackIcon
        }
    }
    return bitmap
}

@Composable
internal fun rememberDominantAccent(
    cacheKeySeed: String,
    bitmap: Bitmap?
): Color {
    val artworkRevision = LibraryImageCache.revision
    val argb by produceState(
        initialValue = LibraryImageCache.deterministicAccentFor(cacheKeySeed),
        key1 = cacheKeySeed,
        key2 = bitmap,
        key3 = artworkRevision
    ) {
        value = withContext(Dispatchers.Default) {
            LibraryImageCache.dominantColorFor(cacheKeySeed, bitmap)
        }
    }
    return Color(argb)
}

internal data class ShowcasePosterSize(
    val widthDp: Float,
    val heightDp: Float
)

/**
 * Computes exact native-aspect display bounds for the floating portrait showcase cover so
 * zero pixels are ever cropped regardless of poster layout (2:3 vertical, 1:1 square, or wide).
 */
internal fun computeZeroCropShowcaseSize(
    bitmapWidth: Int,
    bitmapHeight: Int,
    availableWidthDp: Float,
    maxPortraitHeightDp: Float
): ShowcasePosterSize {
    if (bitmapWidth <= 0 || bitmapHeight <= 0) {
        val h = maxPortraitHeightDp.coerceIn(184f, 224f)
        return ShowcasePosterSize(widthDp = h * (2f / 3f), heightDp = h)
    }
    val aspect = (bitmapWidth.toFloat() / bitmapHeight.toFloat()).coerceIn(0.45f, 3.2f)
    val maxWidth = (availableWidthDp - 52f).coerceAtLeast(140f)
    return when {
        aspect < 0.92f -> {
            val targetH = maxPortraitHeightDp.coerceIn(190f, 236f)
            val w = (targetH * aspect).coerceAtMost(maxWidth)
            ShowcasePosterSize(widthDp = w, heightDp = w / aspect)
        }
        aspect <= 1.25f -> {
            val targetH = (maxPortraitHeightDp * 0.88f).coerceIn(174f, 212f)
            val w = (targetH * aspect).coerceAtMost(maxWidth)
            ShowcasePosterSize(widthDp = w, heightDp = w / aspect)
        }
        else -> {
            val w = maxWidth.coerceAtMost(320f)
            val h = (w / aspect).coerceIn(104f, maxPortraitHeightDp * 0.86f)
            ShowcasePosterSize(widthDp = (h * aspect).coerceAtMost(maxWidth), heightDp = h)
        }
    }
}

@Composable
internal fun rememberAmbientBackdropBitmap(
    cacheKeySeed: String,
    source: Bitmap?
): Bitmap? {
    val artworkRevision = LibraryImageCache.revision
    val key = "$cacheKeySeed|$artworkRevision"
    val bitmap by produceState<Bitmap?>(
        initialValue = LibraryImageCache.peekAmbientBackdrop(key),
        key1 = key,
        key2 = source
    ) {
        value = if (source == null || source.isRecycled) {
            null
        } else {
            withContext(Dispatchers.Default) {
                LibraryImageCache.ambientBackdropFor(key, source)
            }
        }
    }
    return bitmap
}

/**
 * Full-bleed Apple Music / Apple Books style diffused ambient color backdrop:
 * soft multi-pass blurred cover hue wash + studio radial spotlight + smooth top & bottom
 * dissolve into the page background (no harsh edges, no cropped faces/logos).
 */
@Composable
internal fun PrismAmbientBackdropLayer(
    ambientBackdrop: Bitmap?,
    dominantAccent: Color,
    bgColor: Color,
    isLight: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier.clipToBounds().background(bgColor)) {
        if (ambientBackdrop != null && !ambientBackdrop.isRecycled) {
            Image(
                bitmap = ambientBackdrop.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isLight) 0.42f else 0.54f)
            )
        }
        // Soft harmonic accent wash so even games without artwork receive an atmospheric studio glow
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to dominantAccent.copy(alpha = if (isLight) 0.16f else 0.28f),
                            0.42f to dominantAccent.copy(alpha = if (isLight) 0.08f else 0.14f),
                            0.78f to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                )
        )
        // Soft top feather (eliminates seam under top bar) + smooth bottom dissolve into solid page bg
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to bgColor.copy(alpha = if (isLight) 0.54f else 0.48f),
                            0.09f to bgColor.copy(alpha = if (isLight) 0.16f else 0.18f),
                            0.20f to Color.Transparent,
                            0.52f to Color.Transparent,
                            0.68f to bgColor.copy(alpha = if (isLight) 0.48f else 0.54f),
                            0.82f to bgColor.copy(alpha = if (isLight) 0.88f else 0.90f),
                            0.92f to bgColor,
                            1.0f to bgColor
                        )
                    )
                )
        )
    }
}

/**
 * Centered floating zero-crop poster card (or procedural Prism Cartridge Cover when no poster exists)
 * with subtle Apple-style tinted ambient elevation shadow and 0.75dp glass hairline border.
 */
@Composable
internal fun PrismZeroCropPosterCard(
    title: String,
    microTag: String,
    posterBitmap: Bitmap?,
    iconBitmap: Bitmap?,
    dominantAccent: Color,
    isLight: Boolean,
    availableWidthDp: Float,
    maxPortraitHeightDp: Float,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hasPoster = isHighResPosterBitmap(posterBitmap)
    val dims = remember(posterBitmap?.width, posterBitmap?.height, availableWidthDp, maxPortraitHeightDp, hasPoster) {
        if (hasPoster && posterBitmap != null) {
            computeZeroCropShowcaseSize(
                bitmapWidth = posterBitmap.width,
                bitmapHeight = posterBitmap.height,
                availableWidthDp = availableWidthDp,
                maxPortraitHeightDp = maxPortraitHeightDp
            )
        } else {
            computeZeroCropShowcaseSize(
                bitmapWidth = 0,
                bitmapHeight = 0,
                availableWidthDp = availableWidthDp,
                maxPortraitHeightDp = maxPortraitHeightDp
            )
        }
    }
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) {
        Modifier
            .atelierPressScale(interaction, 0.97f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .width(dims.widthDp.dp)
            .height(dims.heightDp.dp)
            .then(clickModifier)
            .shadow(
                elevation = if (isLight) 16.dp else 20.dp,
                shape = shape,
                clip = false,
                ambientColor = dominantAccent.copy(alpha = if (isLight) 0.55f else 0.80f),
                spotColor = if (isLight) Color.Black.copy(alpha = 0.34f) else dominantAccent.copy(alpha = 0.65f)
            ),
        shape = shape,
        color = if (isLight) Color(0xFFEBEBF0) else Color(0xFF16161A),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isLight) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.18f)
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        if (hasPoster && posterBitmap != null) {
            Image(
                bitmap = posterBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PrismCartridgeCover(
                title = title,
                microTag = microTag,
                iconBitmap = iconBitmap,
                accentColor = dominantAccent,
                forceDark = !isLight,
                showTitleAndTag = false,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Renders full-bleed poster artwork when present, or a sleek procedural Prism Cartridge Cover
 * for local `.exe` games without cover artwork (never stretching tiny 32x32 icons).
 */
@Composable
internal fun LibraryArtworkOrCartridge(
    item: LibraryItem,
    preferBanner: Boolean,
    fullResolution: Boolean = false,
    forceDarkCartridge: Boolean = false,
    showCartridgeText: Boolean = false,
    applyKenBurns: Boolean = false,
    alignment: Alignment = Alignment.Center,
    modifier: Modifier = Modifier
) {
    val posterPath = libraryPosterPath(item, preferBanner)
    val posterBitmap = rememberLibraryPosterBitmap(posterPath, fullResolution = fullResolution)
    if (posterBitmap != null && isHighResPosterBitmap(posterBitmap)) {
        Image(
            bitmap = posterBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            modifier = if (applyKenBurns) modifier.kenBurns(amplitude = 0.04f, pan = 0.5f) else modifier
        )
    } else {
        val iconBitmap = rememberLibraryIconBitmap(item.iconPath, item.fallbackIcon)
        val accent = rememberDominantAccent(
            cacheKeySeed = "cartridge:${item.id}:${item.iconPath.orEmpty()}",
            bitmap = iconBitmap
        )
        PrismCartridgeCover(
            title = item.name,
            microTag = buildLibraryMicroTag(item).ifBlank { uiStr(R.string.prism_lib_cartridge_local_tag) },
            iconBitmap = iconBitmap,
            accentColor = accent,
            forceDark = forceDarkCartridge,
            showTitleAndTag = showCartridgeText,
            modifier = modifier
        )
    }
}

/**
 * Procedural Prism Cartridge Cover:
 * - Neutral brushed titanium plate in Pro Titanium mode with 1px top Prism spectral refraction line
 * - Theme-derived gradient & dominant icon accent on preserved legacy themes
 * - Per-game deterministic topographic contour arcs + prism geometric hairline facets in Canvas
 * - Centered framed icon badge (`ContentScale.Fit`, never blurry-stretched)
 * - Optional crisp title and bottom engine/res micro-tag
 */
@Composable
internal fun PrismCartridgeCover(
    title: String,
    microTag: String,
    iconBitmap: Bitmap?,
    accentColor: Color,
    forceDark: Boolean = false,
    showTitleAndTag: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = !forceDark && tokens.isLight
    val titleSeed = remember(title) { title.hashCode() }
    val cxFraction = 0.68f + ((titleSeed and 0xFF) / 255f) * 0.22f
    val cyFraction = 0.16f + (((titleSeed ushr 8) and 0xFF) / 255f) * 0.22f
    val facetShift = (((titleSeed ushr 16) and 0xFF) / 255f - 0.5f) * 0.10f

    val baseTop = when {
        tokens.isProTitanium && isLight -> Color(0xFFEEEEF2)
        tokens.isProTitanium -> Color(0xFF1C1C20)
        isLight -> MaterialTheme.colorScheme.surface
        !tokens.isLight -> MaterialTheme.colorScheme.surface
        else -> Color(0xFF18181B)
    }
    val baseBottom = when {
        tokens.isProTitanium && isLight -> Color(0xFFE1E1E8)
        tokens.isProTitanium -> Color(0xFF0F0F12)
        isLight -> MaterialTheme.colorScheme.surfaceVariant
        !tokens.isLight -> MaterialTheme.colorScheme.background
        else -> Color(0xFF0E0E10)
    }
    val washTopAlpha = when {
        tokens.isProTitanium && isLight -> 0.05f
        tokens.isProTitanium -> 0.08f
        isLight -> 0.14f
        else -> 0.28f
    }
    val washBottomAlpha = when {
        tokens.isProTitanium && isLight -> 0.02f
        tokens.isProTitanium -> 0.03f
        isLight -> 0.05f
        else -> 0.10f
    }
    val patternAlpha = if (isLight) 0.14f else 0.18f
    val inkColor = when {
        tokens.isProTitanium && isLight -> Color(0xFF1D1D1F)
        tokens.isProTitanium -> Color(0xFFF5F5F7)
        isLight -> MaterialTheme.colorScheme.onSurface
        else -> Color(0xFFF5F5F7)
    }
    val badgeBg = when {
        tokens.isProTitanium && isLight -> Color(0xF0FFFFFF)
        tokens.isProTitanium -> Color(0xCC18181C)
        isLight -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        else -> baseTop.copy(alpha = 0.82f)
    }
    val badgeBorder = when {
        tokens.isProTitanium && isLight -> Color(0x241D1D1F)
        tokens.isProTitanium -> Color(0x28FFFFFF)
        else -> accentColor.copy(alpha = if (isLight) 0.44f else 0.52f)
    }

    BoxWithConstraints(modifier = modifier.background(baseBottom)) {
        val minDim = minOf(maxWidth, maxHeight)
        val compact = minDim < 110.dp
        val iconFrameSize = when {
            minDim < 80.dp -> 34.dp
            minDim < 120.dp -> 44.dp
            minDim < 200.dp -> 58.dp
            else -> 72.dp
        }
        val iconCorner = if (compact) 11.dp else 18.dp

        // 1. Brushed titanium / theme-aware gradient backdrop
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            baseTop,
                            baseBottom
                        )
                    )
                )
        )
        if (tokens.isProTitanium) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (isLight) 0.22f else 0.045f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accentColor.copy(alpha = washTopAlpha),
                            Color.Transparent,
                            accentColor.copy(alpha = washBottomAlpha)
                        )
                    )
                )
        )

        // 2. Per-game deterministic topographic contour arcs + prism hairline facets + 1px top spectral refraction
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strokePx = 0.85.dp.toPx()
            val facetColor = if (tokens.isProTitanium) {
                inkColor.copy(alpha = if (isLight) 0.10f else 0.12f)
            } else {
                accentColor.copy(alpha = patternAlpha)
            }
            val contourColor = inkColor.copy(alpha = if (isLight) 0.06f else 0.075f)

            // Concentric topographic contour rings offset deterministically per title
            val center = Offset(w * cxFraction, h * cyFraction)
            val step = minOf(w, h) * 0.19f
            for (ring in 1..4) {
                drawCircle(
                    color = contourColor,
                    radius = step * ring,
                    center = center,
                    style = Stroke(width = strokePx)
                )
            }

            // Signature Prism diagonal facet hairlines
            val prismPath = Path().apply {
                moveTo(w * 0.14f, h * (0.18f + facetShift))
                lineTo(w * 0.50f, h * (0.06f - facetShift * 0.5f))
                lineTo(w * 0.86f, h * (0.28f + facetShift))
                moveTo(w * 0.08f, h * (0.68f - facetShift))
                lineTo(w * 0.50f, h * (0.44f + facetShift * 0.5f))
                lineTo(w * 0.92f, h * (0.72f - facetShift))
            }
            drawPath(prismPath, color = facetColor, style = Stroke(width = strokePx))

            // Subtle corner registration hairlines (hardware cartridge motif)
            val tick = minOf(w, h) * 0.07f
            val inset = 10.dp.toPx().coerceAtMost(w * 0.12f)
            drawLine(facetColor, Offset(inset, inset), Offset(inset + tick, inset), strokePx)
            drawLine(facetColor, Offset(inset, inset), Offset(inset, inset + tick), strokePx)
            drawLine(facetColor, Offset(w - inset, inset), Offset(w - inset - tick, inset), strokePx)
            drawLine(facetColor, Offset(w - inset, inset), Offset(w - inset, inset + tick), strokePx)

            // Ultra-subtle 1px Prism top refraction line in Pro Titanium mode
            if (tokens.isProTitanium) {
                val spectralInset = (w * 0.12f).coerceAtMost(18.dp.toPx())
                if (w > spectralInset * 2f) {
                    drawLine(
                        brush = prismSpectralBrush(tokens, alpha = if (isLight) 0.55f else 0.68f),
                        start = Offset(spectralInset, 0.75f),
                        end = Offset(w - spectralInset, 0.75f),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }
        }

        // 3. Centered framed icon badge + optional title & micro-tag
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 6.dp else 14.dp, vertical = if (compact) 6.dp else 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(iconFrameSize),
                shape = RoundedCornerShape(iconCorner),
                color = badgeBg,
                border = BorderStroke(0.85.dp, badgeBorder),
                shadowElevation = if (isLight) 2.dp else 0.dp
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(if (compact) 6.dp else 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconBitmap != null && !iconBitmap.isRecycled) {
                        val iconTone = remember(iconBitmap) { classifyCartridgeIconTone(iconBitmap) }
                        val iconColorFilter = when {
                            !isLight && iconTone == CartridgeIconTone.DARK_MONOCHROME_SILHOUETTE ->
                                ColorFilter.tint(inkColor.copy(alpha = 0.90f), BlendMode.SrcIn)
                            isLight && iconTone == CartridgeIconTone.LIGHT_MONOCHROME_SILHOUETTE ->
                                ColorFilter.tint(inkColor.copy(alpha = 0.86f), BlendMode.SrcIn)
                            else -> null
                        }
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            colorFilter = iconColorFilter,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(if (compact) 5.dp else 8.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SportsEsports,
                            contentDescription = null,
                            tint = if (tokens.isProTitanium) inkColor.copy(alpha = 0.82f) else accentColor,
                            modifier = Modifier.size(iconFrameSize * 0.52f)
                        )
                    }
                }
            }

            if (showTitleAndTag && !compact) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    color = inkColor,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                if (microTag.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (tokens.isProTitanium) {
                            if (isLight) Color(0x141D1D1F) else Color(0x1CFFFFFF)
                        } else {
                            accentColor.copy(alpha = if (isLight) 0.14f else 0.18f)
                        },
                        border = BorderStroke(
                            0.5.dp,
                            if (tokens.isProTitanium) {
                                if (isLight) Color(0x1F1D1D1F) else Color(0x24FFFFFF)
                            } else {
                                accentColor.copy(alpha = 0.35f)
                            }
                        )
                    ) {
                        Text(
                            text = microTag,
                            color = when {
                                tokens.isProTitanium -> inkColor.copy(alpha = 0.84f)
                                isLight -> inkColor.copy(alpha = 0.85f)
                                else -> accentColor
                            },
                            style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
