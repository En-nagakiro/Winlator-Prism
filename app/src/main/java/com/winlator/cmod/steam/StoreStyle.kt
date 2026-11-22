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

/** Static store artwork: adapts cleanly to both Pure White light mode and dark themes. */
@Composable internal fun StoreTheme(content: @Composable () -> Unit) {
    WinZTheme {
        val isLight = WinlatorThemeManager.currentTheme() == WinlatorThemeType.WHITE
        val scheme = if (isLight) {
            MaterialTheme.colorScheme.copy(
                primary = Color(0xFF1D6CE0), onPrimary = Color.White,
                primaryContainer = Color(0xFFDCEBFF), onPrimaryContainer = Color(0xFF0A254D),
                background = Color(0xFFF3F6FA), onBackground = Color(0xFF141820),
                surface = Color.White, onSurface = Color(0xFF141820),
                surfaceVariant = Color(0xFFE7ECF3), onSurfaceVariant = Color(0xFF525D70),
                outline = Color(0xFF9AA5B8), outlineVariant = Color(0xFFD3DCE8)
            )
        } else {
            MaterialTheme.colorScheme.copy(
                primary = Color(0xFF338FFF), onPrimary = Color.White,
                primaryContainer = Color(0xFF164C85), onPrimaryContainer = Color.White,
                background = Color(0xFF090F19), onBackground = Color(0xFFF1F5FC),
                surface = Color(0xFF111A27), onSurface = Color(0xFFF1F5FC),
                surfaceVariant = Color(0xFF182332), onSurfaceVariant = Color(0xFFB6C1D1),
                outline = Color(0xFF495568), outlineVariant = Color(0xFF293748)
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
    val isLight = WinlatorThemeManager.currentTheme() == WinlatorThemeType.WHITE
    val colors = if (isLight) {
        listOf(Color(0xFFEAF1FB), Color(0xFFF6F8FB), Color(0xFFF6F8FB), Color(0xFFE5EEF9))
    } else {
        listOf(Color(0xFF142C49), Color(0xFF090F19), Color(0xFF090F19), Color(0xFF103963))
    }
    return background(Brush.linearGradient(colors))
}

@Composable internal fun StoreSection(content: @Composable ColumnScope.() -> Unit) {
    val isLight = WinlatorThemeManager.currentTheme() == WinlatorThemeType.WHITE
    OutlinedCard(
        Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isLight) .96f else .86f),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        content()
    }
}
