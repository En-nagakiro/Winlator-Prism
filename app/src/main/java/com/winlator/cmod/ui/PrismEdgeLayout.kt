package com.winlator.cmod.ui

/**
 * Pure responsive layout breakpoints and sizing clamps for edge-device form factors:
 * narrow cover screens (320-360dp), 1:1 / near-square handhelds & foldables (360x360dp,
 * 413x360dp, 600x680dp), 4:3 handhelds (480x360dp), short landscape bars (<=370dp),
 * and ultra-wide 21:9+ displays (>=900dp).
 */
object PrismEdgeLayout {
    const val SINGLE_ROW_HEADER_MIN_WIDTH_DP = 660
    const val TWO_PANE_MIN_WIDTH_DP = 600
    const val ULTRA_COMPACT_PORTRAIT_WIDTH_DP = 360
    const val SHORT_LANDSCAPE_HEIGHT_DP = 370
    const val ULTRA_WIDE_CONTENT_THRESHOLD_DP = 900
    const val ULTRA_WIDE_MAX_CONTENT_DP = 840

    @JvmStatic
    fun useSingleRowHeader(screenWidthDp: Int, screenHeightDp: Int): Boolean =
        screenWidthDp >= SINGLE_ROW_HEADER_MIN_WIDTH_DP && screenWidthDp > screenHeightDp

    @JvmStatic
    fun useTwoPaneLayout(screenWidthDp: Int, screenHeightDp: Int): Boolean =
        screenWidthDp >= TWO_PANE_MIN_WIDTH_DP && screenWidthDp > screenHeightDp

    @JvmStatic
    fun isUltraCompactPortraitWidth(screenWidthDp: Int): Boolean =
        screenWidthDp in 1 until ULTRA_COMPACT_PORTRAIT_WIDTH_DP

    @JvmStatic
    fun isShortLandscapeHeight(screenHeightDp: Int): Boolean =
        screenHeightDp in 1 until SHORT_LANDSCAPE_HEIGHT_DP

    @JvmStatic
    fun expertRailWidthDp(screenWidthDp: Int): Int =
        if (screenWidthDp < 720) 176 else 220

    /**
     * Computes in-game sidebar drawer width in dp: keeps a >=44dp dismissible scrim margin
     * on compact/square screens while preserving 320dp on phones and expanding up to 340dp on tablets.
     */
    @JvmStatic
    fun sidebarDrawerWidthDp(screenWidthDp: Int): Int {
        if (screenWidthDp <= 0) return 320
        val cap = if (screenWidthDp >= 840) 340 else 320
        return (screenWidthDp - 44).coerceIn(248, cap)
    }

    /**
     * Computes a dialog max height guaranteed to fit inside [screenHeightDp] with margin,
     * avoiding overflow on short landscape or square handheld viewports (320-380dp tall).
     */
    @JvmStatic
    fun dialogMaxHeightDp(
        screenHeightDp: Int,
        fraction: Float,
        minPreferredDp: Float = 260f
    ): Float {
        if (screenHeightDp <= 0) return minPreferredDp
        val viewportCap = (screenHeightDp - 24).coerceAtLeast(180).toFloat()
        val floor = minOf(minPreferredDp, viewportCap)
        return (screenHeightDp * fraction).coerceIn(floor, viewportCap)
    }

    @JvmStatic
    fun libraryGridColumns(screenWidthDp: Int, gridEnabled: Boolean): Int {
        if (!gridEnabled) return 1
        return ((screenWidthDp - 24) / 168).coerceIn(2, 6)
    }

    @JvmStatic
    fun settingsHorizontalPaddingDp(screenWidthDp: Int): Int {
        if (screenWidthDp >= ULTRA_WIDE_CONTENT_THRESHOLD_DP) {
            return ((screenWidthDp - ULTRA_WIDE_MAX_CONTENT_DP) / 2).coerceAtLeast(16)
        }
        return if (isUltraCompactPortraitWidth(screenWidthDp)) 12 else 16
    }
}
