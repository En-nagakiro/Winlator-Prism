package com.winlator.cmod.ui.settings

import com.winlator.cmod.ui.uiOptionLabel
import com.winlator.cmod.ui.uiStr
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.KeyboardType
import com.winlator.cmod.ui.AtelierSilkSegmentedPills
import com.winlator.cmod.ui.AtelierSwitch
import com.winlator.cmod.ui.theme.tabularNumbers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.winlator.cmod.R
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentVersionOrder
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.contents.RemoteDriverCatalog
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.PrismRetiredComponents
import com.winlator.cmod.core.ProtonPackageManager
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.core.WineRuntimeGuard
import com.winlator.cmod.core.WineThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

internal data class VersionCatalog(val all: List<String>, val installed: Set<String>)

/** Presentation order only; preserve component IDs, availability and the VKD3D off option. */
internal fun orderSettingsVersions(
    type: ContentProfile.ContentType,
    versions: Collection<String>,
    installed: Set<String>
): List<String> = versions.sortedWith { left, right ->
    val leftNone = type == ContentProfile.ContentType.CONTENT_TYPE_VKD3D && left.equals("None", true)
    val rightNone = type == ContentProfile.ContentType.CONTENT_TYPE_VKD3D && right.equals("None", true)
    val noneOrder = rightNone.compareTo(leftNone)
    if (noneOrder != 0) noneOrder
    else {
        val leftInstalled = installed.any { it.equals(left, ignoreCase = true) }
        val rightInstalled = installed.any { it.equals(right, ignoreCase = true) }
        val installedOrder = rightInstalled.compareTo(leftInstalled)
        if (installedOrder != 0) installedOrder
        else ContentVersionOrder.compare(type.toString(), right, type.toString(), left)
    }
}

internal data class DriverOption(
    val id: String,
    val label: String,
    val installed: Boolean,
    val remoteUrl: String? = null
)
internal data class WineRuntimeOption(
    val id: String,
    val label: String,
    val type: String,
    val version: String,
    val installed: Boolean
)
internal data class SettingsCatalog(
    val dxvk: VersionCatalog,
    val vkd3d: VersionCatalog,
    val fex: VersionCatalog,
    val box: VersionCatalog,
    val wow: VersionCatalog,
    val drivers: List<DriverOption>,
    val rendererDrivers: Map<String, String>
)

private const val REMOTE_CONTENTS_CACHE_FILE = "prism-remote-contents-cache.json"
private const val REMOTE_CONTENTS_TTL_MS = 10L * 60L * 1000L

private object RemoteContentsCache {
    data class Snapshot(val url: String, val timestampMs: Long, val payload: String)

    @Volatile private var memory: Snapshot? = null

    fun readCached(context: Context, expectedUrl: String): Snapshot? {
        val current = memory
        if (current != null && current.url == expectedUrl) {
            return current
        }
        return runCatching {
            val file = File(context.cacheDir, REMOTE_CONTENTS_CACHE_FILE)
            if (!file.isFile) return null
            val raw = FileUtils.readString(file) ?: return null
            val obj = JSONObject(raw)
            if (obj.optString("url") != expectedUrl) return null
            val json = obj.optString("payload", "")
            if (!isValidRemoteContentsJson(json)) return null
            val ts = obj.optLong("timestamp", 0L)
            Snapshot(expectedUrl, ts, json).also { memory = it }
        }.getOrNull()
    }

    fun write(context: Context, targetUrl: String, json: String, nowMs: Long = System.currentTimeMillis()) {
        if (!isValidRemoteContentsJson(json)) return
        memory = Snapshot(targetUrl, nowMs, json)
        runCatching {
            val obj = JSONObject()
                .put("url", targetUrl)
                .put("timestamp", nowMs)
                .put("payload", json)
            FileUtils.writeString(File(context.cacheDir, REMOTE_CONTENTS_CACHE_FILE), obj.toString())
        }
    }

    fun clear(context: Context? = null) {
        memory = null
        context?.let { File(it.cacheDir, REMOTE_CONTENTS_CACHE_FILE).delete() }
    }
}

internal fun isValidRemoteContentsJson(raw: String?): Boolean {
    if (raw.isNullOrBlank()) return false
    return runCatching { org.json.JSONArray(raw).length() > 0 }.getOrDefault(false)
}

private fun configuredRemoteContentsUrl(context: Context): String {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    return prefs.getString("downloadable_contents_url", ContentsManager.REMOTE_PROFILES)
        ?: ContentsManager.REMOTE_PROFILES
}

