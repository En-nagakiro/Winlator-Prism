package com.winlator.cmod.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.WinlatorThemeManager
import com.winlator.cmod.ui.theme.WinlatorThemeType

/** Editorial store theme: harmonizes cleanly with Atelier Ivory (light) and Leica Charcoal (dark). */
@Composable internal fun StoreTheme(content: @Composable () -> Unit) {
    WinZTheme {
        val isLight = WinlatorThemeManager.isLightTheme()
        val scheme = if (isLight) {
            MaterialTheme.colorScheme.copy(
                primary = Color(0xFF8C6D46), onPrimary = Color(0xFFFCFBF8),
                primaryContainer = Color(0xFFECE4D5), onPrimaryContainer = Color(0xFF3D2E1B),
                background = Color(0xFFF6F3EC), onBackground = Color(0xFF1C1B18),
                surface = Color(0xFFFCFBF8), onSurface = Color(0xFF1C1B18),
                surfaceVariant = Color(0xFFEEEAE1), onSurfaceVariant = Color(0xFF6E6A60),
                outline = Color(0xFFC5BEB0), outlineVariant = Color(0xFFE4DFD4)
            )
        } else {
            MaterialTheme.colorScheme.copy(
                primary = Color(0xFFD4BA8B), onPrimary = Color(0xFF1A1610),
                primaryContainer = Color(0xFF332B1F), onPrimaryContainer = Color(0xFFF2E5CC),
                background = Color(0xFF0F0F0D), onBackground = Color(0xFFF3EFE7),
                surface = Color(0xFF181714), onSurface = Color(0xFFF3EFE7),
                surfaceVariant = Color(0xFF23211D), onSurfaceVariant = Color(0xFF9E988C),
                outline = Color(0xFF544F45), outlineVariant = Color(0xFF2C2A24)
            )
        }
        MaterialTheme(colorScheme = scheme) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content
            )
        }
    }
}

@Composable internal fun Modifier.storeBackground(): Modifier {
    val isLight = WinlatorThemeManager.isLightTheme()
    val colors = if (isLight) {
        listOf(Color(0xFFF2EDE3), Color(0xFFF6F3EC), Color(0xFFF6F3EC), Color(0xFFEEE8DC))
    } else {
        listOf(Color(0xFF191712), Color(0xFF0F0F0D), Color(0xFF0F0F0D), Color(0xFF161410))
    }
    return background(Brush.linearGradient(colors))
}

@Composable internal fun StoreSection(content: @Composable ColumnScope.() -> Unit) {
    val isLight = WinlatorThemeManager.isLightTheme()
    OutlinedCard(
        Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isLight) .98f else .92f),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        content()
    }
}
