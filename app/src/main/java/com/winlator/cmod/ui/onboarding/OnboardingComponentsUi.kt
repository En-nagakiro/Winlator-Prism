package com.winlator.cmod.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.components.WindowsComponents
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.core.ProtonPackageManager
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.controlAccentColor
import com.winlator.cmod.ui.theme.destructiveColor
import com.winlator.cmod.ui.theme.tabularNumbers
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val bundledRuntimeId = "bundled:${ProtonPackageManager.DEFAULT_IDENTIFIER}"
private val bundledRuntimeName = ProtonPackageManager.getPackage(ProtonPackageManager.DEFAULT_IDENTIFIER)?.title
    ?: ProtonPackageManager.DEFAULT_IDENTIFIER

internal enum class ComponentGroup(
    val id: String,
    val labelRes: Int,
    val guideRes: Int
) {
    RECOMMENDED("recommended", R.string.prism_comp_grp_recommended, R.string.prism_comp_guide_recommended),
    RUNTIME("runtime", R.string.prism_comp_grp_runtime, R.string.prism_comp_guide_runtime),
    GRAPHICS("graphics", R.string.prism_comp_grp_graphics, R.string.prism_comp_guide_graphics),
    EMULATOR("emulator", R.string.prism_comp_grp_emulator, R.string.prism_comp_guide_emulator),
    DRIVERS("drivers", R.string.prism_comp_grp_drivers, R.string.prism_comp_guide_drivers),
    INSTALLED("installed", R.string.prism_comp_grp_installed, R.string.prism_comp_guide_installed)
}

internal data class ComponentSubFilter(
    val id: String,
    val labelRes: Int? = null,
    val literalLabel: String? = null
)

internal fun componentGroupOf(type: String): ComponentGroup = when (type) {
    "Wine", "Proton" -> ComponentGroup.RUNTIME
    "DXVK", "VKD3D" -> ComponentGroup.GRAPHICS
    "FEXCore", "Box64", "WOWBox64" -> ComponentGroup.EMULATOR
    "Freedreno", "AdrenoTools" -> ComponentGroup.DRIVERS
    else -> ComponentGroup.RUNTIME
}

internal fun subFiltersForGroup(group: ComponentGroup): List<ComponentSubFilter> = when (group) {
    ComponentGroup.GRAPHICS -> listOf(
        ComponentSubFilter("all", labelRes = R.string.prism_comp_sub_all),
        ComponentSubFilter("DXVK", literalLabel = "DXVK"),
        ComponentSubFilter("VKD3D", literalLabel = "VKD3D")
    )
    ComponentGroup.EMULATOR -> listOf(
        ComponentSubFilter("all", labelRes = R.string.prism_comp_sub_all),
        ComponentSubFilter("FEXCore", literalLabel = "FEXCore"),
        ComponentSubFilter("WOWBox64", literalLabel = "WOWBox64"),
        ComponentSubFilter("Box64", literalLabel = "Box64")
    )
    ComponentGroup.DRIVERS -> listOf(
        ComponentSubFilter("all", labelRes = R.string.prism_comp_sub_all),
        ComponentSubFilter("AdrenoTools", labelRes = R.string.prism_comp_sub_vulkan_turnip),
        ComponentSubFilter("Freedreno", labelRes = R.string.prism_comp_sub_opengl_freedreno)
    )
    else -> emptyList()
}

internal fun componentDescriptionRes(type: String, name: String): Int {
    val lower = name.lowercase()
    return when (type) {
        "Proton", "Wine" -> when {
            lower.contains("arm64ec") -> R.string.prism_comp_desc_proton_arm64ec
            else -> R.string.prism_comp_desc_proton_x86
        }
        "DXVK" -> when {
            lower.contains("async") || lower.contains("gplasync") -> R.string.prism_comp_desc_dxvk_async
            lower.startsWith("1.") -> R.string.prism_comp_desc_dxvk_classic
            else -> R.string.prism_comp_desc_dxvk_modern
        }
        "VKD3D" -> R.string.prism_comp_desc_vkd3d
        "FEXCore" -> R.string.prism_comp_desc_fexcore
        "WOWBox64" -> R.string.prism_comp_desc_wowbox64
        "Box64" -> R.string.prism_comp_desc_box64
        "Freedreno" -> R.string.prism_comp_desc_freedreno
        "AdrenoTools" -> R.string.prism_comp_desc_adrenotools
        else -> R.string.prism_comp_desc_proton_arm64ec
    }
}

