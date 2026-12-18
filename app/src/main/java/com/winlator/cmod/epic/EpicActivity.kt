package com.winlator.cmod.epic

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bumptech.glide.Glide
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.steam.ImmersiveSteamActivity
import com.winlator.cmod.steam.StoreSection
import com.winlator.cmod.steam.StoreTheme
import com.winlator.cmod.steam.storeBackground
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EpicActivity : ImmersiveSteamActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        EpicSession.init(this)
        setContent {
            StoreTheme {
                EpicScreen(
                    initialAppName = intent.getStringExtra("epic_app_name").orEmpty(),
                    onBack = { finish() }
                )
            }
        }
    }
}

@Composable
private fun EpicScreen(initialAppName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by EpicSession.state.collectAsState()
    var accepted by remember { mutableStateOf(EpicSettings.experimentalNoticeAccepted(context)) }
    var showWebLogin by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var selectedAppName by remember { mutableStateOf(initialAppName.takeIf { it.isNotBlank() }) }
    val games = state.games
    val selectedGame = selectedAppName?.let { name -> games.firstOrNull { it.appName == name } }

    if (!EpicSettings.enabled(context)) {
        Column(
            Modifier.fillMaxSize().storeBackground().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(14.dp))
            Text(uiStr(R.string.epic_integration_disabled_help), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                context.startActivity(Intent(context, EpicSettingsActivity::class.java))
            }) { Text(uiStr(R.string.epic_settings_title)) }
            TextButton(onClick = onBack) { Text(uiStr(R.string.epic_back)) }
        }
        return
    }

    if (!accepted) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Outlined.Science, null) },
            title = { Text(uiStr(R.string.epic_experimental_title)) },
            text = { Text(uiStr(R.string.epic_experimental_notice)) },
            confirmButton = {
                TextButton(onClick = {
                    EpicSettings.setExperimentalNoticeAccepted(context)
                    accepted = true
                }) { Text(uiStr(R.string.epic_experimental_accept)) }
            }
        )
    }

    if (!state.signedIn && !state.savedAccount) {
        EpicLoginScreen(state, onBack = onBack, onWebLogin = { showWebLogin = true })
    } else {
        EpicLibraryScreen(
            state = state,
            selectedGame = selectedGame,
            onSelect = { selectedAppName = it?.appName },
            onBack = onBack,
            onRefresh = { EpicSession.refreshLibrary(context) },
            onSignOut = { showSignOutConfirm = true }
        )
    }

    if (selectedGame != null) {
        EpicGameDialog(game = selectedGame, onDismiss = { selectedAppName = null })
    }

    if (showWebLogin) {
        EpicWebLoginDialog(
            onDismiss = { showWebLogin = false },
            onCode = { code ->
                showWebLogin = false
                EpicSession.login(context, code)
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text(uiStr(R.string.epic_sign_out)) },
            text = { Text(uiStr(R.string.epic_sign_out_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutConfirm = false
                    EpicSession.signOut(context)
                }) { Text(uiStr(R.string.epic_sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text(uiStr(R.string.epic_cancel)) }
            }
        )
    }
}

@Composable
private fun EpicLoginScreen(state: EpicUiState, onBack: () -> Unit, onWebLogin: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().storeBackground().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, uiStr(R.string.epic_back)) }
            Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurface)
            Text(uiStr(R.string.epic_login_title), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleLarge)
        }
        ExperimentalNoticeCard()
        StoreSection {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(uiStr(R.string.epic_login_intro), style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = onWebLogin,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Outlined.Login, null)
                        Spacer(Modifier.width(8.dp))
                        Text(uiStr(R.string.epic_login_web))
                    }
                }
                if (state.authError.isNotBlank()) {
                    Text(state.authError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        StoreSection {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(uiStr(R.string.epic_login_manual_title), style = MaterialTheme.typography.titleMedium)
                Text(uiStr(R.string.epic_login_manual_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(EpicApi.loginUrl())))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.OpenInBrowser, null)
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.epic_login_open_browser))
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text(uiStr(R.string.epic_login_code_label)) },
                    placeholder = { Text(uiStr(R.string.epic_manual_code_hint)) },
                    singleLine = false,
                    maxLines = 4,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { EpicSession.login(context, code); code = "" },
                    enabled = !state.busy && code.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(uiStr(R.string.epic_login_submit)) }
                Text(uiStr(R.string.epic_browser_login_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EpicLibraryScreen(
    state: EpicUiState,
    selectedGame: EpicGame?,
    onSelect: (EpicGame?) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val games = remember(state.games, query) {
        if (query.isBlank()) state.games else state.games.filter { it.title.contains(query, true) }
    }
    val revision = EpicGames.version
    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .08f), MaterialTheme.colorScheme.background))
        ).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, uiStr(R.string.epic_back)) }
            Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurface)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(uiStr(R.string.epic_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(
                            uiStr(R.string.epic_experimental_badge),
                            Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                Text(
                    if (state.accountName.isNotBlank()) uiStr(R.string.epic_account_signed_in, state.accountName)
                    else uiStr(R.string.epic_experimental_badge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { searchOpen = !searchOpen }) { Icon(Icons.Outlined.Search, uiStr(R.string.epic_search)) }
            IconButton(enabled = !state.libraryLoading && !state.downloading, onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, uiStr(R.string.epic_refresh))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, uiStr(R.string.epic_options)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(uiStr(R.string.epic_settings_title)) },
                        onClick = { menu = false; context.startActivity(Intent(context, EpicSettingsActivity::class.java)) }
                    )
                    DropdownMenuItem(
                        text = { Text(uiStr(R.string.epic_sign_out)) },
                        onClick = { menu = false; onSignOut() }
                    )
                }
            }
        }
        if (searchOpen) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(uiStr(R.string.epic_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (state.downloading || state.stage == "paused" || state.stage == "failed" || state.verifying || state.verifyResult.isNotBlank()) {
            EpicDownloadCard(state)
        }
        if (state.libraryLoading && state.games.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(uiStr(R.string.epic_loading_library))
            }
        } else {
            if (state.libraryError.isNotBlank()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.libraryError, color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRefresh) { Text(uiStr(R.string.epic_library_retry)) }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) { ExperimentalNoticeCard() }
                items(games, key = { it.appName }) { game ->
                    val installed = EpicGames.installed(context, game.appName)
                    EpicGameCard(game = game, installed = installed) { onSelect(game) }
                }
                if (games.isEmpty() && !state.libraryLoading) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(uiStr(R.string.epic_library_empty), Modifier.padding(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EpicDownloadCard(state: EpicUiState) {
    val context = LocalContext.current
    val game = state.games.firstOrNull { it.appName == state.activeAppName }
    val stageText = when (state.stage) {
        "verifying" -> uiStr(R.string.epic_verifying)
        "preparing" -> uiStr(R.string.epic_preparing)
        "paused", "pausing" -> uiStr(R.string.epic_paused)
        "installed" -> uiStr(R.string.epic_installed_stage)
        "failed" -> uiStr(R.string.epic_download_failed)
        else -> uiStr(R.string.epic_downloading)
    }
    StoreSection {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(20.dp))
                Text(state.activeTitle.ifBlank { uiStr(R.string.epic_downloads) }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(stageText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.total > 0) {
                LinearProgressIndicator(
                    progress = { (state.done.toFloat() / state.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${state.done / 1048576} / ${state.total / 1048576} MB", style = MaterialTheme.typography.labelSmall)
                    val rate = "%.1f".format(state.rate / 1048576.0)
                    val eta = state.etaSeconds?.let { seconds ->
                        if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
                        else "%d:%02d".format(seconds / 60, seconds % 60)
                    } ?: "--:--"
                    Text("$rate MB/s · $eta", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (state.downloading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (state.downloadError.isNotBlank()) {
                Text(state.downloadError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (state.verifyResult.isNotBlank()) {
                Text(state.verifyResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.downloading) {
                    OutlinedButton(onClick = { EpicSession.cancelDownload() }) {
                        Icon(Icons.Outlined.Pause, null)
                        Text(uiStr(R.string.epic_pause))
                    }
                } else if ((state.stage == "paused" || state.stage == "failed") && game != null) {
                    Button(onClick = { EpicSession.install(context, game) }) {
                        Icon(Icons.Outlined.Download, null)
                        Text(uiStr(if (state.stage == "failed") R.string.epic_retry else R.string.epic_resume))
                    }
                }
            }
        }
    }
}

@Composable
private fun EpicGameCard(game: EpicGame, installed: Boolean, onClick: () -> Unit) {
    val wide = game.images.firstOrNull { it.type in listOf("DieselStoreFrontWide", "OfferImageWide", "Feature") }?.url
        ?: game.images.firstOrNull()?.url
    OutlinedCard(onClick = onClick, shape = RoundedCornerShape(16.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))) {
            if (wide != null) {
                EpicArt(wide, Modifier.fillMaxSize())
            } else {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(game.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    uiStr(if (installed) R.string.epic_installed else R.string.epic_not_installed),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun EpicArt(url: String, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
        update = { view ->
            if (view.tag != url) {
                view.tag = url
                Glide.with(view.context.applicationContext).load(url).into(view)
            }
        },
        onRelease = { view -> Glide.with(view.context.applicationContext).clear(view) },
        modifier = modifier
    )
}

@Composable
private fun EpicGameDialog(game: EpicGame, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by EpicSession.state.collectAsState()
    val scope = rememberCoroutineScope()
    val revision = EpicGames.version
    var confirmUninstall by remember { mutableStateOf(false) }
    var uninstallError by remember { mutableStateOf("") }
    var added by remember(game.appName) { mutableStateOf(EpicSettings.libraryAdded(context, game.appName)) }
    val installed = EpicGames.installed(context, game.appName)
    val shortcut = remember(game.appName, revision) { EpicGames.shortcut(context, game.appName) }
    val wide = game.images.firstOrNull { it.type in listOf("DieselStoreFrontWide", "OfferImageWide", "Feature") }?.url
        ?: game.images.firstOrNull()?.url
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(20.dp).heightIn(max = 680.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (wide != null) {
                    EpicArt(wide, Modifier.fillMaxWidth().height(150.dp))
                }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(game.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (game.developer.isNotBlank()) {
                        Text("${uiStr(R.string.epic_developer)}: ${game.developer}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        uiStr(if (installed) R.string.epic_installed else R.string.epic_not_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!installed) {
                        Button(
                            onClick = {
                                EpicSession.install(context, game)
                                onDismiss()
                            },
                            enabled = !state.downloading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Download, null)
                            Spacer(Modifier.width(8.dp))
                            Text(uiStr(R.string.epic_download))
                        }
                    } else {
                        if (shortcut != null) {
                            Button(
                                onClick = {
                                    EpicGames.launchShortcut(context, shortcut)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(uiStr(R.string.epic_play))
                            }
                        } else {
                            EpicPlaySetup(game = game, onLaunched = onDismiss)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { EpicSession.verify(context, game); onDismiss() },
                                enabled = !state.downloading && !state.verifying,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Verified, null)
                                Spacer(Modifier.width(6.dp))
                                Text(uiStr(R.string.epic_verify))
                            }
                            OutlinedButton(
                                onClick = { confirmUninstall = true },
                                enabled = !state.downloading,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, null)
                                Spacer(Modifier.width(6.dp))
                                Text(uiStr(R.string.epic_uninstall))
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            val next = !added
                            added = next
                            EpicSettings.setLibraryAdded(context, game.appName, next)
                            EpicGames.changed()
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(added, { value ->
                            added = value
                            EpicSettings.setLibraryAdded(context, game.appName, value)
                            EpicGames.changed()
                        })
                        Text(uiStr(R.string.epic_add_to_library), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (uninstallError.isNotBlank()) {
                        Text(uninstallError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                        Text(uiStr(R.string.epic_cancel))
                    }
                }
            }
        }
    }
    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(uiStr(R.string.epic_uninstall)) },
            text = { Text(uiStr(R.string.epic_uninstall_confirm, game.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    uninstallError = ""
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { EpicGames.uninstall(context, game.appName) }
                        }
                        if (result.isSuccess) onDismiss()
                        else uninstallError = result.exceptionOrNull()?.message.orEmpty()
                    }
                }) { Text(uiStr(R.string.epic_uninstall)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) { Text(uiStr(R.string.epic_cancel)) }
            }
        )
    }
}

@Composable
private fun EpicPlaySetup(game: EpicGame, onLaunched: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var containers by remember { mutableStateOf<List<Container>>(emptyList()) }
    var selected by remember { mutableStateOf<Container?>(null) }
    var executables by remember { mutableStateOf<List<String>>(emptyList()) }
    var exe by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var containerMenu by remember { mutableStateOf(false) }
    var exeMenu by remember { mutableStateOf(false) }
    LaunchedEffect(game.appName) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val all = ContainerManager(context).containers
                val dir = EpicGames.directory(context, game.appName)
                val record = EpicGames.info(context, game.appName)
                val suggested = record?.optString("executable").orEmpty().takeIf { it.isNotBlank() }
                val files = EpicGames.findExecutables(dir)
                val old = EpicGames.shortcut(context, game.appName)
                Triple(all, old?.container?.id, (listOfNotNull(suggested) + files).distinct())
            }
        }
        result.onSuccess { (all, oldContainerId, files) ->
            containers = all
            selected = all.firstOrNull { it.id == oldContainerId } ?: all.firstOrNull()
            executables = files
            exe = files.firstOrNull().orEmpty()
        }.onFailure { error = it.message.orEmpty() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(uiStr(R.string.epic_play_requires_setup), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (containers.isEmpty()) {
            Text(uiStr(R.string.epic_create_container), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        } else {
            Box {
                OutlinedButton(enabled = !busy, onClick = { containerMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selected?.name ?: uiStr(R.string.epic_choose_container), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(containerMenu, { containerMenu = false }) {
                    containers.forEach { container ->
                        DropdownMenuItem(text = { Text(container.name) }, onClick = {
                            selected = container
                            containerMenu = false
                        })
                    }
                }
            }
            Box {
                OutlinedButton(enabled = !busy && executables.isNotEmpty(), onClick = { exeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(exe.ifBlank { uiStr(if (executables.isEmpty()) R.string.epic_no_executables else R.string.epic_choose_exe) }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(exeMenu, { exeMenu = false }, modifier = Modifier.heightIn(max = 260.dp)) {
                    executables.forEach { path ->
                        DropdownMenuItem(text = { Text(path) }, onClick = {
                            exe = path
                            exeMenu = false
                        })
                    }
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Button(
            enabled = selected != null && exe.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                error = ""
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val container = selected!!
                            val file = EpicSession.createShortcut(context, container, game, exe)
                            Shortcut(container, file)
                        }
                    }
                    busy = false
                    result.onSuccess { shortcut ->
                        EpicGames.launchShortcut(context, shortcut)
                        onLaunched()
                    }.onFailure { error = it.message.orEmpty() }
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else {
                Icon(Icons.Outlined.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(uiStr(R.string.epic_setup_play))
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EpicWebLoginDialog(onDismiss: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, uiStr(R.string.epic_back)) }
                    Column(Modifier.weight(1f)) {
                        Text(uiStr(R.string.epic_login_web_title), style = MaterialTheme.typography.titleMedium)
                        Text(uiStr(R.string.epic_login_web_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (error.isNotBlank()) {
                    Text(error, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                AndroidView(
                    factory = { viewContext ->
                        WebView(viewContext).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(false)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                private fun handleUrl(url: String): Boolean {
                                    if (!url.contains("/id/api/redirect") && !url.contains("authorizationCode")) return false
                                    val direct = EpicApi.parseAuthorizationCode(url)
                                    if (direct != null) {
                                        onCode(direct)
                                        return true
                                    }
                                    return false
                                }
                                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    if (handleUrl(url)) return true
                                    return !url.startsWith("https://")
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    val current = url.orEmpty()
                                    if (!current.contains("/id/api/redirect") && !current.contains("authorizationCode")) return
                                    view?.evaluateJavascript(
                                        "(function(){return document.body ? document.body.innerText : '';})()"
                                    ) { raw ->
                                        val text = runCatching {
                                            org.json.JSONTokener(raw ?: "").nextValue() as? String ?: raw.orEmpty()
                                        }.getOrDefault(raw.orEmpty())
                                        val code = EpicApi.parseAuthorizationCode(text) ?: EpicApi.parseAuthorizationCode(current)
                                        if (code != null) onCode(code)
                                        else error = uiStr(R.string.epic_webview_failed)
                                    }
                                }
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    errorResponse: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) error = uiStr(R.string.epic_webview_failed)
                                }
                            }
                            loadUrl(EpicApi.loginUrl())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        }
    }
}
