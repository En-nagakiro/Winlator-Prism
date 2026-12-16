package com.winlator.cmod.ui.theme

import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr
import android.R as AndroidR
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.appcompat.widget.Toolbar
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.preference.PreferenceManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationView
import com.winlator.cmod.R

enum class WinlatorThemeType(
    val id: String,
    private val nameKey: String,
    private val descriptionId: Int,
    private val nameResId: Int = 0,
    val fixedLight: Boolean? = false
) {
    AUTO("auto", "Auto", R.string.prism_theme_auto_desc, R.string.prism_theme_auto_name, fixedLight = null),
    TITANIUM_LIGHT(
        "titanium_light",
        "Titanium Light",
        R.string.prism_theme_titanium_light_desc,
        R.string.prism_theme_titanium_light_name,
        fixedLight = true
    ),
    TITANIUM_DARK(
        "titanium_dark",
        "Titanium Dark",
        R.string.prism_theme_titanium_dark_desc,
        R.string.prism_theme_titanium_dark_name,
        fixedLight = false
    ),
    WHITE("white", "White", R.string.prism_theme_ivory_desc, R.string.prism_theme_ivory_name, fixedLight = true),
    BLACK("black", "Black", R.string.prism_theme_charcoal_desc, R.string.prism_theme_charcoal_name, fixedLight = false),
    AMOLED("amoled", "AMOLED", R.string.ui_pure_black_background_for_oled_displays, fixedLight = false),
    BLUE("blue", "Blue", R.string.ui_dark_interface_with_cool_blue_accents, fixedLight = false),
    RED("red", "Red", R.string.ui_dark_interface_with_warm_red_accents, fixedLight = false),
    PURPLE("purple", "Purple", R.string.ui_dark_interface_with_rich_purple_accents, fixedLight = false);

    val displayName: String get() = if (nameResId != 0) uiStr(nameResId) else uiOptionLabel(nameKey)
    val description: String get() = uiStr(descriptionId)

    val isProTitanium: Boolean
        get() = this == AUTO || this == TITANIUM_LIGHT || this == TITANIUM_DARK

    fun isLightFor(systemDark: Boolean): Boolean = fixedLight ?: !systemDark

    companion object {
        fun fromId(id: String?): WinlatorThemeType = values().firstOrNull { it.id == id } ?: AUTO
    }
}

object WinlatorThemeManager {
    private const val PREF_KEY = "winlator_ui_theme"
    private val currentState = mutableStateOf(WinlatorThemeType.AUTO)
    private var initialized = false

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        currentState.value = WinlatorThemeType.fromId(prefs.getString(PREF_KEY, WinlatorThemeType.AUTO.id))
        initialized = true
    }

    @Composable
    fun currentTheme(): WinlatorThemeType {
        val context = LocalContext.current
        ensureInitialized(context)
        return currentState.value
    }

    fun currentTheme(context: Context): WinlatorThemeType {
        ensureInitialized(context)
        return currentState.value
    }

    @Composable
    fun isLightTheme(): Boolean {
        val theme = currentTheme()
        return theme.isLightFor(isSystemInDarkTheme())
    }

    fun isLightTheme(context: Context): Boolean {
        val theme = currentTheme(context)
        theme.fixedLight?.let { return it }
        val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightFlags != Configuration.UI_MODE_NIGHT_YES
    }

    fun setTheme(context: Context, theme: WinlatorThemeType) {
        ensureInitialized(context)
        if (currentState.value == theme) return
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            .edit()
            .putString(PREF_KEY, theme.id)
            .apply()
        currentState.value = theme
    }
}

// Pro Titanium Light: achromatic silver-gray canvas with white elevated cards and high-contrast ink.
// outlineVariant stays opaque (#E5E5EA) so callers applying .copy(alpha = ...) never turn dividers dark.
private val TitaniumLightColors = lightColorScheme(
    primary = Color(0xFF1D1D1F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8E8ED), onPrimaryContainer = Color(0xFF1D1D1F),
    secondary = Color(0xFF6E6E73), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECECF0), onSecondaryContainer = Color(0xFF1D1D1F),
    background = Color(0xFFF5F5F7), onBackground = Color(0xFF1D1D1F),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFE8E8ED), onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFC7C7CC), outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFD70015), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE5E7), onErrorContainer = Color(0xFF93000A)
)

