package com.winlator.cmod.ui.onboarding

import android.content.Context
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.applyAppFullscreen
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.defaultNewContainerDxWrapperConfig
import com.winlator.cmod.ui.settings.writeConfig
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.WinlatorTechnicalStyle
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Immutable
data class OnboardingComponent @JvmOverloads constructor(
    val id: String,
    val type: String,
    val name: String,
    val installed: Boolean,
    val recommended: Boolean,
    val removable: Boolean,
    val runtimeIdentifier: String? = null,
    val inUse: Boolean = false,
    val bundled: Boolean = false
)

@Immutable
internal data class OnboardingGpuStatus(
    val renderer: String,
    val turnipSupported: Boolean,
    val driverVersion: String,
    val dxvkVersion: String
)

private fun isVulkanAtLeast13(version: String?): Boolean {
    if (version.isNullOrBlank()) return false
    val match = Regex("(\\d+)\\.(\\d+)").find(version) ?: return false
    val major = match.groupValues[1].toIntOrNull() ?: return false
    val minor = match.groupValues[2].toIntOrNull() ?: return false
    return major > 1 || (major == 1 && minor >= 3)
}

private fun supportsModernSystemDxvk(renderer: String, systemVulkanVersion: String): Boolean {
    val lower = renderer.lowercase(java.util.Locale.ROOT)
    val hasExplicitVulkan = Regex("(\\d+)\\.(\\d+)").containsMatchIn(systemVulkanVersion)
    if (hasExplicitVulkan && !isVulkanAtLeast13(systemVulkanVersion)) return false
    if (lower.contains("xclipse") || lower.contains("immortalis")) return true
    if (lower.contains("adreno") && hasExplicitVulkan && isVulkanAtLeast13(systemVulkanVersion)) return true
    return false
}

internal fun resolveOnboardingGpuStatus(
    renderer: String,
    turnipSupported: Boolean,
    systemVulkanVersion: String = ""
): OnboardingGpuStatus {
    val cleanRenderer = renderer.trim().ifBlank { "Unknown GPU" }
    return if (turnipSupported) {
        OnboardingGpuStatus(
            renderer = cleanRenderer,
            turnipSupported = true,
            driverVersion = DefaultVersion.WRAPPER_ADRENO,
            dxvkVersion = "2.3.1"
        )
    } else {
        OnboardingGpuStatus(
            renderer = cleanRenderer,
            turnipSupported = false,
            driverVersion = DefaultVersion.WRAPPER,
            dxvkVersion = if (supportsModernSystemDxvk(cleanRenderer, systemVulkanVersion)) "2.3.1" else "1.10.3"
        )
    }
}

internal fun shouldPublishOnboardingGpuStatus(
    probed: OnboardingGpuStatus,
    coreReady: Boolean,
    managerMode: Boolean
): Boolean = probed.turnipSupported || coreReady || managerMode

internal fun detectOnboardingGpuStatus(
    ensureDriverLibrary: (String) -> String,
    queryRenderer: () -> String,
    queryDriverSupported: (String) -> Boolean,
    querySystemVulkanVersion: () -> String = { "" }
): OnboardingGpuStatus {
    // Guarantee the bundled Turnip driver is extracted on disk before vulkan.c probes it.
    runCatching { ensureDriverLibrary(DefaultVersion.WRAPPER_ADRENO) }
    val renderer = runCatching { queryRenderer() }.getOrDefault("")
    val turnipSupported = runCatching {
        queryDriverSupported(DefaultVersion.WRAPPER_ADRENO)
    }.getOrDefault(false)
    val systemVulkan = if (turnipSupported) "" else runCatching { querySystemVulkanVersion() }.getOrDefault("")
    return resolveOnboardingGpuStatus(renderer, turnipSupported, systemVulkan)
}

internal fun detectOnboardingGpuStatus(context: Context): OnboardingGpuStatus =
    detectOnboardingGpuStatus(
        ensureDriverLibrary = { driverId -> AdrenotoolsManager(context).ensureDriverLibrary(driverId) },
        queryRenderer = { GPUInformation.getRenderer(null, context).orEmpty() },
        queryDriverSupported = { driverId -> GPUInformation.isDriverSupported(driverId, context) },
        querySystemVulkanVersion = { GPUInformation.getVulkanVersion(DefaultVersion.WRAPPER, context).orEmpty() }
    )