internal fun componentDisplayTitle(type: String, name: String): String {
    val cleanName = name.trim()
    if (cleanName.isEmpty() || type.isBlank() || type == "AdrenoTools") return cleanName
    return if (cleanName.contains(type, ignoreCase = true)) cleanName else "$type $cleanName"
}

internal fun componentTagResIds(
    type: String,
    name: String,
    isRecommended: Boolean
): List<Int> = buildList {
    val lower = name.lowercase()
    val driverTitle = name.substringBefore("•").lowercase()
    if (isRecommended) add(R.string.prism_comp_tag_recommended)
    when (type) {
        "Proton", "Wine" -> {
            if (lower.contains("arm64ec")) add(R.string.prism_comp_tag_arm64ec)
            else if (lower.contains("x86")) add(R.string.prism_comp_tag_x86)
        }
        "DXVK" -> {
            add(R.string.prism_comp_tag_dx9_11)
            if (lower.contains("async") || lower.contains("gplasync")) add(R.string.prism_comp_tag_async)
            if (lower.contains("arm64ec")) add(R.string.prism_comp_tag_arm64ec)
        }
        "VKD3D" -> {
            add(R.string.prism_comp_tag_dx12)
            if (lower.contains("arm64ec")) add(R.string.prism_comp_tag_arm64ec)
        }
        "FEXCore" -> add(R.string.prism_comp_tag_arm64ec)
        "WOWBox64" -> add(R.string.prism_comp_tag_arm64ec)
        "Box64" -> add(R.string.prism_comp_tag_x86)
        "AdrenoTools" -> {
            if (driverTitle.contains("turnip")) add(R.string.prism_comp_tag_turnip)
        }
        "Freedreno" -> add(R.string.prism_comp_tag_opengl)
    }
}

internal fun matchesBundledRuntimeQuery(query: String, bundledName: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    if (bundledName.contains(q, ignoreCase = true)) return true
    val lower = q.lowercase()
    return lower == "proton" ||
        lower == "wine" ||
        lower == "arm64" ||
        lower == "arm64ec" ||
        lower == "runtime" ||
        lower == "recommended" ||
        lower.contains("推荐") ||
        lower.contains("兼容")
}

internal fun filterOnboardingComponents(
    all: List<OnboardingComponent>,
    group: ComponentGroup,
    subFilter: String,
    query: String,
    recommendedIds: Set<String>
): List<OnboardingComponent> {
    val q = query.trim()
    val searching = q.isNotEmpty()
    val filtered = all.filter { item ->
        if (searching) {
            val lowerName = item.name.lowercase()
            val matches = item.name.contains(q, ignoreCase = true) ||
                item.type.contains(q, ignoreCase = true) ||
                (item.id in recommendedIds && (q.equals("recommended", true) || q.contains("推荐"))) ||
                ((item.type == "Proton" || item.type == "Wine") && (q.equals("runtime", true) || q.contains("兼容"))) ||
                (item.type == "DXVK" && (q.contains("dx9", true) || q.contains("dx10", true) || q.contains("dx11", true) || ((lowerName.contains("async") || lowerName.contains("gplasync")) && q.contains("异步")))) ||
                (item.type == "VKD3D" && q.contains("dx12", true)) ||
                ((item.type == "FEXCore" || item.type == "Box64" || item.type == "WOWBox64") && (q.contains("translator", true) || q.contains("转译"))) ||
                (item.type == "AdrenoTools" && (q.contains("vulkan", true) || q.contains("driver", true) || q.contains("驱动"))) ||
                (item.type == "Freedreno" && (q.contains("opengl", true) || q.contains("driver", true) || q.contains("驱动")))
            if (!matches) return@filter false
            if (group == ComponentGroup.INSTALLED && !item.installed) return@filter false
            return@filter true
        }
        val groupMatch = when (group) {
            ComponentGroup.RECOMMENDED -> item.id in recommendedIds
            ComponentGroup.INSTALLED -> item.installed
            else -> componentGroupOf(item.type) == group
        }
        if (!groupMatch) return@filter false
        if (subFilter != "all" && subFiltersForGroup(group).isNotEmpty()) {
            return@filter item.type == subFilter
        }
        true
    }
    return sortOnboardingComponents(filtered, group, recommendedIds, searching)
}

