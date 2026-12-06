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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
    private val nameResId: Int = 0
) {
    AUTO("auto", "Auto", R.string.prism_theme_auto_desc, R.string.prism_theme_auto_name),
    WHITE("white", "White", R.string.prism_theme_ivory_desc, R.string.prism_theme_ivory_name),
    BLACK("black", "Black", R.string.prism_theme_charcoal_desc, R.string.prism_theme_charcoal_name),
    AMOLED("amoled", "AMOLED", R.string.ui_pure_black_background_for_oled_displays),
    BLUE("blue", "Blue", R.string.ui_dark_interface_with_cool_blue_accents),
    RED("red", "Red", R.string.ui_dark_interface_with_warm_red_accents),
    PURPLE("purple", "Purple", R.string.ui_dark_interface_with_rich_purple_accents);

    val displayName: String get() = if (nameResId != 0) uiStr(nameResId) else uiOptionLabel(nameKey)
    val description: String get() = uiStr(descriptionId)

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
        return theme == WinlatorThemeType.WHITE || (theme == WinlatorThemeType.AUTO && !isSystemInDarkTheme())
    }

    fun isLightTheme(context: Context): Boolean {
        val theme = currentTheme(context)
        if (theme == WinlatorThemeType.WHITE) return true
        if (theme != WinlatorThemeType.AUTO) return false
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
    WinlatorThemeType.AUTO -> if (systemDark) BlackColors else WhiteColors
    WinlatorThemeType.WHITE -> WhiteColors
    WinlatorThemeType.BLACK -> BlackColors
    WinlatorThemeType.AMOLED -> AmoledColors
    WinlatorThemeType.BLUE -> BlueColors
    WinlatorThemeType.RED -> RedColors
    WinlatorThemeType.PURPLE -> PurpleColors
}

internal val WinlatorTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.7).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.25).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.75.sp)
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
    val isLight = theme == WinlatorThemeType.WHITE || (theme == WinlatorThemeType.AUTO && !systemDark)
    ConfigureComposeHostFocus()
    HideSystemBars(colors, isLight)
    ApplyLegacyChrome(colors, isLight)
    MaterialTheme(colorScheme = colors, typography = WinlatorTypography, shapes = WinlatorShapes) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            key(LocalConfiguration.current.locales.toLanguageTags()) { content() }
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

@Composable
private fun HideSystemBars(colors: ColorScheme, isLight: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, colors, isLight) {
        val window = activity?.window
        if (window != null) {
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

@Composable
private fun ApplyLegacyChrome(colors: ColorScheme, isLight: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, colors, isLight) {
        activity?.let { host ->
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
