@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.winlator.cmod.ui.container

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.box64.Box64PresetManager
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.OpenGLDriverDefaults
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.fexcore.FEXCorePresetManager
import com.winlator.cmod.ui.settings.DriverOption
import com.winlator.cmod.ui.settings.WineRuntimeOption
import com.winlator.cmod.ui.settings.buildLocalSettingsCatalog
import com.winlator.cmod.ui.settings.buildLocalWineRuntimeOptions
import com.winlator.cmod.ui.settings.installAdrenoDriver
import com.winlator.cmod.ui.settings.installRuntimeComponent
import com.winlator.cmod.ui.settings.installWineRuntimeComponent
import com.winlator.cmod.ui.settings.loadSettingsCatalog
import com.winlator.cmod.ui.settings.loadWineRuntimeOptions
import com.winlator.cmod.ui.settings.withSelectedValues
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.launch

internal fun normalizeContainerEmulatorForEditor(rawEmulator: String?, arm64: Boolean): String {
    if (!arm64) return "Box64"
    return if (rawEmulator.equals("FEXCore", ignoreCase = true)) "FEXCore" else "WOWBox64"
}

@Composable
internal fun ContainerEditorV2(editId: Int?, onBack: () -> Unit, onCreated: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { ContainerManager(context) }
    val contents = remember { ContentsManager(context).apply { syncContents() } }
    val editing = remember(editId) { editId?.let(manager::getContainerById) }
    val state = remember(editing?.id) { ContainerEditorStateV2(context, manager, contents, editing) }
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf("General") }
    val cfg = LocalConfiguration.current
    val landscape = com.winlator.cmod.ui.PrismEdgeLayout.useTwoPaneLayout(cfg.screenWidthDp, cfg.screenHeightDp)
    var revision by remember { mutableIntStateOf(0) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var creating by remember { mutableStateOf(false) }

    val initialRuntimeOptions = remember(revision) { buildLocalWineRuntimeOptions(context) }
    val runtimeOptions by produceState(initialValue = initialRuntimeOptions, revision) {
        value = initialRuntimeOptions
        value = loadWineRuntimeOptions(context)
    }
    LaunchedEffect(runtimeOptions, editing?.id) {
        if (state.runtime.isBlank()) state.runtime = runtimeOptions.firstOrNull { it.installed }?.id.orEmpty()
    }
    LaunchedEffect(editing?.id, state.driverVersion) {
        if (!state.openGlDefaultInitialized) {
            if (OpenGLDriverDefaults.shouldUseFreedreno(context, state.driverVersion)) {
                state.selectGraphicsDriver("freedreno")
            }
            state.openGlDefaultInitialized = true
        }
    }

    val selectedRuntimeLabel = runtimeOptions.firstOrNull { it.id == state.runtime }?.label.orEmpty()
    val arm64 = selectedRuntimeLabel.contains("arm64ec", true) || runCatching {
        state.runtime.isNotBlank() && WineInfo.fromIdentifier(context, contents, state.runtime).isArm64EC
    }.getOrDefault(false)

    LaunchedEffect(arm64, editing?.id) {
        if (editing == null) {
            if (arm64) {
                if (state.emulator != "FEXCore" && state.emulator != "WOWBox64") state.emulator = "FEXCore"
                if (state.boxVersion == DefaultVersion.BOX64) state.boxVersion = DefaultVersion.WOWBOX64
            } else {
                state.emulator = "Box64"
                if (state.boxVersion == DefaultVersion.WOWBOX64) state.boxVersion = DefaultVersion.BOX64
            }
        } else if (arm64 && state.emulator.equals("Box64", ignoreCase = true)) {
            state.emulator = "WOWBox64"
        }
    }

    val screenEntries = remember { context.resources.getStringArray(R.array.screen_size_entries).toList() }
    val graphicsEntries = remember { context.resources.getStringArray(R.array.graphics_driver_entries).toList() }
    val wrapperEntries = remember { context.resources.getStringArray(R.array.dxwrapper_entries).toList() }
    val audioEntries = remember { context.resources.getStringArray(R.array.audio_driver_entries).toList() }
    val localeEntries = remember { listOf("Default") + context.resources.getStringArray(R.array.some_lc_all).toList() }
    val soundFonts = remember(revision) { loadContainerSoundFontsV2(context) }
    val gpuNames = remember { loadContainerGpuNamesV2(context) }
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val fexPresets = remember(localeConfig) { FEXCorePresetManager.getPresets(context).associate { it.id to it.name } }
    val boxPresets = remember(localeConfig) { Box64PresetManager.getPresets("box64", context).associate { it.id to it.name } }

    val initialCatalog = remember(arm64, revision) {
        buildLocalSettingsCatalog(context, arm64)
    }
    val baseCatalog by produceState(initialValue = initialCatalog, arm64, revision) {
        value = initialCatalog
        value = loadSettingsCatalog(context, arm64)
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
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installed = installRuntimeComponent(context, type, version)
            installing = installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, version), Toast.LENGTH_SHORT).show()
            else {
                done(installed)
                revision++
            }
        }
    }

    fun installWine(option: WineRuntimeOption) {
        val key = "wine:${option.id}"
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installedId = installWineRuntimeComponent(context, option)
            installing = installing - key
            if (installedId == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_LONG).show()
            else {
                state.runtime = installedId
                contents.syncContents()
                revision++
            }
        }
    }

    fun installDriver(option: DriverOption) {
        val key = "driver:${option.remoteUrl ?: option.id}"
        if (key in installing) return
        installing = installing + key
        scope.launch {
            val installed = installAdrenoDriver(context, option)
            installing = installing - key
            if (installed == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_install_1_s, option.label), Toast.LENGTH_SHORT).show()
            else {
                state.driverVersion = installed
                state.graphics("version", installed)
                revision++
            }
        }
    }

    val gameDefaultsPreserved = remember(editing?.id) { booleanArrayOf(false) }
    val fingerprint = state.fingerprint()
    LaunchedEffect(editing?.id, fingerprint, arm64) {
        if (editing != null) runCatching { saveExistingContainerV2(editing, state, arm64, gameDefaultsPreserved) }
    }

    fun createContainer() {
        if (creating || state.runtime.isBlank()) return
        val wineInfo = WineInfo.fromIdentifier(context, contents, state.runtime)
        if (wineInfo.path.isNullOrBlank()) {
            Toast.makeText(context, uiStr(R.string.ui_selected_wine_proton_is_not_installed), Toast.LENGTH_LONG).show()
            return
        }
        creating = true
        try {
            val data = buildCreateContainerJsonV2(state, manager, arm64)
            manager.createContainerAsync(data, contents) { created ->
                creating = false
                if (created == null) Toast.makeText(context, uiStr(R.string.ui_unable_to_create_container), Toast.LENGTH_LONG).show()
                else {
                    applyContainerMouseWarpV2(created, state.mouseWarp)
                    onCreated()
                }
            }
        } catch (_: Exception) {
            creating = false
            Toast.makeText(context, uiStr(R.string.ui_unable_to_create_container), Toast.LENGTH_LONG).show()
        }
    }

    val runtimeChoices = if (editing == null) runtimeOptions else runtimeOptions.filter { it.id == state.runtime }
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
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            when {
                                showExpertSettings -> uiStr(R.string.prism_expert_settings_title)
                                editing == null -> uiStr(R.string.ui_new_container)
                                else -> state.name
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (showExpertSettings) showExpertSettings = false else onBack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        },
        bottomBar = {
            if (editing == null) {
                Surface(
                    modifier = Modifier.navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Button(
                        onClick = ::createContainer,
                        enabled = state.runtime.isNotBlank() && !creating,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp).height(50.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (creating) uiStr(R.string.ui_creating) else uiStr(R.string.ui_create_container), fontWeight = FontWeight.SemiBold)
                    }
                }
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
                item("primary-container") {
                    PrismContainerPrimaryBodyV2(
                        s = state,
                        runtimes = runtimeChoices,
                        screenEntries = screenEntries,
                        catalog = catalog,
                        installing = installing,
                        installWine = ::installWine,
                        installDriver = ::installDriver,
                        onOpenExpert = { showExpertSettings = true }
                    )
                }
            }
        } else {
            ContainerExpertPaneV2(
                padding = padding,
                landscape = landscape,
                category = category,
                onCategorySelected = { category = it },
                s = state,
                runtimes = runtimeChoices,
                arm64 = arm64,
                screenEntries = screenEntries,
                graphicsEntries = graphicsEntries,
                wrapperEntries = wrapperEntries,
                audioEntries = audioEntries,
                localeEntries = localeEntries,
                soundFonts = soundFonts,
                gpuNames = gpuNames,
                fexPresets = fexPresets,
                boxPresets = boxPresets,
                catalog = catalog,
                installing = installing,
                installWine = ::installWine,
                installDriver = ::installDriver,
                installRuntime = ::installRuntime
            )
        }
    }
}