private fun componentTypeSortRank(type: String): Int = when (type) {
    "Proton", "Wine" -> 0
    "DXVK" -> 1
    "VKD3D" -> 2
    "FEXCore" -> 3
    "WOWBox64" -> 4
    "Box64" -> 5
    "AdrenoTools" -> 6
    "Freedreno" -> 7
    else -> 8
}

// Presentation only: recommendations are computed from the original catalog, not these rows.
internal fun sortOnboardingComponents(
    rows: List<OnboardingComponent>,
    group: ComponentGroup,
    recommendedIds: Set<String>,
    searching: Boolean = false
): List<OnboardingComponent> {
    if (!searching && (group == ComponentGroup.RECOMMENDED || group == ComponentGroup.DRIVERS)) {
        return rows.sortedByDescending { it.installed }
    }
    return rows.sortedWith { left, right ->
        val installed = right.installed.compareTo(left.installed)
        if (installed != 0) return@sortedWith installed

        val leftRank = componentTypeSortRank(left.type)
        val rightRank = componentTypeSortRank(right.type)
        if (leftRank != rightRank) return@sortedWith leftRank.compareTo(rightRank)

        if (left.type == "Freedreno" || left.type == "AdrenoTools") {
            return@sortedWith 0
        }
        val version = com.winlator.cmod.contents.ContentVersionOrder.compare(
            right.type, right.name, left.type, left.name
        )
        if (version != 0) version else (right.id in recommendedIds).compareTo(left.id in recommendedIds)
    }
}

internal fun visibleComponentRows(
    all: List<OnboardingComponent>,
    category: String,
    recommendedIds: Set<String>
): List<OnboardingComponent> {
    val rows = all.filter {
        when (category) {
            "Recommended" -> it.id in recommendedIds
            "Wine & Proton" -> it.type == "Wine" || it.type == "Proton"
            else -> it.type == category
        }
    }
    if (category == "Recommended" || category == "Freedreno" || category == "AdrenoTools") {
        return rows.sortedByDescending { it.installed }
    }
    return rows.sortedWith { left, right ->
        val installed = right.installed.compareTo(left.installed)
        if (installed != 0) installed
        else com.winlator.cmod.contents.ContentVersionOrder.compare(
            right.type, right.name, left.type, left.name
        )
    }
}

private val latestRecommendedTypes = setOf("DXVK", "VKD3D", "FEXCore", "Box64", "WOWBox64")

private fun compareVersionParts(left: List<Int>, right: List<Int>): Int {
    val count = maxOf(left.size, right.size)
    for (index in 0 until count) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a.compareTo(b)
    }
    return 0
}

private fun componentVersionParts(type: String, name: String): List<Int> {
    var clean = name.lowercase()
        .replace("arm64ec", "")
        .replace("x86_64", "")

    if (type == "FEXCore") {
        val token = Regex("\\d{6}|\\d{4}(?:\\.\\d+)?").find(clean)?.value.orEmpty()
        val base = token.substringBefore('.')
        val suffix = token.substringAfter('.', "").toIntOrNull()
        return when (base.length) {
            6 -> listOf(
                base.substring(0, 2).toIntOrNull() ?: 0,
                base.substring(2, 4).toIntOrNull() ?: 0,
                base.substring(4, 6).toIntOrNull() ?: 0
            )
            4 -> buildList {
                add(base.substring(0, 2).toIntOrNull() ?: 0)
                add(base.substring(2, 4).toIntOrNull() ?: 0)
                if (suffix != null) add(suffix)
            }
            else -> emptyList()
        }
    }

    if ((type == "Box64" || type == "WOWBox64") && Regex("^0?\\d{3}(?:\\D|$)").containsMatchIn(clean)) {
        val digits = Regex("\\d{3}").find(clean)?.value.orEmpty()
        if (digits.length == 3) {
            return listOf(
                digits.substring(0, 1).toIntOrNull() ?: 0,
                digits.substring(1, 2).toIntOrNull() ?: 0,
                digits.substring(2, 3).toIntOrNull() ?: 0
            )
        }
    }

    if (type == "DXVK" && clean.startsWith("11.1")) {
        clean = "1.1.1" + clean.removePrefix("11.1")
    }

    val token = Regex("\\d+(?:\\.\\d+){0,3}").find(clean)?.value ?: return emptyList()
    return token.split('.').map { it.toIntOrNull() ?: 0 }
}

