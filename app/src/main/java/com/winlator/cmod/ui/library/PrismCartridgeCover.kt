package com.winlator.cmod.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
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
    modifier: Modifier = Modifier
) {
    val posterPath = libraryPosterPath(item, preferBanner)
    val posterBitmap = rememberLibraryPosterBitmap(posterPath, fullResolution = fullResolution)
    if (posterBitmap != null && isHighResPosterBitmap(posterBitmap)) {
        Image(
            bitmap = posterBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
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
 * - Dominant hue extracted from the `.exe` icon (or curated Atelier accent)
 * - Dark Charcoal / Archival Ivory aware layered gradient
 * - Delicate topographic contour arcs + prism geometric hairline facets in Canvas
 * - Centered glass-framed icon badge (`ContentScale.Fit`, never blurry-stretched)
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
    val isLight = !forceDark && MaterialTheme.colorScheme.background.luminance() > 0.55f
    val baseTop = if (isLight) Color(0xFFF5F1E8) else Color(0xFF171613)
    val baseBottom = if (isLight) Color(0xFFE9E2D4) else Color(0xFF0E0D0B)
    val washTopAlpha = if (isLight) 0.14f else 0.28f
    val washBottomAlpha = if (isLight) 0.05f else 0.10f
    val patternAlpha = if (isLight) 0.14f else 0.18f
    val inkColor = if (isLight) Color(0xFF1C1B18) else Color(0xFFF3EFE7)
    val mutedInk = if (isLight) Color(0xFF6B665C) else Color(0xFFA7A194)
    val badgeBg = if (isLight) Color(0xDDFCFBF8) else Color(0xB81E1C18)
    val badgeBorder = accentColor.copy(alpha = if (isLight) 0.44f else 0.52f)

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

        // 1. Dark/Ivory-aware radial + vertical dominant-hue gradient backdrop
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

        // 2. Delicate topographic contour arcs + prism geometric hairline facets
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strokePx = 0.85.dp.toPx()
            val facetColor = accentColor.copy(alpha = patternAlpha)
            val contourColor = inkColor.copy(alpha = if (isLight) 0.055f else 0.065f)

            // Concentric topographic contour rings offset from upper-right corner
            val center = Offset(w * 0.78f, h * 0.24f)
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
                moveTo(w * 0.14f, h * 0.18f)
                lineTo(w * 0.50f, h * 0.06f)
                lineTo(w * 0.86f, h * 0.28f)
                moveTo(w * 0.08f, h * 0.68f)
                lineTo(w * 0.50f, h * 0.44f)
                lineTo(w * 0.92f, h * 0.72f)
            }
            drawPath(prismPath, color = facetColor, style = Stroke(width = strokePx))

            // Subtle corner registration hairlines (hardware cartridge motif)
            val tick = minOf(w, h) * 0.07f
            val inset = 10.dp.toPx().coerceAtMost(w * 0.12f)
            drawLine(facetColor, Offset(inset, inset), Offset(inset + tick, inset), strokePx)
            drawLine(facetColor, Offset(inset, inset), Offset(inset, inset + tick), strokePx)
            drawLine(facetColor, Offset(w - inset, inset), Offset(w - inset - tick, inset), strokePx)
            drawLine(facetColor, Offset(w - inset, inset), Offset(w - inset, inset + tick), strokePx)
        }

        // 3. Centered glass-framed icon badge + optional title & micro-tag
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
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(if (compact) 5.dp else 8.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SportsEsports,
                            contentDescription = null,
                            tint = accentColor,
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
                        color = accentColor.copy(alpha = if (isLight) 0.14f else 0.18f),
                        border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = microTag,
                            color = if (isLight) inkColor.copy(alpha = 0.85f) else accentColor,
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