private fun applyCachedRemoteContents(context: Context, manager: ContentsManager): Boolean {
    val url = configuredRemoteContentsUrl(context)
    val cached = RemoteContentsCache.readCached(context, url)
    if (cached != null) {
        runCatching { manager.setRemoteProfiles(cached.payload) }
        return true
    }
    manager.syncContents()
    return false
}

private suspend fun syncRemoteContents(
    context: Context,
    manager: ContentsManager,
    forceRefresh: Boolean = false
) {
    withContext(Dispatchers.IO) {
        runCatching {
            val url = configuredRemoteContentsUrl(context)
            val now = System.currentTimeMillis()
            val cached = RemoteContentsCache.readCached(context, url)
            if (!forceRefresh && cached != null && (now - cached.timestampMs) < REMOTE_CONTENTS_TTL_MS) {
                manager.setRemoteProfiles(cached.payload)
                return@runCatching
            }
            val downloaded = com.winlator.cmod.core.GitHubMirrorManager.downloadStringWithFallback(
                originalUrl = url,
                stallTimeoutMs = 4_000L,
                connectTimeoutMs = 3_000
            )
            if (isValidRemoteContentsJson(downloaded)) {
                RemoteContentsCache.write(context, url, downloaded!!, now)
                manager.setRemoteProfiles(downloaded)
            } else if (cached != null) {
                manager.setRemoteProfiles(cached.payload)
            } else {
                manager.syncContents()
            }
        }.onFailure {
            runCatching { manager.syncContents() }
        }
    }
}

internal fun buildLocalWineRuntimeOptions(context: Context): List<WineRuntimeOption> {
    val manager = ContentsManager(context)
    applyCachedRemoteContents(context, manager)
    return buildWineRuntimeOptionsFromManager(context, manager)
}

internal suspend fun loadWineRuntimeOptions(context: Context): List<WineRuntimeOption> = withContext(Dispatchers.IO) {
    val manager = ContentsManager(context)
    syncRemoteContents(context, manager)
    buildWineRuntimeOptionsFromManager(context, manager)
}

private fun buildWineRuntimeOptionsFromManager(
    context: Context,
    manager: ContentsManager
): List<WineRuntimeOption> {
    val out = LinkedHashMap<String, WineRuntimeOption>()

    listOf(
        ContentProfile.ContentType.CONTENT_TYPE_WINE,
        ContentProfile.ContentType.CONTENT_TYPE_PROTON
    ).forEach { type ->
        manager.getProfiles(type).orEmpty().forEach { profile ->
            val id = ContentsManager.getEntryName(profile)
            out[id] = WineRuntimeOption(
                id = id,
                label = profile.verName,
                type = type.toString(),
                version = profile.verName,
                installed = profile.remoteUrl == null
            )
        }
    }

    ProtonPackageManager.getPackages().forEach { packageInfo ->
        val installed = ProtonPackageManager.isInstalled(context, packageInfo.identifier)
        val existing = out[packageInfo.identifier]
        if (existing?.installed != true) {
            out[packageInfo.identifier] = WineRuntimeOption(
                id = packageInfo.identifier,
                label = packageInfo.title,
                type = ContentProfile.ContentType.CONTENT_TYPE_PROTON.toString(),
                version = packageInfo.title,
                installed = installed
            )
        }
    }

    val mainId = WineInfo.MAIN_WINE_VERSION.identifier()
    if (WineRuntimeGuard.isBundledMainInstalled(context) && out[mainId] == null) {
        out[mainId] = WineRuntimeOption(
            id = mainId,
            label = ProtonPackageManager.getPackage(mainId)?.title ?: mainId,
            type = ContentProfile.ContentType.CONTENT_TYPE_PROTON.toString(),
            version = WineInfo.MAIN_WINE_VERSION.fullVersion(),
            installed = true
        )
    }

    return out.values.sortedWith(
        compareByDescending<WineRuntimeOption> { it.id == WineInfo.MAIN_WINE_VERSION.identifier() }
            .thenByDescending { it.installed }
            .thenBy { it.type.lowercase() }
            .thenBy { it.label.lowercase() }
    )
}