// Pro Titanium Dark: pure black canvas with dark anodized titanium surfaces and crisp off-white ink.
private val TitaniumDarkColors = darkColorScheme(
    primary = Color(0xFFF5F5F7), onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF242428), onPrimaryContainer = Color(0xFFF5F5F7),
    secondary = Color(0xFFA1A1A6), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF1E1E22), onSecondaryContainer = Color(0xFFF5F5F7),
    background = Color(0xFF000000), onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF141416), onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1E1E22), onSurfaceVariant = Color(0xFFA1A1A6),
    outline = Color(0xFF3A3A3F), outlineVariant = Color(0xFF26262B),
    error = Color(0xFFFF453A), onError = Color(0xFF000000),
    errorContainer = Color(0xFF3D1412), onErrorContainer = Color(0xFFFFB4AB)
)

// Editorial Leica Charcoal (Dark) with Brushed Champagne Gold accents
private val BlackColors = darkColorScheme(
    primary = Color(0xFFD4BA8B), onPrimary = Color(0xFF1A1610),
    primaryContainer = Color(0xFF332B1F), onPrimaryContainer = Color(0xFFF2E5CC),
    secondary = Color(0xFFB8B0A0), onSecondary = Color(0xFF171613),
    secondaryContainer = Color(0xFF26241F), onSecondaryContainer = Color(0xFFEAE4D8),
    background = Color(0xFF0F0F0D), onBackground = Color(0xFFF3EFE7),
    surface = Color(0xFF181714), onSurface = Color(0xFFF3EFE7),
    surfaceVariant = Color(0xFF23211D), onSurfaceVariant = Color(0xFF9E988C),
    outline = Color(0xFF544F45), outlineVariant = Color(0xFF2C2A24),
    error = Color(0xFFE58C86), onError = Color(0xFF45110E)
)

private val AmoledColors = darkColorScheme(
    primary = Color(0xFFD4BA8B), onPrimary = Color.Black,
    primaryContainer = Color(0xFF1F1C16), onPrimaryContainer = Color(0xFFF2E5CC),
    secondary = Color(0xFFD0CCC2), onSecondary = Color.Black,
    secondaryContainer = Color(0xFF12110F), onSecondaryContainer = Color(0xFFECE8E0),
    background = Color.Black, onBackground = Color(0xFFF5F2EB),
    surface = Color(0xFF070706), onSurface = Color(0xFFF5F2EB),
    surfaceVariant = Color(0xFF11100E), onSurfaceVariant = Color(0xFF9C978D),
    outline = Color(0xFF3A3730), outlineVariant = Color(0xFF22201C),
    error = Color(0xFFE58C86), onError = Color(0xFF45110E)
)

// Editorial Archival Ivory (Light) with Brushed Champagne Bronze accents
private val WhiteColors = lightColorScheme(
    primary = Color(0xFF8C6D46), onPrimary = Color(0xFFFCFBF8),
    primaryContainer = Color(0xFFECE4D5), onPrimaryContainer = Color(0xFF3D2E1B),
    secondary = Color(0xFF5D584F), onSecondary = Color(0xFFFCFBF8),
    secondaryContainer = Color(0xFFEAE5DA), onSecondaryContainer = Color(0xFF282621),
    background = Color(0xFFF6F3EC), onBackground = Color(0xFF1C1B18),
    surface = Color(0xFFFCFBF8), onSurface = Color(0xFF1C1B18),
    surfaceVariant = Color(0xFFEEEAE1), onSurfaceVariant = Color(0xFF6E6A60),
    outline = Color(0xFFC5BEB0), outlineVariant = Color(0xFFE4DFD4),
    error = Color(0xFFB4413A), onError = Color(0xFFFCFBF8)
)

