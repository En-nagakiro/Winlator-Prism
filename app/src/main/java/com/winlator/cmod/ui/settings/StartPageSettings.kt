package com.winlator.cmod.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.winlator.cmod.R
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.uiStr

object StartPageSettings {
    const val PREF_KEY = "prism_default_start_page"
    const val MODE_AUTO = "auto"
    const val MODE_SHORTCUTS = "shortcuts"
    const val MODE_CONTAINERS = "containers"

    val supportedModes: List<String> = listOf(MODE_AUTO, MODE_SHORTCUTS, MODE_CONTAINERS)

    @JvmStatic
    fun normalize(raw: String?): String = when (raw?.trim()) {
        MODE_SHORTCUTS -> MODE_SHORTCUTS
        MODE_CONTAINERS -> MODE_CONTAINERS
        else -> MODE_AUTO
    }

    @JvmStatic
    fun getMode(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return normalize(prefs.getString(PREF_KEY, MODE_AUTO))
    }

    @JvmStatic
    fun setMode(context: Context, mode: String) {
        val normalized = normalize(mode)
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(PREF_KEY, normalized)
            .apply()
    }

    @JvmStatic
    fun resolveStartDestination(mode: String?, hasShortcuts: Boolean): Int = when (normalize(mode)) {
        MODE_SHORTCUTS -> R.id.main_menu_shortcuts
        MODE_CONTAINERS -> R.id.main_menu_containers
        else -> if (hasShortcuts) R.id.main_menu_shortcuts else R.id.main_menu_containers
    }
}

@Composable
fun DefaultStartPagePreference() {
    val context = LocalContext.current
    var selected by remember(context) { mutableStateOf(StartPageSettings.getMode(context)) }
    val labels = listOf(
        uiStr(R.string.prism_start_page_auto),
        uiStr(R.string.prism_start_page_shortcuts),
        uiStr(R.string.prism_start_page_containers)
    )
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tokens = LocalPrismVisualTokens.current
            AtelierIconBadge(
                icon = Icons.Outlined.Home,
                active = !tokens.isProTitanium
            )
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    uiStr(R.string.prism_start_page_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    labels[StartPageSettings.supportedModes.indexOf(selected).coerceAtLeast(0)],
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            StartPageSettings.supportedModes.forEachIndexed { index, mode ->
                DropdownMenuItem(
                    text = { Text(labels[index]) },
                    onClick = {
                        expanded = false
                        selected = mode
                        StartPageSettings.setMode(context, mode)
                    }
                )
            }
        }
    }
}
