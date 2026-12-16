package com.winlator.cmod.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DisplaySettings
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.AppUtils
import com.winlator.cmod.ui.containers.ContainerSpecFormatters
import com.winlator.cmod.ui.onboarding.OnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.detectOnboardingGpuStatus
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

private data class DiagnosticsPickerData(
    val gpuStatus: OnboardingGpuStatus?,
    val containers: List<Container>,
    val shortcuts: List<Shortcut>
)

object PrismSupportNoticeDialog {
    const val PREF_SUPPRESS_STARTUP = "prism_support_notice_dismissed"

    private var activeDialogRef: WeakReference<ComponentDialog>? = null

    @JvmStatic
    fun isStartupSuppressed(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_SUPPRESS_STARTUP, false)

    @JvmStatic
    fun setStartupSuppressed(context: Context, suppressed: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(PREF_SUPPRESS_STARTUP, suppressed)
            .apply()
    }

    @JvmStatic
    fun shouldShowOnLaunch(
        suppressed: Boolean,
        isFreshCreate: Boolean,
        editInputControls: Boolean,
        selectedMenuItemId: Int,
        bigPictureMode: Boolean,
        installingImageFs: Boolean
    ): Boolean = !suppressed
        && isFreshCreate
        && !editInputControls
        && selectedMenuItemId == 0
        && !bigPictureMode
        && !installingImageFs

    @JvmStatic
    fun showIfNeededOnLaunch(
        activity: Activity,
        isFreshCreate: Boolean,
        editInputControls: Boolean,
        selectedMenuItemId: Int,
        bigPictureMode: Boolean,
        installingImageFs: Boolean
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!shouldShowOnLaunch(
                suppressed = isStartupSuppressed(activity),
                isFreshCreate = isFreshCreate,
                editInputControls = editInputControls,
                selectedMenuItemId = selectedMenuItemId,
                bigPictureMode = bigPictureMode,
                installingImageFs = installingImageFs
            )
        ) {
            return
        }
        show(activity, fromSettings = false)
    }

    @JvmStatic
    fun show(activity: Activity, fromSettings: Boolean) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activeDialogRef?.get()?.isShowing == true) return

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(fromSettings)
        dialog.setOnDismissListener {
            if (activeDialogRef?.get() === dialog) {
                activeDialogRef = null
            }
        }
        dialog.setContentView(ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        val scope = rememberCoroutineScope()
                        val pickerData by produceState<DiagnosticsPickerData?>(initialValue = null, key1 = activity) {
                            value = withContext(Dispatchers.IO) {
                                val gpu = runCatching { detectOnboardingGpuStatus(activity) }.getOrNull()
                                val cm = runCatching { ContainerManager(activity) }.getOrNull()
                                val containers = runCatching { cm?.containers?.toList().orEmpty() }.getOrDefault(emptyList())
                                val shortcuts = runCatching { cm?.loadShortcuts()?.toList().orEmpty() }.getOrDefault(emptyList())
                                DiagnosticsPickerData(gpu, containers, shortcuts)
                            }
                        }
                        var suppressed by remember { mutableStateOf(isStartupSuppressed(activity)) }
                        var showingScopePicker by remember { mutableStateOf(false) }
                        var copying by remember { mutableStateOf(false) }

                        fun copyReport(targetLabel: String?, generator: () -> String) {
                            if (copying) return
                            copying = true
                            scope.launch {
                                val report = withContext(Dispatchers.IO) { runCatching(generator).getOrNull() }
                                copying = false
                                if (report != null) {
                                    PrismDiagnosticsBuilder.copyToClipboard(activity, report)
                                    val msg = if (targetLabel.isNullOrBlank()) {
                                        UiStrings.get(R.string.prism_support_notice_copied)
                                    } else {
                                        UiStrings.get(R.string.prism_diag_copied_target, targetLabel)
                                    }
                                    AppUtils.showToast(activity, msg)
                                    showingScopePicker = false
                                }
                            }
                        }

                        SupportNoticeCard(
                            fromSettings = fromSettings,
                            suppressed = suppressed,
                            showingScopePicker = showingScopePicker,
                            copying = copying,
                            containers = pickerData?.containers.orEmpty(),
                            shortcuts = pickerData?.shortcuts.orEmpty(),
                            onSuppressedChange = { checked ->
                                suppressed = checked
                                setStartupSuppressed(activity, checked)
                            },
                            onRequestCopyDiagnostics = {
                                val data = pickerData
                                if (data != null && (data.containers.isNotEmpty() || data.shortcuts.isNotEmpty())) {
                                    showingScopePicker = true
                                } else {
                                    copyReport(null) {
                                        PrismDiagnosticsBuilder.buildOverviewReport(activity, data?.gpuStatus)
                                    }
                                }
                            },
                            onCopyOverview = {
                                copyReport(null) {
                                    PrismDiagnosticsBuilder.buildOverviewReport(activity, pickerData?.gpuStatus)
                                }
                            },
                            onCopyShortcut = { shortcut ->
                                copyReport(shortcut.name) {
                                    PrismDiagnosticsBuilder.buildShortcutReport(activity, shortcut, pickerData?.gpuStatus)
                                }
                            },
                            onCopyContainer = { container ->
                                copyReport(container.name) {
                                    PrismDiagnosticsBuilder.buildContainerReport(activity, container, pickerData?.gpuStatus)
                                }
                            },
                            onBackFromPicker = { showingScopePicker = false },
                            onDismiss = dialog::dismiss
                        )
                    }
                }
            }
        })
        activeDialogRef = WeakReference(dialog)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }

    @JvmStatic
    fun formatDeviceDiagnostics(
        versionName: String,
        versionCode: Long,
        manufacturer: String,
        model: String,
        androidRelease: String,
        sdkInt: Int,
        soc: String,
        gpuRenderer: String,
        driverSummary: String,
        subreaperActive: Boolean,
        logsPath: String
    ): String = PrismDiagnosticsBuilder.formatReport(
        device = DeviceDiagnosticsSnapshot(
            versionName = versionName,
            versionCode = versionCode,
            manufacturer = manufacturer,
            model = model,
            androidRelease = androidRelease,
            sdkInt = sdkInt,
            soc = soc,
            gpuRenderer = gpuRenderer,
            driverSummary = driverSummary,
            subreaperActive = subreaperActive,
            useDri3 = true,
            disableXinputGlobal = false,
            winlatorLogsEnabled = false,
            wineDebugEnabled = false,
            box64LogsEnabled = false,
            logsPath = logsPath,
            recentLogFiles = emptyList(),
            installedComponents = emptyList()
        )
    )
}