interface OnboardingCallbacks {
    fun onInstall(componentId: String)
    fun onRemove(componentId: String)
    fun onInstallBundledRuntime()
    fun onRemoveBundledRuntime()
    fun onBrowseLocal()
    fun onBrowseDriver()
    fun onRuntimeSelected(runtimeIdentifier: String)
    fun onRequestPermissions()
    fun onRequestNotificationPermission()
    fun onRequestBatteryOptimization()
    fun onRetryCore()
    fun onCloseComponents()
}

class OnboardingComposeController internal constructor(
    private val coreReady: MutableState<Boolean>,
    private val coreProgress: MutableState<Int>,
    private val bundledWineInstalled: MutableState<Boolean>,
    private val bundledWineInUse: MutableState<Boolean>,
    private val components: MutableState<List<OnboardingComponent>>,
    private val installingId: MutableState<String?>,
    private val installingLabel: MutableState<String?>,
    private val installingProgress: MutableState<Int>,
    private val initialContainerPreparing: MutableState<Boolean>,
    private val initialContainerReady: MutableState<Boolean>,
    private val storageGranted: MutableState<Boolean>,
    private val notificationsGranted: MutableState<Boolean>,
    private val batteryOptimizationIgnored: MutableState<Boolean>
) {
    fun updateCore(ready: Boolean, progress: Int) {
        coreReady.value = ready
        coreProgress.value = progress.coerceIn(0, 100)
    }

    fun updateBundledRuntime(installed: Boolean, inUse: Boolean) {
        bundledWineInstalled.value = installed
        bundledWineInUse.value = inUse
    }

    fun setComponents(value: List<OnboardingComponent>) {
        components.value = value.toList()
    }

    fun setInstallBusy(componentId: String?, busy: Boolean) {
        installingId.value = if (busy) componentId else null
        if (busy) {
            installingLabel.value = null
            installingProgress.value = -1
        } else {
            installingLabel.value = null
            installingProgress.value = -1
        }
    }

    fun updateInstallProgress(label: String?, progress: Int) {
        installingLabel.value = label
        installingProgress.value = progress.coerceIn(-1, 100)
    }

    fun updateInitialContainer(preparing: Boolean, ready: Boolean) {
        initialContainerPreparing.value = preparing
        initialContainerReady.value = ready
    }

    fun updateAccessStatus(
        storageGranted: Boolean,
        notificationsGranted: Boolean,
        batteryOptimizationIgnored: Boolean
    ) {
        this.storageGranted.value = storageGranted
        this.notificationsGranted.value = notificationsGranted
        this.batteryOptimizationIgnored.value = batteryOptimizationIgnored
    }
}

object OnboardingComposeHost {
    @JvmStatic
    @JvmOverloads
    fun buildGraphicsDriverConfig(
        driverVersion: String,
        baseConfig: String = Container.DEFAULT_GRAPHICSDRIVERCONFIG
    ): String {
        val cleanVersion = driverVersion.trim().ifBlank { DefaultVersion.WRAPPER }
        val seed = baseConfig.ifBlank { Container.DEFAULT_GRAPHICSDRIVERCONFIG }
        return if (seed.contains(";version=;")) {
            seed.replace(";version=;", ";version=$cleanVersion;")
        } else {
            writeConfig(seed, "version", cleanVersion, ';')
        }
    }

    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        initialCoreReady: Boolean,
        initialCoreProgress: Int,
        initialBundledWineInstalled: Boolean,
        initialBundledWineInUse: Boolean,
        componentManagerMode: Boolean,
        callbacks: OnboardingCallbacks
    ): OnboardingComposeController {
        val ready = mutableStateOf(initialCoreReady)
        val progress = mutableStateOf(initialCoreProgress)
        val bundledInstalled = mutableStateOf(initialBundledWineInstalled)
        val bundledInUse = mutableStateOf(initialBundledWineInUse)
        val components = mutableStateOf<List<OnboardingComponent>>(emptyList())
        val installing = mutableStateOf<String?>(null)
        val installLabel = mutableStateOf<String?>(null)
        val installProgress = mutableStateOf(-1)
        val containerPreparing = mutableStateOf(false)
        val containerReady = mutableStateOf(false)
        val storageGranted = mutableStateOf(false)
        val notificationsGranted = mutableStateOf(false)
        val batteryOptimizationIgnored = mutableStateOf(false)
        val controller = OnboardingComposeController(
            ready,
            progress,
            bundledInstalled,
            bundledInUse,
            components,
            installing,
            installLabel,
            installProgress,
            containerPreparing,
            containerReady,
            storageGranted,
            notificationsGranted,
            batteryOptimizationIgnored
        )

        applyAppFullscreen(activity)
        activity.setContent {
            WinZTheme {
                OnboardingFlow(
                    activity,
                    ready,
                    progress,
                    bundledInstalled,
                    bundledInUse,
                    components,
                    installing,
                    installLabel,
                    installProgress,
                    containerPreparing,
                    containerReady,
                    storageGranted,
                    notificationsGranted,
                    batteryOptimizationIgnored,
                    componentManagerMode,
                    callbacks
                )
            }
        }
        return controller
    }
}

