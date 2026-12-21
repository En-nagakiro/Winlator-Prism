package com.winlator.cmod.epic

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class EpicUiState(
    val signedIn: Boolean = false,
    val savedAccount: Boolean = false,
    val accountName: String = "",
    val status: String = "",
    val authError: String = "",
    val busy: Boolean = false,
    val games: List<EpicGame> = emptyList(),
    val libraryLoading: Boolean = false,
    val libraryError: String = "",
    val downloading: Boolean = false,
    val activeAppName: String = "",
    val activeTitle: String = "",
    val done: Long = 0,
    val total: Long = 0,
    val rate: Long = 0,
    val etaSeconds: Long? = null,
    val stage: String = "",
    val downloadError: String = "",
    val verifying: Boolean = false,
    val verifyResult: String = "",
    val accounts: List<EpicAccount> = emptyList()
)

/** Experimental Epic Games account/library/download coordinator. */
object EpicSession {
    private val worker = Executors.newSingleThreadExecutor()
    private val downloadWorker = Executors.newSingleThreadExecutor()
    private val _state = MutableStateFlow(EpicUiState())
    val state: StateFlow<EpicUiState> = _state.asStateFlow()

    @Volatile var downloading = false
        private set
    @Volatile private var cancelRequested = false
    @Volatile private var appContext: Context? = null
    @Volatile private var lastLibraryRefresh = 0L
    private val libraryLoadingFlag = AtomicBoolean(false)

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!EpicSettings.enabled(app)) return
        val cached = EpicGames.loadCachedGames(app)
        if (cached.isNotEmpty()) _state.update { it.copy(games = cached) }
        val token = EpicCredentials.load(app)
        val saved = token != null
        val accounts = EpicCredentials.accounts(app)
        val recovered = EpicInstallJournal.findRecoverable(EpicSettings.root(app))
            ?.takeIf { !EpicGames.installed(app, it.second.appName) }
        _state.update {
            val base = it.copy(
                savedAccount = saved, signedIn = saved,
                accountName = token?.displayName.orEmpty(),
                accounts = accounts
            )
            if (recovered != null && !it.downloading) {
                val journal = recovered.second
                base.copy(
                    activeAppName = journal.appName,
                    activeTitle = journal.title.ifBlank { journal.appName },
                    done = journal.doneBytes,
                    total = journal.totalBytes,
                    stage = if (journal.phase == "failed") "failed" else "paused",
                    downloadError = journal.error
                )
            } else base
        }
        val stale = System.currentTimeMillis() - lastLibraryRefresh > 5 * 60 * 1000L
        if (saved && (cached.isEmpty() || stale)) refreshLibrary(app)
    }

    fun refreshLibrary(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!EpicSettings.enabled(app)) return
        if (!libraryLoadingFlag.compareAndSet(false, true)) return
        worker.execute {
            try {
                _state.update { it.copy(libraryLoading = true, libraryError = "") }
                val games = fetchLibrary(app)
                lastLibraryRefresh = System.currentTimeMillis()
                val token = EpicCredentials.load(app)
                _state.update {
                    it.copy(
                        games = games, libraryLoading = false, signedIn = true, savedAccount = true,
                        accountName = token?.displayName.orEmpty(),
                        accounts = EpicCredentials.accounts(app)
                    )
                }
            } catch (error: EpicUnauthorizedException) {
                val remaining = EpicCredentials.load(app)
                if (remaining == null) EpicCredentials.clear(app)
                _state.update {
                    it.copy(
                        libraryLoading = false, signedIn = remaining != null, savedAccount = remaining != null,
                        authError = error.message ?: "Epic login expired",
                        accountName = remaining?.displayName.orEmpty(),
                        accounts = EpicCredentials.accounts(app)
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        libraryLoading = false,
                        libraryError = error.message ?: "Could not load Epic library"
                    )
                }
            } finally {
                libraryLoadingFlag.set(false)
            }
        }
    }

    private fun fetchLibrary(context: Context): List<EpicGame> {
        val assets = EpicApi.fetchGameAssets(context)
        val cached = EpicGames.loadCachedGames(context).associateBy { it.appName }
        val metadata = java.util.concurrent.ConcurrentHashMap<String, EpicGame>()
        val pool = Executors.newFixedThreadPool(8)
        try {
            val futures = assets.map { asset ->
                pool.submit {
                    if (asset.namespace == "ue") return@submit
                    val existing = cached[asset.appName]
                    if (existing != null && existing.title.isNotBlank() &&
                        existing.catalogItemId == asset.catalogItemId && existing.metadataSynced
                    ) {
                        metadata[asset.appName] = existing.copy(buildVersion = asset.buildVersion)
                        return@submit
                    }
                    val catalog = runCatching { EpicApi.fetchCatalogInfo(context, asset.namespace, asset.catalogItemId) }.getOrNull()
                    if (catalog != null && !catalog.isNull("mainGameItem")) return@submit
                    val title = catalog?.optString("title").orEmpty().ifBlank { existing?.title.orEmpty() }.ifBlank { asset.appName }
                    val developer = catalog?.optString("developerDisplayName").orEmpty()
                        .ifBlank { existing?.developer.orEmpty() }
                    val images = catalog?.optJSONArray("keyImages")?.let { parseImages(it) } ?: existing?.images.orEmpty()
                    val requiresOwnershipToken = if (catalog != null) {
                        EpicApi.catalogRequiresOwnershipToken(catalog)
                    } else {
                        existing?.requiresOwnershipToken == true
                    }
                    metadata[asset.appName] = EpicGame(
                        appName = asset.appName,
                        title = title,
                        namespace = asset.namespace,
                        catalogItemId = asset.catalogItemId,
                        buildVersion = asset.buildVersion,
                        developer = developer,
                        images = images,
                        requiresOwnershipToken = requiresOwnershipToken,
                        metadataSynced = catalog != null || existing?.metadataSynced == true
                    )
                }
            }
            futures.forEach { runCatching { it.get() } }
        } finally {
            pool.shutdownNow()
        }
        for (recordFile in EpicGames.recordsDir(context).listFiles().orEmpty()) {
            if (!recordFile.isFile || recordFile.extension != "json") continue
            val record = runCatching { JSONObject(recordFile.readText()) }.getOrNull() ?: continue
            val appName = record.optString("appName")
            if (appName.isBlank() || metadata.containsKey(appName)) continue
            metadata[appName] = EpicGame(
                appName = appName,
                title = record.optString("title").ifBlank { appName },
                namespace = record.optString("namespace"),
                catalogItemId = record.optString("catalogItemId"),
                buildVersion = record.optString("buildVersion"),
                requiresOwnershipToken = record.optBoolean("requiresOwnershipToken", false),
                metadataSynced = record.optBoolean("metadataSynced", true)
            )
        }
        val games = metadata.values.sortedBy { it.title.lowercase() }
        EpicGames.saveCachedGames(context, games)
        return games
    }

    private fun parseImages(array: JSONArray): List<EpicImage> =
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url")
            if (url.isBlank()) null else EpicImage(
                type = item.optString("type"),
                url = url,
                width = item.optInt("width"),
                height = item.optInt("height")
            )
        }

    fun login(context: Context, rawCode: String) {
        val app = context.applicationContext
        appContext = app
        val code = EpicApi.parseAuthorizationCode(rawCode)
        if (code.isNullOrBlank()) {
            _state.update { it.copy(authError = "Invalid Epic authorization code") }
            return
        }
        worker.execute {
            _state.update { it.copy(busy = true, authError = "", status = "Signing in…") }
            try {
                val token = EpicApi.authorizationCode(code)
                EpicCredentials.save(app, token)
                _state.update {
                    it.copy(
                        busy = false, signedIn = true, savedAccount = true,
                        accountName = token.displayName, status = "",
                        accounts = EpicCredentials.accounts(app)
                    )
                }
                refreshLibrary(app)
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        busy = false,
                        authError = error.message ?: "Epic sign-in failed",
                        status = ""
                    )
                }
            }
        }
    }

    fun signOut(context: Context) {
        val app = context.applicationContext
        cancelDownload()
        EpicCredentials.clear(app)
        _state.update {
            EpicUiState(savedAccount = false, signedIn = false, games = it.games)
        }
    }

    fun switchAccount(context: Context, accountKey: String) {
        val app = context.applicationContext
        if (accountKey.isBlank()) return
        worker.execute {
            val selected = EpicCredentials.select(app, accountKey)
            if (selected == null) {
                _state.update { it.copy(authError = "Epic account is no longer saved") }
                return@execute
            }
            _state.update {
                it.copy(
                    signedIn = true, savedAccount = true,
                    accountName = selected.displayName,
                    games = emptyList(), libraryError = "", authError = "",
                    accounts = EpicCredentials.accounts(app)
                )
            }
            lastLibraryRefresh = 0L
            refreshLibrary(app)
        }
    }

    fun install(context: Context, game: EpicGame) {
        val app = context.applicationContext
        if (!EpicSettings.enabled(app)) {
            _state.update { it.copy(downloadError = "Epic integration is disabled") }
            return
        }
        if (downloading) return
        cancelRequested = false
        downloading = true
        _state.update {
            it.copy(
                downloading = true, activeAppName = game.appName, activeTitle = game.title,
                done = 0, total = 0, rate = 0, etaSeconds = null,
                stage = "preparing", downloadError = "", verifyResult = ""
            )
        }
        EpicDownloadNotifications.channel(app)
        EpicDownloadService.start(app, game.appName)
    }

    internal fun runDownloadAsync(context: Context, appName: String, onFinished: () -> Unit) {
        val app = context.applicationContext
        appContext = app
        downloadWorker.execute {
            try {
                runDownload(app, appName)
            } finally {
                downloading = false
                onFinished()
            }
        }
    }

    private fun runDownload(context: Context, appName: String) {
        val state = _state.value
        val game = state.games.firstOrNull { it.appName == appName }
            ?: EpicGames.loadCachedGames(context).firstOrNull { it.appName == appName }
            ?: EpicGame(appName, appName, "", "")
        val title = game.title.ifBlank { appName }
        try {
            check(EpicSettings.enabled(context)) { "Epic integration is disabled" }
            val source = EpicApi.fetchManifestSource(context, game.namespace, game.catalogItemId, appName)
            val manifestBytes = EpicApi.downloadManifest(source)
            val manifest = EpicManifestParser.parse(manifestBytes)
            val total = EpicDownloader.installSize(manifest)
            val dir = EpicGames.directory(context, appName)
            if (!dir.exists() && !dir.mkdirs()) error("Cannot create Epic install folder")
            val required = total + 256L * 1024 * 1024
            if (dir.usableSpace in 1 until required) error("Not enough free space for $title")
            val executable = manifest.meta.launchExe.replace('\\', '/').ifBlank {
                EpicGames.findExecutables(dir).firstOrNull().orEmpty()
            }
            check(executable.isNotBlank()) { "Epic manifest has no launch executable" }
            val jobInfo = EpicInstallJobInfo(
                appName = game.appName,
                title = title,
                namespace = game.namespace,
                catalogItemId = game.catalogItemId,
                buildVersion = manifest.meta.buildVersion.ifBlank { game.buildVersion },
                manifestHash = source.manifestHash,
                options = EpicSettings.installOptions(context, game.appName),
                requiresOwnershipToken = game.requiresOwnershipToken
            )
            runCatching { EpicGames.ensureArtwork(context, game) }
            var lastBytes = 0L
            var lastTime = SystemClock.elapsedRealtime()
            var smoothedRate = 0L
            _state.update {
                it.copy(
                    downloading = true, activeAppName = appName, activeTitle = title,
                    done = 0, total = total, stage = "downloading", downloadError = "",
                    verifying = false, verifyResult = ""
                )
            }
            val downloader = EpicDownloader(
                manifest = manifest,
                baseUrls = source.baseUrls,
                installDir = dir,
                concurrency = Runtime.getRuntime().availableProcessors().coerceIn(4, 12),
                onProgress = { done, sizeTotal, stage ->
                    val now = SystemClock.elapsedRealtime()
                    val elapsed = now - lastTime
                    if (elapsed >= 500L) {
                        val delta = (done - lastBytes).coerceAtLeast(0L)
                        val instant = delta * 1000L / elapsed
                        smoothedRate = if (smoothedRate == 0L) instant else (smoothedRate * 3 + instant) / 4
                        lastBytes = done
                        lastTime = now
                    }
                    val eta = if (smoothedRate > 0 && sizeTotal > done) (sizeTotal - done) / smoothedRate else null
                    _state.update {
                        it.copy(
                            downloading = true, activeAppName = appName, activeTitle = title,
                            done = done, total = sizeTotal, rate = smoothedRate, etaSeconds = eta,
                            stage = stage, verifying = stage == "verifying"
                        )
                    }
                    if (!cancelRequested) {
                        EpicDownloadNotifications.update(context, title, done, sizeTotal, stageLabel(stage))
                    }
                },
                isCancelled = { cancelRequested },
                options = jobInfo.options,
                jobInfo = jobInfo
            )
            downloader.install()
            EpicGames.writeRecord(context, game, manifest, dir, executable, total)
            EpicInstallJournal.delete(dir)
            _state.update {
                it.copy(
                    downloading = false, done = total, total = total, rate = 0, etaSeconds = null,
                    stage = "installed", verifyResult = "", downloadError = ""
                )
            }
            EpicDownloadNotifications.update(context, title, 0, 0, "Installed", force = true, active = false)
            EpicGames.changed()
        } catch (_: EpicCancelledException) {
            _state.update {
                it.copy(
                    downloading = false, rate = 0, etaSeconds = null, stage = "paused",
                    downloadError = "", verifying = false
                )
            }
            EpicDownloadNotifications.update(context, title, 0, 0, "Paused", force = true, active = false)
        } catch (error: EpicUnauthorizedException) {
            EpicCredentials.clear(context)
            _state.update {
                it.copy(
                    downloading = false, signedIn = false, savedAccount = false,
                    stage = "failed", downloadError = error.message ?: "Epic login expired",
                    authError = error.message ?: "Epic login expired", verifying = false
                )
            }
            EpicDownloadNotifications.update(context, title, 0, 0, "Failed", force = true, active = false)
        } catch (error: Exception) {
            val message = error.message?.takeIf { it.isNotBlank() } ?: "Epic download failed"
            _state.update {
                it.copy(
                    downloading = false, rate = 0, etaSeconds = null, stage = "failed",
                    downloadError = message, verifying = false
                )
            }
            EpicDownloadNotifications.update(context, title, 0, 0, "Failed", force = true, active = false)
        } finally {
            cancelRequested = false
        }
    }

    private fun stageLabel(stage: String): String = when (stage) {
        "verifying" -> "Verifying"
        "preparing" -> "Preparing"
        "complete" -> "Finalizing"
        else -> "Downloading"
    }

    fun cancelDownload() {
        if (downloading) {
            cancelRequested = true
            _state.update { it.copy(stage = "pausing") }
        }
    }

    /** Removes a paused/failed download task and its partial files. Installed games use uninstall instead. */
    fun discardTask(context: Context, appName: String) {
        val app = context.applicationContext
        if (downloading || appName.isBlank()) return
        worker.execute {
            try {
                check(!EpicGames.installed(app, appName)) { "Installed games must be uninstalled from game details" }
                val dir = EpicGames.directory(app, appName)
                val root = EpicSettings.root(app).canonicalFile.toPath()
                val dirPath = dir.canonicalFile.toPath()
                if (dirPath.startsWith(root) && dirPath != root && dir.exists()) {
                    java.nio.file.Files.walk(dirPath).use { paths ->
                        paths.sorted(Comparator.reverseOrder()).forEach { java.nio.file.Files.deleteIfExists(it) }
                    }
                }
                _state.update {
                    it.copy(
                        activeAppName = "", activeTitle = "", done = 0, total = 0, rate = 0,
                        etaSeconds = null, stage = "", downloadError = "", verifyResult = "", verifying = false
                    )
                }
                EpicGames.changed()
            } catch (error: Exception) {
                _state.update { it.copy(downloadError = error.message ?: "Could not delete Epic download task") }
            }
        }
    }

    fun verify(context: Context, game: EpicGame) {
        val app = context.applicationContext
        if (downloading || _state.value.verifying) return
        cancelRequested = false
        worker.execute {
            _state.update {
                it.copy(verifying = true, verifyResult = "", downloadError = "", activeAppName = game.appName, activeTitle = game.title)
            }
            try {
                val source = EpicApi.fetchManifestSource(app, game.namespace, game.catalogItemId, game.appName)
                val manifest = EpicManifestParser.parse(EpicApi.downloadManifest(source))
                val dir = EpicGames.directory(app, game.appName)
                val options = EpicSettings.installOptions(app, game.appName)
                val jobInfo = EpicInstallJobInfo(
                    appName = game.appName,
                    title = game.title.ifBlank { game.appName },
                    namespace = game.namespace,
                    catalogItemId = game.catalogItemId,
                    buildVersion = manifest.meta.buildVersion.ifBlank { game.buildVersion },
                    manifestHash = source.manifestHash,
                    options = options,
                    requiresOwnershipToken = game.requiresOwnershipToken
                )
                val mismatches = EpicDownloader(
                    manifest, source.baseUrls, dir,
                    onProgress = { done, total, _ ->
                        _state.update { it.copy(done = done, total = total) }
                    },
                    isCancelled = { cancelRequested },
                    options = options
                ).verify()
                if (mismatches.isEmpty()) {
                    _state.update { it.copy(verifying = false, verifyResult = "All files verified") }
                } else {
                    val total = EpicDownloader.installSize(manifest)
                    EpicDownloader(
                        manifest, source.baseUrls, dir,
                        onProgress = { done, totalSize, _ ->
                            _state.update { it.copy(done = done, total = totalSize) }
                        },
                        isCancelled = { cancelRequested },
                        options = options,
                        jobInfo = jobInfo
                    ).install()
                    EpicInstallJournal.delete(dir)
                    val record = EpicGames.info(app, game.appName)
                    val executable = record?.optString("executable").orEmpty()
                        .ifBlank { manifest.meta.launchExe }
                    if (executable.isNotBlank()) {
                        EpicGames.writeRecord(app, game, manifest, dir, executable, total)
                    }
                    _state.update {
                        it.copy(verifying = false, verifyResult = "Repaired ${mismatches.size} file(s)")
                    }
                }
            } catch (_: EpicCancelledException) {
                _state.update {
                    it.copy(verifying = false, verifyResult = "Repair paused")
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(verifying = false, verifyResult = error.message ?: "Verification failed")
                }
            }
        }
    }

    fun shutdown(context: Context) {
        cancelDownload()
        _state.update { it.copy(downloading = false, verifying = false) }
        runCatching {
            context.stopService(android.content.Intent(context, EpicDownloadService::class.java))
        }
    }

    fun createShortcut(context: Context, container: com.winlator.cmod.container.Container, game: EpicGame, executable: String): File {
        val dir = EpicGames.directory(context, game.appName)
        runCatching { EpicGames.ensureArtwork(context, game) }
        return EpicGames.writeDesktopShortcut(context, container, game, dir, executable)
    }
}