private val BlueColors = darkColorScheme(
    primary = Color(0xFF82B8FF), onPrimary = Color(0xFF001B3A),
    primaryContainer = Color(0xFF173A63), onPrimaryContainer = Color(0xFFD5E7FF),
    secondary = Color(0xFFAFC9EA), onSecondary = Color(0xFF102033),
    secondaryContainer = Color(0xFF17283D), onSecondaryContainer = Color(0xFFD3E5FF),
    background = Color(0xFF050A12), onBackground = Color(0xFFF2F6FC),
    surface = Color(0xFF0C1320), onSurface = Color(0xFFF2F6FC),
    surfaceVariant = Color(0xFF121D2D), onSurfaceVariant = Color(0xFFA9B9CD),
    outline = Color(0xFF45617F), outlineVariant = Color(0xFF25384F),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005)
)

private val RedColors = darkColorScheme(
    primary = Color(0xFFFF8A8F), onPrimary = Color(0xFF3C0006),
    primaryContainer = Color(0xFF662128), onPrimaryContainer = Color(0xFFFFDADB),
    secondary = Color(0xFFE7B7BA), onSecondary = Color(0xFF301416),
    secondaryContainer = Color(0xFF432326), onSecondaryContainer = Color(0xFFFFDADB),
    background = Color(0xFF0C0607), onBackground = Color(0xFFFFF2F2),
    surface = Color(0xFF160B0D), onSurface = Color(0xFFFFF2F2),
    surfaceVariant = Color(0xFF241214), onSurfaceVariant = Color(0xFFCDB0B2),
    outline = Color(0xFF74454A), outlineVariant = Color(0xFF45292C),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005)
)

private val PurpleColors = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC), onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
    background = Color(0xFF0E0A13), onBackground = Color(0xFFE9E1EC),
    surface = Color(0xFF17111E), onSurface = Color(0xFFE9E1EC),
    surfaceVariant = Color(0xFF241C2D), onSurfaceVariant = Color(0xFFCCC2DC),
    outline = Color(0xFF958DA0), outlineVariant = Color(0xFF494151),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005)
)

internal fun winlatorColorScheme(theme: WinlatorThemeType, systemDark: Boolean = true): ColorScheme = when (theme) {
    WinlatorThemeType.AUTO -> if (systemDark) TitaniumDarkColors else TitaniumLightColors
    WinlatorThemeType.TITANIUM_LIGHT -> TitaniumLightColors
    WinlatorThemeType.TITANIUM_DARK -> TitaniumDarkColors
    WinlatorThemeType.WHITE -> WhiteColors
    WinlatorThemeType.BLACK -> BlackColors
    WinlatorThemeType.AMOLED -> AmoledColors
    WinlatorThemeType.BLUE -> BlueColors
    WinlatorThemeType.RED -> RedColors
    WinlatorThemeType.PURPLE -> PurpleColors
}

private val PrismSpectralDefault = listOf(
    Color(0xBF7DD3FC),
    Color(0xBFC4B5FD),
    Color(0xA6FDBA74)
)

@Immutable
data class PrismVisualTokens(
    val isProTitanium: Boolean,
    val isLight: Boolean,
    val cardShadowElevation: Dp,
    val cardBorderWidth: Dp,
    val cardBorderColor: Color,
    val topSpecularColor: Color,
    val dividerColor: Color,
    val segmentedTrackColor: Color,
    val segmentedThumbColor: Color,
    val segmentedThumbBorder: Color,
    val segmentedActiveText: Color,
    val segmentedIdleText: Color,
    val switchCheckedTrack: Color,
    val switchCheckedThumb: Color,
    val switchUncheckedTrack: Color,
    val switchUncheckedThumb: Color,
    val iconBadgeActiveBg: Color,
    val iconBadgeActiveFg: Color,
    val iconBadgeIdleBg: Color,
    val iconBadgeIdleFg: Color,
    val prismSpectralColors: List<Color>,
    val sidebarAcrylicBg: Color,
    val sidebarBorderColor: Color,
    val sidebarTileIdleBg: Color,
    val sidebarTileActiveBg: Color,
    val sidebarTileActiveFg: Color,
    val statusGreen: Color,
    val heroScrimBase: Color
)