internal fun recommendedComponentIds(all: List<OnboardingComponent>): Set<String> {
    val result = all.filter { it.recommended && it.type !in latestRecommendedTypes && it.type != "Wine" && it.type != "Proton" }
        .mapTo(linkedSetOf()) { it.id }

    val runtimeType = if (all.any { it.type == "Proton" }) "Proton" else "Wine"
    (latestRecommendedTypes + runtimeType).forEach { type ->
        val candidates = all.withIndex().filter { it.value.type == type }
        val pool = if (type == "Proton") {
            val nonLegacy = candidates.filter { !it.value.name.contains("legacy", true) }.ifEmpty { candidates }
            nonLegacy.filter { it.value.name.contains("arm64ec", true) }.ifEmpty { nonLegacy }
        } else {
            candidates
        }
        pool
            .maxWithOrNull { left, right ->
                val byVersion = compareVersionParts(
                    componentVersionParts(type, left.value.name),
                    componentVersionParts(type, right.value.name)
                )
                if (byVersion != 0) byVersion else left.index.compareTo(right.index)
            }
            ?.value
            ?.let { result.add(it.id) }
    }
    return result
}

private fun componentGroupIcon(type: String): ImageVector = when (componentGroupOf(type)) {
    ComponentGroup.RUNTIME -> Icons.Outlined.Memory
    ComponentGroup.GRAPHICS -> Icons.Outlined.Layers
    ComponentGroup.EMULATOR -> Icons.Outlined.Speed
    ComponentGroup.DRIVERS -> Icons.Outlined.Tune
    else -> Icons.Outlined.Extension
}