internal suspend fun installWineRuntimeComponent(context: Context, option: WineRuntimeOption): String? {
    if (option.installed) return option.id

    ProtonPackageManager.getPackage(option.id)?.let { packageInfo ->
        val archive = File(context.cacheDir, "winz-${System.nanoTime()}-${packageInfo.fileName}")
        val installed = withContext(Dispatchers.IO) {
            try {
                ProtonPackageManager.downloadPackage(packageInfo, archive) { _ -> } &&
                    ProtonPackageManager.installPackage(context, packageInfo.identifier, archive)
            } finally {
                archive.delete()
            }
        }
        return packageInfo.identifier.takeIf {
            installed && ProtonPackageManager.isInstalled(context, packageInfo.identifier)
        }
    }

    val installedName = installRuntimeComponent(context, option.type, option.version) ?: return null
    val manager = ContentsManager(context)
    manager.syncContents()
    val type = ContentProfile.ContentType.getTypeByName(option.type) ?: return null
    return manager.getInstalledProfiles(type)
        .filter { it.verName == installedName }
        .maxByOrNull { it.verCode }
        ?.let { ContentsManager.getEntryName(it) }
}

private fun buildSettingsCatalogFromManager(
    context: Context,
    manager: ContentsManager,
    remoteDrivers: List<RemoteDriverCatalog.Entry>,
    arm64: Boolean,
    selectedDxvk: String = "",
    selectedVkd3d: String = "",
    selectedFex: String = "",
    selectedBox: String = "",
    selectedDriver: String = ""
): SettingsCatalog {
    fun versions(
        type: ContentProfile.ContentType,
        bundled: Iterable<String>,
        selected: String,
        filterArm: Boolean = true
    ): VersionCatalog {
        val allowed: (String) -> Boolean = { value ->
            !filterArm || arm64 || !value.contains("arm64ec", ignoreCase = true)
        }
        val isRetired: (String) -> Boolean = { value ->
            when (type) {
                ContentProfile.ContentType.CONTENT_TYPE_DXVK -> PrismRetiredComponents.isRetiredDxvkVersion(value)
                ContentProfile.ContentType.CONTENT_TYPE_VKD3D -> PrismRetiredComponents.isRetiredVkd3dVersion(value)
                else -> false
            }
        }
        val installed = linkedSetOf<String>()
        bundled.filter { it.isNotBlank() && allowed(it) }.forEach(installed::add)
        runCatching { manager.getInstalledProfiles(type) }.getOrNull().orEmpty()
            .map { it.verName }.filter(allowed).forEach(installed::add)

        val all = linkedSetOf<String>()
        bundled.filter { it.isNotBlank() && allowed(it) }.forEach(all::add)
        runCatching { manager.getProfiles(type) }.getOrNull().orEmpty().forEach { profile ->
            val name = profile.verName
            if (name.isNullOrBlank() || !allowed(name)) return@forEach
            val retired = isRetired(name)
            // Keep locally installed retired components visible, but never offer retired remote downloads.
            if (retired && profile.remoteUrl != null) return@forEach
            all.add(name)
        }
        if (selected.isNotBlank() && allowed(selected) &&
            (!isRetired(selected) || installed.any { it.equals(selected, ignoreCase = true) })
        ) {
            all.add(selected)
        }
        return VersionCatalog(orderSettingsVersions(type, all, installed), installed)
    }

    val adreno = AdrenotoolsManager(context)
    val rendererDrivers = linkedMapOf("system" to "System")
    val driverOptions = linkedMapOf<String, DriverOption>()

    context.resources.getStringArray(R.array.wrapper_graphics_driver_version_entries).forEach { version ->
        if (version.equals("System", ignoreCase = true) || GPUInformation.isDriverSupported(version, context)) {
            driverOptions[version.lowercase()] = DriverOption(version, version, true)
        }
    }
    val installedDriverIds = linkedSetOf<String>()
    val installedDriverKeys = linkedSetOf<String>()
    runCatching { adreno.enumerateRendererDrivers() }.getOrNull().orEmpty().forEach { id ->
        val name = adreno.getDriverName(id)
        val version = adreno.getDriverVersion(id)
        val label = listOf(name, version)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { id }
        rendererDrivers[id] = label
        driverOptions[id.lowercase()] = DriverOption(id, label, true)
        installedDriverIds.add(id)
        installedDriverKeys.add(ContentsManager.normalizeDriverMatchKey(id))
        installedDriverKeys.add(ContentsManager.normalizeDriverMatchKey(name))
        installedDriverKeys.add(ContentsManager.normalizeDriverMatchKey(label))
    }
    manager.pruneStaleRecordedDrivers(installedDriverIds)
    remoteDrivers.forEach { remote ->
        val recordedId = manager.getRecordedDriverForRemoteUrl(remote.url)
        val remoteKey = ContentsManager.normalizeDriverMatchKey(remote.name)
        val alreadyInstalled = (recordedId != null && recordedId in installedDriverIds) ||
            (remoteKey.isNotEmpty() && remoteKey in installedDriverKeys) ||
            driverOptions.values.any {
                it.id.equals(remote.name, ignoreCase = true) || it.label.equals(remote.name, ignoreCase = true)
            }
        if (!alreadyInstalled) {
            driverOptions["remote:${remote.name}:${remote.url}"] =
                DriverOption(remote.name, remote.name, false, remote.url)
        }
    }
    if (selectedDriver.isNotBlank() && driverOptions.values.none { it.id.equals(selectedDriver, ignoreCase = true) }) {
        driverOptions["selected:${selectedDriver.lowercase()}"] = DriverOption(selectedDriver, selectedDriver, true)
    }

    return SettingsCatalog(
        dxvk = versions(
            ContentProfile.ContentType.CONTENT_TYPE_DXVK,
            context.resources.getStringArray(R.array.dxvk_version_entries).toList(),
            selectedDxvk
        ),
        vkd3d = versions(
            ContentProfile.ContentType.CONTENT_TYPE_VKD3D,
            context.resources.getStringArray(R.array.vkd3d_version_entries).toList(),
            selectedVkd3d
        ),
        fex = versions(
            ContentProfile.ContentType.CONTENT_TYPE_FEXCORE,
            listOf(DefaultVersion.FEXCORE), selectedFex, false
        ),
        box = versions(
            ContentProfile.ContentType.CONTENT_TYPE_BOX64,
            listOf(DefaultVersion.BOX64), selectedBox, false
        ),
        wow = versions(
            ContentProfile.ContentType.CONTENT_TYPE_WOWBOX64,
            listOf(DefaultVersion.WOWBOX64), selectedBox, false
        ),
        drivers = driverOptions.values.toList(),
        rendererDrivers = rendererDrivers
    )
}