fun prismVisualTokens(theme: WinlatorThemeType, systemDark: Boolean = true): PrismVisualTokens {
    val isLight = theme.isLightFor(systemDark)
    if (theme.isProTitanium) {
        return if (isLight) {
            PrismVisualTokens(
                isProTitanium = true,
                isLight = true,
                cardShadowElevation = 2.dp,
                cardBorderWidth = 0.5.dp,
                cardBorderColor = Color(0x0F1D1D1F),
                topSpecularColor = Color(0xEBFFFFFF),
                dividerColor = Color(0x1A1D1D1F),
                segmentedTrackColor = Color(0xFFE8E8ED),
                segmentedThumbColor = Color(0xFFFFFFFF),
                segmentedThumbBorder = Color(0x141D1D1F),
                segmentedActiveText = Color(0xFF1D1D1F),
                segmentedIdleText = Color(0xFF6E6E73),
                switchCheckedTrack = Color(0xFF1D1D1F),
                switchCheckedThumb = Color(0xFFFFFFFF),
                switchUncheckedTrack = Color(0xFFD2D2D7),
                switchUncheckedThumb = Color(0xFFFFFFFF),
                iconBadgeActiveBg = Color(0xFF1D1D1F),
                iconBadgeActiveFg = Color(0xFFFFFFFF),
                iconBadgeIdleBg = Color(0xFFE8E8ED),
                iconBadgeIdleFg = Color(0xFF1D1D1F),
                prismSpectralColors = PrismSpectralDefault,
                sidebarAcrylicBg = Color(0xE8F5F5F7),
                sidebarBorderColor = Color(0x1F1D1D1F),
                sidebarTileIdleBg = Color(0xFFE8E8ED),
                sidebarTileActiveBg = Color(0xFF1D1D1F),
                sidebarTileActiveFg = Color(0xFFFFFFFF),
                statusGreen = Color(0xFF34C759),
                heroScrimBase = Color(0xFFF5F5F7)
            )
        } else {
            PrismVisualTokens(
                isProTitanium = true,
                isLight = false,
                cardShadowElevation = 0.dp,
                cardBorderWidth = 0.5.dp,
                cardBorderColor = Color(0x1CFFFFFF),
                topSpecularColor = Color(0x1AFFFFFF),
                dividerColor = Color(0x1CFFFFFF),
                segmentedTrackColor = Color(0xFF1C1C20),
                segmentedThumbColor = Color(0xFF2E2E34),
                segmentedThumbBorder = Color(0x24FFFFFF),
                segmentedActiveText = Color(0xFFF5F5F7),
                segmentedIdleText = Color(0xFFA1A1A6),
                switchCheckedTrack = Color(0xFFF5F5F7),
                switchCheckedThumb = Color(0xFF000000),
                switchUncheckedTrack = Color(0xFF2C2C31),
                switchUncheckedThumb = Color(0xFF8E8E93),
                iconBadgeActiveBg = Color(0xFFF5F5F7),
                iconBadgeActiveFg = Color(0xFF000000),
                iconBadgeIdleBg = Color(0xFF242428),
                iconBadgeIdleFg = Color(0xFFF5F5F7),
                prismSpectralColors = PrismSpectralDefault,
                sidebarAcrylicBg = Color(0xDC121215),
                sidebarBorderColor = Color(0x24FFFFFF),
                sidebarTileIdleBg = Color(0xFF1E1E22),
                sidebarTileActiveBg = Color(0xFFF5F5F7),
                sidebarTileActiveFg = Color(0xFF000000),
                statusGreen = Color(0xFF30D158),
                heroScrimBase = Color(0xFF000000)
            )
        }
    }

    val c = winlatorColorScheme(theme, systemDark)
    return if (isLight) {
        PrismVisualTokens(
            isProTitanium = false,
            isLight = true,
            cardShadowElevation = 0.dp,
            cardBorderWidth = 0.5.dp,
            cardBorderColor = c.outlineVariant,
            topSpecularColor = Color.White.copy(alpha = 0.78f),
            dividerColor = c.outlineVariant.copy(alpha = 0.72f),
            segmentedTrackColor = c.surfaceVariant,
            segmentedThumbColor = c.surface,
            segmentedThumbBorder = c.primary.copy(alpha = 0.34f),
            segmentedActiveText = c.primary,
            segmentedIdleText = c.onSurfaceVariant,
            switchCheckedTrack = c.primary,
            switchCheckedThumb = c.onPrimary,
            switchUncheckedTrack = c.surfaceVariant,
            switchUncheckedThumb = c.surface,
            iconBadgeActiveBg = c.primary.copy(alpha = 0.11f),
            iconBadgeActiveFg = c.primary,
            iconBadgeIdleBg = c.surfaceVariant,
            iconBadgeIdleFg = c.onSurfaceVariant,
            prismSpectralColors = PrismSpectralDefault,
            sidebarAcrylicBg = Color(0xE8FCFBF8),
            sidebarBorderColor = c.primary.copy(alpha = 0.32f),
            sidebarTileIdleBg = c.surfaceVariant,
            sidebarTileActiveBg = c.primaryContainer,
            sidebarTileActiveFg = c.onPrimaryContainer,
            statusGreen = Color(0xFF34C759),
            heroScrimBase = c.background
        )
    } else {
        val legacyThumb = if (theme == WinlatorThemeType.BLACK) Color(0xFF25231E) else c.surfaceVariant
        val legacyAcrylic = if (theme == WinlatorThemeType.BLACK) Color(0xDC141310) else c.surface.copy(alpha = 0.90f)
        PrismVisualTokens(
            isProTitanium = false,
            isLight = false,
            cardShadowElevation = 0.dp,
            cardBorderWidth = 0.5.dp,
            cardBorderColor = c.outlineVariant,
            topSpecularColor = c.primary.copy(alpha = 0.24f),
            dividerColor = c.outlineVariant.copy(alpha = 0.72f),
            segmentedTrackColor = c.surfaceVariant,
            segmentedThumbColor = legacyThumb,
            segmentedThumbBorder = c.primary.copy(alpha = 0.40f),
            segmentedActiveText = c.primary,
            segmentedIdleText = c.onSurfaceVariant,
            switchCheckedTrack = c.primary,
            switchCheckedThumb = c.onPrimary,
            switchUncheckedTrack = c.surfaceVariant,
            switchUncheckedThumb = c.surface,
            iconBadgeActiveBg = c.primary.copy(alpha = 0.11f),
            iconBadgeActiveFg = c.primary,
            iconBadgeIdleBg = c.surfaceVariant,
            iconBadgeIdleFg = c.onSurfaceVariant,
            prismSpectralColors = PrismSpectralDefault,
            sidebarAcrylicBg = legacyAcrylic,
            sidebarBorderColor = c.primary.copy(alpha = 0.30f),
            sidebarTileIdleBg = c.surfaceVariant,
            sidebarTileActiveBg = c.primaryContainer,
            sidebarTileActiveFg = c.onPrimaryContainer,
            statusGreen = Color(0xFF30D158),
            heroScrimBase = c.background
        )
    }
}

