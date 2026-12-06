package com.winlator.cmod.ui.library

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.mutableIntStateOf
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Decoded Library artwork (covers, banners, game icons), keyed by path + last-modified time so a
// replaced file (new custom icon, re-downloaded cover) is never served stale.
//
// Why: tiles decoded their image asynchronously and showed the shortcut's original exe icon
// until the decode finished — so a game with a custom icon flashed the original one for a few
// frames on every app start and every time it scrolled/filtered back into view (All ↔
// Favorites). With the cache, a tile that has been decoded before starts with the right bitmap,
// and LibraryScreenController pre-decodes the (small) game icons on its loader thread before
// publishing, so even the first frame is correct.
object LibraryImageCache {
    const val DEFAULT_DOMINANT_ACCENT: Int = 0xFFD4BA8B.toInt()

    private val CURATED_ATELIER_ACCENTS = intArrayOf(
        0xFFD4BA8B.toInt(), // Champagne Gold
        0xFFB98569.toInt(), // Warm Terracotta
        0xFF7D9A89.toInt(), // Muted Sage
        0xFF7C8FA6.toInt(), // Slate Cobalt
        0xFFA1869E.toInt(), // Dusk Plum
        0xFFA89372.toInt()  // Brushed Bronze
    )

    private val artworkRevision = mutableIntStateOf(0)
    val revision: Int get() = artworkRevision.intValue

    @JvmStatic
    fun notifyArtworkChanged() {
        dominantColorCache.evictAll()
        artworkRevision.intValue++
    }

    private val cache = object : LruCache<String, Bitmap>(
        // KB; 1/8 of the app heap.
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount / 1024
    }

    private val dominantColorCache = LruCache<String, Int>(512)

    // Stat only (cheap); null if the file doesn't exist.
    @JvmStatic
    fun keyFor(path: String?): String? {
        if (path == null) return null
        val file = File(path)
        if (!file.isFile) return null
        return path + "|" + file.lastModified()
    }

    @JvmStatic
    fun peek(key: String?): Bitmap? = key?.let { cache.get(it) }

    @JvmStatic
    fun deterministicAccentFor(seed: String?): Int {
        if (seed.isNullOrBlank()) return DEFAULT_DOMINANT_ACCENT
        val idx = (seed.hashCode() and Int.MAX_VALUE) % CURATED_ATELIER_ACCENTS.size
        return CURATED_ATELIER_ACCENTS[idx]
    }

