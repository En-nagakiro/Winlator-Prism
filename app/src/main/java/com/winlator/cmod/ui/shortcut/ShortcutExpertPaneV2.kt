package com.winlator.cmod.ui.shortcut

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr

private data class ShortcutCategoryItemV2(val label: String, val icon: ImageVector)

private val shortcutCategoriesV2 = listOf(
    ShortcutCategoryItemV2("General", Icons.Outlined.Settings),
    ShortcutCategoryItemV2("Video", Icons.Outlined.Monitor),
    ShortcutCategoryItemV2("Compatibility", Icons.Outlined.Tune),
    ShortcutCategoryItemV2("Input", Icons.Outlined.Gamepad),
    ShortcutCategoryItemV2("Environment", Icons.Outlined.Terminal),
    ShortcutCategoryItemV2("Advanced", Icons.Outlined.Extension)
)

@Suppress("LongParameterList")
@Composable
internal fun ShortcutExpertPaneV2(
    padding: PaddingValues,
    landscape: Boolean,
    category: String,
    onCategorySelected: (String) -> Unit,
    s: ShortcutEditorStateV2,
    catalog: SettingsCatalog?,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    audioEntries: List<String>,
    wrapperEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    profiles: Map<String, String>,
    containers: List<Container>,
    environmentLabel: (Container) -> String,
    changeContainer: (Int) -> Unit,
    createContainer: () -> Unit,
    enterContainer: () -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit,
    installDriver: (DriverOption) -> Unit,
    context: Context
) {
    if (landscape) {
        val railWidth = com.winlator.cmod.ui.PrismEdgeLayout.expertRailWidthDp(
            androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
        ).dp
        Row(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                Modifier.width(railWidth).fillMaxHeight(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        Text(
                            uiStr(R.string.ui_shortcut_settings),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    items(shortcutCategoriesV2) { item ->
                        ShortcutNavItemV2(item.label, item.icon, category == item.label, pill = false) {
                            onCategorySelected(item.label)
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(category) {
                    ShortcutCategoryV2(
                        category, s, catalog, screenEntries, graphicsEntries, audioEntries,
                        wrapperEntries, localeEntries, soundFonts, gpuNames, fexPresets, boxPresets,
                        profiles, containers, environmentLabel, changeContainer, createContainer, enterContainer,
                        installRuntime, installDriver, context
                    )
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(shortcutCategoriesV2) { item ->
                    ShortcutNavItemV2(item.label, item.icon, category == item.label, pill = true) {
                        onCategorySelected(item.label)
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(category) {
                    ShortcutCategoryV2(
                        category, s, catalog, screenEntries, graphicsEntries, audioEntries,
                        wrapperEntries, localeEntries, soundFonts, gpuNames, fexPresets, boxPresets,
                        profiles, containers, environmentLabel, changeContainer, createContainer, enterContainer,
                        installRuntime, installDriver, context
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutNavItemV2(label: String, icon: ImageVector, selected: Boolean, pill: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = if (pill) Modifier else Modifier.fillMaxWidth().padding(vertical = 1.dp),
        shape = if (pill) CircleShape else RoundedCornerShape(12.dp),
        color = if (selected) {
            if (pill) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else Color.Transparent,
        border = if (pill) {
            BorderStroke(
                0.75.dp,
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        } else null,
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (pill) 7.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, null, modifier = Modifier.size(15.dp))
            Text(
                uiOptionLabel(label),
                style = if (pill) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ShortcutCategoryV2(
    category: String,
    s: ShortcutEditorStateV2,
    catalog: SettingsCatalog?,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    audioEntries: List<String>,
    wrapperEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    profiles: Map<String, String>,
    containers: List<Container>,
    environmentLabel: (Container) -> String,
    changeContainer: (Int) -> Unit,
    createContainer: () -> Unit,
    enterContainer: () -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit,
    installDriver: (DriverOption) -> Unit,
    context: Context
) {
    when (category) {
        "General" -> ShortcutGeneralSectionV2(
            s = s,
            audioEntries = audioEntries,
            localeEntries = localeEntries,
            soundFonts = soundFonts,
            containers = containers,
            environmentLabel = environmentLabel,
            changeContainer = changeContainer,
            createContainer = createContainer,
            enterContainer = enterContainer,
            context = context
        )
        "Video" -> ShortcutGraphicsSectionV2(
            s = s,
            catalog = catalog,
            screenEntries = screenEntries,
            graphicsEntries = graphicsEntries,
            gpuNames = gpuNames,
            installDriver = installDriver,
            context = context
        )
        "Compatibility" -> ShortcutRuntimeSectionV2(
            s = s,
            catalog = catalog,
            wrapperEntries = wrapperEntries,
            fexPresets = fexPresets,
            boxPresets = boxPresets,
            installRuntime = installRuntime
        )
        "Input" -> ShortcutInputSectionV2(s = s, profiles = profiles)
        "Environment" -> ShortcutEnvironmentSectionV2(s = s)
        else -> ShortcutAdvancedSectionV2(s = s)
    }
}