val LocalPrismVisualTokens = staticCompositionLocalOf {
    prismVisualTokens(WinlatorThemeType.TITANIUM_DARK, systemDark = true)
}

internal object PrismAdaptiveDensity {
    const val MIN_LANDSCAPE_HEIGHT_DP = 416f
    const val MIN_LANDSCAPE_WIDTH_DP = 760f
    const val MIN_PORTRAIT_WIDTH_DP = 384f
    const val MIN_PORTRAIT_HEIGHT_DP = 680f
    const val MIN_SCALE = 0.78f
    const val MIN_FONT_SCALE = 0.85f
    const val MAX_FONT_SCALE = 1.12f

    fun computeScale(screenWidthDp: Int, screenHeightDp: Int): Float {
        if (screenWidthDp <= 0 || screenHeightDp <= 0) return 1f
        val rawScale = if (screenWidthDp > screenHeightDp) {
            minOf(
                screenHeightDp / MIN_LANDSCAPE_HEIGHT_DP,
                screenWidthDp / MIN_LANDSCAPE_WIDTH_DP
            )
        } else {
            minOf(
                screenWidthDp / MIN_PORTRAIT_WIDTH_DP,
                screenHeightDp / MIN_PORTRAIT_HEIGHT_DP
            )
        }
        return rawScale.coerceIn(MIN_SCALE, 1f)
    }