    /**
     * Zero-dependency lightweight 32x32 dominant cover/icon color extraction with in-memory cache.
     * Returns a clean muted editorial accent ARGB Int suitable for ambient glow and procedural covers.
     */
    @JvmStatic
    fun dominantColorFor(key: String?, bitmap: Bitmap?): Int {
        if (!key.isNullOrEmpty()) {
            dominantColorCache.get(key)?.let { return it }
        }
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return deterministicAccentFor(key)
        }
        val computed = runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val cols = min(32, w)
            val rows = min(32, h)
            val pixels = IntArray(cols * rows)
            var idx = 0
            for (ry in 0 until rows) {
                val py = ((ry + 0.5f) * h / rows).toInt().coerceIn(0, h - 1)
                for (rx in 0 until cols) {
                    val px = ((rx + 0.5f) * w / cols).toInt().coerceIn(0, w - 1)
                    pixels[idx++] = bitmap.getPixel(px, py)
                }
            }
            extractDominantColorFromPixels(pixels, key)
        }.getOrElse { deterministicAccentFor(key) }
        if (!key.isNullOrEmpty()) {
            dominantColorCache.put(key, computed)
        }
        return computed
    }

    internal fun clearDominantColorCacheForTest() {
        dominantColorCache.evictAll()
    }

    /**
     * Pure pixel-array dominant hue extractor: filters transparent/near-black/near-white pixels,
     * votes across 18 hue buckets weighted by saturation & mid-tone luminance, and clamps the
     * winning accent into a refined muted Atelier HSV envelope.
     */
    internal fun extractDominantColorFromPixels(pixels: IntArray, fallbackSeed: String? = null): Int {
        if (pixels.isEmpty()) return deterministicAccentFor(fallbackSeed)
        val bucketCount = 18
        val bucketWeights = FloatArray(bucketCount)
        val bucketCos = FloatArray(bucketCount)
        val bucketSin = FloatArray(bucketCount)
        val bucketSat = FloatArray(bucketCount)
        val bucketVal = FloatArray(bucketCount)

        for (argb in pixels) {
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val v = maxC
            val s = if (maxC > 0f) delta / maxC else 0f

            // Skip near-black, near-white, and achromatic grey pixels.
            if (v < 0.14f || (v > 0.94f && s < 0.12f) || s < 0.14f || delta < 0.04f) continue

            var hue = when (maxC) {
                r -> 60f * (((g - b) / delta) % 6f)
                g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }
            if (hue < 0f) hue += 360f

            val midToneBias = (1f - abs(v - 0.56f)).coerceIn(0.25f, 1f)
            val weight = s * s * midToneBias
            val bucket = ((hue / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
            val rad = hue * (PI / 180.0)
            bucketWeights[bucket] += weight
            bucketCos[bucket] += (cos(rad) * weight).toFloat()
            bucketSin[bucket] += (sin(rad) * weight).toFloat()
            bucketSat[bucket] += s * weight
            bucketVal[bucket] += v * weight
        }

        var bestBucket = -1
        var bestWeight = 0f
        for (i in 0 until bucketCount) {
            if (bucketWeights[i] > bestWeight) {
                bestWeight = bucketWeights[i]
                bestBucket = i
            }
        }
        if (bestBucket < 0 || bestWeight <= 0.001f) {
            return deterministicAccentFor(fallbackSeed)
        }

        var avgHue = (atan2(bucketSin[bestBucket].toDouble(), bucketCos[bestBucket].toDouble()) * 180.0 / PI).toFloat()
        if (avgHue < 0f) avgHue += 360f
        val avgSat = (bucketSat[bestBucket] / bestWeight).coerceIn(0.26f, 0.56f)
        val avgVal = (bucketVal[bestBucket] / bestWeight).coerceIn(0.56f, 0.82f)
        return hsvToArgb(avgHue, avgSat, avgVal)
    }

    private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // Nothing in the Library is ever drawn larger than the screen, and the largest use is a
    // full-screen crop (backdrops). A picture is therefore decoded at a power-of-two reduction as
    // long as its SHORT side still covers the screen's LONG side afterwards - so a crop fills the
    // screen without upscaling in either orientation. Downloaded covers/banners are far below that
    // and decode exactly as before; this only catches very large pictures the user picked (a
    // 48 MP photo decodes to ~190 MB, 1/4 of that after one halving), which otherwise could not
    // even fit the cache (1/8 of the heap) and were decoded again on every view.
    private fun decodeForScreen(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return BitmapFactory.decodeFile(path)
        val metrics = Resources.getSystem().displayMetrics
        val target = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)
        var sample = 1
        val shortSide = minOf(bounds.outWidth, bounds.outHeight)
        while (shortSide / (sample * 2) >= target) {
            sample *= 2
        }
        if (sample == 1) return BitmapFactory.decodeFile(path)
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun thumbnailKeyFor(path: String?): String? = keyFor(path)?.plus("|thumbnail512")
    fun loadThumbnail(path: String?): Bitmap? {
        val key = thumbnailKeyFor(path) ?: return null
        cache.get(key)?.let { return it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    // Decodes (off the main thread!) and caches; returns the cached bitmap when present.
    @JvmStatic
    fun load(path: String?): Bitmap? {
        val key = keyFor(path) ?: return null
        cache.get(key)?.let { return it }
        val bitmap = runCatching { decodeForScreen(path!!) }.getOrNull() ?: return null
        cache.put(key, bitmap)
        return bitmap
    }
}
