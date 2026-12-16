package com.winlator.cmod.runtime

import com.winlator.cmod.core.PrismPaths
import java.io.File

/**
 * Declarative Wine `user.reg` mutation executed in a single batched open/close.
 */
sealed interface RegistryMutation {
    data class SetString(
        val key: String,
        val valueName: String,
        val value: String,
    ) : RegistryMutation

    data class RemoveValue(
        val key: String,
        val valueName: String,
    ) : RegistryMutation
}

/**
 * Declarative preload library staging step (copied atomically into imagefs lib dir).
 */
data class PreloadCopyTask(
    val source: File,
    val destination: File,
    val executableMode: Int = 493, // 0755
    val atomic: Boolean = true,
)

/**
 * Declarative emulator archive extraction plan (Box64 / WOWBox64 / FEXCore).
 */
data class RuntimeAssetOp(
    val kind: Kind,
    val version: String,
    val bundledAsset: String,
    val destination: File,
) {
    enum class Kind {
        BOX64,
        WOWBOX64,
        FEXCORE,
    }
}

/**
 * Snapshot of user-level launch preferences decoupled from Android SharedPreferences.
 */
data class LaunchPreferencesSnapshot(
    val enableBox64Logs: Boolean = false,
    val enableBox64BannerDebug: Boolean = false,
    val enableWineDebug: Boolean = false,
    val wineDebugChannels: String = PrismPaths.DEFAULT_WINE_DEBUG_CHANNELS,
    val shareAndroidClipboard: Boolean = true,
    val openWithAndroidBrowser: Boolean = false,
)

/**
 * Immutable environment snapshot supplied to [RuntimeLaunchSpecBuilder] so launch
 * assembly is 100% pure, deterministic, and JVM-testable with zero Android Context or I/O.
 */
data class LaunchEnvironmentSnapshot(
    val imageFsRoot: File,
    val winePath: File,
    val winePrefix: File,
    val nativeLibDir: File,
    val isArm64EC: Boolean,
    val isProton: Boolean,
    val isXrandrCapable: Boolean,
    val gpuRendererString: String? = null,
    val primaryDns: String = "8.8.4.4",
    val existingHostLibs: Set<String> = emptySet(),
    val subreaperExecutablePath: String? = null,
    val box64PresetEnv: Map<String, String> = emptyMap(),
    val fexcorePresetEnv: Map<String, String> = emptyMap(),
    val prefs: LaunchPreferencesSnapshot = LaunchPreferencesSnapshot(),
    val appLocale: String = "en_US",
    val wineCpuTopology: String = "",
    val compatEnvOverrides: Map<String, String> = emptyMap(),
    val guestCommandArgs: List<String> = emptyList(),
    val deviceManufacturer: String = "",
    val activeGraphicsDriverVersion: String = "",
    val needsTurnipSysmemOverride: Boolean? = null,
    val gstPluginScannerPath: String? = null,
    val gstRegistryPath: String? = null,
    val winedmoCompatible: Boolean = true,
)

/**
 * Complete, deterministic launch contract produced by [RuntimeLaunchSpecBuilder]
 * and executed by [SubreaperSessionLauncher].
 */
data class RuntimeLaunchSpec(
    val workingDir: File,
    val argv: List<String>,
    val subreaperPath: String?,
    val env: Map<String, String>,
    val registryOps: List<RegistryMutation>,
    val preloadStaging: List<PreloadCopyTask>,
    val runtimeArchives: List<RuntimeAssetOp>,
    val staleLockDir: File,
    val neutralEventFile: File,
    val userRegFile: File,
    val bindingPaths: List<String>,
)