    fun adapt(baseDensity: Density, screenWidthDp: Int, screenHeightDp: Int): Density {
        val scale = computeScale(screenWidthDp, screenHeightDp)
        val clampedFontScale = baseDensity.fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
        if (scale >= 0.999f && clampedFontScale == baseDensity.fontScale) return baseDensity
        return Density(
            density = baseDensity.density * scale,
            fontScale = clampedFontScale
        )
    }
}

internal val LocalPrismRawDensity = staticCompositionLocalOf<Density?> { null }

@Composable
internal fun rememberPrismAdaptiveDensityPair(): Pair<Density, Density> {
    val current = LocalDensity.current
    val raw = LocalPrismRawDensity.current ?: current
    val cfg = LocalConfiguration.current
    val adapted = remember(raw, cfg.screenWidthDp, cfg.screenHeightDp) {
        PrismAdaptiveDensity.adapt(raw, cfg.screenWidthDp, cfg.screenHeightDp)
    }
    return raw to adapted
}

internal val WinlatorTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1.1).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.9).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.35).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.15).sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp)
)

/** Tabular monospace styling for technical metrics (FPS, GB, resolutions, driver versions). */
val WinlatorTechnicalStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.2.sp,
    fontFeatureSettings = "tnum"
)

fun TextStyle.technicalMonospace(): TextStyle = copy(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

internal val WinlatorShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun WinlatorTheme(content: @Composable () -> Unit) {
    com.winlator.cmod.ui.UiStrings.install(LocalContext.current)
    val theme = WinlatorThemeManager.currentTheme()
    val systemDark = isSystemInDarkTheme()
    val colors = winlatorColorScheme(theme, systemDark)
    val isLight = theme.isLightFor(systemDark)
    val tokens = prismVisualTokens(theme, systemDark)
    val (rawDensity, adaptedDensity) = rememberPrismAdaptiveDensityPair()
    ConfigureComposeHostFocus()
    HideSystemBars(theme, colors, isLight)
    ApplyLegacyChrome(theme, colors, isLight)
    CompositionLocalProvider(
        LocalPrismVisualTokens provides tokens,
        LocalPrismRawDensity provides rawDensity,
        LocalDensity provides adaptedDensity
    ) {
        MaterialTheme(colorScheme = colors, typography = WinlatorTypography, shapes = WinlatorShapes) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                key(LocalConfiguration.current.locales.toLanguageTags()) { content() }
            }
        }
    }
}

@Composable
fun WinZTheme(content: @Composable () -> Unit) = WinlatorTheme(content)