internal fun buildLocalSettingsCatalog(
    context: Context,
    arm64: Boolean,
    selectedDxvk: String = "",
    selectedVkd3d: String = "",
    selectedFex: String = "",
    selectedBox: String = "",
    selectedDriver: String = ""
): SettingsCatalog {
    val manager = ContentsManager(context)
    applyCachedRemoteContents(context, manager)
    val cachedDrivers = runCatching { RemoteDriverCatalog.loadCached(context) }.getOrDefault(emptyList())
    return buildSettingsCatalogFromManager(
        context = context,
        manager = manager,
        remoteDrivers = cachedDrivers,
        arm64 = arm64,
        selectedDxvk = selectedDxvk,
        selectedVkd3d = selectedVkd3d,
        selectedFex = selectedFex,
        selectedBox = selectedBox,
        selectedDriver = selectedDriver
    )
}

internal fun SettingsCatalog.withSelectedValues(
    selectedDxvk: String = "",
    selectedVkd3d: String = "",
    selectedFex: String = "",
    selectedBox: String = "",
    selectedDriver: String = ""
): SettingsCatalog {
    fun ensureSelected(type: ContentProfile.ContentType, catalog: VersionCatalog, selected: String): VersionCatalog {
        if (selected.isBlank() || catalog.all.any { it.equals(selected, ignoreCase = true) }) return catalog
        val retired = when (type) {
            ContentProfile.ContentType.CONTENT_TYPE_DXVK -> PrismRetiredComponents.isRetiredDxvkVersion(selected)
            ContentProfile.ContentType.CONTENT_TYPE_VKD3D -> PrismRetiredComponents.isRetiredVkd3dVersion(selected)
            else -> false
        }
        if (retired && catalog.installed.none { it.equals(selected, ignoreCase = true) }) return catalog
        val merged = linkedSetOf<String>().apply {
            addAll(catalog.all)
            add(selected)
        }
        return VersionCatalog(orderSettingsVersions(type, merged, catalog.installed), catalog.installed)
    }
    val nextDrivers = if (selectedDriver.isBlank() || drivers.any { it.id.equals(selectedDriver, ignoreCase = true) }) {
        drivers
    } else {
        drivers + DriverOption(selectedDriver, selectedDriver, true)
    }
    return copy(
        dxvk = ensureSelected(ContentProfile.ContentType.CONTENT_TYPE_DXVK, dxvk, selectedDxvk),
        vkd3d = ensureSelected(ContentProfile.ContentType.CONTENT_TYPE_VKD3D, vkd3d, selectedVkd3d),
        fex = ensureSelected(ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, fex, selectedFex),
        box = ensureSelected(ContentProfile.ContentType.CONTENT_TYPE_BOX64, box, selectedBox),
        wow = ensureSelected(ContentProfile.ContentType.CONTENT_TYPE_WOWBOX64, wow, selectedBox),
        drivers = nextDrivers
    )
}

