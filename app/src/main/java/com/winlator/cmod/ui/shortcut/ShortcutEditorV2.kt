@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.winlator.cmod.ui.shortcut

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.winlator.cmod.R
import com.winlator.cmod.MainActivity
import com.winlator.cmod.ShortcutsFragment
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.box64.Box64PresetManager
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.container.ShortcutPresetManager
import com.winlator.cmod.core.OpenGLDriverDefaults
import com.winlator.cmod.fexcore.FEXCorePresetManager
import com.winlator.cmod.inputcontrols.InputControlsManager
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.buildLocalSettingsCatalog
import com.winlator.cmod.ui.settings.buildLocalWineRuntimeOptions
import com.winlator.cmod.ui.settings.installAdrenoDriver
import com.winlator.cmod.ui.settings.installRuntimeComponent
import com.winlator.cmod.ui.settings.loadSettingsCatalog
import com.winlator.cmod.ui.settings.loadWineRuntimeOptions
import com.winlator.cmod.ui.settings.withSelectedValues
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.launch
import java.io.File

@Composable
internal fun ShortcutEditorV2(fragment: Fragment, shortcut: Shortcut, close: () -> Unit) {
    val context = fragment.requireContext()
    var stateReloadVersion by remember { mutableIntStateOf(0) }
    val state = remember(shortcut.file.path, stateReloadVersion) {
        OpenGLDriverDefaults.initialize(context, shortcut.container)
        OpenGLDriverDefaults.migrateAutomaticMesaOverride(shortcut)
        ShortcutEditorStateV2(shortcut)
    }
    val scope = rememberCoroutineScope()
    var presetsMenu by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf<Map<String, String>?>(null) }
    var copyDialog by remember { mutableStateOf(false) }
    var presetGroups by remember { mutableStateOf(ShortcutPresetManager.allGroups().toList()) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching { ShortcutPresetManager.writeSettings(context, uri, shortcut) }
            .onSuccess { Toast.makeText(context, uiStr(R.string.ui_preset_settings_exported), Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(context, uiStr(R.string.ui_preset_export_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { ShortcutPresetManager.read(context, uri) }
            .onSuccess { importDialog = it; presetGroups = ShortcutPresetManager.allGroups().toList() }
            .onFailure { Toast.makeText(context, uiStr(R.string.ui_preset_import_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    val manager = remember { ContainerManager(context) }
    val containers = remember { manager.containers.toList() }

    val initialRuntimeOptions = remember { buildLocalWineRuntimeOptions(context) }
    val runtimeOptions by produceState(initialValue = initialRuntimeOptions) {
        value = initialRuntimeOptions
        value = loadWineRuntimeOptions(context)
    }
    fun environmentLabel(container: Container): String {
        val runtime = runtimeOptions.firstOrNull { it.id == container.wineVersion }?.label
            ?: container.wineVersion
        return "${container.name} · $runtime"
    }

    val screenEntries = remember { context.resources.getStringArray(R.array.screen_size_entries).toList() }
    val graphicsEntries = remember { context.resources.getStringArray(R.array.graphics_driver_entries).toList() }
    val audioEntries = remember { context.resources.getStringArray(R.array.audio_driver_entries).toList() }
    val wrapperEntries = remember { context.resources.getStringArray(R.array.dxwrapper_entries).toList() }
    val localeEntries = remember { listOf("Default") + context.resources.getStringArray(R.array.some_lc_all).toList() }
    val soundFonts = remember { loadShortcutSoundFontsV2(context) }
    val gpuNames = remember { loadShortcutGpuNamesV2(context) }
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val fexPresets = remember(localeConfig) { FEXCorePresetManager.getPresets(context).associate { it.id to it.name } }
    val boxPresets = remember(localeConfig) { Box64PresetManager.getPresets("box64", context).associate { it.id to it.name } }
    val profiles = remember(stateReloadVersion) {
        linkedMapOf("0" to "None").apply {
            InputControlsManager(context).getProfiles(true).forEach { put(it.id.toString(), it.name) }
        }
    }
    val initialCatalog = remember(state.arm64, state.revision, stateReloadVersion) {
        buildLocalSettingsCatalog(context, state.arm64)
    }
    val baseCatalog by produceState(initialValue = initialCatalog, state.arm64, state.revision, stateReloadVersion) {
        value = initialCatalog
        value = loadSettingsCatalog(context, state.arm64)
    }
    val catalog = remember(
        baseCatalog,
        state.dxvkVersion,
        state.vkd3dVersion,
        state.fexVersion,
        state.boxVersion,
        state.driverVersion
    ) {
        baseCatalog.withSelectedValues(
            selectedDxvk = state.dxvkVersion,
            selectedVkd3d = state.vkd3dVersion,
            selectedFex = state.fexVersion,
            selectedBox = state.boxVersion,
            selectedDriver = state.driverVersion
        )
    }

    fun installRuntime(type: String, version: String, done: (String) -> Unit) {
        val key = "$type:$version"
        if (key in state.installing) return
        state.installing = state.installing + key
        scope.launch {
            val installed = installRuntimeComponent(context, type, version)
            state.installing = state.installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, version), Toast.LENGTH_SHORT).show()
            else {
                done(installed)
                state.revision++
            }
        }
    }

    fun installDriver(option: DriverOption) {
        val key = "driver:${option.remoteUrl ?: option.id}"
        if (key in state.installing) return
        state.installing = state.installing + key
        scope.launch {
            val installed = installAdrenoDriver(context, option)
            state.installing = state.installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_SHORT).show()
            else {
                state.driverVersion = installed
                state.graphics("version", installed)
                state.revision++
            }
        }
    }

    fun closeEditor() {
        renameShortcutV2(context, shortcut, state.name)
        if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
        close()
    }

    fun enterContainer() {
        val activity = fragment.requireActivity()
        activity.startActivity(Intent(activity, XServerDisplayActivity::class.java).putExtra("container_id", state.container.id))
    }

    fun createContainer() {
        val host = fragment.activity as? MainActivity
        if (host != null) {
            close()
            host.navigateToMainDestination(R.id.main_menu_containers)
        } else {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .putExtra("selected_menu_item_id", R.id.main_menu_containers)
            )
        }
    }

    fun changeContainer(targetId: Int) {
        val target = containers.firstOrNull { it.id == targetId } ?: return
        if (target.id == state.container.id) return
        if (shortcut.cloneToContainer(target)) {
            shortcut.getExtra("steamAppId").toIntOrNull()?.let { steamId ->
                Shortcut(target, File(target.desktopDir, shortcut.file.name)).apply { putExtra("steamConfigured", "0"); saveData() }
                context.getSharedPreferences("steam-settings", 0).edit().putInt("steam-container-$steamId", target.id).apply()
                com.winlator.cmod.steam.SteamGames.changed()
            }
            Toast.makeText(context, uiStr(R.string.ui_shortcut_copied_to_1_s, target.name), Toast.LENGTH_SHORT).show()
            if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
            close()
            if (shortcut.getExtra("steamAppId").toIntOrNull() != null) {
                ShortcutSettingsComposeDialog.show(fragment, Shortcut(target, File(target.desktopDir, shortcut.file.name)))
            }
        }
    }

    var category by remember { mutableStateOf("General") }
    val cfg = LocalConfiguration.current
    val landscape = com.winlator.cmod.ui.PrismEdgeLayout.useTwoPaneLayout(cfg.screenWidthDp, cfg.screenHeightDp)
    var showExpertSettings by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = showExpertSettings) {
        showExpertSettings = false
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            if (showExpertSettings) uiStr(R.string.prism_expert_settings_title) else state.name,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (showExpertSettings) showExpertSettings = false else closeEditor() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { presetsMenu = true }) { Icon(Icons.Outlined.Share, uiStr(R.string.ui_preset_presets)) }
                            DropdownMenu(
                                expanded = presetsMenu,
                                onDismissRequest = { presetsMenu = false },
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_copy_from_game)) }, onClick = { presetsMenu = false; copyDialog = true })
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_import_settings)) }, onClick = { presetsMenu = false; importLauncher.launch("*/*") })
                                DropdownMenuItem(text = { Text(uiStr(R.string.ui_preset_export_settings)) }, onClick = { presetsMenu = false; exportLauncher.launch(shortcut.name + "-settings.desktop") })
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                                DropdownMenuItem(
                                    text = { Text(uiStr(R.string.prism_diag_copy_menu)) },
                                    onClick = {
                                        presetsMenu = false
                                        com.winlator.cmod.ui.PrismDiagnosticsBuilder.copyShortcutDiagnosticsAsync(context, shortcut)
                                    }
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        }
    ) { padding ->
        if (!showExpertSettings) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = if (landscape) 24.dp else 14.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item("primary-shortcut") {
                    PrismShortcutPrimaryBodyV2(
                        s = state,
                        screenEntries = screenEntries,
                        profiles = profiles,
                        context = context,
                        onOpenPresets = {
                            val hostActivity = fragment.activity ?: return@PrismShortcutPrimaryBodyV2
                            com.winlator.cmod.ui.report.PrismPresetCatalogHost.showForShortcut(
                                hostActivity,
                                shortcut
                            ) {
                                stateReloadVersion++
                                if (fragment is ShortcutsFragment) fragment.loadShortcutsList()
                            }
                        },
                        onOpenExpert = { showExpertSettings = true }
                    )
                }
            }
        } else {
            ShortcutExpertPaneV2(
                padding = padding,
                landscape = landscape,
                category = category,
                onCategorySelected = { category = it },
                s = state,
                catalog = catalog,
                screenEntries = screenEntries,
                graphicsEntries = graphicsEntries,
                audioEntries = audioEntries,
                wrapperEntries = wrapperEntries,
                localeEntries = localeEntries,
                soundFonts = soundFonts,
                gpuNames = gpuNames,
                fexPresets = fexPresets,
                boxPresets = boxPresets,
                profiles = profiles,
                containers = containers,
                environmentLabel = ::environmentLabel,
                changeContainer = ::changeContainer,
                createContainer = ::createContainer,
                enterContainer = ::enterContainer,
                installRuntime = ::installRuntime,
                installDriver = ::installDriver,
                context = context
            )
        }
    }

    ShortcutPresetDialogsV2(
        context = context,
        manager = manager,
        shortcut = shortcut,
        copyDialog = copyDialog,
        onDismissCopyDialog = { copyDialog = false },
        onSelectCopySource = { settings ->
            importDialog = settings
            presetGroups = ShortcutPresetManager.allGroups().toList()
            copyDialog = false
        },
        importDialog = importDialog,
        presetGroups = presetGroups,
        onPresetGroupsChange = { presetGroups = it },
        onDismissImportDialog = { importDialog = null },
        onApplied = ::closeEditor
    )
}
