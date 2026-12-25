package com.winlator.cmod.ui.report

import android.content.Context
import android.net.Uri
import androidx.preference.PreferenceManager
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.contents.Downloader
import com.winlator.cmod.contents.RemoteDriverCatalog
import com.winlator.cmod.core.DriverSpec
import com.winlator.cmod.core.GpuFamily
import com.winlator.cmod.core.PrismHardwareTuning
import com.winlator.cmod.core.PrismRetiredComponents
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException

enum class InstallItemKind {
    DRIVER,
    DXVK,
    VKD3D
}

data class QuickInstallPlan(
    val driverSpec: DriverSpec? = null,
    val dxvkPreferred: List<String> = emptyList(),
    val vkd3dPreferred: List<String> = emptyList()
) {
    val itemCount: Int
        get() = (if (driverSpec != null) 1 else 0) +
            (if (dxvkPreferred.isNotEmpty()) 1 else 0) +
            (if (vkd3dPreferred.isNotEmpty()) 1 else 0)

    fun isEmpty(): Boolean = itemCount == 0

    fun summaryLabels(): List<String> = buildList {
        driverSpec?.let { add(it.displayName) }
        dxvkPreferred.firstOrNull()?.let { add("DXVK $it") }
        vkd3dPreferred.firstOrNull()?.let { add("VKD3D $it") }
    }
}

data class InstallProgress(
    val itemLabel: String,
    val itemIndex: Int,
    val itemCount: Int,
    val percent: Int,
    val fetchingCatalog: Boolean = false
)

data class ItemInstallOutcome(
    val kind: InstallItemKind,
    val requestedLabel: String,
    val installedId: String? = null,
    val alreadyInstalled: Boolean = false,
    val error: String? = null
) {
    val ok: Boolean get() = !installedId.isNullOrBlank()
}

data class BatchInstallResult(
    val outcomes: List<ItemInstallOutcome>
) {
    val succeededLabels: List<String>
        get() = outcomes.filter { it.ok }.map { it.requestedLabel }

    val failedLabels: List<String>
        get() = outcomes.filter { !it.ok }.map { it.requestedLabel }

    val allSucceeded: Boolean
        get() = outcomes.isNotEmpty() && outcomes.all { it.ok }

    val anySucceeded: Boolean
        get() = outcomes.any { it.ok }

    val firstError: String
        get() = outcomes.firstOrNull { !it.ok }?.error.orEmpty()
}

/**
 * Real 1-click downloader & installer for optimal remote DXVK/VKD3D (.wcp)
 * and AdrenoTools Vulkan driver (.zip) packages referenced by PrismGamePresets.
 */
object PrismComponentQuickInstaller {
    private val DXVK_31_SERIES_REGEX = Regex("""(?<![0-9.])3\.1(?:\.\d+)?(?:$|[^0-9])""")
    private val TOKEN_SPLIT_REGEX = Regex("""[^a-z0-9.]+""")

    fun buildPlanForResolved(resolved: ResolvedPreset): QuickInstallPlan {
        val gpuFamily = resolved.hardwareProfile.gpuFamily

        val driverSpec: DriverSpec?
        if (!resolved.driverResolution.isOptimalInstalled &&
            resolved.driverResolution.missingDownloadHint.isNotBlank()
        ) {
            val downloadablePreferred = PrismHardwareTuning.preferredDriversFor(gpuFamily)
                .filter { it.assetFileHint.isNotBlank() && !it.idOrToken.equals("System", ignoreCase = true) }
            val hintNorm = ContentsManager.normalizeDriverMatchKey(resolved.driverResolution.missingDownloadHint)
            val matchedPrimary = downloadablePreferred.firstOrNull {
                ContentsManager.normalizeDriverMatchKey(it.assetFileHint) == hintNorm ||
                    ContentsManager.normalizeDriverMatchKey(it.idOrToken) == hintNorm
            } ?: downloadablePreferred.firstOrNull()
            driverSpec = matchedPrimary
        } else {
            driverSpec = null
        }

        val dxvkRes = resolved.dxvkResolution
        val dxvkPreferred = if (dxvkRes != null && !dxvkRes.isOptimalInstalled && dxvkRes.missingDownloadHint.isNotBlank()) {
            val block31 = resolved.preset.isUnity && PrismHardwareTuning.isTurnipCapable(gpuFamily)
            val restrictLegacy = gpuFamily == GpuFamily.ADRENO_6XX ||
                gpuFamily == GpuFamily.MALI_IMMORTALIS ||
                gpuFamily == GpuFamily.GENERIC_LOW_END
            buildList {
                add(dxvkRes.missingDownloadHint.trim())
                if (gpuFamily == GpuFamily.ADRENO_6XX) {
                    addAll(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_ADRENO_6XX))
                } else if (restrictLegacy) {
                    addAll(PrismHardwareTuning.getDxvkChain(PrismHardwareTuning.DXVK_CHAIN_LEGACY_VULKAN))
                } else {
                    PrismGamePresets.dxvkChainForPreset(resolved.preset).forEach { cand ->
                        val trimmed = cand.trim()
                        if (trimmed.isNotEmpty() &&
                            !PrismRetiredComponents.isRetiredDxvkVersion(trimmed) &&
                            (!block31 || !DXVK_31_SERIES_REGEX.containsMatchIn(trimmed))
                        ) {
                            add(trimmed)
                        }
                    }
                }
            }.distinct().filterNot { PrismRetiredComponents.isRetiredDxvkVersion(it) }
        } else {
            emptyList()
        }