@Composable
internal fun OnboardingComponentsScreen(
    ready: State<Boolean>,
    progress: State<Int>,
    bundledInstalled: State<Boolean>,
    bundledInUse: State<Boolean>,
    all: List<OnboardingComponent>,
    installing: String?,
    installingLabel: String?,
    installingProgress: Int,
    managerMode: Boolean,
    gpuStatus: OnboardingGpuStatus? = null,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    cb: OnboardingCallbacks
) {
    val context = LocalContext.current
    var groupId by rememberSaveable { mutableStateOf(ComponentGroup.RECOMMENDED.id) }
    var subFilter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var containerPickerOpen by remember { mutableStateOf(false) }

    val group = ComponentGroup.values().firstOrNull { it.id == groupId } ?: ComponentGroup.RECOMMENDED
    val subFilters = remember(group) { subFiltersForGroup(group) }
    val activeSubFilter = if (subFilters.any { it.id == subFilter }) subFilter else "all"

    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val recommendedIds = remember(all) { recommendedComponentIds(all) }
    val installedTotal = remember(all, bundledInstalled.value) {
        all.count { it.installed } + if (bundledInstalled.value) 1 else 0
    }
    val visible = remember(all, group, activeSubFilter, query, recommendedIds) {
        filterOnboardingComponents(all, group, activeSubFilter, query, recommendedIds)
    }
    val containers by produceState<List<Container>>(initialValue = emptyList(), key1 = managerMode) {
        value = if (managerMode) {
            withContext(Dispatchers.IO) { runCatching { ContainerManager(context).containers }.getOrDefault(emptyList()) }
        } else {
            emptyList()
        }
    }

    val hasInstalledRuntime = bundledInstalled.value || all.any {
        it.installed && (it.type == "Wine" || it.type == "Proton") && !it.runtimeIdentifier.isNullOrBlank()
    }
    val queryTrimmed = query.trim()
    val bundledMatchesQuery = matchesBundledRuntimeQuery(queryTrimmed, bundledRuntimeName)
    val showBundled = bundledMatchesQuery && when {
        queryTrimmed.isNotEmpty() -> group != ComponentGroup.INSTALLED || bundledInstalled.value
        group == ComponentGroup.RECOMMENDED || group == ComponentGroup.RUNTIME -> true
        group == ComponentGroup.INSTALLED -> bundledInstalled.value
        else -> false
    }
    val showLocalInstallProgress = installing == "local" || installing == "driver-local"
    val showWindowsBridge = managerMode && queryTrimmed.isEmpty() && containers.isNotEmpty() &&
        (group == ComponentGroup.RECOMMENDED || group == ComponentGroup.INSTALLED)
    val activeGpuStatus = gpuStatus?.takeIf {
        queryTrimmed.isEmpty() && (group == ComponentGroup.RECOMMENDED || group == ComponentGroup.DRIVERS)
    }
    val horizontalPad = if (landscape) 20.dp else 16.dp

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        ComponentsHeaderBar(
            managerMode = managerMode,
            landscape = landscape,
            installedTotal = installedTotal,
            locked = installing != null,
            onBack = onBack,
            onImportLocal = { cb.onBrowseLocal() }
        )

        // Unified search bar matching WindowsComponents center
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    uiStr(R.string.prism_comp_search_hint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            leadingIcon = { Icon(Icons.Outlined.Search, null, modifier = Modifier.size(19.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Outlined.Close, null, modifier = Modifier.size(18.dp))
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad, vertical = if (landscape) 6.dp else 8.dp)
        )

        // Primary 6-group capsule strip
        GroupSelectorRow(
            selected = group,
            installedTotal = installedTotal,
            contentPadding = PaddingValues(horizontal = horizontalPad),
            onSelect = { picked ->
                if (query.isNotEmpty() && picked != ComponentGroup.INSTALLED) {
                    query = ""
                }
                groupId = picked.id
                subFilter = "all"
            }
        )

        // Secondary sub-filter chips (DXVK/VKD3D, FEXCore/WOWBox64/Box64, Vulkan/OpenGL)
        if (subFilters.isNotEmpty() && queryTrimmed.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            SubFilterRow(
                filters = subFilters,
                selectedId = activeSubFilter,
                contentPadding = PaddingValues(horizontal = horizontalPad),
                onSelect = { subFilter = it }
            )
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 2.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showLocalInstallProgress) {
                item(key = "local-progress") {
                    InstallProgressCard(installingLabel, installingProgress)
                }
            }

            if (queryTrimmed.isEmpty()) {
                item(key = "guide-${group.id}") {
                    GroupGuideStrip(uiStr(group.guideRes))
                }
            }

            val showGpuSlot = queryTrimmed.isEmpty() && (group == ComponentGroup.RECOMMENDED || group == ComponentGroup.DRIVERS)
            if (showGpuSlot) {
                item(key = "gpu-banner") {
                    if (activeGpuStatus != null) {
                        OnboardingGpuStatusBanner(status = activeGpuStatus)
                    } else {
                        OnboardingGpuProbingBanner()
                    }
                }
            }

            if (showWindowsBridge) {
                item(key = "wc-bridge") {
                    WindowsComponentsBridgeCard(
                        onClick = {
                            if (containers.size == 1) {
                                WindowsComponents.show(context, containers.first())
                            } else {
                                containerPickerOpen = true
                            }
                        }
                    )
                }
            }

            if (showBundled) {
                item(key = "bundled-runtime") {
                    CoreComponentCard(
                        ready = ready,
                        progress = progress,
                        installed = bundledInstalled.value,
                        inUse = bundledInUse.value,
                        busy = installing == bundledRuntimeId,
                        locked = installing != null,
                        onInstall = cb::onInstallBundledRuntime,
                        onRemove = cb::onRemoveBundledRuntime
                    )
                }
            }

            if (all.isEmpty()) {
                item(key = "loading") { LoadingCard() }
            } else if (visible.isEmpty() && !showBundled) {
                item(key = "empty") {
                    val tokens = LocalPrismVisualTokens.current
                    val emptyText = when {
                        queryTrimmed.isNotEmpty() -> uiStr(R.string.prism_comp_empty_search, queryTrimmed)
                        group == ComponentGroup.INSTALLED -> uiStr(R.string.prism_comp_empty_installed)
                        else -> uiStr(R.string.ui_no_components_available_in_this_category)
                    }
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                        shadowElevation = tokens.cardShadowElevation,
                        tonalElevation = 0.dp
                    ) {
                        Text(
                            emptyText,
                            Modifier.padding(18.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(visible, key = { it.id }) { item ->
                    ComponentCard(
                        item = item,
                        isRecommended = item.id in recommendedIds,
                        busy = installing == item.id,
                        locked = installing != null,
                        installingLabel = installingLabel,
                        installingProgress = installingProgress,
                        cb = cb
                    )
                }
            }
        }

        if (!managerMode) {
            ComponentsFooter(
                back = onBack,
                next = onContinue,
                landscape = landscape,
                nextEnabled = hasInstalledRuntime,
                nextLabel = uiStr(R.string.ui_continue)
            )
        }
    }

    if (containerPickerOpen) {
        val tokens = LocalPrismVisualTokens.current
        AlertDialog(
            onDismissRequest = { containerPickerOpen = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            title = { Text(uiStr(R.string.prism_comp_wc_pick_container)) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(containers, key = { it.id }) { container ->
                        Surface(
                            onClick = {
                                containerPickerOpen = false
                                WindowsComponents.show(context, container)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (tokens.isProTitanium) tokens.segmentedTrackColor
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                            tonalElevation = 0.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    container.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { containerPickerOpen = false }) {
                    Text(uiStr(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ComponentsHeaderBar(
    managerMode: Boolean,
    landscape: Boolean,
    installedTotal: Int,
    locked: Boolean,
    onBack: () -> Unit,
    onImportLocal: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (managerMode) 6.dp else if (landscape) 20.dp else 16.dp,
                    end = if (landscape) 20.dp else 16.dp,
                    top = if (landscape) 8.dp else 10.dp,
                    bottom = if (landscape) 6.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (managerMode) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = uiStr(R.string.ui_back))
                }
                Spacer(Modifier.width(2.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = if (managerMode) uiStr(R.string.ui_components) else uiStr(R.string.ui_choose_components),
                    style = if (managerMode || landscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (managerMode) {
                        uiStr(R.string.prism_comp_installed_count, installedTotal)
                    } else {
                        uiStr(R.string.ui_install_a_wine_or_proton_layer_before_con)
                    },
                    style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            val tokens = LocalPrismVisualTokens.current
            val importAlpha = if (locked) 0.45f else 1f
            val importBg = if (tokens.isProTitanium) {
                tokens.segmentedTrackColor.copy(alpha = importAlpha)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.11f * importAlpha)
            }
            val importBorder = if (tokens.isProTitanium) {
                BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
            } else {
                BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f * importAlpha))
            }
            val importFg = if (tokens.isProTitanium) {
                MaterialTheme.colorScheme.onSurface.copy(alpha = importAlpha)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = importAlpha)
            }
            Surface(
                onClick = onImportLocal,
                enabled = !locked,
                shape = CircleShape,
                color = importBg,
                border = importBorder,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = importFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        uiStr(R.string.prism_comp_import_local),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = importFg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = LocalPrismVisualTokens.current.dividerColor)
    }
}

@Composable
private fun GroupSelectorRow(
    selected: ComponentGroup,
    installedTotal: Int,
    contentPadding: PaddingValues,
    onSelect: (ComponentGroup) -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(ComponentGroup.values().toList(), key = { it.id }) { item ->
            val active = item == selected
            val label = if (item == ComponentGroup.INSTALLED && installedTotal > 0) {
                "${uiStr(item.labelRes)} ($installedTotal)"
            } else {
                uiStr(item.labelRes)
            }
            val pillBg = when {
                tokens.isProTitanium && active -> MaterialTheme.colorScheme.primary
                tokens.isProTitanium -> tokens.segmentedTrackColor
                active -> MaterialTheme.colorScheme.surface
                else -> Color.Transparent
            }
            val pillBorder = when {
                tokens.isProTitanium && active -> null
                tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                active -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
            val pillFg = when {
                tokens.isProTitanium && active -> MaterialTheme.colorScheme.onPrimary
                tokens.isProTitanium -> MaterialTheme.colorScheme.onSurfaceVariant
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                onClick = { onSelect(item) },
                shape = CircleShape,
                color = pillBg,
                border = pillBorder,
                tonalElevation = 0.dp
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = pillFg,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun SubFilterRow(
    filters: List<ComponentSubFilter>,
    selectedId: String,
    contentPadding: PaddingValues,
    onSelect: (String) -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(filters, key = { it.id }) { filter ->
            val active = filter.id == selectedId
            val label = filter.labelRes?.let { uiStr(it) } ?: filter.literalLabel.orEmpty()
            val chipBg = when {
                tokens.isProTitanium && active -> tokens.segmentedThumbColor
                tokens.isProTitanium -> tokens.segmentedTrackColor
                active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
            val chipBorder = when {
                tokens.isProTitanium && active -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f))
                tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                active -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            val chipFg = when {
                tokens.isProTitanium && active -> tokens.segmentedActiveText
                tokens.isProTitanium -> tokens.segmentedIdleText
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                onClick = { onSelect(filter.id) },
                shape = RoundedCornerShape(10.dp),
                color = chipBg,
                border = chipBorder,
                tonalElevation = 0.dp
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = chipFg,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun GroupGuideStrip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
    )
}

@Composable
private fun WindowsComponentsBridgeCard(onClick: () -> Unit) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 18.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (tokens.isProTitanium) {
            BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        } else {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
        },
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AtelierIconBadge(icon = Icons.Outlined.AutoAwesome, active = true, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    uiStr(R.string.prism_comp_wc_bridge_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    uiStr(R.string.prism_comp_wc_bridge_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CoreComponentCard(
    ready: State<Boolean>,
    progress: State<Int>,
    installed: Boolean,
    inUse: Boolean,
    busy: Boolean,
    locked: Boolean,
    onInstall: () -> Unit,
    onRemove: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 18.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = when {
            tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
            installed -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
            else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f))
        },
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AtelierIconBadge(icon = Icons.Outlined.Memory, active = true, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ScrollableName(bundledRuntimeName)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CapabilityTagPill(uiStr(R.string.prism_comp_tag_recommended), accent = true)
                    CapabilityTagPill(uiStr(R.string.prism_comp_tag_arm64ec), accent = false)
                }
                val status = when {
                    busy -> uiStr(R.string.ui_working)
                    installed && inUse -> uiStr(R.string.ui_bundled_installed_in_use)
                    installed -> uiStr(R.string.ui_bundled_installed)
                    !ready.value -> uiStr(R.string.ui_bundled_installing, progress.value)
                    else -> uiStr(R.string.ui_bundled_not_installed)
                }
                Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(8.dp))
            when {
                busy || (!ready.value && !installed) -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                installed -> Button(
                    onClick = onRemove,
                    enabled = !locked && !inUse,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = destructiveColor(), contentColor = MaterialTheme.colorScheme.onError)
                ) {
                    Text(if (inUse) uiStr(R.string.ui_in_use) else uiStr(R.string.ui_delete), style = MaterialTheme.typography.labelMedium)
                }
                else -> Button(
                    onClick = onInstall,
                    enabled = !locked,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = controlAccentColor(), contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(uiStr(R.string.install), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun CapabilityTagPill(label: String, accent: Boolean) {
    val tokens = LocalPrismVisualTokens.current
    val bg = when {
        tokens.isProTitanium -> tokens.segmentedTrackColor
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val border = when {
        tokens.isProTitanium && accent -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
        tokens.isProTitanium -> BorderStroke(0.5.dp, tokens.cardBorderColor)
        accent -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        else -> null
    }
    val fg = when {
        tokens.isProTitanium && accent -> MaterialTheme.colorScheme.onSurface
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurfaceVariant
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg,
        border = border,
        tonalElevation = 0.dp
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            maxLines = 1,
            softWrap = false
        )
    }
}

// Single-line component name that can be swiped sideways when it doesn't fit (phones in
// portrait, long driver names). Instead of an ellipsis — which hid the distinguishing tail of
// version strings like "-arm64ec-2" — the clipped side fades out, so it's visible that there's
// more text and in which direction. Nothing fades when the name fits.
@Composable
private fun ScrollableName(text: String, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    Text(
        text,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = NAME_FADE_WIDTH.toPx().coerceAtMost(size.width / 3f)
                if (scroll.value > 0) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = 0f, endX = fade),
                        blendMode = BlendMode.DstOut
                    )
                }
                if (scroll.value < scroll.maxValue) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - fade, endX = size.width),
                        blendMode = BlendMode.DstOut
                    )
                }
            }
            .horizontalScroll(scroll),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false
    )
}

private val NAME_FADE_WIDTH = 24.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComponentCard(
    item: OnboardingComponent,
    isRecommended: Boolean,
    busy: Boolean,
    locked: Boolean,
    installingLabel: String?,
    installingProgress: Int,
    cb: OnboardingCallbacks
) {
    val tokens = LocalPrismVisualTokens.current
    val tags = remember(item.type, item.name, isRecommended) {
        componentTagResIds(item.type, item.name, isRecommended)
    }
    val descRes = remember(item.type, item.name) {
        componentDescriptionRes(item.type, item.name)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (busy) 1.dp else tokens.cardBorderWidth,
            if (busy) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            else tokens.cardBorderColor
        ),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AtelierIconBadge(
                    icon = componentGroupIcon(item.type),
                    active = if (tokens.isProTitanium) item.installed else (item.installed || isRecommended),
                    size = 34.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    ScrollableName(componentDisplayTitle(item.type, item.name))
                    if (tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tags.forEach { tagRes ->
                                CapabilityTagPill(
                                    label = uiStr(tagRes),
                                    accent = tagRes == R.string.prism_comp_tag_recommended || tagRes == R.string.prism_comp_tag_async
                                )
                            }
                        }
                    }
                    val subtitle = when {
                        busy && installingProgress >= 0 ->
                            "${installingLabel ?: uiStr(R.string.ui_downloading)} • $installingProgress%"
                        busy -> installingLabel ?: uiStr(R.string.ui_working)
                        item.inUse -> uiStr(R.string.ui_in_use_2, item.type)
                        else -> uiStr(descRes)
                    }
                    Text(
                        subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    item.installed && item.removable -> {
                        if (item.inUse) {
                            Surface(
                                shape = CircleShape,
                                color = if (tokens.isProTitanium) tokens.segmentedTrackColor
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                border = if (tokens.isProTitanium) BorderStroke(0.5.dp, tokens.cardBorderColor) else null
                            ) {
                                Text(
                                    uiStr(R.string.ui_in_use),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { cb.onRemove(item.id) },
                                enabled = !locked
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = uiStr(R.string.ui_delete),
                                    tint = destructiveColor(),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                    !item.installed -> {
                        FilledTonalIconButton(
                            onClick = { cb.onInstall(item.id) },
                            enabled = !locked,
                            modifier = Modifier.size(38.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (tokens.isProTitanium) tokens.iconBadgeIdleBg
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                                contentColor = if (tokens.isProTitanium) tokens.iconBadgeIdleFg
                                else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Outlined.Download, uiStr(R.string.ui_download_2), Modifier.size(19.dp))
                        }
                    }
                    else -> {
                        Surface(
                            shape = CircleShape,
                            color = if (tokens.isProTitanium) tokens.segmentedTrackColor
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = if (tokens.isProTitanium) BorderStroke(0.5.dp, tokens.cardBorderColor) else null
                        ) {
                            Text(
                                uiStr(R.string.ui_built_in),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            if (busy) {
                Spacer(Modifier.height(9.dp))
                if (installingProgress >= 0) {
                    LinearProgressIndicator(
                        progress = { installingProgress.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun InstallProgressCard(label: String?, progress: Int) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = .5f)),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AtelierIconBadge(icon = Icons.Outlined.FolderOpen, active = true, size = 34.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(uiStr(R.string.ui_component_installation), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (progress >= 0) "${label ?: uiStr(R.string.ui_installing_component)} • $progress%"
                        else label ?: uiStr(R.string.ui_installing_component),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
            }
            Spacer(Modifier.height(10.dp))
            if (progress >= 0) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.width(12.dp))
            Text(uiStr(R.string.ui_loading_component_catalog), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ComponentsFooter(
    back: () -> Unit,
    next: () -> Unit,
    landscape: Boolean,
    nextEnabled: Boolean,
    nextLabel: String
) {
    val tokens = LocalPrismVisualTokens.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
        Row(
            Modifier.fillMaxWidth().padding(
                horizontal = if (landscape) 20.dp else 16.dp,
                vertical = if (landscape) 8.dp else 12.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = back,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
            ) { Text(uiStr(R.string.ui_back), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Button(
                onClick = next,
                enabled = nextEnabled,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .then(
                        if (tokens.isProTitanium && nextEnabled) {
                            Modifier.prismSpectralBorder(shape = CircleShape, width = 1.dp, alpha = 0.90f)
                        } else {
                            Modifier
                        }
                    ),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = controlAccentColor(), contentColor = MaterialTheme.colorScheme.onPrimary)
            ) { Text(nextLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