internal suspend fun loadSettingsCatalog(
    context: Context,
    arm64: Boolean,
    selectedDxvk: String = "",
    selectedVkd3d: String = "",
    selectedFex: String = "",
    selectedBox: String = "",
    selectedDriver: String = ""
): SettingsCatalog = withContext(Dispatchers.IO) {
    val manager = ContentsManager(context)
    val remoteDrivers = coroutineScope {
        val contentsJob = async { syncRemoteContents(context, manager) }
        val driversJob = async { runCatching { RemoteDriverCatalog.load(context) }.getOrDefault(emptyList()) }
        contentsJob.await()
        driversJob.await()
    }
    buildSettingsCatalogFromManager(
        context = context,
        manager = manager,
        remoteDrivers = remoteDrivers,
        arm64 = arm64,
        selectedDxvk = selectedDxvk,
        selectedVkd3d = selectedVkd3d,
        selectedFex = selectedFex,
        selectedBox = selectedBox,
        selectedDriver = selectedDriver
    )
}

internal suspend fun installRuntimeComponent(
    context: Context,
    typeName: String,
    version: String
): String? {
    val manager = ContentsManager(context)
    val profile = withContext(Dispatchers.IO) {
        try {
            syncRemoteContents(context, manager)
            val type = ContentProfile.ContentType.getTypeByName(typeName) ?: return@withContext null
            if (type == ContentProfile.ContentType.CONTENT_TYPE_DXVK && PrismRetiredComponents.isRetiredDxvkVersion(version)) {
                return@withContext null
            }
            if (type == ContentProfile.ContentType.CONTENT_TYPE_VKD3D && PrismRetiredComponents.isRetiredVkd3dVersion(version)) {
                return@withContext null
            }
            manager.getProfiles(type).orEmpty().firstOrNull {
                it.verName == version && it.remoteUrl != null
            }
        } catch (_: Exception) {
            null
        }
    } ?: return null

    val archive = File(context.cacheDir, "winz-${System.nanoTime()}")
    val downloaded = withContext(Dispatchers.IO) {
        try {
            com.winlator.cmod.core.GitHubMirrorManager.executeWithFallback(OkHttpClient(), profile.remoteUrl).use { response ->
                if (!response.isSuccessful || response.body == null) {
                    false
                } else {
                    response.body!!.byteStream().use { input ->
                        FileOutputStream(archive).use { output -> input.copyTo(output, 64 * 1024) }
                    }
                    true
                }
            }
        } catch (_: Exception) {
            false
        }
    }
    if (!downloaded) return null

    val result = suspendCoroutine<String?> { continuation ->
        manager.extraContentFile(Uri.fromFile(archive), object : ContentsManager.OnInstallFinishedCallback {
            override fun onFailed(reason: ContentsManager.InstallFailedReason, error: Exception) {
                continuation.resume(null)
            }

            override fun onSucceed(extracted: ContentProfile) {
                manager.finishInstallContent(extracted, object : ContentsManager.OnInstallFinishedCallback {
                    override fun onFailed(reason: ContentsManager.InstallFailedReason, error: Exception) {
                        if (reason == ContentsManager.InstallFailedReason.ERROR_EXIST) {
                            manager.recordRemoteInstall(profile.remoteUrl, extracted)
                            continuation.resume(extracted.verName.ifBlank { profile.verName })
                        } else {
                            continuation.resume(null)
                        }
                    }

                    override fun onSucceed(installed: ContentProfile) {
                        manager.recordRemoteInstall(profile.remoteUrl, installed)
                        continuation.resume(installed.verName)
                    }
                })
            }
        })
    }
    archive.delete()
    ContentsManager.cleanTmpDir(context)
    manager.syncContents()
    return result
}

internal suspend fun installAdrenoDriver(context: Context, option: DriverOption): String? =
    withContext(Dispatchers.IO) {
        if (option.remoteUrl != null) {
            RemoteDriverCatalog.install(context, option.remoteUrl).takeIf { it.isNotBlank() }?.also { installed ->
                ContentsManager(context).recordRemoteDriverInstall(option.remoteUrl, installed)
            }
        } else {
            option.id.takeIf { option.installed }
        }
    }