        val vkd3dRes = resolved.vkd3dResolution
        val vkd3dPreferred = if (vkd3dRes != null && !vkd3dRes.isOptimalInstalled && vkd3dRes.missingDownloadHint.isNotBlank()) {
            buildList {
                add(vkd3dRes.missingDownloadHint.trim())
                PrismGamePresets.vkd3dChainForPreset(resolved.preset).forEach { cand ->
                    val trimmed = cand.trim()
                    if (trimmed.isNotEmpty() &&
                        !trimmed.equals("None", ignoreCase = true) &&
                        !PrismRetiredComponents.isRetiredVkd3dVersion(trimmed)
                    ) {
                        add(trimmed)
                    }
                }
            }.distinct().filterNot { PrismRetiredComponents.isRetiredVkd3dVersion(it) }
        } else {
            emptyList()
        }

        return QuickInstallPlan(
            driverSpec = driverSpec,
            dxvkPreferred = dxvkPreferred,
            vkd3dPreferred = vkd3dPreferred
        )
    }

    fun findProprietaryFallbackDriver(gpuFamily: GpuFamily): DriverSpec? =
        PrismHardwareTuning.alternativeDriversFor(gpuFamily)
            .firstOrNull { it.isProprietary && it.assetFileHint.isNotBlank() }

    fun parseRemoteContentProfiles(json: String): List<ContentProfile> =
        ContentsManager.parseRemoteProfiles(json)

    /**
     * Pure-JVM matcher against parsed `contents.json` entries (StevenMXZ/Winlator-Contents).
     * Tolerates upstream `.wcp` suffix typos, casing drift, and token reordering (e.g. `1.12.0-sarek`
     * vs `dxvk-sarek-1.12.0.wcp`) without ever cross-matching incompatible branches (e.g. `3.1-a6xx`
     * vs `3.1-arm64ec-gplasync`).
     */
    fun matchRemoteContentProfile(
        profiles: List<ContentProfile>,
        type: ContentProfile.ContentType,
        requestedVersion: String
    ): ContentProfile? {
        val req = requestedVersion.trim()
        if (req.isEmpty()) return null
        val candidates = profiles.filter { it.type == type && !it.remoteUrl.isNullOrBlank() && !it.verName.isNullOrBlank() }
        if (candidates.isEmpty()) return null

        // Pass 1: exact case-insensitive verName
        candidates.firstOrNull { it.verName.trim().equals(req, ignoreCase = true) }?.let { return it }

        // Pass 2: exact normalized version key (strips .wcp/.xz/.zst, type prefix, normalizes separators)
        val reqNorm = ContentsManager.normalizeVersionKey(req, type)
        if (reqNorm.isNotEmpty()) {
            candidates.firstOrNull {
                ContentsManager.normalizeVersionKey(it.verName, type) == reqNorm
            }?.let { return it }

            // Pass 3: exact normalized filename stem from remoteUrl
            candidates.firstOrNull { cand ->
                val urlStem = extractUrlFileName(cand.remoteUrl)
                urlStem.isNotEmpty() && ContentsManager.normalizeVersionKey(urlStem, type) == reqNorm
            }?.let { return it }

            // Pass 4: order-insensitive exact token-set match (e.g. "sarek-1.12.0" <-> "1.12.0-sarek")
            val reqTokens = reqNorm.split('-').filter { it.isNotEmpty() }.toSet()
            if (reqTokens.isNotEmpty()) {
                candidates.firstOrNull { cand ->
                    val verTokens = ContentsManager.normalizeVersionKey(cand.verName, type)
                        .split('-').filter { it.isNotEmpty() }.toSet()
                    if (verTokens == reqTokens) return@firstOrNull true
                    val urlTokens = ContentsManager.normalizeVersionKey(extractUrlFileName(cand.remoteUrl), type)
                        .split('-').filter { it.isNotEmpty() }.toSet()
                    urlTokens == reqTokens
                }?.let { return it }
            }
        }
        return null
    }

    fun matchRemoteContentProfileChain(
        profiles: List<ContentProfile>,
        type: ContentProfile.ContentType,
        preferredVersions: List<String>
    ): ContentProfile? {
        for (version in preferredVersions) {
            matchRemoteContentProfile(profiles, type, version)?.let { return it }
        }
        return null
    }

    /**
     * Pure-JVM matcher against `RemoteDriverCatalog.Entry` lists (StevenMXZ/freedreno_turnip-CI
     * and whitebelyash/AdrenoToolsDrivers). Preserves critical variant flags (`oneui`, `patched`,
     * `sync`) so non-OneUI never matches OneUI and `stable-turnip-V2` never matches `stable-turnip-sync-V2`.
     */
    fun matchRemoteDriverAsset(
        entries: List<RemoteDriverCatalog.Entry>,
        assetFileHint: String,
        repoHint: String = ""
    ): RemoteDriverCatalog.Entry? {
        val rawHint = assetFileHint.trim()
        if (rawHint.isEmpty() || entries.isEmpty()) return null

        val hintFile = if (rawHint.endsWith(".zip", ignoreCase = true)) rawHint else "$rawHint.zip"
        val hintStem = hintFile.removeSuffix(".zip").removeSuffix(".ZIP")
        val hintKey = ContentsManager.normalizeDriverMatchKey(hintStem)
        if (hintKey.isEmpty()) return null

        val reqOneUi = hasVariantToken(hintStem, "oneui")
        val reqPatched = hasVariantToken(hintStem, "patched") || hasVariantToken(hintStem, "patch")
        val reqSync = hasVariantToken(hintStem, "sync")
        val reqTokens = tokenizeDriverHint(hintStem)

        var bestEntry: RemoteDriverCatalog.Entry? = null
        var bestScore = -1

        for (entry in entries) {
            val url = entry.url.orEmpty().trim()
            if (url.isEmpty()) continue
            val urlFile = extractUrlFileName(url)
            val urlStem = stripZipExtension(urlFile)
            val entryName = entry.name.orEmpty().trim()

            val candText = "$urlStem $entryName"
            val candOneUi = hasVariantToken(candText, "oneui")
            val candPatched = hasVariantToken(candText, "patched") || hasVariantToken(candText, "patch")
            val candSync = hasVariantToken(candText, "sync")
            if (reqOneUi != candOneUi || reqPatched != candPatched || reqSync != candSync) {
                continue
            }

            var score = -1
            val urlKey = ContentsManager.normalizeDriverMatchKey(urlStem)
            val nameKey = ContentsManager.normalizeDriverMatchKey(entryName)

            when {
                urlFile.equals(hintFile, ignoreCase = true) -> score = 1000
                urlKey.isNotEmpty() && urlKey == hintKey -> score = 900
                nameKey.isNotEmpty() && nameKey == hintKey -> score = 800
                reqTokens.isNotEmpty() -> {
                    val urlTokens = tokenizeDriverHint(urlStem)
                    val nameTokens = tokenizeDriverHint(entryName)
                    if (reqTokens.all { it in urlTokens }) {
                        score = 600 - (urlTokens.size - reqTokens.size).coerceAtLeast(0) * 10
                    } else if (reqTokens.all { it in nameTokens }) {
                        score = 500 - (nameTokens.size - reqTokens.size).coerceAtLeast(0) * 10
                    }
                }
            }

            if (score < 0) continue

            if (repoHint.isNotBlank()) {
                val repoMatch = url.contains(repoHint, ignoreCase = true) ||
                    entry.repository.orEmpty().contains(repoHint, ignoreCase = true)
                if (repoMatch) score += 25
            }

            if (score > bestScore) {
                bestScore = score
                bestEntry = entry
            }
        }
        return bestEntry
    }

    /**
     * Executes a QuickInstallPlan sequentially on the caller's background IO thread.
     */
    fun installPlan(
        context: Context,
        plan: QuickInstallPlan,
        onProgress: (InstallProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): BatchInstallResult {
        if (plan.isEmpty() || isCancelled() || Thread.currentThread().isInterrupted) {
            return BatchInstallResult(emptyList())
        }
        val appContext = context.applicationContext
        val outcomes = ArrayList<ItemInstallOutcome>(plan.itemCount)
        val total = plan.itemCount
        var stepIndex = 0

        if (plan.driverSpec != null) {
            if (isCancelled() || Thread.currentThread().isInterrupted) return BatchInstallResult(outcomes)
            stepIndex++
            outcomes.add(
                installRequestedDriver(
                    appContext = appContext,
                    spec = plan.driverSpec,
                    itemIndex = stepIndex,
                    itemCount = total,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            )
        }

        if ((plan.dxvkPreferred.isNotEmpty() || plan.vkd3dPreferred.isNotEmpty()) &&
            !isCancelled() && !Thread.currentThread().isInterrupted
        ) {
            val firstLabel = plan.dxvkPreferred.firstOrNull()?.let { "DXVK $it" }
                ?: plan.vkd3dPreferred.firstOrNull()?.let { "VKD3D $it" }
                ?: "Components"
            onProgress(
                InstallProgress(
                    itemLabel = firstLabel,
                    itemIndex = stepIndex + 1,
                    itemCount = total,
                    percent = 0,
                    fetchingCatalog = true
                )
            )
            val defaultContentsUrl = PrismHardwareTuning.getDefaultContentsUrl(appContext)
                .ifBlank { ContentsManager.REMOTE_PROFILES }
            val contentsUrl = PreferenceManager.getDefaultSharedPreferences(appContext)
                .getString("downloadable_contents_url", defaultContentsUrl)
                ?.takeIf { it.isNotBlank() }
                ?: defaultContentsUrl
            val catalogJson = Downloader.downloadString(contentsUrl)
            val remoteProfiles = if (!catalogJson.isNullOrBlank()) {
                parseRemoteContentProfiles(catalogJson)
            } else {
                emptyList()
            }

            if (plan.dxvkPreferred.isNotEmpty()) {
                if (isCancelled() || Thread.currentThread().isInterrupted) return BatchInstallResult(outcomes)
                stepIndex++
                outcomes.add(
                    installContentFromCatalog(
                        appContext = appContext,
                        remoteProfiles = remoteProfiles,
                        type = ContentProfile.ContentType.CONTENT_TYPE_DXVK,
                        preferredVersions = plan.dxvkPreferred,
                        kind = InstallItemKind.DXVK,
                        itemIndex = stepIndex,
                        itemCount = total,
                        onProgress = onProgress,
                        isCancelled = isCancelled
                    )
                )
            }

            if (plan.vkd3dPreferred.isNotEmpty()) {
                if (isCancelled() || Thread.currentThread().isInterrupted) return BatchInstallResult(outcomes)
                stepIndex++
                outcomes.add(
                    installContentFromCatalog(
                        appContext = appContext,
                        remoteProfiles = remoteProfiles,
                        type = ContentProfile.ContentType.CONTENT_TYPE_VKD3D,
                        preferredVersions = plan.vkd3dPreferred,
                        kind = InstallItemKind.VKD3D,
                        itemIndex = stepIndex,
                        itemCount = total,
                        onProgress = onProgress,
                        isCancelled = isCancelled
                    )
                )
            }
        }

        return BatchInstallResult(outcomes)
    }

    fun installSingleDriver(
        context: Context,
        spec: DriverSpec,
        onProgress: (InstallProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): ItemInstallOutcome = installRequestedDriver(
        appContext = context.applicationContext,
        spec = spec,
        itemIndex = 1,
        itemCount = 1,
        onProgress = onProgress,
        isCancelled = isCancelled
    )

    internal fun findLocalInstalledDriverMatch(
        installedDrivers: List<String>,
        spec: DriverSpec,
        recordedDriverIdForUrl: String? = null
    ): String? {
        if (installedDrivers.isEmpty()) return null
        if (!recordedDriverIdForUrl.isNullOrBlank() && installedDrivers.contains(recordedDriverIdForUrl)) {
            return recordedDriverIdForUrl
        }
        val targets = listOf(spec.idOrToken, stripZipExtension(spec.assetFileHint))
            .map { ContentsManager.normalizeDriverMatchKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()
        val targetTokenKeys = listOf(spec.idOrToken, stripZipExtension(spec.assetFileHint))
            .map { canonicalDriverTokenKey(it) }
            .filter { it.size >= 2 }
            .toSet()
        if (targets.isEmpty()) return null
        val specText = spec.idOrToken + " " + spec.assetFileHint
        val reqOneUi = hasVariantToken(specText, "oneui")
        val reqPatched = hasVariantToken(specText, "patched") || hasVariantToken(specText, "patch")
        val reqUnified = hasVariantToken(specText, "unified")
        for (driverId in installedDrivers) {
            val candOneUi = hasVariantToken(driverId, "oneui")
            val candPatched = hasVariantToken(driverId, "patched") || hasVariantToken(driverId, "patch")
            val candUnified = hasVariantToken(driverId, "unified")
            if (reqOneUi != candOneUi || reqPatched != candPatched || reqUnified != candUnified) continue
            val norm = ContentsManager.normalizeDriverMatchKey(driverId)
            val tokenKey = canonicalDriverTokenKey(driverId)
            if (norm in targets || targets.any { norm.contains(it) } ||
                (tokenKey.size >= 2 && tokenKey in targetTokenKeys)) {
                return driverId
            }
        }
        return null
    }

    private fun installRequestedDriver(
        appContext: Context,
        spec: DriverSpec,
        itemIndex: Int,
        itemCount: Int,
        onProgress: (InstallProgress) -> Unit,
        isCancelled: () -> Boolean
    ): ItemInstallOutcome {
        val primaryLabel = spec.displayName
        if (isCancelled() || Thread.currentThread().isInterrupted) {
            return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                error = "Cancelled"
            )
        }

        val adrenoMgr = AdrenotoolsManager(appContext)
        val installedLocal = runCatching { adrenoMgr.enumarateInstalledDrivers().toList() }.getOrDefault(emptyList())
        // Only reuse the exact requested package. Never let a lower-priority fallback (e.g. R6) satisfy an R4 click.
        val already = findLocalInstalledDriverMatch(installedLocal, spec)
        if (already != null) {
            return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                installedId = already,
                alreadyInstalled = true
            )
        }

        onProgress(
            InstallProgress(
                itemLabel = primaryLabel,
                itemIndex = itemIndex,
                itemCount = itemCount,
                percent = 0,
                fetchingCatalog = true
            )
        )

        val entries = runCatching { RemoteDriverCatalog.load(appContext) }.getOrDefault(emptyList())
        if (entries.isEmpty()) {
            return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                error = "Unable to load remote driver catalog"
            )
        }

        val hint = spec.assetFileHint.ifBlank { spec.idOrToken }
        val matchedEntry = matchRemoteDriverAsset(entries, hint, spec.repoHint)
            ?: return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                error = "Driver package not found in remote catalog: $primaryLabel"
            )

        val contentsManager = ContentsManager(appContext)
        val recordedId = contentsManager.getRecordedDriverForRemoteUrl(matchedEntry.url)
        val alreadyByUrl = findLocalInstalledDriverMatch(installedLocal, spec, recordedId)
        if (alreadyByUrl != null) {
            return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                installedId = alreadyByUrl,
                alreadyInstalled = true
            )
        }

        if (isCancelled() || Thread.currentThread().isInterrupted) {
            return ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = primaryLabel,
                error = "Cancelled"
            )
        }

        val label = spec.displayName
        val tmpFile = File(appContext.cacheDir, "prism-quick-driver-${System.nanoTime()}.zip")
        return try {
            val downloaded = Downloader.downloadFile(matchedEntry.url, tmpFile) { pct ->
                onProgress(
                    InstallProgress(
                        itemLabel = label,
                        itemIndex = itemIndex,
                        itemCount = itemCount,
                        percent = pct.coerceIn(0, 100),
                        fetchingCatalog = false
                    )
                )
            }
            if (!downloaded || !tmpFile.isFile || tmpFile.length() <= 0L) {
                return ItemInstallOutcome(
                    kind = InstallItemKind.DRIVER,
                    requestedLabel = label,
                    error = "Download failed for $label"
                )
            }
            val installedId = adrenoMgr.installDriver(Uri.fromFile(tmpFile)).orEmpty().trim()
            if (installedId.isEmpty()) {
                ItemInstallOutcome(
                    kind = InstallItemKind.DRIVER,
                    requestedLabel = label,
                    error = "Failed to install driver archive: $label"
                )
            } else {
                // AdrenoTools derives the installed id from the archive's meta.json "name",
                // which drifts from the remote asset filename for some upstream variants
                // (e.g. Turnip_Gen8_V41_patched -> "Turnip Gen8 patched V41",
                // Turnip-Rutabaga-v3 -> "Rutabaga-26.10.10", Turnip_v27.0.0-R4-Unified -> "Turnip v27.0.0 Uni").
                // The asset URL already matched the exact requested package, so record that
                // URL->id provenance instead of deleting a valid install over display-name drift.
                contentsManager.recordRemoteDriverInstall(matchedEntry.url, installedId)
                ItemInstallOutcome(
                    kind = InstallItemKind.DRIVER,
                    requestedLabel = label,
                    installedId = installedId
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ItemInstallOutcome(
                kind = InstallItemKind.DRIVER,
                requestedLabel = label,
                error = e.message ?: "Driver install failed"
            )
        } finally {
            tmpFile.delete()
        }
    }

    private fun installContentFromCatalog(
        appContext: Context,
        remoteProfiles: List<ContentProfile>,
        type: ContentProfile.ContentType,
        preferredVersions: List<String>,
        kind: InstallItemKind,
        itemIndex: Int,
        itemCount: Int,
        onProgress: (InstallProgress) -> Unit,
        isCancelled: () -> Boolean
    ): ItemInstallOutcome {
        val labelPrefix = if (kind == InstallItemKind.VKD3D) "VKD3D" else "DXVK"
        val primaryLabel = "$labelPrefix ${preferredVersions.firstOrNull().orEmpty()}".trim()

        if (isCancelled() || Thread.currentThread().isInterrupted) {
            return ItemInstallOutcome(
                kind = kind,
                requestedLabel = primaryLabel,
                error = "Cancelled"
            )
        }

        if (remoteProfiles.isEmpty()) {
            return ItemInstallOutcome(
                kind = kind,
                requestedLabel = primaryLabel,
                error = "Unable to load remote component catalog"
            )
        }

        val requestedVersion = preferredVersions.firstOrNull()?.trim().orEmpty()
        val remote = if (requestedVersion.isEmpty()) {
            null
        } else {
            matchRemoteContentProfile(remoteProfiles, type, requestedVersion)
        } ?: return ItemInstallOutcome(
            kind = kind,
            requestedLabel = primaryLabel,
            error = "Component not found in remote catalog: $primaryLabel"
        )

        val label = "$labelPrefix ${remote.verName}"
        val manager = ContentsManager(appContext)
        manager.syncContents()
        manager.findInstalledMatch(remote)?.let { already ->
            return ItemInstallOutcome(
                kind = kind,
                requestedLabel = label,
                installedId = already.verName,
                alreadyInstalled = true
            )
        }

        val tmpFile = File(appContext.cacheDir, "prism-quick-wcp-${System.nanoTime()}.wcp")
        return try {
            val downloaded = Downloader.downloadFile(remote.remoteUrl, tmpFile) { pct ->
                onProgress(
                    InstallProgress(
                        itemLabel = label,
                        itemIndex = itemIndex,
                        itemCount = itemCount,
                        percent = pct.coerceIn(0, 95),
                        fetchingCatalog = false
                    )
                )
            }
            if (!downloaded || !tmpFile.isFile || tmpFile.length() <= 0L) {
                return ItemInstallOutcome(
                    kind = kind,
                    requestedLabel = label,
                    error = "Download failed for $label"
                )
            }

            val extractedRef = AtomicReference<ContentProfile?>()
            val extractErrRef = AtomicReference<ContentsManager.InstallFailedReason?>()
            manager.extraContentFile(
                Uri.fromFile(tmpFile),
                ContentsManager.OnInstallProgressCallback { pct ->
                    val mapped = 95 + (pct.coerceIn(0, 100) / 20)
                    onProgress(
                        InstallProgress(
                            itemLabel = label,
                            itemIndex = itemIndex,
                            itemCount = itemCount,
                            percent = mapped.coerceIn(95, 99),
                            fetchingCatalog = false
                        )
                    )
                },
                object : ContentsManager.OnInstallFinishedCallback {
                    override fun onFailed(reason: ContentsManager.InstallFailedReason, e: Exception?) {
                        extractErrRef.set(reason)
                    }

                    override fun onSucceed(profile: ContentProfile) {
                        extractedRef.set(profile)
                    }
                }
            )

            val extracted = extractedRef.get()
            if (extracted == null) {
                return ItemInstallOutcome(
                    kind = kind,
                    requestedLabel = label,
                    error = "Extraction failed (${extractErrRef.get() ?: ContentsManager.InstallFailedReason.ERROR_UNKNOWN})"
                )
            }

            val finishErrRef = AtomicReference<ContentsManager.InstallFailedReason?>()
            val finishedRef = AtomicReference<ContentProfile?>()
            manager.finishInstallContent(
                extracted,
                object : ContentsManager.OnInstallFinishedCallback {
                    override fun onFailed(reason: ContentsManager.InstallFailedReason, e: Exception?) {
                        finishErrRef.set(reason)
                    }

                    override fun onSucceed(profile: ContentProfile) {
                        finishedRef.set(profile)
                    }
                }
            )

            val installed = finishedRef.get()
            if (installed != null) {
                manager.recordRemoteInstall(remote.remoteUrl, installed)
                manager.syncContents()
                onProgress(
                    InstallProgress(
                        itemLabel = label,
                        itemIndex = itemIndex,
                        itemCount = itemCount,
                        percent = 100,
                        fetchingCatalog = false
                    )
                )
                ItemInstallOutcome(
                    kind = kind,
                    requestedLabel = label,
                    installedId = installed.verName
                )
            } else if (finishErrRef.get() == ContentsManager.InstallFailedReason.ERROR_EXIST) {
                manager.recordRemoteInstall(remote.remoteUrl, extracted)
                manager.syncContents()
                ItemInstallOutcome(
                    kind = kind,
                    requestedLabel = label,
                    installedId = extracted.verName,
                    alreadyInstalled = true
                )
            } else {
                ItemInstallOutcome(
                    kind = kind,
                    requestedLabel = label,
                    error = "Install failed (${finishErrRef.get() ?: ContentsManager.InstallFailedReason.ERROR_UNKNOWN})"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ItemInstallOutcome(
                kind = kind,
                requestedLabel = label,
                error = e.message ?: "Install failed for $label"
            )
        } finally {
            tmpFile.delete()
        }
    }

    internal fun extractUrlFileName(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val clean = url.substringBefore('?').substringBefore('#')
        val slash = clean.lastIndexOf('/')
        return if (slash >= 0 && slash < clean.length - 1) clean.substring(slash + 1) else clean
    }

    private fun stripZipExtension(name: String): String =
        if (name.endsWith(".zip", ignoreCase = true)) name.substring(0, name.length - 4) else name

    /**
     * Order-insensitive token key used after variant flags are verified. Driver archives
     * store their display name in meta.json (e.g. "Turnip Gen8 patched V41") which can
     * reorder words relative to the asset filename ("Turnip_Gen8_V41_patched.zip").
     */
    private fun canonicalDriverTokenKey(raw: String): List<String> =
        stripZipExtension(raw.trim())
            .lowercase(Locale.ROOT)
            .split(TOKEN_SPLIT_REGEX)
            .filter { it.isNotEmpty() }
            .map { if (it == "patch") "patched" else it }
            .sorted()

    private fun hasVariantToken(text: String, token: String): Boolean {
        val tokens = tokenizeDriverHint(text)
        return token in tokens
    }

    private fun tokenizeDriverHint(raw: String): Set<String> =
        stripZipExtension(raw)
            .lowercase(Locale.ROOT)
            .split(TOKEN_SPLIT_REGEX)
            .filter { it.isNotEmpty() }
            .toSet()
}