@Composable
private fun SupportNoticeCard(
    fromSettings: Boolean,
    suppressed: Boolean,
    showingScopePicker: Boolean,
    copying: Boolean,
    containers: List<Container>,
    shortcuts: List<Shortcut>,
    onSuppressedChange: (Boolean) -> Unit,
    onRequestCopyDiagnostics: () -> Unit,
    onCopyOverview: () -> Unit,
    onCopyShortcut: (Shortcut) -> Unit,
    onCopyContainer: (Container) -> Unit,
    onBackFromPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val maxCardHeight = PrismEdgeLayout.dialogMaxHeightDp(
        LocalConfiguration.current.screenHeightDp,
        fraction = 0.80f,
        minPreferredDp = 300f
    ).dp
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    val buttonShape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(13.dp)
    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedTroubleshootIdx by remember { mutableIntStateOf(-1) }

    val policyItems = listOf(
        uiStr(R.string.prism_support_notice_policy_1),
        uiStr(R.string.prism_support_notice_policy_2),
        uiStr(R.string.prism_support_notice_policy_3),
        uiStr(R.string.prism_support_notice_policy_4)
    )
    val troubleshootEntries = listOf(
        Icons.Outlined.DisplaySettings to uiStr(R.string.prism_support_notice_ts_1),
        Icons.Outlined.VolumeOff to uiStr(R.string.prism_support_notice_ts_2),
        Icons.Outlined.CloudOff to uiStr(R.string.prism_support_notice_ts_3),
        Icons.Outlined.SportsEsports to uiStr(R.string.prism_support_notice_ts_4),
        Icons.Outlined.HourglassTop to uiStr(R.string.prism_support_notice_ts_5)
    )
    val reportItems = listOf(
        uiStr(R.string.prism_support_notice_report_1),
        uiStr(R.string.prism_support_notice_report_2),
        uiStr(R.string.prism_support_notice_report_3)
    )
    val tabOptions = listOf(
        0 to uiStr(R.string.prism_support_tab_scope),
        1 to uiStr(R.string.prism_support_tab_troubleshoot),
        2 to uiStr(R.string.prism_support_tab_report)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = { if (fromSettings) onDismiss() }
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {}
                )
                .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
            shadowElevation = tokens.cardShadowElevation,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showingScopePicker) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBackFromPicker, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = uiStr(R.string.prism_diag_picker_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = uiStr(R.string.prism_diag_picker_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = uiStr(R.string.ui_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScopeOptionCard(
                            icon = Icons.Outlined.ContentCopy,
                            title = uiStr(R.string.prism_diag_picker_overview),
                            subtitle = null,
                            enabled = !copying,
                            onClick = onCopyOverview
                        )

                        if (shortcuts.isNotEmpty()) {
                            Text(
                                text = uiStr(R.string.prism_diag_picker_games),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.52f else 0.40f),
                                border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    shortcuts.forEachIndexed { idx, shortcut ->
                                        if (idx > 0) AtelierHairlineDivider(insetStart = 12.dp, insetEnd = 12.dp)
                                        val drv = ContainerSpecFormatters.formatDriverLabel(
                                            shortcut.getExtra("graphicsDriver", shortcut.container.graphicsDriver),
                                            shortcut.getExtra("graphicsDriverConfig", shortcut.container.graphicsDriverConfig)
                                        )
                                        val dx = shortcut.getExtra("dxwrapper", shortcut.container.dxWrapper).orEmpty().uppercase()
                                        ScopeListRow(
                                            icon = Icons.Outlined.SportsEsports,
                                            title = shortcut.name.orEmpty().ifBlank { PrismDiagnosticsBuilder.extractExeName(shortcut.path) },
                                            subtitle = "${shortcut.container.name} · $drv · $dx",
                                            enabled = !copying,
                                            onClick = { onCopyShortcut(shortcut) }
                                        )
                                    }
                                }
                            }
                        }

                        if (containers.isNotEmpty()) {
                            Text(
                                text = uiStr(R.string.prism_diag_picker_containers),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.52f else 0.40f),
                                border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    containers.forEachIndexed { idx, container ->
                                        if (idx > 0) AtelierHairlineDivider(insetStart = 12.dp, insetEnd = 12.dp)
                                        val drv = ContainerSpecFormatters.formatDriverLabel(
                                            container.graphicsDriver,
                                            container.graphicsDriverConfig
                                        )
                                        ScopeListRow(
                                            icon = Icons.Outlined.Inventory2,
                                            title = container.name.orEmpty().ifBlank { "Container-${container.id}" },
                                            subtitle = "${container.wineVersion} · $drv",
                                            enabled = !copying,
                                            onClick = { onCopyContainer(container) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onBackFromPicker,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = buttonShape,
                        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                    ) {
                        Text(
                            text = uiStr(R.string.prism_diag_picker_back),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.winlator_launcher_full),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(tokens.cardBorderWidth, tokens.cardBorderColor, RoundedCornerShape(10.dp))
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = uiStr(R.string.prism_support_notice_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiStr(R.string.prism_support_notice_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = uiStr(R.string.ui_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    AtelierSilkSegmentedPills(
                        options = tabOptions,
                        selected = selectedTab,
                        onSelect = { selectedTab = it }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .animateContentSize(animationSpec = WinZMotion.springSize())
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                val forward = targetState >= initialState
                                val inOffset: (Int) -> Int = { if (forward) it / 16 else -it / 16 }
                                val outOffset: (Int) -> Int = { if (forward) -it / 24 else it / 24 }
                                (fadeIn(WinZMotion.enter(200)) + slideInHorizontally(WinZMotion.springOffset(), inOffset))
                                    .togetherWith(fadeOut(WinZMotion.exit(130)) + slideOutHorizontally(WinZMotion.exit(150), outOffset))
                            },
                            label = "noticeTabContent"
                        ) { activeTab ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        when (activeTab) {
                            0 -> {
                                NoticeGroupContainer {
                                    policyItems.forEachIndexed { idx, line ->
                                        if (idx > 0) AtelierHairlineDivider(insetStart = 14.dp, insetEnd = 14.dp)
                                        val (head, body) = splitNoticeLine(line)
                                        NoticeCleanItemRow(
                                            indexBadge = "${idx + 1}",
                                            headline = head,
                                            detail = body
                                        )
                                    }
                                }
                                Text(
                                    text = uiStr(R.string.prism_support_notice_policy_footer),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }

                            1 -> {
                                NoticeGroupContainer {
                                    troubleshootEntries.forEachIndexed { idx, (icon, line) ->
                                        if (idx > 0) AtelierHairlineDivider(insetStart = 14.dp, insetEnd = 14.dp)
                                        val (head, body) = splitNoticeLine(line)
                                        val expanded = expandedTroubleshootIdx == idx
                                        NoticeAccordionRow(
                                            icon = icon,
                                            headline = head,
                                            detail = body,
                                            expanded = expanded,
                                            onToggle = {
                                                expandedTroubleshootIdx = if (expanded) -1 else idx
                                            }
                                        )
                                    }
                                }
                            }

                            else -> {
                                NoticeGroupContainer {
                                    reportItems.forEachIndexed { idx, line ->
                                        if (idx > 0) AtelierHairlineDivider(insetStart = 14.dp, insetEnd = 14.dp)
                                        val (head, body) = splitNoticeLine(line)
                                        NoticeCleanItemRow(
                                            indexBadge = "${idx + 1}",
                                            headline = head,
                                            detail = body
                                        )
                                    }
                                }
                                Text(
                                    text = uiStr(R.string.prism_support_notice_report_footer),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                OutlinedButton(
                                    onClick = onRequestCopyDiagnostics,
                                    enabled = !copying,
                                    modifier = Modifier.fillMaxWidth().height(42.dp),
                                    shape = buttonShape,
                                    border = BorderStroke(tokens.cardBorderWidth, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = uiStr(R.string.prism_support_notice_copy_info),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        }
                        }
                    }

                    AtelierHairlineDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSuppressedChange(!suppressed) }
                            .padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = suppressed,
                            onCheckedChange = onSuppressedChange,
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = uiStr(R.string.prism_support_notice_dont_show),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = uiStr(R.string.prism_support_notice_ack),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isLight) 0.08f else 0.14f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
    ) {
        ScopeListRow(
            icon = icon,
            title = title,
            subtitle = subtitle,
            enabled = enabled,
            onClick = onClick
        )
    }
}

@Composable
private fun ScopeListRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun NoticeGroupContainer(content: @Composable () -> Unit) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.46f else 0.36f),
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun NoticeCleanItemRow(
    indexBadge: String,
    headline: String,
    detail: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.padding(top = 1.dp).size(20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = indexBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (headline.isNotBlank()) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NoticeAccordionRow(
    icon: ImageVector,
    headline: String,
    detail: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onToggle,
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = headline.ifBlank { detail },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                val chevronRotation by animateFloatAsState(
                    targetValue = if (expanded) 180f else 0f,
                    animationSpec = WinZMotion.springSnappy(),
                    label = "noticeAccordionChevron"
                )
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && detail.isNotBlank(),
            enter = WinZMotion.expandSpring(),
            exit = WinZMotion.shrinkSpring()
        ) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 42.dp, end = 14.dp, bottom = 11.dp)
            )
        }
    }
}

internal fun splitNoticeLine(line: String): Pair<String, String> {
    val cnColon = line.indexOf('：')
    val enColon = line.indexOf(':')
    val idx = when {
        cnColon > 0 && enColon > 0 -> minOf(cnColon, enColon)
        cnColon > 0 -> cnColon
        enColon > 0 -> enColon
        else -> -1
    }
    if (idx <= 0 || idx >= line.lastIndex) return "" to line.trim()
    return line.substring(0, idx).trim() to line.substring(idx + 1).trim()
}