internal fun readConfig(config: String?, key: String, separator: Char): String {
    config.orEmpty().split(separator).forEach { token ->
        val index = token.indexOf('=')
        if (index > 0 && token.substring(0, index).trim() == key) {
            return token.substring(index + 1).trim()
        }
    }
    return ""
}

internal fun writeConfig(config: String?, key: String, value: String, separator: Char): String {
    val out = ArrayList<String>()
    var found = false
    config.orEmpty().split(separator).filter { it.isNotBlank() }.forEach { token ->
        val index = token.indexOf('=')
        if (index > 0 && token.substring(0, index).trim() == key) {
            out += "$key=$value"
            found = true
        } else {
            out += token.trim()
        }
    }
    if (!found) out += "$key=$value"
    return out.joinToString(separator.toString())
}

internal fun normalizeResolution(value: String): String =
    value.replace(Regex("\\s*\\(.*\\)$"), "").trim()

private fun settingDisplayLabel(value: String): String =
    if (value == "Lanczos 2 (16-tap)") "Lanczos 2" else uiOptionLabel(value)

private fun settingFieldLabel(label: String): String = when (label) {
    uiStr(R.string.graphics_driver) -> uiStr(R.string.ui_opengl_driver)
    uiStr(R.string.ui_driver_version) -> uiStr(R.string.ui_vulkan_driver)
    else -> label
}

private fun settingChoiceEntries(label: String, entries: List<String>): List<String> =
    if (label == uiStr(R.string.graphics_driver)) listOf("Zink", "Freedreno") else entries
private fun settingChoiceSelected(label: String, selected: String): String =
    if (label == uiStr(R.string.graphics_driver) && selected.equals("wrapper", ignoreCase = true)) "Zink" else selected

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column { content() }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    )
}

@Composable
internal fun SettingHintCaption(hint: String?, modifier: Modifier = Modifier) {
    if (!hint.isNullOrBlank()) {
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.84f),
            modifier = modifier
        )
    }
}

internal fun resolveFrameRatePresetMode(raw: String): String {
    val digits = raw.trim().filter(Char::isDigit)
    val parsed = digits.toIntOrNull() ?: 0
    return when {
        parsed <= 0 -> "0"
        parsed == 30 -> "30"
        parsed == 60 -> "60"
        else -> "custom"
    }
}

internal fun sanitizeCustomFrameRateInput(raw: String): String =
    raw.filter(Char::isDigit).take(4)

internal fun normalizedFrameRateValue(draft: String): String {
    val parsed = draft.trim().filter(Char::isDigit).toIntOrNull() ?: 0
    return if (parsed <= 0) "0" else parsed.toString()
}

internal data class FrameRateUiState(
    val customOpen: Boolean,
    val customDraft: String,
    val lastEmitted: String
)

internal fun initialFrameRateUiState(currentFrameRate: String): FrameRateUiState {
    val norm = normalizedFrameRateValue(currentFrameRate)
    return FrameRateUiState(
        customOpen = resolveFrameRatePresetMode(norm) == "custom",
        customDraft = if (norm == "0") "" else norm,
        lastEmitted = norm
    )
}

internal fun reconcileFrameRateExternalUpdate(
    state: FrameRateUiState,
    incomingFrameRate: String
): FrameRateUiState {
    val norm = normalizedFrameRateValue(incomingFrameRate)
    // Self-emitted edits while typing in the custom field (e.g. clearing, typing "30"/"60")
    // must keep the field open and untouched.
    if (norm == state.lastEmitted) return state
    return FrameRateUiState(
        customOpen = resolveFrameRatePresetMode(norm) == "custom",
        customDraft = if (norm == "0") "" else norm,
        lastEmitted = norm
    )
}

@Composable
internal fun <T> PrismSegmentSelector(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    hint: String? = null,
    trailing: String? = null,
    onSelect: (T) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        AtelierSilkSegmentedPills(
            options = options,
            selected = selected,
            onSelect = onSelect
        )
        SettingHintCaption(hint)
    }
}

