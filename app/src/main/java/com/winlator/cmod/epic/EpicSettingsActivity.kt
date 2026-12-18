package com.winlator.cmod.epic

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.steam.ImmersiveSteamActivity
import com.winlator.cmod.steam.StoreSection
import com.winlator.cmod.steam.StoreTheme
import com.winlator.cmod.steam.storeBackground
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EpicSettingsActivity : ImmersiveSteamActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContent {
            StoreTheme {
                var enabled by remember { mutableStateOf(EpicSettings.enabled(this@EpicSettingsActivity)) }
                var error by remember { mutableStateOf("") }
                var help by remember { mutableStateOf("") }
                var showFolder by remember { mutableStateOf(false) }
                var folder by remember { mutableStateOf(EpicSettings.root(this@EpicSettingsActivity).path) }
                val scope = rememberCoroutineScope()
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val path = com.winlator.cmod.core.FileUtils.getFilePathFromUri(this@EpicSettingsActivity, uri)
                                check(!path.isNullOrBlank()) { uiStr(R.string.epic_folder_unavailable) }
                                val resolved = com.winlator.cmod.steam.SteamStorage.normalizeManualFolderPath(path)
                                    ?: error(uiStr(R.string.epic_folder_unavailable))
                                EpicSettings.setRoot(this@EpicSettingsActivity, resolved)
                            }
                        }
                        error = result.exceptionOrNull()?.message.orEmpty()
                        folder = EpicSettings.root(this@EpicSettingsActivity).path
                    }
                }
                Column(Modifier.fillMaxSize().storeBackground().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, uiStr(R.string.epic_back))
                        }
                        Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
                        Text(uiStr(R.string.epic_settings_title), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleLarge)
                    }
                    val contentHPadding = com.winlator.cmod.ui.PrismEdgeLayout.settingsHorizontalPaddingDp(
                        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
                    ).dp
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(horizontal = contentHPadding, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ExperimentalNoticeCard()
                        StoreSection {
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = enabled) {
                                    startActivity(Intent(this@EpicSettingsActivity, EpicActivity::class.java))
                                }.padding(18.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painterResource(R.drawable.ic_epic), null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurface)
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(uiStr(R.string.epic_title), style = MaterialTheme.typography.titleLarge)
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                uiStr(R.string.epic_experimental_badge),
                                                Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                        }
                                    }
                                    Text(uiStr(R.string.epic_open_library_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        StoreSection {
                            ListItem(
                                headlineContent = { Text(uiStr(R.string.epic_integration)) },
                                supportingContent = { Text(uiStr(R.string.epic_integration_short), style = MaterialTheme.typography.bodySmall) },
                                leadingContent = { Icon(Icons.Outlined.Extension, null) },
                                trailingContent = {
                                    Switch(enabled, { value ->
                                        error = runCatching {
                                            EpicSettings.setEnabled(this@EpicSettingsActivity, value)
                                            enabled = value
                                        }.exceptionOrNull()?.message.orEmpty()
                                    })
                                },
                                modifier = Modifier.clickable { help = uiStr(R.string.epic_integration_disabled_help) }
                            )
                        }
                        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                        if (enabled) {
                            StoreSection {
                                ListItem(
                                    headlineContent = { Text(uiStr(R.string.epic_download_folder)) },
                                    supportingContent = {
                                        Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                    },
                                    leadingContent = { Icon(Icons.Outlined.FolderOpen, null) },
                                    trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                                    modifier = Modifier.clickable { showFolder = true }
                                )
                            }
                        }
                    }
                }
                if (help.isNotBlank()) {
                    AlertDialog(
                        onDismissRequest = { help = "" },
                        text = { Text(help) },
                        confirmButton = { TextButton(onClick = { help = "" }) { Text(uiStr(R.string.ui_close)) } }
                    )
                }
                if (showFolder) {
                    var manualPath by remember(folder) { mutableStateOf(folder) }
                    val canEdit = !EpicSession.downloading
                    AlertDialog(
                        onDismissRequest = { showFolder = false },
                        title = { Text(uiStr(R.string.epic_download_folder)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(uiStr(R.string.epic_folder_help), style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(
                                    value = manualPath,
                                    onValueChange = { manualPath = it },
                                    enabled = canEdit,
                                    singleLine = true,
                                    label = { Text(uiStr(R.string.epic_folder_path_label)) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        enabled = canEdit,
                                        onClick = { showFolder = false; picker.launch(null) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) { Text(uiStr(R.string.epic_choose_folder), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    OutlinedButton(
                                        enabled = canEdit,
                                        onClick = { manualPath = com.winlator.cmod.steam.SteamStorage.suggestedExternalFolder("WinlatorGames").path },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) { Text(uiStr(R.string.epic_quick_folder), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = canEdit && manualPath.isNotBlank(),
                                onClick = {
                                    val target = manualPath
                                    showFolder = false
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val resolved = com.winlator.cmod.steam.SteamStorage.normalizeManualFolderPath(target)
                                                    ?: error(uiStr(R.string.epic_folder_unavailable))
                                                EpicSettings.setRoot(this@EpicSettingsActivity, resolved)
                                            }
                                        }
                                        error = result.exceptionOrNull()?.message.orEmpty()
                                        folder = EpicSettings.root(this@EpicSettingsActivity).path
                                    }
                                }
                            ) { Text(uiStr(R.string.epic_apply)) }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = canEdit,
                                onClick = {
                                    error = runCatching {
                                        EpicSettings.setRoot(this@EpicSettingsActivity, null)
                                        folder = EpicSettings.root(this@EpicSettingsActivity).path
                                    }.exceptionOrNull()?.message.orEmpty()
                                    showFolder = false
                                }
                            ) { Text(uiStr(R.string.epic_default_folder)) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExperimentalNoticeCard(modifier: Modifier = Modifier) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Outlined.Science, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    uiStr(R.string.epic_experimental_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    uiStr(R.string.epic_experimental_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}