@Composable
private fun ConfigureComposeHostFocus() {
    val owner = LocalView.current
    DisposableEffect(owner) {
        val previousHighlight = owner.defaultFocusHighlightEnabled
        owner.defaultFocusHighlightEnabled = false
        val host = owner.parent as? AbstractComposeView
        val previousHostFocusable = host?.focusable
        val previousHostTouchFocus = host?.isFocusableInTouchMode
        val previousHostHighlight = host?.defaultFocusHighlightEnabled
        val previousDescendantFocus = host?.descendantFocusability
        val previousAccessibility = host?.importantForAccessibility
        host?.apply {
            isFocusableInTouchMode = false
            isFocusable = false
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
            defaultFocusHighlightEnabled = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        onDispose {
            owner.defaultFocusHighlightEnabled = previousHighlight
            host?.apply {
                isFocusableInTouchMode = previousHostTouchFocus!!
                focusable = previousHostFocusable!!
                descendantFocusability = previousDescendantFocus!!
                defaultFocusHighlightEnabled = previousHostHighlight!!
                importantForAccessibility = previousAccessibility!!
            }
        }
    }
}

private val appliedWindowChromeKeys = java.util.WeakHashMap<Activity, String>()

@Composable
private fun HideSystemBars(theme: WinlatorThemeType, colors: ColorScheme, isLight: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, theme, isLight) {
        val window = activity?.window
        val key = "bars:${theme.id}:$isLight:${colors.background.toArgb()}"
        if (window != null && appliedWindowChromeKeys[activity] != key) {
            appliedWindowChromeKeys[activity] = key
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = isLight
            controller.isAppearanceLightNavigationBars = isLight
        }
        onDispose { }
    }
}

private val appliedLegacyChromeKeys = java.util.WeakHashMap<Activity, String>()

@Composable
private fun ApplyLegacyChrome(theme: WinlatorThemeType, colors: ColorScheme, isLight: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, theme, isLight) {
        val key = "chrome:${theme.id}:$isLight:${colors.background.toArgb()}"
        if (activity != null && appliedLegacyChromeKeys[activity] != key) {
            appliedLegacyChromeKeys[activity] = key
            val host = activity
            val background = colors.background.toArgb()
            val surface = colors.surface.toArgb()
            val onSurface = colors.onSurface.toArgb()
            val outline = colors.outlineVariant.toArgb()
            val density = host.resources.displayMetrics.density

            host.window.decorView.setBackgroundColor(background)
            host.findViewById<DrawerLayout>(R.id.DrawerLayout)?.let { drawerLayout ->
                drawerLayout.setBackgroundColor(background)
                if (drawerLayout.childCount > 0) {
                    drawerLayout.getChildAt(0)?.setBackgroundColor(background)
                }
            }
            host.findViewById<View>(R.id.FLFragmentContainer)?.setBackgroundColor(background)

            // Seamless Gallery Top Bar: fuses effortlessly into archival background with zero harsh slab.
            val toolbar = host.findViewById<Toolbar>(R.id.Toolbar)
            toolbar?.setBackgroundColor(background)
            toolbar?.elevation = 0f
            toolbar?.setTitleTextColor(onSurface)
            toolbar?.navigationIcon = toolbar?.navigationIcon?.mutate()?.apply { setTint(onSurface) }
            toolbar?.menu?.let { menu ->
                for (i in 0 until menu.size()) {
                    menu.getItem(i).icon?.mutate()?.setTint(onSurface)
                }
            }

            val selectedStates = arrayOf(
                intArrayOf(AndroidR.attr.state_checked),
                intArrayOf()
            )
            val navColors = intArrayOf(colors.primary.toArgb(), colors.onSurfaceVariant.toArgb())
            val tint = ColorStateList(selectedStates, navColors)

            // Refined floating editorial pill bottom navigation
            host.findViewById<BottomNavigationView>(R.id.BottomNavigation)?.let { bottom ->
                val pillBg = GradientDrawable().apply {
                    setColor(surface)
                    cornerRadius = 28f * density
                    setStroke(maxOf(1, (0.75f * density).toInt()), outline)
                }
                ViewCompat.setBackgroundTintList(bottom, null)
                bottom.background = pillBg
                bottom.elevation = if (isLight) 6f * density else 0f
                bottom.itemIconTintList = tint
                bottom.itemTextColor = tint
                bottom.itemRippleColor = ColorStateList.valueOf(colors.primary.copy(alpha = 0.12f).toArgb())
            }

            host.findViewById<NavigationView>(R.id.NavigationView)?.let { drawer ->
                drawer.setBackgroundColor(surface)
                drawer.itemIconTintList = tint
                drawer.itemTextColor = ColorStateList.valueOf(onSurface)
            }
        }
        onDispose { }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