private enum class OnboardingPage { Init, Welcome, Theme, Components, Runtime, Access }

private fun prepareInitialContainer(
    activity: ComponentActivity,
    runtimeIdentifier: String,
    detectedGpu: OnboardingGpuStatus?,
    preparing: MutableState<Boolean>,
    ready: MutableState<Boolean>,
    onGpuResolved: (OnboardingGpuStatus) -> Unit = {}
) {
    if (preparing.value || ready.value || runtimeIdentifier.isBlank()) return

    val manager = ContainerManager(activity)
    if (manager.containers.isNotEmpty()) {
        ready.value = true
        return
    }

    val contents = ContentsManager(activity).apply { syncContents() }
    val wineInfo = WineInfo.fromIdentifier(activity, contents, runtimeIdentifier)
    if (wineInfo.path.isNullOrBlank()) {
        Toast.makeText(activity, uiStr(R.string.ui_the_selected_wine_proton_layer_is_no_longer_installed), Toast.LENGTH_LONG).show()
        return
    }

    preparing.value = true
    ready.value = false
    activity.lifecycleScope.launch {
        try {
            val gpuStatus = withContext(Dispatchers.IO) {
                if (detectedGpu != null && detectedGpu.turnipSupported) {
                    detectedGpu
                } else {
                    detectOnboardingGpuStatus(activity)
                }
            }
            onGpuResolved(gpuStatus)
            val graphicsConfig = OnboardingComposeHost.buildGraphicsDriverConfig(gpuStatus.driverVersion)
            val dxwrapperConfig = defaultNewContainerDxWrapperConfig(
                baseConfig = Container.DEFAULT_DXWRAPPERCONFIG,
                defaultFrameRate = Container.DEFAULT_FRAME_RATE,
                dxvkVersionOverride = gpuStatus.dxvkVersion
            )
            val data = JSONObject().apply {
                put("name", "Container-${manager.nextContainerId}")
                put("screenSize", Container.DEFAULT_SCREEN_SIZE)
                put("envVars", cleanContainerEnvironment(Container.DEFAULT_ENV_VARS))
                put("cpuListWoW64", Container.getFallbackCPUListWoW64())
                put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER)
                put("graphicsDriverConfig", graphicsConfig)
                put("rendererNative", false)
                put("rendererPresentMode", "fifo")
                put("dxwrapper", Container.DEFAULT_DXWRAPPER)
                put("dxwrapperConfig", dxwrapperConfig)
                put("audioDriver", Container.DEFAULT_AUDIO_DRIVER)
                put("emulator", if (wineInfo.isArm64EC) "FEXCore" else "Box64")
                put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
                put("drives", Container.DEFAULT_DRIVES)
                put("box64Version", if (wineInfo.isArm64EC) DefaultVersion.WOWBOX64 else DefaultVersion.BOX64)
                put("box64Preset", Box64Preset.COMPATIBILITY)
                put("fexcoreVersion", DefaultVersion.FEXCORE)
                put("fexcorePreset", FEXCorePreset.INTERMEDIATE)
                put("wineVersion", runtimeIdentifier)
                val sysLocale = java.util.Locale.getDefault()
                if (sysLocale.language.equals("zh", ignoreCase = true)) {
                    put("lc_all", if (sysLocale.country.equals("TW", true) || sysLocale.country.equals("HK", true)) "zh_TW.UTF-8" else "zh_CN.UTF-8")
                }
                put("extraData", JSONObject()
                    .put("simTouchScreen", "1")
                    .put("softwareDecoding", "1")
                    .put("openGlDefaultInitialized", "1"))
            }

            manager.createContainerAsync(data, contents) { created ->
                preparing.value = false
                if (created == null) {
                    ready.value = false
                    Toast.makeText(activity, uiStr(R.string.ui_unable_to_create_the_first_container), Toast.LENGTH_LONG).show()
                } else {
                    ready.value = true
                }
            }
        } catch (_: Exception) {
            preparing.value = false
            ready.value = false
            Toast.makeText(activity, uiStr(R.string.ui_unable_to_prepare_the_first_container), Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun OnboardingGpuProbingBanner(
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 18.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = RoundedCornerShape(if (tokens.isProTitanium) 9.dp else 10.dp),
                color = tokens.iconBadgeIdleBg,
                border = BorderStroke(0.5.dp, tokens.cardBorderColor)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = uiStr(R.string.prism_onboarding_gpu_probing_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = uiStr(R.string.prism_onboarding_gpu_probing_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun OnboardingGpuStatusBanner(
    status: OnboardingGpuStatus,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val cardBorder = when {
        tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        status.turnipSupported -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f))
        else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val pillBg = when {
        tokens.isProTitanium -> tokens.segmentedTrackColor
        status.turnipSupported -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val pillTextColor = when {
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
        status.turnipSupported -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 18.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = cardBorder,
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AtelierIconBadge(
                icon = if (status.turnipSupported) Icons.Outlined.Memory else Icons.Outlined.VerifiedUser,
                active = status.turnipSupported,
                size = 36.dp
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = uiStr(R.string.prism_onboarding_gpu_card_title, status.renderer),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    border = if (tokens.isProTitanium) BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor) else null,
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (status.turnipSupported) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(tokens.statusGreen)
                            )
                        }
                        Text(
                            text = if (status.turnipSupported) {
                                uiStr(R.string.prism_onboarding_gpu_turnip_badge, status.driverVersion, status.dxvkVersion)
                            } else {
                                uiStr(R.string.prism_onboarding_gpu_fallback_badge, status.dxvkVersion)
                            },
                            style = WinlatorTechnicalStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = pillTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = if (status.turnipSupported) {
                        uiStr(R.string.prism_onboarding_gpu_turnip_note)
                    } else {
                        uiStr(R.string.prism_onboarding_gpu_fallback_note)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OnboardingFlow(
    activity: ComponentActivity,
    ready: State<Boolean>,
    progress: State<Int>,
    bundledInstalled: State<Boolean>,
    bundledInUse: State<Boolean>,
    components: State<List<OnboardingComponent>>,
    installing: State<String?>,
    installingLabel: State<String?>,
    installingProgress: State<Int>,
    containerPreparing: MutableState<Boolean>,
    containerReady: MutableState<Boolean>,
    storageGranted: State<Boolean>,
    notificationsGranted: State<Boolean>,
    batteryOptimizationIgnored: State<Boolean>,
    managerMode: Boolean,
    cb: OnboardingCallbacks
) {
    var page by rememberSaveable(managerMode) {
        mutableStateOf(if (managerMode) OnboardingPage.Components else OnboardingPage.Init)
    }

    var resolvedGpuOverride by remember { mutableStateOf<OnboardingGpuStatus?>(null) }
    val probedGpuStatus by produceState<OnboardingGpuStatus?>(
        initialValue = null,
        key1 = activity,
        key2 = ready.value
    ) {
        val probed = withContext(Dispatchers.IO) { detectOnboardingGpuStatus(activity) }
        // Avoid flashing a false "Turnip unsupported" warning while core extraction is still running.
        if (shouldPublishOnboardingGpuStatus(probed, coreReady = ready.value, managerMode = managerMode)) {
            value = probed
        }
    }
    val gpuStatus = resolvedGpuOverride ?: probedGpuStatus

    val hasInstalledRuntime = bundledInstalled.value || components.value.any {
        it.installed && (it.type == "Wine" || it.type == "Proton") && !it.runtimeIdentifier.isNullOrBlank()
    }

    LaunchedEffect(containerReady.value, page) {
        if (!managerMode && page == OnboardingPage.Runtime && containerReady.value) {
            page = OnboardingPage.Access
        }
    }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (initialState == OnboardingPage.Init) {
                (fadeIn(WinZMotion.enter(300)) + scaleIn(WinZMotion.springSmooth(), initialScale = 0.96f))
                    .togetherWith(fadeOut(WinZMotion.exit(200)) + scaleOut(WinZMotion.exit(220), targetScale = 1.03f))
            } else {
                val forward = targetState.ordinal >= initialState.ordinal
                val inX: (Int) -> Int = { if (forward) it / 8 else -it / 10 }
                val outX: (Int) -> Int = { if (forward) -it / 12 else it / 8 }
                (fadeIn(WinZMotion.enter(240)) + slideInHorizontally(WinZMotion.springOffset(), inX))
                    .togetherWith(fadeOut(WinZMotion.exit(170)) + slideOutHorizontally(WinZMotion.exit(200), outX))
            }
        },
        label = "onboardingStepTransition"
    ) { activePage ->
    when (activePage) {
        OnboardingPage.Init -> PrismFirstLaunchInitScreen(
            ready = ready,
            progress = progress,
            onContinue = { page = OnboardingPage.Theme }
        )

        OnboardingPage.Welcome -> ClassicWinlatorWelcome(
            ready = ready,
            progress = progress,
            start = { page = OnboardingPage.Theme },
            skip = { page = OnboardingPage.Runtime },
            retry = { cb.onRetryCore() },
            gpuStatus = gpuStatus
        )

        OnboardingPage.Theme -> OnboardingThemeScreen(
            gpuStatus = gpuStatus,
            onContinue = { page = OnboardingPage.Components }
        )

        OnboardingPage.Components -> OnboardingComponentsScreen(
            ready = ready,
            progress = progress,
            bundledInstalled = bundledInstalled,
            bundledInUse = bundledInUse,
            all = components.value,
            installing = installing.value,
            installingLabel = installingLabel.value,
            installingProgress = installingProgress.value,
            managerMode = managerMode,
            gpuStatus = gpuStatus,
            onBack = {
                if (managerMode) cb.onCloseComponents()
                else page = OnboardingPage.Theme
            },
            onContinue = {
                if (managerMode) cb.onCloseComponents()
                else if (ready.value && hasInstalledRuntime) page = OnboardingPage.Runtime
            },
            cb = cb
        )

        OnboardingPage.Runtime -> Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
        ) {
            val runtimeGpuStatus = gpuStatus
            if (runtimeGpuStatus != null) {
                OnboardingGpuStatusBanner(
                    status = runtimeGpuStatus,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)
                )
            } else {
                OnboardingGpuProbingBanner(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                OnboardingRuntimeSelectionScreen(
                    components = components.value,
                    bundledInstalled = bundledInstalled.value,
                    preparing = containerPreparing.value,
                    onBack = { page = OnboardingPage.Components },
                    onContinue = { runtime ->
                        if (ready.value && hasInstalledRuntime && !containerPreparing.value) {
                            cb.onRuntimeSelected(runtime)
                            prepareInitialContainer(
                                activity = activity,
                                runtimeIdentifier = runtime,
                                detectedGpu = gpuStatus,
                                preparing = containerPreparing,
                                ready = containerReady,
                                onGpuResolved = { resolved -> resolvedGpuOverride = resolved }
                            )
                        }
                    }
                )
            }
        }

        OnboardingPage.Access -> OnboardingAccessScreen(
            gpuStatus = gpuStatus,
            storageGranted = storageGranted.value,
            notificationsGranted = notificationsGranted.value,
            batteryOptimizationIgnored = batteryOptimizationIgnored.value,
            onRequestNotifications = { cb.onRequestNotificationPermission() },
            onRequestBatteryOptimization = { cb.onRequestBatteryOptimization() },
            back = { page = OnboardingPage.Runtime },
            next = { cb.onRequestPermissions() }
        )
    }
    }
}