@Composable
internal fun PrismFrameRateSelector(
    currentFrameRate: String,
    hint: String? = null,
    onChanged: (String) -> Unit
) {
    val presetMode = resolveFrameRatePresetMode(currentFrameRate)
    var uiState by remember { mutableStateOf(initialFrameRateUiState(currentFrameRate)) }
    LaunchedEffect(currentFrameRate) {
        uiState = reconcileFrameRateExternalUpdate(uiState, currentFrameRate)
    }
    val selectedMode = if (uiState.customOpen) "custom" else presetMode
    val statusBadge = when (selectedMode) {
        "0" -> uiStr(R.string.prism_fps_cap_unlimited)
        "30" -> uiStr(R.string.prism_fps_value_fps, "30")
        "60" -> uiStr(R.string.prism_fps_value_fps, "60")
        else -> {
            val n = uiState.customDraft.toIntOrNull() ?: 0
            if (n > 0) uiStr(R.string.prism_fps_value_fps, n.toString())
            else uiStr(R.string.prism_fps_cap_unlimited)
        }
    }
    val options = listOf(
        "30" to uiStr(R.string.prism_fps_cap_30),
        "60" to uiStr(R.string.prism_fps_cap_60),
        "0" to uiStr(R.string.prism_fps_cap_unlimited),
        "custom" to uiStr(R.string.prism_fps_cap_custom)
    )

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                uiStr(R.string.prism_fps_cap_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                statusBadge,
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        AtelierSilkSegmentedPills(
            options = options,
            selected = selectedMode,
            onSelect = { picked ->
                if (picked == "custom") {
                    uiState = uiState.copy(customOpen = true)
                } else {
                    uiState = FrameRateUiState(
                        customOpen = false,
                        customDraft = if (picked == "0") "" else picked,
                        lastEmitted = picked
                    )
                    onChanged(picked)
                }
            }
        )
        if (uiState.customOpen) {
            OutlinedTextField(
                value = uiState.customDraft,
                onValueChange = { raw ->
                    val filtered = sanitizeCustomFrameRateInput(raw)
                    val norm = normalizedFrameRateValue(filtered)
                    uiState = FrameRateUiState(
                        customOpen = true,
                        customDraft = filtered,
                        lastEmitted = norm
                    )
                    onChanged(norm)
                },
                placeholder = { Text(uiStr(R.string.prism_fps_custom_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        SettingHintCaption(hint)
    }
}

@Composable
private fun WallpaperPreview() {
    val context = LocalContext.current
    val file = WineThemeManager.getUserWallpaperFile(context)
    val stamp = if (file.isFile) file.lastModified() else 0L
    val bitmap = remember(stamp) {
        if (file.isFile) BitmapFactory.decodeFile(file.path) else null
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = uiStr(R.string.ui_wallpaper_preview),
                modifier = Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Image(
                painter = painterResource(R.drawable.wallpaper),
                contentDescription = uiStr(R.string.ui_wallpaper_preview),
                modifier = Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
internal fun SettingChoice(
    label: String,
    selected: String,
    entries: List<String>,
    hint: String? = null,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val displayLabel = settingFieldLabel(label)
    val displaySelected = settingChoiceSelected(label, selected)
    val displayEntries = settingChoiceEntries(label, entries)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            Surface(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(displayLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            settingDisplayLabel(displaySelected),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SettingHintCaption(hint)
                    }
                    Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f))
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.widthIn(min = 220.dp, max = 420.dp).heightIn(max = 480.dp)
            ) {
                displayEntries.distinct().forEach { value ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                settingDisplayLabel(value),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (value == displaySelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (value == displaySelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = {
                            if (value == displaySelected) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            expanded = false
                            onSelected(value)
                        }
                    )
                }
            }
        }
        if (label == uiStr(R.string.ui_desktop_background) && selected.equals("Image", ignoreCase = true)) {
            WallpaperPreview()
        }
    }
}

internal fun isNonSystemRendererDriver(driverId: String?): Boolean =
    !driverId.isNullOrBlank() && !driverId.equals("system", ignoreCase = true)

@Composable
internal fun RendererDriverSettingRow(
    selectedId: String,
    rendererDrivers: Map<String, String>,
    onSelectedId: (String) -> Unit
) {
    SettingMappedChoice(
        label = uiStr(R.string.ui_renderer_driver),
        selectedId = selectedId,
        entries = rendererDrivers,
        hint = uiStr(R.string.prism_adv_hint_renderer_driver),
        onSelectedId = onSelectedId
    )
    if (isNonSystemRendererDriver(selectedId)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = uiStr(R.string.prism_adv_warn_renderer_driver_non_system),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = { onSelectedId("system") },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = uiStr(R.string.prism_adv_action_reset_system),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingMappedChoice(
    label: String,
    selectedId: String,
    entries: Map<String, String>,
    hint: String? = null,
    onSelectedId: (String) -> Unit
) {
    val shown = resolveMappedChoiceLabel(selectedId, entries)
    SettingChoice(label, shown, entries.values.toList(), hint = hint) { selectedLabel ->
        onSelectedId(entries.entries.firstOrNull { it.value == selectedLabel }?.key ?: selectedId)
    }
}

internal fun resolveMappedChoiceLabel(selectedId: String, entries: Map<String, String>): String {
    entries[selectedId]?.let { return it }
    val trimmed = selectedId.trim()
    entries.entries.firstOrNull { it.key.equals(trimmed, ignoreCase = true) }?.let { return it.value }
    return uiOptionLabel(trimmed)
}

@Composable
internal fun SettingWineRuntimeChoice(
    label: String,
    selectedId: String,
    options: List<WineRuntimeOption>,
    installing: Set<String>,
    onInstall: (WineRuntimeOption) -> Unit,
    hint: String? = null,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedOption = options.firstOrNull { it.id == selectedId }
    Box(Modifier.fillMaxWidth()) {
        Surface(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        selectedOption?.label ?: selectedId.ifBlank { uiStr(R.string.ui_choose_a_version) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SettingHintCaption(hint)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(min = 260.dp, max = 460.dp).heightIn(max = 500.dp)
        ) {
            options.forEach { option ->
                val busy = "wine:${option.id}" in installing
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (option.installed) 1f else .52f))
                            Text(
                                if (option.installed) option.type else if (busy) uiStr(R.string.ui_1_s_downloading, option.type) else uiStr(R.string.ui_1_s_download, option.type),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (option.installed && option.id == selectedId) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        if (option.installed) {
                            expanded = false
                            onSelected(option.id)
                        } else if (!busy) {
                            onInstall(option)
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun SettingInstallChoice(
    label: String,
    selected: String,
    catalog: VersionCatalog,
    installing: Set<String>,
    prefix: String,
    onInstall: (String) -> Unit,
    hint: String? = null,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Surface(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected.ifBlank { uiStr(R.string.ui_choose_a_version) }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    SettingHintCaption(hint)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(min = 240.dp, max = 440.dp).heightIn(max = 480.dp)
        ) {
            catalog.all.forEach { value ->
                val available = catalog.installed.any { it.equals(value, ignoreCase = true) } || value == selected
                val busy = "$prefix:$value" in installing
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(value, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (available) 1f else .52f))
                            if (!available) Text(if (busy) uiStr(R.string.ui_downloading) else uiStr(R.string.ui_download_2), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    trailingIcon = {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (value == selected) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        if (available) {
                            expanded = false
                            onSelected(value)
                        } else if (!busy) {
                            onInstall(value)
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun SettingDriverChoice(
    label: String,
    selected: String,
    options: List<DriverOption>,
    installing: Set<String>,
    onInstall: (DriverOption) -> Unit,
    hint: String? = null,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedOption = options.firstOrNull { it.id.equals(selected, ignoreCase = true) }
    Box(Modifier.fillMaxWidth()) {
        Surface(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(settingFieldLabel(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        selectedOption?.label ?: selected,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SettingHintCaption(hint)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(min = 260.dp, max = 460.dp).heightIn(max = 500.dp)
        ) {
            options.forEach { option ->
                val busy = "driver:${option.remoteUrl ?: option.id}" in installing
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (option.installed) 1f else .52f))
                            if (!option.installed) Text(if (busy) uiStr(R.string.ui_downloading) else uiStr(R.string.ui_download_2), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    trailingIcon = {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (option.installed && option.id.equals(selected, ignoreCase = true)) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        if (option.installed) {
                            expanded = false
                            onSelected(option.id)
                        } else if (!busy) {
                            onInstall(option)
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun SettingToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    hint: String? = null,
    onChanged: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChanged(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            SettingHintCaption(hint)
        }
        AtelierSwitch(checked = checked, onCheckedChange = onChanged, enabled = enabled)
    }
}

@Composable
internal fun SettingText(
    label: String,
    value: String,
    minLines: Int = 1,
    hint: String? = null,
    onChanged: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChanged,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            minLines = minLines,
            maxLines = if (minLines > 1) 5 else 1,
            shape = RoundedCornerShape(12.dp)
        )
        SettingHintCaption(hint, Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
internal fun CpuSelectorRow(
    title: String,
    selected: List<Boolean>,
    hint: String? = null,
    onToggle: (Int, Boolean) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(selected.indices.toList(), key = { it }) { index ->
                val isOn = selected[index]
                Surface(
                    onClick = { onToggle(index, !isOn) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    contentColor = if (isOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    border = BorderStroke(
                        0.75.dp,
                        if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Text(
                        uiStr(R.string.ui_cpu_1_s, index),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        fontWeight = if (isOn) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
        SettingHintCaption(hint)
    }
}
