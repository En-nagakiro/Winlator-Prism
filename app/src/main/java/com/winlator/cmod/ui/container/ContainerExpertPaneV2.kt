package com.winlator.cmod.ui.container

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
import androidx.compose.material.icons.outlined.Storage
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.expertCategoryLabel
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.SettingsCatalog
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.uiStr

private data class ContainerCategoryItemV2(val id: String, val icon: ImageVector)

private val containerCategoriesV2 = listOf(
    ContainerCategoryItemV2("General", Icons.Outlined.Settings),
    ContainerCategoryItemV2("Video", Icons.Outlined.Monitor),
    ContainerCategoryItemV2("Compatibility", Icons.Outlined.Tune),
    ContainerCategoryItemV2("Input", Icons.Outlined.Gamepad),
    ContainerCategoryItemV2("Storage", Icons.Outlined.Storage),
    ContainerCategoryItemV2("Environment", Icons.Outlined.Terminal),
    ContainerCategoryItemV2("Advanced", Icons.Outlined.Extension)
)

@Suppress("LongParameterList")
@Composable
internal fun ContainerExpertPaneV2(
    padding: PaddingValues,
    landscape: Boolean,
    category: String,
    onCategorySelected: (String) -> Unit,
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    arm64: Boolean,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    wrapperEntries: List<String>,
    audioEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit,
    installDriver: (DriverOption) -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit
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
                            uiStr(R.string.ui_container_settings),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    items(containerCategoriesV2) { item ->
                        ContainerNavItemV2(item.id, item.icon, category == item.id, pill = false) {
                            onCategorySelected(item.id)
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(category) {
                    ContainerCategoryV2(
                        category, s, runtimes, arm64, screenEntries, graphicsEntries,
                        wrapperEntries, audioEntries, localeEntries, soundFonts, gpuNames, fexPresets,
                        boxPresets, catalog, installing, installWine, installDriver, installRuntime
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
                items(containerCategoriesV2) { item ->
                    ContainerNavItemV2(item.id, item.icon, category == item.id, pill = true) {
                        onCategorySelected(item.id)
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(category) {
                    ContainerCategoryV2(
                        category, s, runtimes, arm64, screenEntries, graphicsEntries,
                        wrapperEntries, audioEntries, localeEntries, soundFonts, gpuNames, fexPresets,
                        boxPresets, catalog, installing, installWine, installDriver, installRuntime
                    )
                }
            }
        }
    }
}

@Composable
private fun ContainerNavItemV2(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    pill: Boolean = true,
    onClick: () -> Unit
) {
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
                expertCategoryLabel(label),
                style = if (pill) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ContainerCategoryV2(
    category: String,
    s: ContainerEditorStateV2,
    runtimes: List<WineRuntimeOption>,
    arm64: Boolean,
    screenEntries: List<String>,
    graphicsEntries: List<String>,
    wrapperEntries: List<String>,
    audioEntries: List<String>,
    localeEntries: List<String>,
    soundFonts: List<String>,
    gpuNames: List<String>,
    fexPresets: Map<String, String>,
    boxPresets: Map<String, String>,
    catalog: SettingsCatalog?,
    installing: Set<String>,
    installWine: (WineRuntimeOption) -> Unit,
    installDriver: (DriverOption) -> Unit,
    installRuntime: (String, String, (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    when (category) {
        "General" -> ContainerGeneralSectionV2(
            s = s,
            runtimes = runtimes,
            audioEntries = audioEntries,
            localeEntries = localeEntries,
            soundFonts = soundFonts,
            installing = installing,
            installWine = installWine
        )
        "Video" -> ContainerVideoGraphicsSectionV2(
            s = s,
            screenEntries = screenEntries,
            graphicsEntries = graphicsEntries,
            gpuNames = gpuNames,
            catalog = catalog,
            installing = installing,
            installDriver = installDriver,
            context = context
        )
        "Compatibility" -> ContainerRuntimeSectionV2(
            s = s,
            arm64 = arm64,
            wrapperEntries = wrapperEntries,
            fexPresets = fexPresets,
            boxPresets = boxPresets,
            catalog = catalog,
            installing = installing,
            installRuntime = installRuntime
        )
        "Input" -> ContainerInputSectionV2(s = s)
        "Storage" -> ContainerStorageSectionV2(s = s)
        "Environment" -> ContainerEnvironmentSectionV2(s = s)
        else -> ContainerAdvancedSectionV2(s = s)
    }
}
